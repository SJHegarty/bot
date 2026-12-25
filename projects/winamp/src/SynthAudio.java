package project;

import compactui.CompactAudio;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.SourceDataLine;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Chiptune/synth stereo PCM generator.
 *
 * Output preference:
 * 1. The OS sound server (PulseAudio / PipeWire) via {@code paplay}, {@code pw-cat},
 *    or {@code aplay -D pulse}. Java Sound on Linux often exposes only raw ALSA
 *    {@code plughw:} devices and does not list a Pulse mixer at all. Those raw
 *    devices bypass the system mixer, ignore system volume, and can land on an
 *    unplugged headset or HDMI jack while PipeWire owns the speakers.
 * 2. Java Sound {@link SourceDataLine} candidates, tried in mixer-score order,
 *    actually opening each line and falling through on failure, including
 *    44100 Hz mono and 22050 Hz mono as last-resort formats.
 */
public final class SynthAudio {
	public static final int SAMPLE_RATE = 44100;
	public static final int CHANNELS = 2;
	public static final int FRAME_SAMPLES = 256;

	private volatile int trackIdx = 0;
	private volatile double durationSec = 48.0;
	private volatile double positionSec = 0.0;
	private volatile double volume = 0.80;
	private volatile double balance = 0.0;
	private volatile double eqBass = 1.00;
	private volatile boolean eqEnabled = true;
	private final double[] eqBands = {1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0};
	private volatile boolean playing = true;
	private volatile boolean closed = false;
	private final double[] pcm = new double[FRAME_SAMPLES];
	private final CompactAudio output = new CompactAudio("CompactAmp");
	private Thread audioThread;

	/** One candidate that can open a playback line. Used by {@link #openWithFallback}. */
	@FunctionalInterface
	public interface LineOpener {
		SourceDataLine open() throws Exception;
	}

	public record OpenResult(SourceDataLine line, int index, String errors) {}

	public SynthAudio() {
		startAudioOutput();
	}

	// ------------------------------------------------------------------ output routing
	// Device selection and PCM streaming live in the shared core API compactui.CompactAudio.
	// These thin wrappers keep the project's public audio-probing API stable.

	public static AudioFormat audioFormat() {
		return CompactAudio.audioFormat();
	}

	public static int scoreMixerInfo(String name, String description) {
		return CompactAudio.scoreMixerInfo(name, description);
	}

	public static int selectPreferredMixerIndex(Mixer.Info[] infos, boolean[] supportsLine) {
		return CompactAudio.selectPreferredMixerIndex(infos, supportsLine);
	}

	public static OpenResult openWithFallback(List<? extends LineOpener> candidates) {
		List<CompactAudio.LineOpener> adapted = new ArrayList<>();
		if (candidates != null) {
			for (LineOpener c : candidates) {
				adapted.add(c == null ? null : c::open);
			}
		}
		CompactAudio.OpenResult r = CompactAudio.openWithFallback(adapted);
		return new OpenResult(r.line(), r.index(), r.errors());
	}

	public List<String> availableOutputMixers() {
		return output.availableOutputs();
	}

	public String audioStatus() {
		return output.status();
	}

	public String cycleMixer() {
		String status = output.cycleOutput();
		if (output.isActive()) {
			ensureAudioThread();
		}
		return status;
	}

	private void startAudioOutput() {
		output.start();
		if (output.isActive()) {
			ensureAudioThread();
		}
	}

	private void ensureAudioThread() {
		Thread existing = audioThread;
		if (existing != null && existing.isAlive()) {
			return;
		}
		Thread t = new Thread(this::audioLoop, "CompactAmp-Audio");
		t.setDaemon(true);
		audioThread = t;
		t.start();
	}

	private void audioLoop() {
		byte[] stereo = new byte[FRAME_SAMPLES * CHANNELS * 2];
		try {
			while (!closed) {
				double startSec = positionSec;
				renderPcmBytes(stereo, FRAME_SAMPLES, startSec);
				if (playing) {
					double next = startSec + FRAME_SAMPLES / (double) SAMPLE_RATE;
					positionSec = next >= durationSec ? 0.0 : next;
				}
				int gen = output.generation();
				try {
					output.write(stereo);
				} catch (Exception e) {
					if (closed) break;
					if (gen != output.generation()) {
						continue;
					}
					output.markFailed(e);
					break;
				}
				if (!output.isActive() && !closed) {
					// Output was closed by a failed cycle; wait briefly for a new one.
					try { Thread.sleep(15); } catch (InterruptedException ie) { break; }
				}
			}
		} catch (Exception e) {
			if (!closed) {
				output.markFailed(e);
			}
		}
	}

	public void selectTrack(int idx, double durationSec) {
		this.trackIdx = Math.floorMod(idx, 6);
		this.durationSec = Math.max(8.0, durationSec);
		this.positionSec = 0.0;
	}

	public void play() { playing = true; }
	public void pause() { playing = false; }
	public void stop() { playing = false; positionSec = 0.0; }
	public boolean isPlaying() { return playing; }
	public boolean isAudioLineActive() { return output.isActive(); }
	public String selectedMixerName() { return output.backendName(); }
	public void setVolume(double v) { volume = Math.max(0.0, Math.min(1.0, v)); }
	public double volume() { return volume; }
	public void setBalance(double b) { balance = Math.max(-1.0, Math.min(1.0, b)); }
	public double balance() { return balance; }
	public void setEqBass(double b) { eqBass = Math.max(0.2, Math.min(2.0, b)); eqBands[0] = eqBass; eqBands[1] = eqBass; }
	public void setEqEnabled(boolean on) { eqEnabled = on; }
	public boolean isEqEnabled() { return eqEnabled; }
	public void setEqBand(int band, double gain) {
		if (band >= 0 && band < eqBands.length) eqBands[band] = Math.max(0.0, Math.min(2.0, gain));
	}
	public void setEqBands(double[] gains) {
		for (int i = 0; i < Math.min(eqBands.length, gains.length); i++) eqBands[i] = Math.max(0.0, Math.min(2.0, gains[i]));
	}
	public double[] eqBands() { return Arrays.copyOf(eqBands, eqBands.length); }
	public double positionSec() { return positionSec; }
	public double durationSec() { return durationSec; }

	public void seekNormalized(double norm) {
		// FIX (n3): clamp seek position cleanly to [0, durationSec].
		double clamped = Math.max(0.0, Math.min(1.0, norm));
		positionSec = clamped * durationSec;
	}

	/**
	 * Synthesizes {@code sampleCount} 16-bit signed little-endian stereo PCM frames into {@code out}
	 * and updates the shared visualizer {@code pcm[]} frame.
	 */
	public int renderPcmBytes(byte[] out, int sampleCount, double startSec) {
		double[] scale = switch (trackIdx % 3) {
			case 0 -> new double[]{220, 261.63, 329.63, 392.0, 440.0, 329.63, 293.66, 392.0};
			case 1 -> new double[]{196, 246.94, 293.66, 369.99, 392.0, 369.99, 293.66, 246.94};
			default -> new double[]{174.61, 220, 261.63, 349.23, 329.63, 261.63, 220, 196};
		};
		int bytesPerFrame = CHANNELS * 2;
		int count = Math.min(sampleCount, out.length / bytesPerFrame);
		boolean active = playing && !closed;
		double vol = volume;
		double bal = balance;
		double leftGain = bal > 0 ? 1.0 - bal : 1.0;
		double rightGain = bal < 0 ? 1.0 + bal : 1.0;
		double lowG = eqEnabled ? (eqBands[0] + eqBands[1] + eqBands[2]) / 3.0 * eqBass : 1.0;
		double midG = eqEnabled ? (eqBands[3] + eqBands[4] + eqBands[5] + eqBands[6]) / 4.0 : 1.0;
		double highG = eqEnabled ? (eqBands[7] + eqBands[8] + eqBands[9]) / 3.0 : 1.0;
		int trk = trackIdx;
		for (int i = 0; i < count; i++) {
			double sample = 0.0;
			if (active) {
				double t = startSec + i / (double) SAMPLE_RATE;
				int stepIdx = ((int) (t * (4.0 + (trk % 4)))) % scale.length;
				double leadHz = scale[stepIdx] * (trk >= 3 ? 1.122 : 1.0);
				double bassHz = leadHz * 0.5;
				double beat = 0.5 + 0.5 * Math.sin(t * Math.PI * (2.0 + (trk % 3)));
				double sq = (Math.sin(2 * Math.PI * leadHz * t) >= 0 ? 0.28 : -0.28) * midG;
				double bass = Math.sin(2 * Math.PI * bassHz * t) * 0.36 * lowG;
				double arp = Math.sin(2 * Math.PI * (leadHz * 1.5) * t) * 0.18 * beat * highG;
				double shimmer = Math.sin(2 * Math.PI * (leadHz * 3.0) * t) * 0.08 * beat * highG;
				sample = Math.max(-1.0, Math.min(1.0, (sq + bass + arp + shimmer) * vol));
			}
			if (i < FRAME_SAMPLES) {
				pcm[i] = sample;
			}
			short sL = (short) Math.round(Math.max(-1.0, Math.min(1.0, sample * leftGain)) * 32767.0);
			short sR = (short) Math.round(Math.max(-1.0, Math.min(1.0, sample * rightGain)) * 32767.0);
			int off = i * bytesPerFrame;
			out[off] = (byte) (sL & 0xFF);
			out[off + 1] = (byte) ((sL >>> 8) & 0xFF);
			out[off + 2] = (byte) (sR & 0xFF);
			out[off + 3] = (byte) ((sR >>> 8) & 0xFF);
		}
		return count * bytesPerFrame;
	}

	public void step(double dt) {
		if (output.isActive()) {
			return;
		}
		if (playing && !closed) {
			positionSec += dt;
			if (positionSec >= durationSec) positionSec = 0.0;
		}
		renderPcmBytes(new byte[FRAME_SAMPLES * CHANNELS * 2], FRAME_SAMPLES, positionSec);
	}

	public double[] pcmFrame() { return pcm; }

	public void close() {
		closed = true;
		playing = false;
		output.close();
		Thread t = this.audioThread;
		this.audioThread = null;
		if (t != null) {
			t.interrupt();
			try { t.join(400); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
		}
	}
}
