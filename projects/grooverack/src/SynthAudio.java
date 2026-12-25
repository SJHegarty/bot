package project;

import compactui.CompactAudio;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.SourceDataLine;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * CompactRack warm lo-fi synthesis engine and system-mixer audio output.
 *
 * Instruments (all envelopes start and end at zero, so nothing clicks):
 * <ul>
 *   <li>Rhodes-style electric piano: phase-continuous fundamental sine, a soft bell of 2nd/3rd harmonics
 *       that decays within a few hundred ms, gentle stereo detune, 12 ms raised-cosine attack and a
 *       natural exponential release.</li>
 *   <li>Analog-style bass: sine + soft triangle through a 2-pole low-pass whose cutoff follows the envelope.</li>
 *   <li>Mellow drums: pitched-sine kick, brushed low-passed pink-noise snare, quiet soft shaker.</li>
 * </ul>
 * Master chain: subtle chorus, tempo-synced stereo ping-pong delay, warmth low-pass (4.5-8 kHz),
 * DC blocker, {@code tanh} soft clip and a final gentle low-pass.
 *
 * Output preference (same proven route as CompactAmp): {@code paplay} -&gt; {@code pw-cat} -&gt;
 * {@code aplay -D pulse} -&gt; Java Sound {@link SourceDataLine} candidates in mixer-score order.
 */
public final class SynthAudio {
	public static final int SAMPLE_RATE = 44100;
	public static final int CHANNELS = 2;
	public static final int FRAME_SAMPLES = 256;
	public static final int STEPS = 16;
	public static final int LANES = 5;
	public static final int LANE_KICK = 0, LANE_SNARE = 1, LANE_HAT = 2, LANE_BASS = 3, LANE_CHORD = 4;
	public static final String[] LANE_NAMES = {"KICK", "SNARE", "HAT", "BASS", "RHODES"};

	// ------------------------------------------------------------------ presets
	/** A musical preset: chord progression (MIDI notes), bass roots, groove pattern and mix defaults. */
	public static final class Preset {
		public final String name;
		public final String group;
		public final double bpm;
		public final String[] chordNames;
		public final int[][] chords;
		public final int[] bassRoots;
		public final boolean arpeggio;
		public final String[] pattern;
		public final double swing;
		public final double warmth;
		public final double space;
		/** Multi-bar song arrangement, or {@code null} for a 16-step groove preset. */
		public final SongArrangement.Song song;

		Preset(String name, String group, double bpm, String[] chordNames, int[][] chords, int[] bassRoots,
				boolean arpeggio, String[] pattern, double swing, double warmth, double space) {
			this(name, group, bpm, chordNames, chords, bassRoots, arpeggio, pattern, swing, warmth, space, null);
		}

		Preset(String name, String group, double bpm, String[] chordNames, int[][] chords, int[] bassRoots,
				boolean arpeggio, String[] pattern, double swing, double warmth, double space, SongArrangement.Song song) {
			this.song = song;
			this.name = name;
			this.group = group;
			this.bpm = bpm;
			this.chordNames = chordNames;
			this.chords = chords;
			this.bassRoots = bassRoots;
			this.arpeggio = arpeggio;
			this.pattern = pattern;
			this.swing = swing;
			this.warmth = warmth;
			this.space = space;
		}
	}

	public static final Preset[] PRESETS = {
			new Preset("Midnight Rhodes", "Lo-Fi Keys", 82.0,
					new String[]{"Fmaj7", "Em7", "Dm7", "Cmaj7"},
					new int[][]{{53, 57, 60, 64}, {52, 55, 59, 62}, {50, 53, 57, 60}, {52, 55, 59, 60}},
					new int[]{41, 40, 38, 36}, false,
					new String[]{
							"x-----x---x-----",
							"----x-------x---",
							"--x---x-x-x---x-",
							"x-----x-x-------",
							"x-------x--x----"},
					0.22, 0.55, 0.35),
			new Preset("Rainy Tape", "Lo-Fi Keys", 76.0,
					new String[]{"Dmaj9", "Bm7", "Gmaj7", "A13"},
					new int[][]{{54, 57, 61, 64}, {54, 57, 59, 62}, {54, 55, 59, 62}, {55, 57, 61, 64}},
					new int[]{38, 35, 43, 33}, false,
					new String[]{
							"x-------x-x-----",
							"----x-------x--x",
							"x-x-x-xxx-x-x-x-",
							"x-------x----x--",
							"x-------x-------"},
					0.30, 0.70, 0.45),
			new Preset("Warm Arpeggio", "Arpeggios", 90.0,
					new String[]{"Am9", "Fmaj7", "Cmaj7", "G6"},
					new int[][]{{57, 60, 64, 67, 71}, {57, 60, 64, 65}, {55, 59, 60, 64}, {55, 59, 62, 64}},
					new int[]{33, 41, 36, 43}, true,
					new String[]{
							"x-------x-------",
							"----x-------x---",
							"--x---x---x---x-",
							"x-------x-------",
							"x-x-xxx-x-xxx-x-"},
					0.12, 0.45, 0.40),
			new Preset("Bolero of Fire", "Songs", BoleroScore.BPM,
					new String[]{"Dm", "Gm", "A7", "D"},
					new int[][]{{50, 53, 57, 62}, {55, 58, 62, 67}, {57, 61, 64, 67}, {50, 54, 57, 62}},
					new int[]{38, 43, 45, 38}, false,
					new String[]{
							"x-----x---x-----",
							"----x-------x---",
							"--x---x-x-x---x-",
							"x-----x-x-------",
							"x-------x--x----"},
					0.0, 0.35, 0.55, BoleroScore.build())
	};

	// ------------------------------------------------------------------ engine state
	private final Engine engine = new Engine();
	private final ConcurrentLinkedQueue<Runnable> commands = new ConcurrentLinkedQueue<>();
	private volatile boolean playing = true;
	private volatile boolean closed = false;
	private volatile int currentStep = -1;
	private volatile int currentBar = 0;
	private volatile int currentSection = 0;
	private volatile double songPositionBeats = 0.0;
	private volatile int presetIndex = 0;
	private volatile double bpm = PRESETS[0].bpm;
	private volatile double swing = PRESETS[0].swing;
	private volatile double warmth = PRESETS[0].warmth;
	private volatile double space = PRESETS[0].space;
	private volatile double volume = 0.80;
	private volatile long patternVersion = 0;
	private final boolean[] voiceEnabled = {true, true, true, true, true, true};
	private final boolean[][] pattern = new boolean[LANES][STEPS];

	// output
	private final double[] pcm = new double[FRAME_SAMPLES];
	private final CompactAudio output = new CompactAudio("CompactRack");
	private Thread audioThread;

	@FunctionalInterface
	public interface LineOpener {
		SourceDataLine open() throws Exception;
	}

	public record OpenResult(SourceDataLine line, int index, String errors) {}

	public SynthAudio() {
		initLayers();
		selectPresetQuiet(0);
		startAudioOutput();
	}

	// ------------------------------------------------------------------ controls
	private void submit(Runnable r) {
		if (audioThread != null && audioThread.isAlive()) {
			commands.add(r);
		} else {
			synchronized (engine) {
				r.run();
			}
		}
	}

	public void play() { playing = true; }
	public void pause() { playing = false; }
	public void stop() {
		playing = false;
		submit(() -> engine.rewind());
	}
	public boolean isPlaying() { return playing; }
	public void setPlaybackActive(boolean active) { playing = active; }

	private void selectPresetQuiet(int idx) {
		presetIndex = idx;
		activatePresetLayers(idx);
		syncGroovePatternFromLayers();
		engine.loadPreset(idx, pattern);
	}

	public void selectPreset(int idx) {
		int i = Math.floorMod(idx, PRESETS.length);
		presetIndex = i;
		activatePresetLayers(i);
		Preset p = PRESETS[i];
		bpm = p.bpm;
		swing = p.swing;
		warmth = p.warmth;
		space = p.space;
		syncGroovePatternFromLayers();
		patternVersion++;
		submit(() -> engine.loadPreset(i, copyPattern()));
	}

	public int presetIndex() { return presetIndex; }
	public Preset preset() { return PRESETS[presetIndex]; }

	private boolean[][] copyPattern() {
		boolean[][] c = new boolean[LANES][STEPS];
		synchronized (pattern) {
			for (int l = 0; l < LANES; l++) System.arraycopy(pattern[l], 0, c[l], 0, STEPS);
		}
		return c;
	}

	public boolean stepOn(int lane, int step) {
		synchronized (pattern) {
			return pattern[lane][step];
		}
	}

	public void toggleStep(int lane, int step) {
		boolean on;
		synchronized (pattern) {
			on = !pattern[lane][step];
			pattern[lane][step] = on;
		}
		for (Layer ly : layers) if (!ly.added && ly.source == lane && !isSongPreset()) ly.steps[step] = on;
		patternVersion++;
		submit(() -> engine.pattern[lane][step] = on);
	}

	public void clearPattern() {
		synchronized (pattern) {
			for (int l = 0; l < LANES; l++) java.util.Arrays.fill(pattern[l], false);
		}
		if (!isSongPreset()) for (Layer ly : layers) java.util.Arrays.fill(ly.steps, false);
		patternVersion++;
		submit(() -> {
			for (int l = 0; l < LANES; l++) java.util.Arrays.fill(engine.pattern[l], false);
		});
	}

	public void resetPattern() {
		Preset p = PRESETS[presetIndex];
		synchronized (pattern) {
			for (int l = 0; l < LANES; l++) {
				for (int s = 0; s < STEPS; s++) pattern[l][s] = p.pattern[l].charAt(s) == 'x';
			}
		}
		if (!isSongPreset()) {
			for (Layer ly : layers) {
				if (ly.added || ly.source < 0) { java.util.Arrays.fill(ly.steps, false); continue; }
				for (int s = 0; s < STEPS; s++) ly.steps[s] = p.pattern[ly.source].charAt(s) == 'x';
			}
			syncGroovePatternFromLayers();
		}
		patternVersion++;
		boolean[][] c = copyPattern();
		submit(() -> {
			for (int l = 0; l < LANES; l++) System.arraycopy(c[l], 0, engine.pattern[l], 0, STEPS);
		});
	}

	public long patternVersion() { return patternVersion; }

	public void setBpm(double v) { bpm = clamp(v, 50.0, 160.0); double b = bpm; submit(() -> engine.bpm = b); }
	public double bpm() { return bpm; }
	public void setSwing(double v) { swing = clamp(v, 0.0, 1.0); double s = swing; submit(() -> engine.swing = s); }
	public double swing() { return swing; }
	public void setWarmth(double v) { warmth = clamp(v, 0.0, 1.0); double x = warmth; submit(() -> engine.warmth = x); }
	public double warmth() { return warmth; }
	public void setSpace(double v) { space = clamp(v, 0.0, 1.0); double x = space; submit(() -> engine.space = x); }
	public double space() { return space; }
	public void setVolume(double v) { volume = clamp(v, 0.0, 1.0); }
	public double volume() { return volume; }

	/** Plays a chord pad live (0..3 = progression chords, 4..7 = the same chords one octave up as single tones). */
	public void triggerPad(int pad) {
		int p = Math.floorMod(pad, 8);
		submit(() -> engine.playPad(p));
	}

	/** True when the selected preset is a multi-bar song arrangement rather than a 16-step groove. */
	public boolean isSongPreset() { return PRESETS[presetIndex].song != null; }
	public SongArrangement.Song song() { return PRESETS[presetIndex].song; }

	/** Enables or mutes one arrangement voice ({@link SongArrangement#V_HARP} etc.). */
	public void setVoiceEnabled(int voice, boolean on) {
		if (voice < 0 || voice >= SongArrangement.VOICES) return;
		submit(() -> engine.voiceOn[voice] = on);
		voiceEnabled[voice] = on;
		if (isSongPreset()) {
			for (Layer ly : layers) if (!ly.added && ly.source == voice) ly.mute = !on;
		}
	}

	public boolean voiceEnabled(int voice) {
		return voice >= 0 && voice < SongArrangement.VOICES && voiceEnabled[voice];
	}

	public int currentStep() { return playing ? currentStep : currentStep; }
	public int currentBar() { return currentBar; }

	/** Index of the active arrangement section, or 0 for groove presets. */
	public int currentSection() { return currentSection; }

	/** Position within the arrangement in quarter-note beats. */
	public double songPositionBeats() { return songPositionBeats; }

	/** Name of the active arrangement section (e.g. "INTRO"), or "" for groove presets. */
	public String currentSectionName() {
		SongArrangement.Song sg = PRESETS[presetIndex].song;
		if (sg == null || sg.sections.length == 0) return "";
		return sg.sections[Math.min(currentSection, sg.sections.length - 1)].name();
	}

	/** Index of the "Bolero of Fire" song preset, or -1. */
	public static int boleroPresetIndex() {
		for (int i = 0; i < PRESETS.length; i++) if (PRESETS[i].song != null) return i;
		return -1;
	}

	public double[] pcmFrame() { return pcm; }

	private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }

	/** Renders {@code seconds} of audio offline (interleaved stereo floats) without touching any audio device. */
	public float[] renderOffline(double seconds) {
		int frames = (int) Math.round(seconds * SAMPLE_RATE);
		float[] out = new float[frames * 2];
		synchronized (engine) {
			for (int i = 0; i < frames; i++) {
				engine.renderSample(true, volume);
				out[i * 2] = (float) engine.outL;
				out[i * 2 + 1] = (float) engine.outR;
			}
		}
		return out;
	}


	// ------------------------------------------------------------------ unified layers
	/** Instrument voices any layer can be switched to from its voice dropdown. */
	public static final String[] VOICE_CHOICES = {
			"KICK", "SNARE", "HAT", "BRUSH KIT", "SUB BASS", "RHODES",
			"HARP", "OCARINA", "STRINGS", "BOLERO SNARE", "TIMPANI", "ACOUSTIC BASS"};
	public static final int VC_KICK = 0, VC_SNARE = 1, VC_HAT = 2, VC_BRUSH = 3, VC_SUB_BASS = 4, VC_RHODES = 5,
			VC_HARP = 6, VC_OCARINA = 7, VC_STRINGS = 8, VC_BOLERO_SNARE = 9, VC_TIMPANI = 10, VC_ACOUSTIC_BASS = 11;
	/** Maximum rows in the unified layer rack. */
	public static final int MAX_LAYERS = 8;

	/**
	 * One row of the unified layer rack, shared by the 16-step groove presets and song arrangements
	 * such as Bolero of Fire. {@code source} is the groove lane, the arrangement voice, or -1 for a
	 * layer added with ADD LAYER. {@code nativeVoice} is the instrument the layer plays by default;
	 * while {@code voice == nativeVoice} the original synthesis path is used unchanged.
	 */
	public static final class Layer {
		public final String name;
		public final int source;
		public final int nativeVoice;
		public final boolean added;
		volatile int voice;
		volatile boolean mute;
		volatile boolean solo;
		volatile double level = 0.8;
		volatile long lastHitNanos;
		final boolean[] steps = new boolean[STEPS];
		final List<SongArrangement.Event> extraEvents = new ArrayList<>();

		Layer(String name, int source, int nativeVoice, boolean added) {
			this.name = name;
			this.source = source;
			this.nativeVoice = nativeVoice;
			this.added = added;
			this.voice = nativeVoice;
		}

		public int voice() { return voice; }
		public boolean mute() { return mute; }
		public boolean solo() { return solo; }
		public double level() { return level; }
		public boolean added() { return added; }
		/** True shortly after this layer triggered a note or hit (for the row status LED). */
		public boolean recentlyActive() { return System.nanoTime() - lastHitNanos < 140_000_000L; }
	}

	private static final int[] GROOVE_NATIVE = {VC_KICK, VC_SNARE, VC_HAT, VC_SUB_BASS, VC_RHODES};
	private static final int[] SONG_NATIVE = {VC_HARP, VC_OCARINA, VC_STRINGS, VC_BOLERO_SNARE, VC_TIMPANI, VC_ACOUSTIC_BASS};
	private final List<List<Layer>> presetLayers = new ArrayList<>();
	private volatile List<Layer> layers = List.of();
	private volatile long layerVersion = 0;

	private List<Layer> defaultLayers(int preset) {
		List<Layer> saved = presetLayers.get(preset);
		if (saved != null) return saved;
		List<Layer> out = new ArrayList<>();
		Preset p = PRESETS[preset];
		if (p.song != null) {
			for (int v = 0; v < SongArrangement.VOICES; v++) {
				Layer ly = new Layer(SongArrangement.VOICE_NAMES[v], v, SONG_NATIVE[v], false);
				java.util.Arrays.fill(ly.steps, true);
				ly.mute = !voiceEnabled[v];
				out.add(ly);
			}
		} else {
			for (int l = 0; l < LANES; l++) {
				Layer ly = new Layer(LANE_NAMES[l], l, GROOVE_NATIVE[l], false);
				for (int s = 0; s < STEPS; s++) ly.steps[s] = p.pattern[l].charAt(s) == 'x';
				out.add(ly);
			}
		}
		presetLayers.set(preset, out);
		return out;
	}

	private void pushLayers() {
		List<Layer> ls = layers;
		engine.layers = ls;
	}

	private void initLayers() {
		for (int i = 0; i < PRESETS.length; i++) presetLayers.add(null);
		layers = defaultLayers(0);
		syncGroovePatternFromLayers();
	}

	private void syncGroovePatternFromLayers() {
		if (isSongPreset()) return;
		synchronized (pattern) {
			List<Layer> ls = layers;
			for (int l = 0; l < LANES && l < ls.size(); l++) {
				Layer ly = ls.get(l);
				if (ly.source != l) continue;
				for (int s = 0; s < STEPS; s++) pattern[l][s] = ly.steps[s];
			}
		}
	}

	public List<Layer> layers() { return layers; }
	public int layerCount() { return layers.size(); }
	public long layerVersion() { return layerVersion; }

	private Layer layer(int i) {
		List<Layer> ls = layers;
		return i >= 0 && i < ls.size() ? ls.get(i) : null;
	}

	public int layerVoice(int i) { Layer ly = layer(i); return ly == null ? -1 : ly.voice; }
	public boolean layerMuted(int i) { Layer ly = layer(i); return ly != null && ly.mute; }
	public boolean layerSolo(int i) { Layer ly = layer(i); return ly != null && ly.solo; }
	public double layerLevel(int i) { Layer ly = layer(i); return ly == null ? 0 : ly.level; }

	/** Switches the instrument voice of one layer; the engine uses it from the next triggered note. */
	public void setLayerVoice(int i, int voice) {
		Layer ly = layer(i);
		if (ly == null || voice < 0 || voice >= VOICE_CHOICES.length) return;
		ly.voice = voice;
		layerVersion++;
	}

	public void setLayerMute(int i, boolean mute) {
		Layer ly = layer(i);
		if (ly == null) return;
		ly.mute = mute;
		if (!ly.added && isSongPreset() && ly.source >= 0) voiceEnabled[ly.source] = !mute;
		layerVersion++;
	}

	public void setLayerSolo(int i, boolean solo) {
		Layer ly = layer(i);
		if (ly == null) return;
		ly.solo = solo;
		layerVersion++;
	}

	public void setLayerLevel(int i, double level) {
		Layer ly = layer(i);
		if (ly == null) return;
		ly.level = clamp(level, 0.0, 1.0);
		layerVersion++;
	}

	public boolean layerStepOn(int i, int step) {
		Layer ly = layer(i);
		if (ly == null || step < 0 || step >= STEPS) return false;
		if (isSongPreset() && !ly.added) return ly.steps[step] && songColumnHasEvent(ly, step);
		return ly.steps[step];
	}

	private boolean songColumnHasEvent(Layer ly, int step) {
		SongArrangement.Song sg = song();
		if (sg == null) return false;
		for (SongArrangement.Event e : sg.events) {
			if (e.voice == ly.source && songColumn(sg, e.beat) == step) return true;
		}
		return false;
	}

	static int songColumn(SongArrangement.Song sg, double beat) {
		double b = beat % sg.lengthBeats;
		if (b < 0) b += sg.lengthBeats;
		return Math.min(STEPS - 1, (int) Math.floor(b / sg.lengthBeats * STEPS));
	}

	/** Toggles one pattern cell of a layer (groove step, added-layer step, or song slice gate). */
	public void toggleLayerStep(int i, int step) {
		Layer ly = layer(i);
		if (ly == null || step < 0 || step >= STEPS) return;
		if (!isSongPreset() && ly.source >= 0 && ly.source < LANES && !ly.added) {
			toggleStep(ly.source, step);
			return;
		}
		ly.steps[step] = !ly.steps[step];
		patternVersion++;
		layerVersion++;
	}

	/**
	 * Adds a new layer to the active preset. Groove presets get an empty 16-step row; song
	 * arrangements get a gentle root-note pulse. Returns the new layer index, or -1 when full.
	 */
	public int addLayer() {
		List<Layer> ls = layers;
		if (ls.size() >= MAX_LAYERS) return -1;
		int n = 1;
		for (Layer ly : ls) if (ly.added) n++;
		boolean songMode = isSongPreset();
		Layer ly = new Layer("LAYER " + (ls.size() + 1), -1, songMode ? VC_HARP : VC_RHODES, true);
		if (songMode) {
			SongArrangement.Song sg = song();
			java.util.Arrays.fill(ly.steps, true);
			int bars = sg.bars();
			for (int b = 0; b < bars; b++) {
				int root = PRESETS[presetIndex].bassRoots[b % PRESETS[presetIndex].bassRoots.length] + 12;
				ly.extraEvents.add(new SongArrangement.Event(b * sg.beatsPerBar, 1.0, -1, root, 0.55, 0.9, 0.0));
				ly.extraEvents.add(new SongArrangement.Event(b * sg.beatsPerBar + sg.beatsPerBar - 1, 0.5, -1, root + 7, 0.4, 0.9, 0.1));
			}
		}
		List<Layer> next = new ArrayList<>(ls);
		next.add(ly);
		layers = List.copyOf(next);
		presetLayers.set(presetIndex, next);
		pushLayers();
		layerVersion++;
		return next.size() - 1;
	}

	/** Removes the last added layer, if any. */
	public boolean removeLastAddedLayer() {
		List<Layer> ls = layers;
		if (ls.isEmpty() || !ls.get(ls.size() - 1).added) return false;
		List<Layer> next = new ArrayList<>(ls.subList(0, ls.size() - 1));
		layers = List.copyOf(next);
		presetLayers.set(presetIndex, next);
		pushLayers();
		layerVersion++;
		return true;
	}

	private void activatePresetLayers(int preset) {
		layers = defaultLayers(preset);
		pushLayers();
		layerVersion++;
	}

	// ------------------------------------------------------------------ synthesis engine
	static double midiHz(double m) {
		return 440.0 * Math.pow(2.0, (m - 69.0) / 12.0);
	}

	static final class Engine {
		final boolean[][] pattern = new boolean[LANES][STEPS];
		int preset = 0;
		double bpm = PRESETS[0].bpm;
		double swing = PRESETS[0].swing;
		double warmth = PRESETS[0].warmth;
		double space = PRESETS[0].space;

		long sampleClock = 0;
		int nextStep = 0;
		long nextStepSample = 0;
		int bar = 0;
		int step = -1;
		final List<Pending> pending = new ArrayList<>();

		final Rhodes[] keys = new Rhodes[16];
		final Bass bass = new Bass();
		final Kick kick = new Kick();
		final Snare snare = new Snare();
		final Shaker shaker = new Shaker();
		final Random rng = new Random(20261225L);

		// master chain
		final double[] chorusBufL = new double[2048];
		final double[] chorusBufR = new double[2048];
		int chorusPos = 0;
		double chorusPhase = 0;
		final double[] delayL = new double[SAMPLE_RATE * 2];
		final double[] delayR = new double[SAMPLE_RATE * 2];
		int delayPos = 0;
		double dlyLpL = 0, dlyLpR = 0;
		double warmL1 = 0, warmL2 = 0, warmR1 = 0, warmR2 = 0;
		double dcInL = 0, dcOutL = 0, dcInR = 0, dcOutR = 0;
		double postL = 0, postR = 0;
		double gate = 0.0;
		double masterFade = 0.0;
		double outL = 0, outR = 0;

		// song arrangement transport
		SongArrangement.Song song = null;
		double songBeat = 0.0;
		int songNext = 0;
		int songLoops = 0;
		final boolean[] voiceOn = {true, true, true, true, true, true};
		volatile List<Layer> layers = List.of();
		int songSlice = -1;
		double addedSongBeatPrev = -1;
		final double[] voiceGain = {1, 1, 1, 1, 1, 1};

		// acoustic arrangement voices
		final AcousticVoices.Harp[] harps = new AcousticVoices.Harp[18];
		final long[] harpAge = new long[18];
		final AcousticVoices.Ocarina lead = new AcousticVoices.Ocarina();
		double leadOffBeat = -1;
		final AcousticVoices.Strings[] strings = new AcousticVoices.Strings[12];
		final double[] stringOff = new double[12];
		final int[] stringMidi = new int[12];
		final AcousticVoices.BoleroSnare[] snares = new AcousticVoices.BoleroSnare[6];
		int snareNext = 0;
		final AcousticVoices.Timpani[] timpani = new AcousticVoices.Timpani[3];
		int timpNext = 0;
		final SongBass songBass = new SongBass();
		final AcousticVoices.RoomReverb room = new AcousticVoices.RoomReverb(0.72, 0.38);
		long harpCounter = 0;

		Engine() {
			for (int i = 0; i < keys.length; i++) keys[i] = new Rhodes();
			for (int i = 0; i < harps.length; i++) harps[i] = new AcousticVoices.Harp();
			for (int i = 0; i < strings.length; i++) strings[i] = new AcousticVoices.Strings();
			for (int i = 0; i < snares.length; i++) snares[i] = new AcousticVoices.BoleroSnare();
			for (int i = 0; i < timpani.length; i++) timpani[i] = new AcousticVoices.Timpani();
		}

		void loadPreset(int idx, boolean[][] pat) {
			preset = idx;
			Preset p = PRESETS[idx];
			bpm = p.bpm;
			swing = p.swing;
			warmth = p.warmth;
			space = p.space;
			for (int l = 0; l < LANES; l++) System.arraycopy(pat[l], 0, pattern[l], 0, STEPS);
			song = p.song;
			rewindSong();
			releaseAllKeys(0.25);
			bass.release(0.08);
		}

		void rewindSong() {
			songBeat = 0.0;
			songNext = 0;
			songLoops = 0;
		}

		void rewind() {
			rewindSong();
			nextStep = 0;
			nextStepSample = sampleClock;
			bar = 0;
			step = -1;
			pending.clear();
			releaseAllKeys(0.12);
			bass.release(0.06);
		}

		void releaseAllKeys(double tau) {
			for (Rhodes k : keys) if (k.active) k.release(tau);
		}

		double stepLen() {
			return SAMPLE_RATE * 60.0 / bpm / 4.0;
		}

		void scheduleStep(int s, long at) {
			Preset p = PRESETS[preset];
			int chordIdx = bar % p.chords.length;
			double human = 1.0;
			List<Layer> ls = layers;
			boolean anySolo = anySolo(ls);
			for (int i = 0; i < ls.size(); i++) {
				Layer ly = ls.get(i);
				if (s >= ly.steps.length || !ly.steps[s]) continue;
				double g = layerGain(ly, anySolo);
				if (g <= 0.0001) continue;
				ly.lastHitNanos = System.nanoTime();
				int lane = ly.added ? -1 : ly.source;
				if (ly.voice == ly.nativeVoice && lane >= 0) {
					playNativeGrooveLane(lane, s, at, p, chordIdx, human, g);
				} else {
					playLayerVoice(ly.voice, grooveMidiFor(ly, p, chordIdx, s), g, s, at);
				}
			}
			step = s;
		}

		static boolean anySolo(List<Layer> ls) {
			for (Layer ly : ls) if (ly.solo) return true;
			return false;
		}

		static double layerGain(Layer ly, boolean anySolo) {
			if (ly.mute) return 0.0;
			if (anySolo && !ly.solo) return 0.0;
			// Level 0.8 is unity so default layers keep their original loudness.
			return ly.level / 0.8;
		}

		void playNativeGrooveLane(int lane, int s, long at, Preset p, int chordIdx, double human, double g) {
			switch (lane) {
				case LANE_KICK -> kick.trigger(0.95 * g);
				case LANE_SNARE -> snare.trigger(0.8 * g);
				case LANE_HAT -> shaker.trigger((s % 4 == 2 ? 0.9 : 0.6) * human * g);
				case LANE_BASS -> {
					int root = p.bassRoots[chordIdx];
					if (s >= 8 && (s % 3 == 0)) root += 7;
					bass.note(midiHz(root), 0.9 * g, stepLen() * 3.2 / SAMPLE_RATE);
				}
				case LANE_CHORD -> {
					int[] chord = p.chords[chordIdx];
					if (p.arpeggio) {
						int order = countChordStepsBefore(s);
						int n = chord[order % chord.length];
						noteOn(n, 0.62 * g, 1.1, -0.2 + 0.4 * ((order % 3) / 2.0));
					} else {
						releaseAllKeys(0.35);
						double hold = 60.0 / bpm * 3.4;
						for (int i = 0; i < chord.length; i++) {
							double pan = -0.35 + 0.7 * i / Math.max(1, chord.length - 1);
							pending.add(new Pending(sampleClockSafe(at) + (long) (i * 0.011 * SAMPLE_RATE), chord[i], (0.55 - 0.03 * i) * g, hold, pan));
						}
					}
				}
				default -> { }
			}
		}

		int grooveMidiFor(Layer ly, Preset p, int chordIdx, int s) {
			if (!ly.added && ly.source == LANE_BASS) {
				int root = p.bassRoots[chordIdx];
				if (s >= 8 && (s % 3 == 0)) root += 7;
				return root;
			}
			int[] chord = p.chords[chordIdx];
			return chord[Math.floorMod(s / 2, chord.length)];
		}

		/** Plays one note/hit of any selectable layer voice. */
		void playLayerVoice(int voice, int midi, double g, int s, long at) {
			double hold = Math.max(0.08, stepLen() * 3.0 / SAMPLE_RATE);
			switch (voice) {
				case VC_KICK -> kick.trigger(0.95 * g);
				case VC_SNARE -> snare.trigger(0.8 * g);
				case VC_HAT -> shaker.trigger(0.75 * g);
				case VC_BRUSH -> snares[snareNext++ % snares.length].hit(0.8 * g);
				case VC_SUB_BASS -> bass.note(midiHz(midi > 52 ? midi - 12 : midi), 0.9 * g, hold);
				case VC_RHODES -> noteOn(midi, 0.6 * g, 1.2, 0.0);
				case VC_HARP -> pluckHarpNote(midi, 0.7 * g, 0.0);
				case VC_OCARINA -> { lead.note(midiHz(midi), 0.7 * g, 0.0, false); leadOffBeat = -1; }
				case VC_STRINGS -> {
					int best = freeString();
					strings[best].note(midiHz(midi), 0.7 * g, 0.12);
					stringOff[best] = -1;
					stringReleaseAt[best] = sampleClock + (long) (hold * SAMPLE_RATE);
				}
				case VC_BOLERO_SNARE -> snares[snareNext++ % snares.length].hit(0.75 * g);
				case VC_TIMPANI -> timpani[timpNext++ % timpani.length].hit(midiHz(midi > 55 ? midi - 12 : midi), 0.8 * g);
				case VC_ACOUSTIC_BASS -> songBass.note(midiHz(midi > 52 ? midi - 12 : midi), 0.8 * g, hold);
				default -> { }
			}
		}

		final long[] stringReleaseAt = new long[12];

		int freeString() {
			for (int i = 0; i < strings.length; i++) if (!strings[i].active) return i;
			return 0;
		}

		void pluckHarpNote(int midi, double vel, double pan) {
			int best = -1;
			for (int i = 0; i < harps.length; i++) if (!harps[i].active) { best = i; break; }
			if (best < 0) {
				best = 0;
				for (int i = 1; i < harps.length; i++) if (harpAge[i] < harpAge[best]) best = i;
			}
			harpAge[best] = ++harpCounter;
			harps[best].pluck(midiHz(midi), vel, pan, rng);
		}

		long sampleClockSafe(long at) { return Math.max(at, sampleClock); }

		int countChordStepsBefore(int s) {
			int c = 0;
			for (int i = 0; i < s; i++) if (pattern[LANE_CHORD][i]) c++;
			return c;
		}

		void playPad(int pad) {
			Preset p = PRESETS[preset];
			int[] chord = p.chords[pad % 4];
			if (pad < 4) {
				for (int i = 0; i < chord.length; i++) {
					double pan = -0.35 + 0.7 * i / Math.max(1, chord.length - 1);
					noteOn(chord[i], 0.6, 1.6, pan);
				}
			} else {
				noteOn(chord[chord.length - 1] + 12, 0.6, 1.2, 0.1);
			}
		}

		void noteOn(int midi, double vel, double holdSec, double pan) {
			Rhodes best = null;
			for (Rhodes k : keys) {
				if (!k.active) { best = k; break; }
			}
			if (best == null) {
				double quietest = Double.MAX_VALUE;
				for (Rhodes k : keys) {
					double lvl = k.vel * k.rel * k.stealGain * (k.releasing ? 0.5 : 1.0);
					if (lvl < quietest) { quietest = lvl; best = k; }
				}
				best.steal();
			}
			best.start(midiHz(midi), vel, holdSec, pan, rng);
		}

		/** Advances the song timeline by one sample and fires every event that has become due. */
		void advanceSong() {
			SongArrangement.Song sg = song;
			SongArrangement.Event[] ev = sg.events;
			while (songNext < ev.length && ev[songNext].beat <= songBeat + 1e-9) {
				triggerSongEvent(ev[songNext]);
				songNext++;
			}
			triggerAddedSongLayers(addedSongBeatPrev, songBeat);
			addedSongBeatPrev = songBeat;
			releaseDueStrings();
			songBeat += bpm / 60.0 / SAMPLE_RATE;
			if (songBeat >= sg.lengthBeats) {
				songBeat -= sg.lengthBeats;
				songNext = 0;
				songLoops++;
				// Notes still held across the loop point are released gently.
				for (int i = 0; i < strings.length; i++) if (stringOff[i] >= sg.lengthBeats - 0.01) stringOff[i] = 0;
				if (leadOffBeat >= sg.lengthBeats - 0.01) leadOffBeat = 0;
			}
			bar = sg.barAt(songBeat);
			step = (int) Math.floor((songBeat % sg.beatsPerBar) * 12.0);
		}

		Layer songLayerFor(int voice) {
			for (Layer ly : layers) if (!ly.added && ly.source == voice) return ly;
			return null;
		}

		void triggerSongEvent(SongArrangement.Event e) {
			List<Layer> ls = layers;
			Layer ly = songLayerFor(e.voice);
			double g = 1.0;
			if (ly != null) {
				SongArrangement.Song sg = song;
				if (sg != null && !ly.steps[songColumn(sg, e.beat)]) return;
				g = layerGain(ly, anySolo(ls));
				if (g <= 0.0001) return;
				ly.lastHitNanos = System.nanoTime();
				if (ly.voice != ly.nativeVoice) {
					double secPerBeat = 60.0 / bpm;
					playSongVoiceAs(ly.voice, e, g, Math.max(0.03, e.soundingBeats() * secPerBeat));
					return;
				}
			}
			triggerNativeSongEvent(e, g);
		}

		void playSongVoiceAs(int voice, SongArrangement.Event e, double g, double hold) {
			double vel = e.vel * g;
			switch (voice) {
				case VC_KICK -> kick.trigger(vel);
				case VC_SNARE -> snare.trigger(vel);
				case VC_HAT -> shaker.trigger(vel);
				case VC_BRUSH, VC_BOLERO_SNARE -> snares[snareNext++ % snares.length].hit(vel);
				case VC_SUB_BASS -> bass.note(midiHz(e.midi), vel, hold);
				case VC_RHODES -> noteOn(e.midi, vel, hold, e.pan);
				case VC_HARP -> pluckHarpNote(e.midi, vel, e.pan);
				case VC_OCARINA -> { lead.note(midiHz(e.midi), vel, e.pan, false); leadOffBeat = e.beat + e.dur; }
				case VC_STRINGS -> {
					int best = freeString();
					strings[best].note(midiHz(e.midi), vel, e.dur >= 2.5 ? 0.9 : 0.10);
					stringOff[best] = songBeat + e.soundingBeats();
				}
				case VC_TIMPANI -> timpani[timpNext++ % timpani.length].hit(midiHz(e.midi), vel);
				case VC_ACOUSTIC_BASS -> songBass.note(midiHz(e.midi), vel, hold);
				default -> { }
			}
		}

		void triggerAddedSongLayers(double prevBeat, double beat) {
			List<Layer> ls = layers;
			boolean anySolo = anySolo(ls);
			SongArrangement.Song sg = song;
			if (sg == null) return;
			for (Layer ly : ls) {
				if (!ly.added) continue;
				for (SongArrangement.Event e : ly.extraEvents) {
					boolean due = prevBeat < 0 ? e.beat <= beat + 1e-9 : (e.beat > prevBeat && e.beat <= beat + 1e-9) || (beat < prevBeat && (e.beat > prevBeat || e.beat <= beat + 1e-9));
					if (!due) continue;
					if (!ly.steps[songColumn(sg, e.beat)]) continue;
					double g = layerGain(ly, anySolo);
					if (g <= 0.0001) continue;
					ly.lastHitNanos = System.nanoTime();
					double hold = Math.max(0.05, e.soundingBeats() * 60.0 / bpm);
					playSongVoiceAs(ly.voice, e, g, hold);
				}
			}
		}

		void triggerNativeSongEvent(SongArrangement.Event e, double g) {
			double secPerBeat = 60.0 / bpm;
			double hold = Math.max(0.03, e.soundingBeats() * secPerBeat);
			switch (e.voice) {
				case SongArrangement.V_HARP -> pluckHarpScaled(e, g);
				case SongArrangement.V_LEAD -> {
					boolean legato = lead.active && leadOffBeat >= 0 && Math.abs(leadOffBeat - e.beat) < 0.06;
					lead.note(midiHz(e.midi), e.vel * g, e.pan, legato);
					leadOffBeat = e.beat + e.dur;
				}
				case SongArrangement.V_STRINGS -> startString(e, hold, g);
				case SongArrangement.V_SNARE -> snares[snareNext++ % snares.length].hit(e.vel * g);
				case SongArrangement.V_TIMPANI -> timpani[timpNext++ % timpani.length].hit(midiHz(e.midi), e.vel * g);
				case SongArrangement.V_BASS -> songBass.note(midiHz(e.midi), e.vel * g, hold);
				default -> { }
			}
		}

		void pluckHarpScaled(SongArrangement.Event e, double g) {
			int best = -1;
			for (int i = 0; i < harps.length; i++) {
				if (!harps[i].active) { best = i; break; }
			}
			if (best < 0) {
				best = 0;
				for (int i = 1; i < harps.length; i++) if (harpAge[i] < harpAge[best]) best = i;
			}
			harpAge[best] = ++harpCounter;
			// Stereo spread: low strings lean left, high strings lean right, plus the event's own pan.
			double spread = Math.max(-0.6, Math.min(0.6, (e.midi - 64) / 40.0));
			double pan = Math.max(-0.8, Math.min(0.8, 0.6 * e.pan + 0.5 * spread));
			harps[best].pluck(midiHz(e.midi), e.vel * g, pan, rng);
		}

		void startString(SongArrangement.Event e, double hold, double g) {
			int best = -1;
			for (int i = 0; i < strings.length; i++) {
				if (!strings[i].active) { best = i; break; }
			}
			if (best < 0) best = 0;
			boolean pad = e.dur >= 2.5;
			strings[best].note(midiHz(e.midi), e.vel * g, pad ? 0.9 : 0.10);
			stringOff[best] = songBeat + e.soundingBeats();
			stringMidi[best] = e.midi;
		}

		void releaseDueStrings() {
			for (int i = 0; i < strings.length; i++) {
				if (strings[i].active && stringOff[i] >= 0 && songBeat >= stringOff[i]) {
					strings[i].release(0.45);
					stringOff[i] = -1;
				}
			}
			if (lead.active && leadOffBeat >= 0 && songBeat >= leadOffBeat - 1e-6) {
				// Only release if no later note continues the phrase at this moment.
				lead.release(0.14);
				leadOffBeat = -1;
			}
		}

		void renderSample(boolean active, double vol) {
			// Transport
			if (active && song != null) {
				advanceSong();
				sampleClock++;
			} else if (active) {
				while (!pending.isEmpty()) {
					Pending pd = null;
					for (Pending q : pending) if (q.at <= sampleClock) { pd = q; break; }
					if (pd == null) break;
					pending.remove(pd);
					noteOn(pd.midi, pd.vel, pd.hold, pd.pan);
				}
				if (sampleClock >= nextStepSample) {
					scheduleStep(nextStep, sampleClock);
					double len = stepLen();
					int following = (nextStep + 1) % STEPS;
					double swingDelay = (following % 2 == 1) ? swing * 0.33 * len : 0.0;
					long base = nextStepSample + Math.round(len);
					// schedule next step; swing offsets odd steps later
					nextStepSample = base + Math.round(swingDelay) - (nextStep % 2 == 1 ? Math.round(swing * 0.33 * len) : 0);
					if (following == 0) bar++;
					nextStep = following;
				}
				sampleClock++;
			}

				double l = 0, r = 0;
			for (Rhodes k : keys) {
				if (!k.active) continue;
				k.tick();
				l += k.l;
				r += k.r;
			}
			double b = bass.tick();
			double d = kick.tick();
			double sn0 = snare.tick(rng);
			double sh = shaker.tick(rng);
			l += b * 0.95 + d * 0.9 + sn0 * 0.85 + sh * 0.9;
			r += b * 0.95 + d * 0.9 + sn0 * 0.95 + sh * 1.1;
			releaseTimedStrings();
			double[] mix = mixAcoustic();
			l += mix[0];
			r += mix[1];

			// Chorus (subtle, stereo)
			chorusBufL[chorusPos] = l;
			chorusBufR[chorusPos] = r;
			chorusPhase += 0.45 / SAMPLE_RATE;
			if (chorusPhase >= 1.0) chorusPhase -= 1.0;
			double modL = 0.5 + 0.5 * Math.sin(2 * Math.PI * chorusPhase);
			double modR = 0.5 + 0.5 * Math.sin(2 * Math.PI * chorusPhase + Math.PI * 0.5);
			double cL = readChorus(chorusBufL, (0.014 + 0.0035 * modL) * SAMPLE_RATE);
			double cR = readChorus(chorusBufR, (0.014 + 0.0035 * modR) * SAMPLE_RATE);
			chorusPos = (chorusPos + 1) & 2047;
			double wet = 0.10 + 0.12 * space;
			l = l * (1.0 - wet * 0.5) + cL * wet;
			r = r * (1.0 - wet * 0.5) + cR * wet;

			// Ping-pong delay synced to a dotted eighth
			int dly = (int) Math.round(SAMPLE_RATE * 60.0 / bpm * 0.75);
			dly = Math.max(1, Math.min(delayL.length - 2, dly));
			int rp = delayPos - dly;
			if (rp < 0) rp += delayL.length;
			double dl = delayL[rp];
			double dr = delayR[rp];
			dlyLpL += 0.28 * (dl - dlyLpL);
			dlyLpR += 0.28 * (dr - dlyLpR);
			double fb = 0.34;
			delayL[delayPos] = l + dlyLpR * fb;
			delayR[delayPos] = r + dlyLpL * fb;
			delayPos = (delayPos + 1) % delayL.length;
			double dmix = 0.28 * space;
			l += dlyLpL * dmix;
			r += dlyLpR * dmix;

			// Warmth low-pass, 2-pole: warmth 0 -> 8 kHz, warmth 1 -> 4.5 kHz
			double fc = 8000.0 - 3500.0 * warmth;
			double a = 1.0 - Math.exp(-2.0 * Math.PI * fc / SAMPLE_RATE);
			warmL1 += a * (l - warmL1);
			warmL2 += a * (warmL1 - warmL2);
			warmR1 += a * (r - warmR1);
			warmR2 += a * (warmR1 - warmR2);
			l = warmL2;
			r = warmR2;

			// Pause gate: smooth 25 ms fade to silence and back, never a hard cut.
			double gateTarget = active ? 1.0 : 0.0;
			gate += (gateTarget - gate) * (1.0 - Math.exp(-1.0 / (0.025 * SAMPLE_RATE)));
			if (!active && gate < 1e-4) gate = 0.0;
			// Master fade-in over 30 ms at stream start.
			if (masterFade < 1.0) masterFade = Math.min(1.0, masterFade + 1.0 / (0.030 * SAMPLE_RATE));
			double g = gate * masterFade * vol * 0.9;
			l *= g;
			r *= g;

			// DC blocker
			double yl = l - dcInL + 0.9985 * dcOutL;
			dcInL = l;
			dcOutL = yl;
			double yr = r - dcInR + 0.9985 * dcOutR;
			dcInR = r;
			dcOutR = yr;

			// Soft clip with headroom
			yl = Math.tanh(yl * 1.1) / 1.1 * 0.95;
			yr = Math.tanh(yr * 1.1) / 1.1 * 0.95;

			// Final gentle low-pass at 9 kHz to round off any soft-clip harmonics
			postL += 0.72 * (yl - postL);
			postR += 0.72 * (yr - postR);
			outL = postL;
			outR = postR;
		}

		final double[] songMix = new double[2];
		final double smoothK = 1.0 - Math.exp(-1.0 / (0.020 * SAMPLE_RATE));

		void releaseTimedStrings() {
			for (int i = 0; i < strings.length; i++) {
				if (stringReleaseAt[i] > 0 && sampleClock >= stringReleaseAt[i]) {
					if (strings[i].active) strings[i].release(0.3);
					stringReleaseAt[i] = 0;
				}
			}
		}

		double[] mixAcoustic() {
			// Layer mute/solo/level are applied when notes are triggered, so every voice bus plays at unity.
			java.util.Arrays.fill(voiceGain, 1.0);
			double hl = 0, hr = 0;
			for (AcousticVoices.Harp h : harps) {
				if (!h.active) continue;
				h.tick();
				hl += h.l;
				hr += h.r;
			}
			lead.tick(rng);
			double sl = 0, sr = 0;
			for (AcousticVoices.Strings st : strings) {
				if (!st.active) continue;
				st.tick();
				sl += st.l;
				sr += st.r;
			}
			double sn = 0;
			for (AcousticVoices.BoleroSnare x : snares) sn += x.tick(rng);
			double tp = 0;
			for (AcousticVoices.Timpani x : timpani) tp += x.tick(rng);
			double bs = songBass.tick();

			double l = hl * voiceGain[SongArrangement.V_HARP] + lead.l * voiceGain[SongArrangement.V_LEAD]
					+ sl * voiceGain[SongArrangement.V_STRINGS] + sn * 0.9 * voiceGain[SongArrangement.V_SNARE]
					+ tp * voiceGain[SongArrangement.V_TIMPANI] + bs * voiceGain[SongArrangement.V_BASS];
			double r = hr * voiceGain[SongArrangement.V_HARP] + lead.r * voiceGain[SongArrangement.V_LEAD]
					+ sr * voiceGain[SongArrangement.V_STRINGS] + sn * 0.95 * voiceGain[SongArrangement.V_SNARE]
					+ tp * voiceGain[SongArrangement.V_TIMPANI] + bs * voiceGain[SongArrangement.V_BASS];

			// Room: send mostly the melodic voices, less of the low drums.
			double sendL = hl * 0.9 * voiceGain[SongArrangement.V_HARP] + lead.l * voiceGain[SongArrangement.V_LEAD]
					+ sl * voiceGain[SongArrangement.V_STRINGS] + sn * 0.45 * voiceGain[SongArrangement.V_SNARE]
					+ bs * 0.2 * voiceGain[SongArrangement.V_BASS];
			double sendR = hr * 0.9 * voiceGain[SongArrangement.V_HARP] + lead.r * voiceGain[SongArrangement.V_LEAD]
					+ sr * voiceGain[SongArrangement.V_STRINGS] + sn * 0.45 * voiceGain[SongArrangement.V_SNARE]
					+ bs * 0.2 * voiceGain[SongArrangement.V_BASS];
			room.process(sendL, sendR);
			double wet = 0.20 + 0.30 * space;
			songMix[0] = l + room.wetL * wet;
			songMix[1] = r + room.wetR * wet;
			return songMix;
		}

		double readChorus(double[] buf, double delaySamples) {
			double rp = chorusPos - delaySamples;
			while (rp < 0) rp += 2048;
			int i0 = (int) rp;
			int i1 = (i0 + 1) & 2047;
			double f = rp - i0;
			return buf[i0] * (1 - f) + buf[i1] * f;
		}
	}

	static final class Pending {
		final long at;
		final int midi;
		final double vel, hold, pan;
		Pending(long at, int midi, double vel, double hold, double pan) {
			this.at = at;
			this.midi = midi;
			this.vel = vel;
			this.hold = hold;
			this.pan = pan;
		}
	}

	/** Raised-cosine attack helper. */
	static double attackCurve(double pos) {
		if (pos >= 1.0) return 1.0;
		if (pos <= 0.0) return 0.0;
		return 0.5 - 0.5 * Math.cos(Math.PI * pos);
	}

	static final class Rhodes {
		boolean active = false;
		double phL = 0, phR = 0;
		double incL = 0, incR = 0;
		double vel = 0;
		double t = 0;
		double attack = 0.012;
		double hold = 1.0;
		boolean releasing = false;
		double rel = 1.0;
		double relMul = 1.0;
		double stealGain = 1.0;
		boolean stealing = false;
		double panL = 0.7, panR = 0.7;
		double l = 0, r = 0;
		double pendingFreq = 0, pendingVel = 0, pendingHold = 0, pendingPan = 0;
		boolean restartPending = false;
		Random rr;

		void start(double freq, double v, double holdSec, double pan, Random rng) {
			rr = rng;
			if (active && stealGain > 0.02 && (t > 0.002)) {
				// Fade the old note quickly (4 ms) before restarting, keeping phase continuous.
				stealing = true;
				restartPending = true;
				pendingFreq = freq;
				pendingVel = v;
				pendingHold = holdSec;
				pendingPan = pan;
				return;
			}
			begin(freq, v, holdSec, pan, rng);
		}

		void begin(double freq, double v, double holdSec, double pan, Random rng) {
			active = true;
			double detune = 1.0012;
			incL = freq / detune / SAMPLE_RATE;
			incR = freq * detune / SAMPLE_RATE;
			// Keep phases continuous from whatever they were.
			if (rng != null && !active) {
				phL = rng.nextDouble();
				phR = rng.nextDouble();
			}
			vel = v;
			hold = holdSec;
			t = 0;
			releasing = false;
			rel = 1.0;
			stealGain = 1.0;
			stealing = false;
			restartPending = false;
			double p = Math.max(-1, Math.min(1, pan));
			panL = Math.cos((p + 1) * Math.PI / 4);
			panR = Math.sin((p + 1) * Math.PI / 4);
		}

		void release(double tau) {
			if (!active) return;
			releasing = true;
			relMul = Math.exp(-1.0 / (tau * SAMPLE_RATE));
		}

		void steal() {
			stealing = true;
		}

		void tick() {
			t += 1.0 / SAMPLE_RATE;
			if (stealing) {
				stealGain *= Math.exp(-1.0 / (0.004 * SAMPLE_RATE));
				if (stealGain < 0.002) {
					if (restartPending) {
						begin(pendingFreq, pendingVel, pendingHold, pendingPan, rr);
					} else {
						active = false;
						l = r = 0;
						return;
					}
				}
			}
			if (!releasing && t >= hold) release(0.45);
			if (releasing) {
				rel *= relMul;
				if (rel < 0.0004 && !restartPending) {
					active = false;
					l = r = 0;
					return;
				}
			}
			double atk = attackCurve(t / attack);
			double decay = 0.35 + 0.65 * Math.exp(-t / 1.6);
			double bell = Math.exp(-t / 0.45);
			double bell3 = Math.exp(-t / 0.25);
			double amp = vel * atk * decay * rel * stealGain * 0.30;

			phL += incL;
			if (phL >= 1.0) phL -= 1.0;
			phR += incR;
			if (phR >= 1.0) phR -= 1.0;
			double wL = 2 * Math.PI * phL;
			double wR = 2 * Math.PI * phR;
			double sL = Math.sin(wL) + 0.34 * bell * Math.sin(2 * wL) + 0.10 * bell3 * Math.sin(3 * wL);
			double sR = Math.sin(wR) + 0.34 * bell * Math.sin(2 * wR) + 0.10 * bell3 * Math.sin(3 * wR);
			// Slight tremolo like a Rhodes stereo vibrato, very gentle.
			double trem = 1.0 + 0.06 * Math.sin(2 * Math.PI * 4.6 * t);
			l = sL * amp * panL * (2.0 - trem);
			r = sR * amp * panR * trem;
		}
	}

	static final class Bass {
		double ph = 0, inc = 0;
		double t = 0;
		double env = 0;
		double hold = 0.4;
		boolean active = false;
		boolean releasing = false;
		double lp1 = 0, lp2 = 0;
		double vel = 0;
		double targetInc = 0;

		void note(double freq, double v, double holdSec) {
			targetInc = freq / SAMPLE_RATE;
			if (!active) inc = targetInc;
			active = true;
			releasing = false;
			t = 0;
			hold = holdSec;
			vel = v;
		}

		void release(double tau) {
			releasing = true;
			hold = 0;
		}

		double tick() {
			if (!active) return 0;
			t += 1.0 / SAMPLE_RATE;
			// Glide slightly between notes to avoid pitch jumps sounding abrupt.
			inc += (targetInc - inc) * 0.002;
			double atk = attackCurve(t / 0.010);
			if (t >= hold) releasing = true;
			double body = Math.exp(-t / 0.55);
			double target = atk * (0.25 + 0.75 * body);
			if (releasing) {
				env *= Math.exp(-1.0 / (0.070 * SAMPLE_RATE));
				if (env < 0.0003) {
					active = false;
					env = 0;
					return 0;
				}
			} else {
				env = target;
			}
			ph += inc;
			if (ph >= 1.0) ph -= 1.0;
			double sine = Math.sin(2 * Math.PI * ph);
			double tri = 1.0 - 4.0 * Math.abs(ph - 0.5);
			double x = sine * 0.70 + tri * 0.30;
			double fc = 140.0 + 520.0 * env * vel;
			double a = 1.0 - Math.exp(-2.0 * Math.PI * fc / SAMPLE_RATE);
			lp1 += a * (x - lp1);
			lp2 += a * (lp1 - lp2);
			return lp2 * env * vel * 0.36;
		}
	}

	static final class Kick {
		double ph = 0;
		double t = 1;
		boolean active = false;
		double vel = 0;
		double click = 0;

		void trigger(double v) {
			active = true;
			t = 0;
			vel = v;
			// Do not reset phase: a continuous phase avoids a discontinuity; the pitch envelope shapes the hit.
		}

		double tick() {
			if (!active) return 0;
			t += 1.0 / SAMPLE_RATE;
			double f = 44.0 + 62.0 * Math.exp(-t / 0.035);
			ph += f / SAMPLE_RATE;
			if (ph >= 1.0) ph -= 1.0;
			double atk = attackCurve(t / 0.004);
			double amp = Math.exp(-t / 0.24);
			if (t > 1.6) {
				active = false;
				return 0;
			}
			double body = Math.sin(2 * Math.PI * ph);
			// Soft saturation for roundness
			return Math.tanh(body * 1.3) * atk * amp * vel * 0.46;
		}
	}

	static final class Snare {
		double t = 1;
		boolean active = false;
		double vel = 0;
		double ph = 0;
		double lp1 = 0, lp2 = 0;
		double b0 = 0, b1 = 0, b2 = 0;

		void trigger(double v) {
			active = true;
			t = 0;
			vel = v;
		}

		double tick(Random rng) {
			if (!active) return 0;
			t += 1.0 / SAMPLE_RATE;
			if (t > 0.9) {
				active = false;
				return 0;
			}
			double white = rng.nextDouble() * 2 - 1;
			b0 = 0.99765 * b0 + white * 0.0990460;
			b1 = 0.96300 * b1 + white * 0.2965164;
			b2 = 0.57000 * b2 + white * 1.0526913;
			double pink = (b0 + b1 + b2 + white * 0.1848) * 0.25;
			// Low-pass around 1.6 kHz for a brushed, muffled snare
			double a = 1.0 - Math.exp(-2.0 * Math.PI * 1600.0 / SAMPLE_RATE);
			lp1 += a * (pink - lp1);
			lp2 += a * (lp1 - lp2);
			double brush = lp2 * Math.exp(-t / 0.11);
			ph += 175.0 / SAMPLE_RATE;
			if (ph >= 1) ph -= 1;
			double body = Math.sin(2 * Math.PI * ph) * Math.exp(-t / 0.06) * 0.5;
			double atk = attackCurve(t / 0.003);
			return (brush * 1.6 + body) * atk * vel * 0.30;
		}
	}

	static final class Shaker {
		double t = 1;
		boolean active = false;
		double vel = 0;
		double lp = 0, lp2 = 0, hp = 0, hpPrev = 0;

		void trigger(double v) {
			active = true;
			t = 0;
			vel = v;
		}

		double tick(Random rng) {
			if (!active) return 0;
			t += 1.0 / SAMPLE_RATE;
			if (t > 0.3) {
				active = false;
				return 0;
			}
			double white = rng.nextDouble() * 2 - 1;
			double aLp = 1.0 - Math.exp(-2.0 * Math.PI * 5200.0 / SAMPLE_RATE);
			lp += aLp * (white - lp);
			lp2 += aLp * (lp - lp2);
			// High-pass near 2.5 kHz
			double rc = 1.0 / (2.0 * Math.PI * 2500.0);
			double dt = 1.0 / SAMPLE_RATE;
			double alpha = rc / (rc + dt);
			hp = alpha * (hp + lp2 - hpPrev);
			hpPrev = lp2;
			double atk = attackCurve(t / 0.006);
			double amp = Math.exp(-t / 0.035);
			return hp * atk * amp * vel * 0.10;
		}
	}

	// ------------------------------------------------------------------ rendering to PCM
	private double fadeOut = 1.0;

	/** Renders {@code count} stereo frames into {@code out} (16-bit little endian interleaved). */
	public synchronized int renderPcmBytes(byte[] out, int count) {
		boolean active = playing && !closed;
		double vol = volume;
		for (int i = 0; i < count; i++) {
			Runnable cmd;
			while ((cmd = commands.poll()) != null) cmd.run();
			engine.renderSample(active, vol);
			double l = engine.outL;
			double r = engine.outR;
			if (i < FRAME_SAMPLES) pcm[i] = (l + r) * 0.5;
			short sL = (short) Math.round(Math.max(-1.0, Math.min(1.0, l)) * 32767.0);
			short sR = (short) Math.round(Math.max(-1.0, Math.min(1.0, r)) * 32767.0);
			int off = i * 4;
			out[off] = (byte) (sL & 0xFF);
			out[off + 1] = (byte) ((sL >>> 8) & 0xFF);
			out[off + 2] = (byte) (sR & 0xFF);
			out[off + 3] = (byte) ((sR >>> 8) & 0xFF);
		}
		currentStep = engine.step;
		currentBar = engine.song != null ? engine.bar : engine.bar % 4;
		if (engine.song != null) {
			currentSection = engine.song.sectionAt(engine.songBeat);
			songPositionBeats = engine.songBeat;
		} else {
			currentSection = 0;
			songPositionBeats = 0.0;
		}
		return count * 4;
	}

	public void step(double dt) {
		if (output.isActive()) return;
		renderPcmBytes(new byte[FRAME_SAMPLES * CHANNELS * 2], FRAME_SAMPLES);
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
		Thread t = new Thread(this::audioLoop, "CompactRack-Audio");
		t.setDaemon(true);
		audioThread = t;
		t.start();
	}

	private void audioLoop() {
		byte[] stereo = new byte[FRAME_SAMPLES * CHANNELS * 2];
		try {
			while (!closed) {
				renderPcmBytes(stereo, FRAME_SAMPLES);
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

	public boolean isAudioLineActive() { return output.isActive(); }
	public String selectedMixerName() { return output.backendName(); }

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

	/** Soft upright-bass / low pulse for arrangements: sine + faint triangle, rounded attack. */
	static final class SongBass {
		double ph = 0, freq = 60, target = 60;
		double t = 0, env = 0, vel = 0, hold = 0.5;
		boolean active = false, releasing = false;
		double lp = 0;

		void note(double f, double v, double holdSec) {
			target = f;
			if (!active) freq = f;
			vel = v;
			hold = holdSec;
			t = 0;
			releasing = false;
			active = true;
		}

		double tick() {
			if (!active) return 0;
			t += 1.0 / SAMPLE_RATE;
			freq += (target - freq) * 0.003;
			double atk = attackCurve(t / 0.012);
			double body = 0.35 + 0.65 * Math.exp(-t / 0.7);
			if (!releasing && t >= hold) releasing = true;
			if (releasing) {
				env *= Math.exp(-1.0 / (0.09 * SAMPLE_RATE));
				if (env < 0.0003) { active = false; env = 0; return 0; }
			} else {
				env = atk * body;
			}
			ph += freq / SAMPLE_RATE;
			if (ph >= 1) ph -= 1;
			double w = 2 * Math.PI * ph;
			double x = Math.sin(w) + 0.18 * Math.sin(2 * w);
			lp += 0.25 * (x - lp);
			return lp * env * vel * 0.30;
		}
	}
}
