package project;

import compactui.CompactUi;
import studio.StudioApp;
import studio.StudioContext;

import javax.swing.JComponent;
import javax.swing.SwingConstants;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class WinampApp implements StudioApp {
	private static final String[] EQ_LABELS = {"60", "170", "310", "600", "1K", "3K", "6K", "12K", "14K", "16K"};
	private static final String[] PRESET_NAMES = {"FLAT", "ROCK", "BASS", "TECHNO", "SOFT"};
	private static final double[][] PRESET_GAINS = {
			{1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0},
			{1.5, 1.3, 0.9, 0.8, 0.9, 1.1, 1.4, 1.5, 1.5, 1.4},
			{1.8, 1.7, 1.4, 1.1, 0.9, 0.9, 1.0, 1.0, 1.0, 1.0},
			{1.6, 1.4, 1.1, 0.8, 0.8, 1.0, 1.3, 1.5, 1.6, 1.5},
			{1.1, 1.1, 1.0, 1.0, 0.9, 0.8, 0.7, 0.7, 0.6, 0.6}
	};

	private StudioContext ctx;
	private SynthAudio audio;
	private Playlist playlist;
	private Visualizer visualizer;
	private int ticks = 0;
	private int presetIdx = 0;

	// Composable magnetically dockable panels
	private CompactUi.DockDesktop desktop;
	private CompactUi.DockPanel mainPanel;
	private CompactUi.DockPanel eqPanel;
	private CompactUi.DockPanel plPanel;
	private CompactUi.Readout timeReadout;
	private CompactUi.Readout trackReadout;
	private CompactUi.Readout presetReadout;
	private CompactUi.Slider seekSlider;
	private CompactUi.Button eqToggleBtn;
	private CompactUi.Button plToggleBtn;
	private CompactUi.TreeView<Integer> playlistTree;
	private final List<CompactUi.Slider> eqSliders = new ArrayList<>();

	@Override
	public void init(StudioContext ctx) {
		this.ctx = ctx;
		this.audio = new SynthAudio();
		this.playlist = new Playlist();
		this.visualizer = new Visualizer();
		this.audio.selectTrack(0, playlist.current().durationSec());
		this.ticks = 0;
		buildDockableUi();
	}

	private void buildDockableUi() {
		desktop = CompactUi.dockDesktop();
		desktop.setPreferredSize(new Dimension(540, 270));

		// 1) Primary Anchor Panel: Main Player
		mainPanel = desktop.addPanel("main", "COMPACTAMP 2.91", 6, 6, 268, 136, true);
		timeReadout = mainPanel.readout(8, 22, 66, 24, "00:00");
		trackReadout = mainPanel.readout(80, 22, 180, 24, playlist.current().shortDisplay(0));
		mainPanel.canvas(8, 50, 128, 38, (g, w, h) -> visualizer.render(g, 0, 0, w, h, audio.pcmFrame()));

		mainPanel.label(142, 50, 40, "VOL");
		mainPanel.slider(170, 50, 90, 12, audio.volume(), v -> onControl("volume", v));
		mainPanel.label(142, 66, 40, "BAL");
		mainPanel.slider(170, 66, 90, 12, 0.5, v -> onControl("balance", -1.0 + v * 2.0));
		eqToggleBtn = mainPanel.toggle(142, 80, 36, 12, "EQ", true, on -> onControl("eqPanel", on));
		plToggleBtn = mainPanel.toggle(182, 80, 36, 12, "PL", true, on -> onControl("plPanel", on));
		mainPanel.toggle(222, 80, 38, 12, "VIS", true, on -> onControl("mode", on));

		seekSlider = mainPanel.slider(8, 96, 252, 12, 0.0, v -> onControl("seek", v));

		mainPanel.button(8, 113, 36, 16, "|<", () -> onControl("prev", Boolean.TRUE));
		mainPanel.button(48, 113, 44, 16, "PLAY", () -> onControl("play", Boolean.TRUE));
		mainPanel.button(96, 113, 46, 16, "PAUSE", () -> onControl("pause", Boolean.TRUE));
		mainPanel.button(146, 113, 42, 16, "STOP", () -> onControl("stop", Boolean.TRUE));
		mainPanel.button(192, 113, 36, 16, ">|", () -> onControl("next", Boolean.TRUE));
		mainPanel.button(230, 113, 34, 16, "OUT", () -> onControl("cycleOutput", Boolean.TRUE));

		// 2) Secondary Dockable Panel: 10-Band Graphic Equalizer (magnetically docked below Main)
		eqPanel = desktop.addPanel("eq", "EQUALIZER", 6, 142, 268, 114, false);
		eqPanel.dockBelow(mainPanel);
		eqPanel.onVisibilityChange(vis -> { if (eqToggleBtn != null) eqToggleBtn.on(vis); });
		eqPanel.toggle(8, 22, 34, 14, "ON", true, on -> onControl("eqEnabled", on));
		eqPanel.button(46, 22, 58, 14, "PRESET", () -> onControl("eqPreset", Boolean.TRUE));
		presetReadout = eqPanel.readout(108, 22, 152, 14, "FLAT");

		eqSliders.clear();
		for (int i = 0; i < 10; i++) {
			final int band = i;
			int sx = 10 + i * 25;
			CompactUi.Slider sl = eqPanel.slider(sx, 40, 14, 54, 0.5, v -> applyEqBand(band, v * 2.0));
			eqSliders.add(sl);
			eqPanel.label(sx - 4, 96, 24, EQ_LABELS[i], SwingConstants.CENTER);
		}

		// 3) Secondary Dockable Panel: Playlist with real TreeView (magnetically docked right of Main)
		plPanel = desktop.addPanel("pl", "PLAYLIST", 274, 6, 250, 250, false);
		plPanel.dockRight(mainPanel);
		plPanel.onVisibilityChange(vis -> { if (plToggleBtn != null) plToggleBtn.on(vis); });

		playlistTree = plPanel.tree(8, 22, 234, 198, node -> {
			if (node != null && node.value != null) {
				selectAndPlayTrack(node.value);
			}
		});
		playlistTree.onActivate(node -> {
			if (node != null && node.value != null) {
				selectAndPlayTrack(node.value);
			}
		});
		populatePlaylistTree();

		plPanel.toggle(8, 226, 48, 16, "SHUF", playlist.isShuffle(), on -> onControl("shuffle", on));
		plPanel.toggle(60, 226, 44, 16, "REP", playlist.isRepeat(), on -> onControl("repeat", on));
		plPanel.button(108, 226, 62, 16, "PLAY SEL", () -> {
			Integer sel = playlistTree.selectedValue();
			if (sel != null) selectAndPlayTrack(sel);
		});
		plPanel.label(174, 229, 68, playlist.all().size() + " TRACKS", SwingConstants.RIGHT);
	}

	private void populatePlaylistTree() {
		List<CompactUi.TreeNode<Integer>> albumNodes = new ArrayList<>();
		for (Map.Entry<String, List<Integer>> en : playlist.byAlbum().entrySet()) {
			CompactUi.TreeNode<Integer> folder = CompactUi.node(en.getKey(), null);
			for (int idx : en.getValue()) {
				folder.add(CompactUi.node(playlist.all().get(idx).shortDisplay(idx), idx));
			}
			albumNodes.add(folder);
		}
		playlistTree.roots(albumNodes).expandAll().highlightValue(playlist.index());
	}

	private void selectAndPlayTrack(int idx) {
		Playlist.Track t = playlist.select(idx);
		audio.selectTrack(playlist.index(), t.durationSec());
		audio.play();
		if (playlistTree != null) playlistTree.highlightValue(playlist.index());
		syncReadouts();
	}

	private void applyEqBand(int band, double gain) {
		if (band == 0 || band == 1) audio.setEqBass(gain);
		invokeIfPresent(audio, "setEqBand", new Class<?>[]{int.class, double.class}, band, gain);
	}

	private void applyPreset(int idx) {
		presetIdx = Math.floorMod(idx, PRESET_NAMES.length);
		double[] gains = PRESET_GAINS[presetIdx];
		for (int i = 0; i < gains.length; i++) {
			if (i < eqSliders.size()) eqSliders.get(i).value(gains[i] * 0.5);
			applyEqBand(i, gains[i]);
		}
		if (presetReadout != null) presetReadout.text(PRESET_NAMES[presetIdx]);
	}

	private void syncReadouts() {
		String tm = formatTime(audio.positionSec());
		String trk = playlist.current().shortDisplay(playlist.index());
		if (timeReadout != null) timeReadout.text(tm);
		if (trackReadout != null) trackReadout.text(trk);
		if (seekSlider != null && audio.durationSec() > 0) {
			seekSlider.value(audio.positionSec() / audio.durationSec());
		}
		if (ctx != null) {
			ctx.setReadout("lcd_time", tm);
			ctx.setReadout("lcd_track", playlist.current().display(playlist.index()));
		}
	}

	@Override
	public JComponent createView() {
		return desktop;
	}

	public CompactUi.DockDesktop desktop() { return desktop; }
	public CompactUi.TreeView<Integer> playlistTree() { return playlistTree; }

	@Override
	public void onControl(String id, Object value) {
		switch (id) {
			case "play" -> audio.play();
			case "pause" -> audio.pause();
			case "stop" -> audio.stop();
			case "next" -> {
				Playlist.Track t = playlist.next();
				audio.selectTrack(playlist.index(), t.durationSec());
				audio.play();
				if (playlistTree != null) playlistTree.highlightValue(playlist.index());
			}
			case "prev" -> {
				Playlist.Track t = playlist.prev();
				audio.selectTrack(playlist.index(), t.durationSec());
				audio.play();
				if (playlistTree != null) playlistTree.highlightValue(playlist.index());
			}
			case "seek" -> { if (value instanceof Number n) audio.seekNormalized(n.doubleValue()); }
			case "volume" -> { if (value instanceof Number n) audio.setVolume(n.doubleValue()); }
			case "balance" -> { if (value instanceof Number n) invokeIfPresent(audio, "setBalance", new Class<?>[]{double.class}, n.doubleValue()); }
			case "eqBass" -> { if (value instanceof Number n) audio.setEqBass(n.doubleValue()); }
			case "eqEnabled" -> invokeIfPresent(audio, "setEqEnabled", new Class<?>[]{boolean.class}, Boolean.TRUE.equals(value));
			case "eqPreset" -> applyPreset(presetIdx + 1);
			case "mode" -> visualizer.setSpectrumMode(Boolean.TRUE.equals(value));
			case "eqPanel" -> { if (desktop != null) desktop.setPanelVisible("eq", Boolean.TRUE.equals(value)); }
			case "plPanel" -> { if (desktop != null) desktop.setPanelVisible("pl", Boolean.TRUE.equals(value)); }
			case "shuffle" -> playlist.setShuffle(Boolean.TRUE.equals(value));
			case "repeat" -> playlist.setRepeat(Boolean.TRUE.equals(value));
			case "cycleOutput" -> invokeIfPresent(audio, "cycleMixer", new Class<?>[0]);
			default -> { }
		}
		syncReadouts();
	}

	@Override
	public void step(double dt) {
		ticks++;
		audio.step(dt);
		visualizer.update(audio.pcmFrame(), dt);
		syncReadouts();
	}

	@Override
	public void render(Graphics2D g, int w, int h) {
		if (desktop != null) {
			desktop.setSize(Math.max(w, 530), Math.max(h, 265));
			CompactUi.layoutTree(desktop);
			desktop.printAll(g);
			return;
		}
		g.setPaint(new GradientPaint(0, 0, new Color(0x2B3038), 0, h, new Color(0x181B21)));
		g.fillRect(0, 0, w, h);
	}

	private static String formatTime(double sec) {
		int s = Math.max(0, (int) Math.floor(sec));
		return String.format("%02d:%02d", s / 60, s % 60);
	}

	@Override
	public String statusLine() {
		Object status = invokeIfPresent(audio, "audioStatus", new Class<?>[0]);
		if (status == null) {
			status = invokeIfPresent(audio, "selectedMixerName", new Class<?>[0]);
		}
		return playlist.current().title() + " | " + formatTime(audio.positionSec())
				+ " | VOL " + (int) Math.round(audio.volume() * 100) + "%"
				+ (status != null ? " | AUDIO:" + status : "");
	}

	@Override
	public String selfCheck() {
		SynthAudio t = new SynthAudio();
		try {
			t.seekNormalized(1.5);
			if (t.positionSec() > t.durationSec()) {
				return "SEEK_BUG: seekNormalized(1.5) exceeded durationSec";
			}
			byte[] playBuf = new byte[SynthAudio.FRAME_SAMPLES * 4];
			t.play();
			t.renderPcmBytes(playBuf, SynthAudio.FRAME_SAMPLES, 0.25);
			boolean hasSignal = false;
			for (byte b : playBuf) {
				if (b != 0) { hasSignal = true; break; }
			}
			if (!hasSignal) return "AUDIO_BUG: playing PCM buffer is silent";
			t.pause();
			byte[] pauseBuf = new byte[SynthAudio.FRAME_SAMPLES * 4];
			t.renderPcmBytes(pauseBuf, SynthAudio.FRAME_SAMPLES, 0.25);
			for (byte b : pauseBuf) {
				if (b != 0) return "AUDIO_BUG: paused PCM buffer is non-zero";
			}
			return null;
		} finally {
			t.close();
		}
	}

	@Override
	public void dispose() {
		if (audio != null) {
			audio.close();
		}
	}

	@Override
	public boolean playbackActive() {
		return audio != null && audio.isPlaying();
	}

	@Override
	public double metric(String key) {
		return switch (key) {
			case "ticks" -> ticks;
			case "volume" -> audio.volume();
			case "track" -> playlist.index();
			default -> Double.NaN;
		};
	}

	private static Object invokeIfPresent(Object target, String name, Class<?>[] types, Object... args) {
		try {
			Method m = target.getClass().getMethod(name, types);
			return m.invoke(target, args);
		} catch (Exception ignored) {
			return null;
		}
	}
}
