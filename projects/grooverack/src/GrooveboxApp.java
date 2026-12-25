package project;

import compactui.CompactUi;
import studio.StudioApp;
import studio.StudioContext;

import javax.swing.JComponent;
import javax.swing.SwingConstants;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;

/**
 * CompactRack Lo-Fi Groovebox: a dockable CompactUi rack with master controls,
 * a 16-step groove grid and live Rhodes chord pads.
 */
public final class GrooveboxApp implements StudioApp {
	private static final Color WARM = new Color(0xE2B96A);
	private static final Color WARM_DIM = new Color(0x6E5A34);
	private static final Color CELL_OFF = new Color(0x23272F);
	private static final Color CELL_OFF_BEAT = new Color(0x2B303A);
	private static final Color PLAYHEAD = new Color(0xF2C230);
	private static final Color[] LANE_COLORS = {
			new Color(0xD98C5F), new Color(0xC9A36B), new Color(0xA8B58A), new Color(0x8FA9C9), new Color(0xD9A7C7)
	};

	private StudioContext ctx;
	private SynthAudio audio;
	private int ticks = 0;

	private CompactUi.DockDesktop desktop;
	private CompactUi.DockPanel masterPanel;
	private CompactUi.DockPanel gridPanel;
	private CompactUi.DockPanel padsPanel;
	private CompactUi.DockPanel songPanel;
	private CompactUi.Readout songReadout;
	private CompactUi.Button boleroButton;
	private CompactUi.Button addLayerButton;
	private final List<CompactUi.Dropdown> layerVoices = new ArrayList<>();
	private final List<CompactUi.Button> layerMutes = new ArrayList<>();
	private final List<CompactUi.Button> layerSolos = new ArrayList<>();
	private final List<CompactUi.Slider> layerLevels = new ArrayList<>();
	private int builtLayerCount = -1;
	private long builtLayerVersion = -1;
	private int builtPreset = -1;
	private CompactUi.Readout presetReadout;
	private CompactUi.Readout transportReadout;
	private CompactUi.Readout chordReadout;
	private CompactUi.Slider bpmSlider;
	private CompactUi.Slider warmthSlider;
	private CompactUi.Slider spaceSlider;
	private CompactUi.Slider swingSlider;
	private CompactUi.TreeView<Integer> presetTree;
	private CompactUi.Canvas scopeCanvas;
	private CompactUi.Canvas gridCanvas;
	private CompactUi.Canvas padsCanvas;
	private int litPad = -1;
	private long litPadUntilTick = 0;
	private final double[] spectrum = new double[32];

	@Override
	public void init(StudioContext ctx) {
		this.ctx = ctx;
		this.audio = new SynthAudio();
		this.ticks = 0;
		buildDockableUi();
	}

	private void buildDockableUi() {
		desktop = CompactUi.dockDesktop();

		// 1) Anchor: master transport, tone controls, scope and presets
		masterPanel = desktop.addPanel("master", "COMPACTRACK MASTER", 4, 4, 236, 296, true);
		masterPanel.minSize(200, 240);
		transportReadout = masterPanel.readout(8, 21, 150, 18, "PLAY  82 BPM");
		masterPanel.button(162, 21, 32, 18, "OUT", () -> onControl("cycleOutput", Boolean.TRUE));
		masterPanel.button(8, 43, 44, 16, "PLAY", () -> onControl("play", Boolean.TRUE));
		masterPanel.button(56, 43, 44, 16, "STOP", () -> onControl("stop", Boolean.TRUE));
		presetReadout = masterPanel.readout(104, 43, 124, 16, audio.preset().name.toUpperCase());

		scopeCanvas = masterPanel.canvas(8, 63, 220, 62, this::paintScope);

		masterPanel.label(8, 130, 52, "BPM");
		bpmSlider = masterPanel.slider(62, 129, 166, 12, bpmToSlider(audio.bpm()), v -> onControl("bpm", 60.0 + v * 70.0));
		masterPanel.label(8, 146, 52, "WARMTH");
		warmthSlider = masterPanel.slider(62, 145, 166, 12, audio.warmth(), v -> onControl("warmth", v));
		masterPanel.label(8, 162, 52, "SPACE");
		spaceSlider = masterPanel.slider(62, 161, 166, 12, audio.space(), v -> onControl("space", v));
		masterPanel.label(8, 178, 52, "VOLUME");
		masterPanel.slider(62, 177, 166, 12, audio.volume(), v -> onControl("volume", v));

		presetTree = masterPanel.tree(8, 194, 220, 94, node -> {
			if (node != null && node.value != null) selectPreset(node.value);
		});
		presetTree.onActivate(node -> {
			if (node != null && node.value != null) selectPreset(node.value);
		});
		populatePresetTree();

		// 2) 16-step groove grid, docked to the right of the master
		gridPanel = desktop.addPanel("grid", "LAYER RACK", 240, 4, 470, 214, false);
		gridPanel.minSize(360, 170);
		gridPanel.dockRight(masterPanel);
		gridCanvas = gridPanel.canvas(6, 20, 458, 166, this::paintGrid);
		gridCanvas.addMouseListener(new MouseAdapter() {
			@Override public void mousePressed(MouseEvent e) {
				int[] cell = gridCellAt(e.getX(), e.getY(), gridCanvas.getWidth(), gridCanvas.getHeight());
				if (cell != null) onControl("step:" + cell[0] + ":" + cell[1], Boolean.TRUE);
			}
		});
		gridPanel.label(6, 193, 40, "SWING");
		swingSlider = gridPanel.slider(46, 192, 120, 12, audio.swing(), v -> onControl("swing", v));
		gridPanel.button(176, 190, 58, 16, "CLEAR", () -> onControl("clear", Boolean.TRUE));
		gridPanel.button(238, 190, 60, 16, "RESET", () -> onControl("reset", Boolean.TRUE));
		addLayerButton = gridPanel.button(306, 190, 76, 16, "ADD LAYER", () -> onControl("addLayer", Boolean.TRUE));
		gridPanel.button(386, 190, 78, 16, "DEL LAYER", () -> onControl("removeLayer", Boolean.TRUE));
		rebuildLayerControls();

		// 3) Rhodes chord pads, docked below the grid
		padsPanel = desktop.addPanel("pads", "RHODES CHORD PADS", 240, 218, 470, 120, false);
		padsPanel.minSize(240, 90);
		padsPanel.dockBelow(gridPanel);
		chordReadout = padsPanel.readout(6, 20, 458, 16, chordLine());
		padsCanvas = padsPanel.canvas(6, 40, 458, 74, this::paintPads);
		padsCanvas.addMouseListener(new MouseAdapter() {
			@Override public void mousePressed(MouseEvent e) {
				int pad = padAt(e.getX(), e.getY(), padsCanvas.getWidth(), padsCanvas.getHeight());
				if (pad >= 0) {
					onControl("pad:" + pad, Boolean.TRUE);
					litPad = pad;
					litPadUntilTick = ticks + 12;
				}
			}
		});

		// 4) Song arrangement panel: featured Bolero of Fire button, section/bar display and voice mix toggles
		songPanel = desktop.addPanel("song", "SONG ARRANGEMENT", 4, 300, 236, 68, false);
		songPanel.minSize(200, 60);
		songPanel.dockBelow(masterPanel);
		boleroButton = songPanel.button(8, 21, 220, 18, "\u266A BOLERO OF FIRE  (D minor, 3/4)", () -> onControl("bolero", Boolean.TRUE));
		songReadout = songPanel.readout(8, 43, 220, 16, "GROOVE MODE");
	}

	private void populatePresetTree() {
		List<CompactUi.TreeNode<Integer>> roots = new ArrayList<>();
		for (int i = 0; i < SynthAudio.PRESETS.length; i++) {
			SynthAudio.Preset p = SynthAudio.PRESETS[i];
			CompactUi.TreeNode<Integer> folder = null;
			for (CompactUi.TreeNode<Integer> r : roots) if (r.label.equals(p.group)) folder = r;
			if (folder == null) {
				folder = CompactUi.node(p.group, null);
				roots.add(folder);
			}
			folder.add(CompactUi.node(p.name + "  (" + (int) p.bpm + " BPM)", i));
		}
		presetTree.roots(roots).expandAll().highlightValue(audio.presetIndex());
	}

	private static double bpmToSlider(double bpm) {
		return Math.max(0.0, Math.min(1.0, (bpm - 60.0) / 70.0));
	}

	private void selectPreset(int idx) {
		audio.selectPreset(idx);
		syncControls();
	}

	private void syncControls() {
		if (audio == null) return;
		if (presetReadout != null) presetReadout.text(audio.preset().name.toUpperCase());
		if (bpmSlider != null) bpmSlider.value(bpmToSlider(audio.bpm()));
		if (warmthSlider != null) warmthSlider.value(audio.warmth());
		if (spaceSlider != null) spaceSlider.value(audio.space());
		if (swingSlider != null) swingSlider.value(audio.swing());
		if (chordReadout != null) chordReadout.text(chordLine());
		if (presetTree != null) presetTree.highlightValue(audio.presetIndex());
		if (songReadout != null) {
			if (audio.isSongPreset()) {
				SongArrangement.Song sg = audio.song();
				int bar = Math.max(0, audio.currentBar()) + 1;
				double beat = audio.songPositionBeats() % sg.beatsPerBar + 1.0;
				songReadout.text((audio.isPlaying() ? "\u25B6 " : "\u275A\u275A ") + audio.currentSectionName()
						+ "  BAR " + bar + "/" + sg.bars() + "  BEAT " + (int) beat);
			} else {
				songReadout.text("GROOVE MODE  (16-STEP LOOP)");
			}
		}
		if (boleroButton != null) boleroButton.on(audio.isSongPreset());
		if (transportReadout != null) {
			int st = audio.currentStep();
			transportReadout.text((audio.isPlaying() ? "PLAY " : "STOP ") + (int) Math.round(audio.bpm()) + " BPM "
					+ (st < 0 ? "--" : String.format("%02d", st + 1)));
		}
	}

	private String chordLine() {
		SynthAudio.Preset p = audio.preset();
		int bar = Math.max(0, audio.currentBar()) % p.chordNames.length;
		StringBuilder sb = new StringBuilder(audio.isPlaying() ? "> " : "  ");
		for (int i = 0; i < p.chordNames.length; i++) {
			if (i > 0) sb.append(" - ");
			sb.append(i == bar && audio.isPlaying() ? "[" + p.chordNames[i] + "]" : p.chordNames[i]);
		}
		return sb.toString();
	}

	// ------------------------------------------------------------------ painting
	private void paintScope(Graphics2D g, int w, int h) {
		g.setColor(CompactUi.LCD_BG);
		g.fillRect(0, 0, w, h);
		CompactUi.bevel(g, 0, 0, w, h, true);
		int half = h / 2;
		// Spectrum bars along the bottom half, warm colours
		double[] pcm = audio.pcmFrame();
		int bins = spectrum.length;
		for (int b = 0; b < bins; b++) {
			double re = 0, im = 0;
			for (int i = 0; i < pcm.length; i++) {
				double win = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / (pcm.length - 1));
				double ang = 2 * Math.PI * (b + 1) * 1.5 * i / pcm.length;
				re += pcm[i] * win * Math.cos(ang);
				im -= pcm[i] * win * Math.sin(ang);
			}
			double mag = Math.sqrt(re * re + im * im) / pcm.length * 14.0;
			double target = Math.min(1.0, Math.sqrt(mag));
			spectrum[b] = target > spectrum[b] ? target : spectrum[b] * 0.82 + target * 0.18;
		}
		int bw = (w - 4) / bins;
		for (int b = 0; b < bins; b++) {
			int bh = (int) Math.round(spectrum[b] * (h - 6));
			float t = b / (float) bins;
			g.setColor(CompactUi.blend(WARM, new Color(0xB5654A), t));
			g.fillRect(2 + b * bw, h - 3 - bh, Math.max(1, bw - 1), bh);
		}
		// Oscilloscope trace
		g.setColor(new Color(0xF3D9A4));
		int prevY = half;
		for (int x = 2; x < w - 2; x++) {
			int idx = (x - 2) * (pcm.length - 1) / Math.max(1, w - 5);
			int y = half - (int) Math.round(pcm[idx] * (half - 4) * 1.6);
			y = Math.max(2, Math.min(h - 3, y));
			if (x > 2) g.drawLine(x - 1, prevY, x, y);
			prevY = y;
		}
	}

	// Unified layer rack columns (canvas coordinates): voice dropdown | M | S | level | pattern | status.
	private static final int COL_VOICE_X = 2, COL_VOICE_W = 104;
	private static final int COL_MUTE_X = 110, COL_SOLO_X = 128, COL_MS_W = 16;
	private static final int COL_LEVEL_X = 148, COL_LEVEL_W = 44;
	private static final int GRID_LABEL_W = 196;
	private static final int COL_STATUS_W = 14;
	private static final int RACK_TOP = 12;
	private static final int RACK_ROWS = SynthAudio.MAX_LAYERS;

	private int[] gridCellAt(int mx, int my, int w, int h) {
		int rows = Math.max(1, audio.layerCount());
		int cw = (w - GRID_LABEL_W - COL_STATUS_W - 2) / SynthAudio.STEPS;
		int ch = (h - RACK_TOP - 2) / RACK_ROWS;
		if (mx < GRID_LABEL_W || cw <= 0 || ch <= 0 || my < RACK_TOP) return null;
		int st = (mx - GRID_LABEL_W) / cw;
		int l = (my - RACK_TOP) / ch;
		if (st < 0 || st >= SynthAudio.STEPS || l < 0 || l >= rows) return null;
		return new int[]{l, st};
	}

	private static Color layerColor(int i) {
		return LANE_COLORS[Math.floorMod(i, LANE_COLORS.length)];
	}

	private void paintGrid(Graphics2D g, int w, int h) {
		g.setColor(new Color(0x14171C));
		g.fillRect(0, 0, w, h);
		CompactUi.bevel(g, 0, 0, w, h, true);
		int cw = (w - GRID_LABEL_W - COL_STATUS_W - 2) / SynthAudio.STEPS;
		int ch = (h - RACK_TOP - 2) / RACK_ROWS;
		int playStep = audio.isPlaying() ? audio.currentStep() : -1;
		if (audio.isSongPreset() && audio.isPlaying() && audio.song() != null) {
			playStep = SynthAudio.songColumn(audio.song(), audio.songPositionBeats());
		}
		g.setFont(CompactUi.font(8, false));
		g.setColor(CompactUi.TEXT_DIM);
		g.drawString("VOICE", COL_VOICE_X + 3, 9);
		g.drawString("M", COL_MUTE_X + 5, 9);
		g.drawString("S", COL_SOLO_X + 5, 9);
		g.drawString("LVL", COL_LEVEL_X + 12, 9);
		for (int st = 0; st < SynthAudio.STEPS; st++) {
			g.setColor(st == playStep ? PLAYHEAD : (st % 4 == 0 ? CompactUi.TEXT : CompactUi.TEXT_DIM));
			String n = Integer.toString(st + 1);
			g.drawString(n, GRID_LABEL_W + st * cw + (cw - g.getFontMetrics().stringWidth(n)) / 2, 9);
		}
		List<SynthAudio.Layer> layers = audio.layers();
		for (int l = 0; l < layers.size(); l++) {
			SynthAudio.Layer ly = layers.get(l);
			int y = RACK_TOP + l * ch;
			boolean audible = !ly.mute();
			for (int st = 0; st < SynthAudio.STEPS; st++) {
				int x = GRID_LABEL_W + st * cw;
				boolean on = audio.layerStepOn(l, st);
				if (on) {
					Color c = st == playStep ? CompactUi.blend(layerColor(l), Color.WHITE, 0.45f) : layerColor(l);
					g.setColor(audible ? c : CompactUi.blend(c, CELL_OFF, 0.6f));
				} else {
					g.setColor(st % 4 == 0 ? CELL_OFF_BEAT : CELL_OFF);
				}
				g.fillRect(x + 1, y + 1, cw - 2, ch - 2);
				if (st == playStep) {
					g.setColor(PLAYHEAD);
					g.drawRect(x, y, cw - 1, ch - 1);
				} else {
					g.setColor(new Color(0x0D0F13));
					g.drawRect(x + 1, y + 1, cw - 3, ch - 3);
				}
			}
			// Status LED: layer name colour when sounding, dim when idle, dark when muted.
			int sx = w - COL_STATUS_W + 2, sy = y + ch / 2 - 3;
			g.setColor(ly.mute() ? new Color(0x3A2020) : ly.recentlyActive() && audio.isPlaying() ? CompactUi.LED : CompactUi.LED_DIM);
			g.fillRect(sx, sy, 6, 6);
			CompactUi.bevel(g, sx, sy, 6, 6, true);
		}
	}

	/** Rebuilds the per-layer row controls (voice dropdown, mute, solo, level) when the layer set changes. */
	private void rebuildLayerControls() {
		if (gridPanel == null || gridCanvas == null) return;
		for (CompactUi.Dropdown d : layerVoices) { d.closePopup(); gridPanel.remove(d); }
		for (CompactUi.Button b : layerMutes) gridPanel.remove(b);
		for (CompactUi.Button b : layerSolos) gridPanel.remove(b);
		for (CompactUi.Slider sl : layerLevels) gridPanel.remove(sl);
		layerVoices.clear();
		layerMutes.clear();
		layerSolos.clear();
		layerLevels.clear();
		int ch = (gridCanvas.getHeight() - RACK_TOP - 2) / RACK_ROWS;
		int cx = gridCanvas.getX(), cy = gridCanvas.getY();
		List<SynthAudio.Layer> layers = audio.layers();
		for (int l = 0; l < layers.size(); l++) {
			final int idx = l;
			SynthAudio.Layer ly = layers.get(l);
			int y = cy + RACK_TOP + l * ch + Math.max(0, (ch - 15) / 2);
			CompactUi.Dropdown dd = gridPanel.dropdown(cx + COL_VOICE_X, y, COL_VOICE_W, 15, SynthAudio.VOICE_CHOICES,
					v -> onControl("layerVoice:" + idx, v));
			dd.setSelectedIndex(ly.voice());
			layerVoices.add(dd);
			layerMutes.add(gridPanel.toggle(cx + COL_MUTE_X, y, COL_MS_W, 15, "M", ly.mute(), on -> onControl("layerMute:" + idx, on)));
			layerSolos.add(gridPanel.toggle(cx + COL_SOLO_X, y, COL_MS_W, 15, "S", ly.solo(), on -> onControl("layerSolo:" + idx, on)));
			layerLevels.add(gridPanel.slider(cx + COL_LEVEL_X, y + 1, COL_LEVEL_W, 12, ly.level(), v -> onControl("layerLevel:" + idx, v)));
		}
		for (java.awt.Component c : layerVoices) gridPanel.setComponentZOrder(c, 0);
		for (java.awt.Component c : layerMutes) gridPanel.setComponentZOrder(c, 0);
		for (java.awt.Component c : layerSolos) gridPanel.setComponentZOrder(c, 0);
		for (java.awt.Component c : layerLevels) gridPanel.setComponentZOrder(c, 0);
		builtLayerCount = layers.size();
		builtPreset = audio.presetIndex();
		builtLayerVersion = audio.layerVersion();
		gridPanel.revalidate();
		gridPanel.repaint();
	}

	private void syncLayerControls() {
		if (gridPanel == null) return;
		if (builtLayerCount != audio.layerCount() || builtPreset != audio.presetIndex()) {
			rebuildLayerControls();
			return;
		}
		List<SynthAudio.Layer> layers = audio.layers();
		for (int l = 0; l < layers.size() && l < layerVoices.size(); l++) {
			SynthAudio.Layer ly = layers.get(l);
			if (!layerVoices.get(l).isPopupOpen() && layerVoices.get(l).selectedIndex() != ly.voice()) layerVoices.get(l).setSelectedIndex(ly.voice());
			layerMutes.get(l).on(ly.mute());
			layerSolos.get(l).on(ly.solo());
		}
		builtLayerVersion = audio.layerVersion();
	}

	private int padAt(int mx, int my, int w, int h) {
		int cols = 4, rows = 2;
		int pw = w / cols, ph = h / rows;
		if (mx < 0 || my < 0 || pw <= 0 || ph <= 0) return -1;
		int c = mx / pw, r = my / ph;
		if (c >= cols || r >= rows) return -1;
		return r * cols + c;
	}

	private void paintPads(Graphics2D g, int w, int h) {
		SynthAudio.Preset p = audio.preset();
		int cols = 4, rows = 2;
		int pw = w / cols, ph = h / rows;
		g.setFont(CompactUi.font(10, true));
		for (int i = 0; i < cols * rows; i++) {
			int c = i % cols, r = i / cols;
			int x = c * pw, y = r * ph;
			boolean lit = i == litPad && ticks < litPadUntilTick;
			Color base = r == 0 ? new Color(0x5A4632) : new Color(0x3E3A4A);
			g.setColor(lit ? CompactUi.blend(base, WARM, 0.6f) : base);
			g.fillRect(x + 2, y + 2, pw - 4, ph - 4);
			CompactUi.bevel(g, x + 2, y + 2, pw - 4, ph - 4, lit);
			String label = r == 0 ? p.chordNames[c] : p.chordNames[c] + " ^";
			g.setColor(lit ? CompactUi.INK : WARM);
			g.drawString(label, x + (pw - g.getFontMetrics().stringWidth(label)) / 2, y + ph / 2 + 4);
		}
	}

	@Override
	public JComponent createView() {
		return desktop;
	}

	@Override
	public void onControl(String id, Object value) {
		if (audio == null || id == null) return;
		switch (id) {
			case "play" -> audio.play();
			case "pause" -> audio.pause();
			case "stop" -> audio.stop();
			case "volume" -> { if (value instanceof Number n) audio.setVolume(n.doubleValue()); }
			case "warmth" -> { if (value instanceof Number n) audio.setWarmth(n.doubleValue()); }
			case "space" -> { if (value instanceof Number n) audio.setSpace(n.doubleValue()); }
			case "bpm" -> { if (value instanceof Number n) audio.setBpm(n.doubleValue()); }
			case "swing" -> { if (value instanceof Number n) audio.setSwing(n.doubleValue()); }
			case "preset" -> { if (value instanceof Number n) audio.selectPreset(n.intValue()); }
			case "nextPreset" -> audio.selectPreset(audio.presetIndex() + 1);
			case "bolero" -> { if (SynthAudio.boleroPresetIndex() >= 0) audio.selectPreset(SynthAudio.boleroPresetIndex()); }
			case "song" -> { if (SynthAudio.boleroPresetIndex() >= 0) audio.selectPreset(SynthAudio.boleroPresetIndex()); }
			case "clear" -> audio.clearPattern();
			case "reset" -> audio.resetPattern();
			case "cycleOutput" -> audio.cycleMixer();
			case "addLayer" -> { audio.addLayer(); rebuildLayerControls(); }
			case "removeLayer" -> { audio.removeLastAddedLayer(); rebuildLayerControls(); }
			default -> {
				// "step:<lane>:<step>" toggles one cell of the 16-step groove grid; "pad:<n>" plays a chord pad.
				if (id.startsWith("step:")) {
					String[] parts = id.split(":");
					if (parts.length == 3) {
						try {
							int lane = Integer.parseInt(parts[1]);
							int st = Integer.parseInt(parts[2]);
							if (lane >= 0 && lane < SynthAudio.LANES && st >= 0 && st < SynthAudio.STEPS) audio.toggleStep(lane, st);
						} catch (NumberFormatException ignored) {
						}
					}
				} else if (id.startsWith("layerVoice:") || id.startsWith("layerMute:") || id.startsWith("layerSolo:") || id.startsWith("layerLevel:")) {
					try {
						int li = Integer.parseInt(id.substring(id.indexOf(':') + 1));
						if (id.startsWith("layerVoice:")) { if (value instanceof Number n) audio.setLayerVoice(li, n.intValue()); }
						else if (id.startsWith("layerMute:")) audio.setLayerMute(li, value instanceof Boolean b ? b : !audio.layerMuted(li));
						else if (id.startsWith("layerSolo:")) audio.setLayerSolo(li, value instanceof Boolean b ? b : !audio.layerSolo(li));
						else if (value instanceof Number n) audio.setLayerLevel(li, n.doubleValue());
					} catch (NumberFormatException ignored) {
					}
				} else if (id.startsWith("voice:")) {
					try {
						int v = Integer.parseInt(id.substring(6));
						boolean on = value instanceof Boolean b ? b : !audio.voiceEnabled(v);
						audio.setVoiceEnabled(v, on);
					} catch (NumberFormatException ignored) {
					}
				} else if (id.startsWith("pad:")) {
					try {
						audio.triggerPad(Integer.parseInt(id.substring(4)));
					} catch (NumberFormatException ignored) {
					}
				}
			}
		}
		syncControls();
	}

	@Override
	public void step(double dt) {
		ticks++;
		if (audio != null) audio.step(dt);
		syncControls();
		syncLayerControls();
		if (scopeCanvas != null) scopeCanvas.repaint();
		if (gridCanvas != null) gridCanvas.repaint();
		if (padsCanvas != null) padsCanvas.repaint();
	}

	@Override
	public void render(Graphics2D g, int w, int h) {
		if (desktop != null) {
			desktop.setSize(Math.max(w, 548), Math.max(h, 304));
			CompactUi.layoutTree(desktop);
			desktop.printAll(g);
			return;
		}
		g.setColor(new Color(0x1B1E24));
		g.fillRect(0, 0, w, h);
		g.setColor(WARM);
		g.setFont(new Font(Font.MONOSPACED, Font.BOLD, 12));
		g.drawString("COMPACTRACK LO-FI GROOVEBOX", 12, 24);
	}

	/**
	 * Explicit playback hook: {@code true} resumes the groove, {@code false} pauses it with the
	 * engine's smooth 25 ms fade (no click). The studio itself drives this through the generic
	 * {@code play} / {@code pause} controls and reads {@link #playbackActive()}.
	 */
	public void setPlaybackActive(boolean active) {
		if (audio == null) return;
		if (active) audio.play();
		else audio.pause();
		syncControls();
	}

	@Override
	public boolean playbackActive() {
		return audio != null && audio.isPlaying();
	}

	@Override
	public String statusLine() {
		if (audio == null) return "COMPACTRACK";
		return audio.preset().name + " | " + (int) Math.round(audio.bpm()) + " BPM | "
				+ (audio.isPlaying() ? "PLAYING" : "PAUSED") + " | AUDIO:" + audio.audioStatus();
	}

	@Override
	public String selfCheck() {
		SynthAudio t = new SynthAudio();
		try {
			t.play();
			float[] pcm = t.renderOffline(0.5);
			boolean signal = false;
			for (float v : pcm) {
				if (Math.abs(v) > 0.001f) { signal = true; break; }
				if (Float.isNaN(v) || Math.abs(v) > 0.95f) return "AUDIO_BUG: invalid or clipped sample";
			}
			if (!signal) return "AUDIO_BUG: playing render is silent";
			return null;
		} finally {
			t.close();
		}
	}

	@Override
	public void dispose() {
		if (audio != null) audio.close();
	}

	@Override
	public double metric(String key) {
		return switch (key) {
			case "ticks" -> ticks;
			case "bpm" -> audio == null ? Double.NaN : audio.bpm();
			case "playing" -> audio != null && audio.isPlaying() ? 1.0 : 0.0;
			case "preset" -> audio == null ? Double.NaN : audio.presetIndex();
			case "step" -> audio == null ? Double.NaN : audio.currentStep();
			case "swing" -> audio == null ? Double.NaN : audio.swing();
			default -> Double.NaN;
		};
	}
}
