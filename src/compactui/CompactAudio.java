package compactui;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.BooleanControl;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.SourceDataLine;
import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Core CompactUi stereo PCM audio output.
 *
 * <p>Shared by every CompactUi app that synthesizes sound (CompactAmp, CompactRack, ...), so the
 * backend plumbing lives in exactly one place. Callers render 44100 Hz, 16-bit signed
 * little-endian, interleaved stereo frames and hand them to {@link #write(byte[])}; this class
 * owns device selection, format conversion for fallback devices, optional output volume scaling,
 * and the start/stop/close lifecycle.
 *
 * <p>Output preference:
 * <ol>
 *   <li>The OS sound server (PulseAudio / PipeWire) via {@code paplay}, {@code pw-cat},
 *       or {@code aplay -D pulse}. Java Sound on Linux often exposes only raw ALSA
 *       {@code plughw:} devices and does not list a Pulse mixer at all. Those raw
 *       devices bypass the system mixer, ignore system volume, and can land on an
 *       unplugged headset or HDMI jack while PipeWire owns the speakers.</li>
 *   <li>Java Sound {@link SourceDataLine} candidates, tried in mixer-score order,
 *       actually opening each line and falling through on failure, including
 *       44100 Hz mono and 22050 Hz mono as last-resort formats.</li>
 * </ol>
 *
 * <p>Lifecycle: construct, then {@link #start()} (no-op in a headless JVM, where apps fall back to
 * clock-driven rendering), stream with {@link #write(byte[])}, optionally {@link #stop()} to release
 * the device and {@link #start()} again, and finally {@link #close()}. {@link #cycleOutput()} moves
 * to the next available backend. All device state changes are serialized on an internal lock, and
 * {@link #generation()} lets a streaming thread tell a deliberate output switch apart from a
 * device failure.
 */
public final class CompactAudio implements AutoCloseable {
	public static final int SAMPLE_RATE = 44100;
	public static final int CHANNELS = 2;

	public static final String BACKEND_PAPLAY = "PulseAudio/PipeWire (paplay)";
	public static final String BACKEND_PWCAT = "PipeWire (pw-cat)";
	public static final String BACKEND_APLAY = "PulseAudio/PipeWire (aplay -D pulse)";
	public static final String BACKEND_JAVASOUND_DEFAULT = "AudioSystem.default";

	private final String clientName;

	private volatile boolean closed = false;
	private volatile boolean started = false;
	private volatile boolean audioLineActive = false;
	private volatile boolean headless = false;
	private volatile String selectedMixerName = "headless";
	private volatile String lastError = "not started";
	private volatile int outputChannels = CHANNELS;
	private volatile int outputRate = SAMPLE_RATE;
	private volatile int outputGeneration = 0;
	private volatile int preferredOutput = 0;
	private volatile double volume = 1.0;

	private final Object outputLock = new Object();
	private SourceDataLine line;
	private Process pulseProcess;
	private OutputStream pulseOut;

	/** One candidate that can open a playback line. Used by {@link #openWithFallback}. */
	@FunctionalInterface
	public interface LineOpener {
		SourceDataLine open() throws Exception;
	}

	public record OpenResult(SourceDataLine line, int index, String errors) {}

	private record OutputChoice(String name, boolean pulse, String[] command, Mixer.Info mixer) {}

	/** Creates an output whose sound-server client name is {@code clientName} (shown in mixer apps). */
	public CompactAudio(String clientName) {
		this.clientName = clientName == null || clientName.isBlank() ? "CompactUi" : clientName;
	}

	public String clientName() { return clientName; }

	public static AudioFormat audioFormat() {
		return new AudioFormat((float) SAMPLE_RATE, 16, CHANNELS, true, false);
	}

	// ------------------------------------------------------------------ lifecycle

	/**
	 * Opens the preferred output backend. In a headless JVM nothing is opened and
	 * {@link #status()} reports {@code HEADLESS}. Calling start on an already active output is a no-op.
	 */
	public void start() {
		if (closed) return;
		started = true;
		if (GraphicsEnvironment.isHeadless()) {
			headless = true;
			selectedMixerName = "headless";
			lastError = "headless";
			return;
		}
		if (audioLineActive) return;
		List<OutputChoice> choices = outputChoices();
		StringBuilder errors = new StringBuilder();
		boolean ok = false;
		for (int i = 0; i < choices.size(); i++) {
			if (openChoice(choices.get(i))) {
				preferredOutput = i;
				ok = true;
				break;
			}
			appendError(errors, choices.get(i).name() + ": " + lastError);
		}
		if (!ok) {
			audioLineActive = false;
			selectedMixerName = "none";
			lastError = errors.length() == 0 ? "no output candidates" : errors.toString();
			System.err.println(clientName + " audio OFF: " + lastError);
		}
	}

	/** Releases the current output device but keeps this instance reusable by {@link #start()}. */
	public void stop() {
		synchronized (outputLock) {
			closeOutputsLocked();
			audioLineActive = false;
			outputGeneration++;
		}
	}

	/** Permanently releases the output device. Further writes are ignored. */
	@Override
	public void close() {
		closed = true;
		synchronized (outputLock) {
			closeOutputsLocked();
			audioLineActive = false;
			outputGeneration++;
		}
	}

	public boolean isClosed() { return closed; }
	public boolean isStarted() { return started; }
	public boolean isActive() { return audioLineActive; }
	public boolean isHeadless() { return headless || GraphicsEnvironment.isHeadless(); }

	/** Increments whenever the output device is opened, switched, stopped or closed. */
	public int generation() { return outputGeneration; }

	// ------------------------------------------------------------------ streaming

	/**
	 * Writes 44100 Hz 16-bit little-endian interleaved stereo frames to the active backend,
	 * applying the output {@link #volume()} and converting to mono / 22050 Hz when the Java Sound
	 * fallback opened a reduced format. Blocks until the backend accepts the frames, which paces
	 * the caller's streaming thread in real time.
	 */
	public void write(byte[] stereo) throws IOException {
		if (closed || stereo == null || stereo.length == 0) return;
		byte[] payload = stereo;
		double vol = volume;
		if (vol < 0.9999) {
			payload = scaleVolume(stereo, vol);
		}
		int channels;
		int rate;
		OutputStream out;
		SourceDataLine sdl;
		synchronized (outputLock) {
			channels = outputChannels;
			rate = outputRate;
			out = pulseOut;
			sdl = line;
		}
		if (channels == 1 || rate != SAMPLE_RATE) {
			payload = convertStereo(payload, channels, rate);
		}
		if (out != null) {
			out.write(payload);
			out.flush();
			Process p = pulseProcess;
			if (p != null && !p.isAlive()) {
				throw new IOException("sound server process exited (" + p.exitValue() + ")");
			}
			return;
		}
		if (sdl != null && !closed) {
			sdl.write(payload, 0, payload.length);
			return;
		}
		// Output is being switched or has not been reopened yet. Do not treat that as a stream failure.
		try { Thread.sleep(15); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
	}

	/**
	 * Records that the streaming thread saw the backend fail (for example the sound server
	 * process exited). {@link #status()} then reports {@code OFF:<reason>}.
	 */
	public void markFailed(Throwable cause) {
		audioLineActive = false;
		lastError = cause == null ? "output failed"
				: cause.getClass().getSimpleName() + ": " + cause.getMessage();
		System.err.println(clientName + " audio OFF: " + lastError);
	}

	// ------------------------------------------------------------------ volume

	/** Output gain applied by {@link #write(byte[])}, clamped to [0, 1]. Defaults to 1 (unity). */
	public void setVolume(double v) { volume = Math.max(0.0, Math.min(1.0, v)); }
	public double volume() { return volume; }

	static byte[] scaleVolume(byte[] stereo, double vol) {
		byte[] out = new byte[stereo.length];
		double g = Math.max(0.0, Math.min(1.0, vol));
		for (int i = 0; i + 1 < stereo.length; i += 2) {
			short s = (short) ((stereo[i] & 0xFF) | (stereo[i + 1] << 8));
			short scaled = (short) Math.round(s * g);
			out[i] = (byte) (scaled & 0xFF);
			out[i + 1] = (byte) ((scaled >>> 8) & 0xFF);
		}
		return out;
	}

	// ------------------------------------------------------------------ backend reporting

	/** Name of the backend currently in use, e.g. {@code PulseAudio/PipeWire (paplay)}. */
	public String backendName() { return selectedMixerName; }

	public String lastError() { return lastError; }

	/** {@code HEADLESS}, {@code ON:<backend>} or {@code OFF:<reason>}. */
	public String status() {
		if (headless || GraphicsEnvironment.isHeadless()) {
			return "HEADLESS";
		}
		if (audioLineActive) {
			return "ON:" + selectedMixerName;
		}
		return "OFF:" + (lastError == null || lastError.isEmpty() ? "no output" : lastError);
	}

	/** Names of every backend that could be selected, in fallback order. */
	public List<String> availableOutputs() {
		List<String> names = new ArrayList<>();
		for (OutputChoice c : outputChoices()) {
			names.add(c.name());
		}
		return names;
	}

	/**
	 * Switches to the next backend after the current preference, falling through the remaining
	 * backends if that one fails to open. Returns {@link #status()}.
	 */
	public String cycleOutput() {
		if (headless || GraphicsEnvironment.isHeadless() || closed) {
			return status();
		}
		List<OutputChoice> choices = outputChoices();
		if (choices.isEmpty()) {
			lastError = "no output candidates";
			return status();
		}
		int next = Math.floorMod(preferredOutput + 1, choices.size());
		preferredOutput = next;
		synchronized (outputLock) {
			closeOutputsLocked();
			outputGeneration++;
		}
		boolean ok = openChoice(choices.get(next));
		if (!ok) {
			// Keep trying the remaining choices so a dead device does not leave silence
			// if another output can start.
			for (int step = 1; step < choices.size() && !ok; step++) {
				int idx = Math.floorMod(next + step, choices.size());
				ok = openChoice(choices.get(idx));
				if (ok) preferredOutput = idx;
			}
		}
		return status();
	}

	// ------------------------------------------------------------------ backend selection

	/**
	 * Scores a mixer by how strongly it represents the OS system software mixer
	 * (respecting system volume controls and mixing with other apps) vs a raw direct hardware device.
	 */
	public static int scoreMixerInfo(String name, String description) {
		String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
		String d = description == null ? "" : description.toLowerCase(Locale.ROOT);
		String both = n + " " + d;
		if (both.contains("port ") || n.startsWith("port ") || both.contains("capture") || both.contains("microphone")) {
			return -1000;
		}
		int score = 0;
		boolean isSystemRoute = false;
		if (both.contains("pulse") || both.contains("pipewire")) { score += 120; isSystemRoute = true; }
		if (both.contains("default [default]") || both.contains("default audio device")) { score += 110; isSystemRoute = true; }
		if (both.contains("primary sound driver") || both.contains("wasapi") || both.contains("coreaudio")) { score += 110; isSystemRoute = true; }
		if (n.contains("default")) { score += 80; isSystemRoute = true; }
		if (both.contains("software") || both.contains("system")) { score += 40; }
		if (both.contains("speaker")) { score += 30; }
		if (both.contains("hw:") || both.contains("plughw:") || both.contains("dmix")) { score -= 120; }
		if (!isSystemRoute && (both.contains("direct audio") || both.contains("directaudiodevice"))) { score -= 40; }
		if (both.contains("hdmi") || both.contains("iec958") || both.contains("spdif")) { score -= 80; }
		if (both.contains("headset") || both.contains("headphone")) { score -= 60; }
		return score;
	}

	public static int selectPreferredMixerIndex(Mixer.Info[] infos, boolean[] supportsLine) {
		int bestIdx = -1;
		int bestScore = Integer.MIN_VALUE;
		for (int i = 0; i < infos.length; i++) {
			if (!supportsLine[i]) continue;
			int sc = scoreMixerInfo(infos[i].getName(), infos[i].getDescription());
			if (sc > bestScore) {
				bestScore = sc;
				bestIdx = i;
			}
		}
		return bestIdx;
	}

	/**
	 * Tries each candidate in order. A candidate that throws (for example
	 * {@link LineUnavailableException} from {@code open()}) is closed by the
	 * caller of that candidate and the next candidate is tried.
	 */
	public static OpenResult openWithFallback(List<? extends LineOpener> candidates) {
		StringBuilder errors = new StringBuilder();
		if (candidates == null || candidates.isEmpty()) {
			return new OpenResult(null, -1, "no output candidates");
		}
		for (int i = 0; i < candidates.size(); i++) {
			try {
				SourceDataLine opened = candidates.get(i).open();
				if (opened != null && opened.isOpen()) {
					return new OpenResult(opened, i, errors.toString());
				}
				if (opened != null) {
					try { opened.close(); } catch (Exception ignored) { }
				}
				appendError(errors, "candidate " + i + " did not open");
			} catch (Exception e) {
				appendError(errors, "candidate " + i + " " + e.getClass().getSimpleName() + ": " + e.getMessage());
			}
		}
		return new OpenResult(null, -1, errors.toString());
	}

	private static void appendError(StringBuilder errors, String msg) {
		if (errors.length() > 0) errors.append("; ");
		errors.append(msg);
	}

	private List<OutputChoice> outputChoices() {
		List<OutputChoice> choices = new ArrayList<>();
		if (commandExists("paplay")) {
			choices.add(new OutputChoice(BACKEND_PAPLAY, true, new String[]{
					"paplay", "--raw", "--format=s16le", "--rate=44100", "--channels=2",
					"--latency-msec=80", "--client-name=" + clientName
			}, null));
		}
		if (commandExists("pw-cat")) {
			choices.add(new OutputChoice(BACKEND_PWCAT, true, new String[]{
					"pw-cat", "--playback", "--raw", "--format", "s16", "--rate", "44100", "--channels", "2", "-"
			}, null));
		}
		if (commandExists("aplay")) {
			choices.add(new OutputChoice(BACKEND_APLAY, true, new String[]{
					"aplay", "-q", "-D", "pulse", "-t", "raw", "-f", "S16_LE", "-r", "44100", "-c", "2"
			}, null));
		}
		for (Mixer.Info mi : rankedPlaybackMixers()) {
			choices.add(new OutputChoice(mi.getName(), false, null, mi));
		}
		choices.add(new OutputChoice(BACKEND_JAVASOUND_DEFAULT, false, null, null));
		return choices;
	}

	static boolean commandExists(String cmd) {
		String path = System.getenv("PATH");
		if (path == null || path.isEmpty()) return false;
		String[] dirs = path.split(java.io.File.pathSeparator);
		boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
		for (String dir : dirs) {
			java.io.File f = new java.io.File(dir, cmd);
			if (f.isFile() && f.canExecute()) return true;
			if (windows) {
				java.io.File exe = new java.io.File(dir, cmd + ".exe");
				if (exe.isFile()) return true;
			}
		}
		return false;
	}

	private static List<Mixer.Info> rankedPlaybackMixers() {
		Mixer.Info[] infos = AudioSystem.getMixerInfo();
		List<Mixer.Info> ranked = new ArrayList<>();
		List<Integer> scores = new ArrayList<>();
		DataLine.Info stereoInfo = new DataLine.Info(SourceDataLine.class, audioFormat());
		for (Mixer.Info mi : infos) {
			int score = scoreMixerInfo(mi.getName(), mi.getDescription());
			if (score <= -1000) continue;
			boolean playback = false;
			try {
				Mixer m = AudioSystem.getMixer(mi);
				if (m.isLineSupported(stereoInfo)) {
					playback = true;
				} else {
					for (javax.sound.sampled.Line.Info li : m.getSourceLineInfo()) {
						if (li.getLineClass() != null && SourceDataLine.class.isAssignableFrom(li.getLineClass())) {
							playback = true;
							break;
						}
					}
				}
			} catch (Exception ignored) {
				playback = false;
			}
			if (!playback) continue;
			int insert = ranked.size();
			for (int i = 0; i < scores.size(); i++) {
				if (score > scores.get(i)) {
					insert = i;
					break;
				}
			}
			ranked.add(insert, mi);
			scores.add(insert, score);
		}
		return ranked;
	}

	private boolean openChoice(OutputChoice choice) {
		if (choice.pulse()) {
			return openPulse(choice);
		}
		return openJavaLine(choice);
	}

	private boolean openPulse(OutputChoice choice) {
		Process proc = null;
		try {
			ProcessBuilder pb = new ProcessBuilder(choice.command());
			pb.redirectError(ProcessBuilder.Redirect.DISCARD);
			proc = pb.start();
			try { proc.getOutputStream().flush(); } catch (Exception ignored) { }
			if (proc.waitFor(120, TimeUnit.MILLISECONDS)) {
				lastError = choice.name() + " exited immediately (" + proc.exitValue() + ")";
				proc.destroyForcibly();
				return false;
			}
			synchronized (outputLock) {
				closeOutputsLocked();
				pulseProcess = proc;
				pulseOut = proc.getOutputStream();
				line = null;
				outputChannels = 2;
				outputRate = SAMPLE_RATE;
				selectedMixerName = choice.name();
				lastError = "";
				audioLineActive = true;
				outputGeneration++;
			}
			return true;
		} catch (Exception e) {
			lastError = choice.name() + " " + e.getClass().getSimpleName() + ": " + e.getMessage();
			if (proc != null) {
				proc.destroyForcibly();
			}
			return false;
		}
	}

	private boolean openJavaLine(OutputChoice choice) {
		AudioFormat[] formats = new AudioFormat[]{
				new AudioFormat(44100f, 16, 2, true, false),
				new AudioFormat(44100f, 16, 1, true, false),
				new AudioFormat(22050f, 16, 1, true, false)
		};
		StringBuilder errors = new StringBuilder();
		for (AudioFormat fmt : formats) {
			SourceDataLine sdl = null;
			try {
				DataLine.Info info = new DataLine.Info(SourceDataLine.class, fmt);
				if (choice.mixer() != null) {
					Mixer mixer = AudioSystem.getMixer(choice.mixer());
					sdl = (SourceDataLine) mixer.getLine(info);
				} else if (BACKEND_JAVASOUND_DEFAULT.equals(choice.name())) {
					sdl = AudioSystem.getSourceDataLine(fmt);
				} else {
					continue;
				}
				try {
					sdl.open(fmt);
				} catch (Exception first) {
					try { sdl.close(); } catch (Exception ignored) { }
					if (choice.mixer() != null) {
						sdl = (SourceDataLine) AudioSystem.getMixer(choice.mixer()).getLine(info);
					} else {
						sdl = AudioSystem.getSourceDataLine(fmt);
					}
					sdl.open(fmt, 16384);
				}
				unmute(sdl);
				sdl.start();
				if (!sdl.isOpen()) {
					throw new LineUnavailableException("line closed immediately after start");
				}
				synchronized (outputLock) {
					closeOutputsLocked();
					line = sdl;
					pulseProcess = null;
					pulseOut = null;
					outputChannels = fmt.getChannels();
					outputRate = Math.round(fmt.getSampleRate());
					selectedMixerName = choice.name() + " " + Math.round(fmt.getSampleRate()) + "Hz/" + fmt.getChannels() + "ch";
					lastError = "";
					audioLineActive = true;
					outputGeneration++;
				}
				return true;
			} catch (Exception e) {
				appendError(errors, Math.round(fmt.getSampleRate()) + "Hz/" + fmt.getChannels() + "ch " + e.getClass().getSimpleName() + ": " + e.getMessage());
				if (sdl != null) {
					try { sdl.stop(); } catch (Exception ignored) { }
					try { sdl.close(); } catch (Exception ignored) { }
				}
			}
		}
		lastError = errors.length() == 0 ? "unsupported" : errors.toString();
		return false;
	}

	private static void unmute(SourceDataLine sdl) {
		try {
			if (sdl.isControlSupported(BooleanControl.Type.MUTE)) {
				BooleanControl mute = (BooleanControl) sdl.getControl(BooleanControl.Type.MUTE);
				mute.setValue(false);
			}
		} catch (Exception ignored) {
		}
	}

	/** Downmix / resample the 44100 Hz stereo frame for mono or 22050 Hz fallbacks. */
	static byte[] convertStereo(byte[] stereo, int channels, int rate) {
		int frames = stereo.length / 4;
		int step = rate == SAMPLE_RATE ? 1 : Math.max(1, SAMPLE_RATE / Math.max(1, rate));
		int outFrames = (frames + step - 1) / step;
		byte[] out = new byte[outFrames * channels * 2];
		int oi = 0;
		for (int i = 0; i < frames; i += step) {
			int off = i * 4;
			short left = (short) ((stereo[off] & 0xFF) | (stereo[off + 1] << 8));
			short right = (short) ((stereo[off + 2] & 0xFF) | (stereo[off + 3] << 8));
			if (channels == 1) {
				short mono = (short) ((left + right) / 2);
				out[oi++] = (byte) (mono & 0xFF);
				out[oi++] = (byte) ((mono >>> 8) & 0xFF);
			} else {
				out[oi++] = (byte) (left & 0xFF);
				out[oi++] = (byte) ((left >>> 8) & 0xFF);
				out[oi++] = (byte) (right & 0xFF);
				out[oi++] = (byte) ((right >>> 8) & 0xFF);
			}
		}
		return out;
	}

	private void closeOutputsLocked() {
		OutputStream out = pulseOut;
		pulseOut = null;
		if (out != null) {
			try { out.close(); } catch (Exception ignored) { }
		}
		Process p = pulseProcess;
		pulseProcess = null;
		if (p != null) {
			p.destroy();
			try {
				if (!p.waitFor(200, TimeUnit.MILLISECONDS)) p.destroyForcibly();
			} catch (Exception ignored) {
				p.destroyForcibly();
			}
		}
		SourceDataLine sdl = line;
		line = null;
		if (sdl != null) {
			try { sdl.stop(); } catch (Exception ignored) { }
			try { sdl.flush(); } catch (Exception ignored) { }
			try { sdl.close(); } catch (Exception ignored) { }
		}
	}
}
