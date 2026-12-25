package studio;

import deltavcs.replay.KeystrokeRecorder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Generic model for the CompactUi Visual UI Builder.
 * Manages 8px-snapped widgets, parses existing {@code UiLayout.java} files,
 * generates clean tab-indented Java {@code UiLayout.java} source,
 * and records every visual edit as delta events into the active {@link KeystrokeRecorder}.
 */
public final class UiBuilderModel {

	public static final int GRID = 8;

	private static final Pattern WIN_TITLE_PAT = Pattern.compile("WINDOW_TITLE\\s*=\\s*\"([^\"]*)\"");
	private static final Pattern WIN_W_PAT = Pattern.compile("WINDOW_W\\s*=\\s*(\\d+)");
	private static final Pattern WIN_H_PAT = Pattern.compile("WINDOW_H\\s*=\\s*(\\d+)");
	private static final Pattern CANVAS_PAT = Pattern.compile("CompactUi\\.Canvas\\s+(\\w+)\\s*=\\s*win\\.canvas\\((\\d+),\\s*(\\d+),\\s*(\\d+),\\s*(\\d+)");
	private static final Pattern BUTTON_PAT = Pattern.compile("CompactUi\\.Button\\s+(\\w+)\\s*=\\s*win\\.button\\((\\d+),\\s*(\\d+),\\s*(\\d+),\\s*(\\d+),\\s*\"([^\"]*)\",.*?accept\\(\"([^\"]*)\"");
	private static final Pattern TOGGLE_PAT = Pattern.compile("CompactUi\\.Button\\s+(\\w+)\\s*=\\s*win\\.toggle\\((\\d+),\\s*(\\d+),\\s*(\\d+),\\s*(\\d+),\\s*\"([^\"]*)\",\\s*(true|false),.*?accept\\(\"([^\"]*)\"");
	private static final Pattern SLIDER_PAT = Pattern.compile("CompactUi\\.Slider\\s+(\\w+)\\s*=\\s*win\\.slider\\((\\d+),\\s*(\\d+),\\s*(\\d+),\\s*(\\d+),\\s*([0-9.]+),.*?accept\\(\"([^\"]*)\",\\s*([0-9.]+)\\s*\\+\\s*v\\s*\\*\\s*([0-9.]+)");
	private static final Pattern READOUT_PAT = Pattern.compile("CompactUi\\.Readout\\s+(\\w+)\\s*=\\s*win\\.readout\\((\\d+),\\s*(\\d+),\\s*(\\d+),\\s*(\\d+),\\s*\"([^\"]*)\"\\)(?:\\.color\\(new\\s+Color\\(0x([0-9A-Fa-f]{6})\\)\\))?");
	private static final Pattern LABEL_PAT = Pattern.compile("CompactUi\\.Label\\s+(\\w+)\\s*=\\s*win\\.label\\((\\d+),\\s*(\\d+),\\s*(\\d+),\\s*\"([^\"]*)\"\\)(?:\\.color\\(new\\s+Color\\(0x([0-9A-Fa-f]{6})\\)\\))?");
	private static final Pattern TREE_PAT = Pattern.compile("CompactUi\\.TreeView<String>\\s+(\\w+)\\s*=\\s*win\\.tree\\((\\d+),\\s*(\\d+),\\s*(\\d+),\\s*(\\d+),.*?accept\\(\"([^\"]*)\"");

	public enum WidgetType {
		WINDOW("Window", 320, 224),
		CANVAS("Canvas", 288, 160),
		BUTTON("Button", 72, 16),
		TOGGLE("Toggle", 72, 16),
		SLIDER("Slider", 96, 16),
		READOUT("Readout", 88, 16),
		LABEL("Label", 80, 16),
		TREEVIEW("TreeView", 112, 96);

		public final String displayName;
		public final int defaultW;
		public final int defaultH;

		WidgetType(String displayName, int defaultW, int defaultH) {
			this.displayName = displayName;
			this.defaultW = defaultW;
			this.defaultH = defaultH;
		}
	}

	public static final class WidgetDef {
		public WidgetType type;
		public String id;
		public String label;
		public String action;
		public int x;
		public int y;
		public int w;
		public int h;
		public String colorHex;
		public double min;
		public double max;
		public double value;

		public WidgetDef(
				WidgetType type,
				String id,
				String label,
				String action,
				int x,
				int y,
				int w,
				int h,
				String colorHex,
				double min,
				double max,
				double value
		) {
			this.type = Objects.requireNonNull(type);
			this.id = sanitizeId(id);
			this.label = label == null ? "" : label;
			this.action = action == null ? "" : action;
			this.x = snap(x);
			this.y = snap(y);
			this.w = Math.max(GRID * 2, snap(w));
			this.h = Math.max(GRID * 2, snap(h));
			this.colorHex = normalizeHex(colorHex);
			this.min = min;
			this.max = max;
			this.value = value;
		}
	}

	private final List<WidgetDef> widgets = new ArrayList<>();
	private String selectedId;
	private String lastGeneratedSource = "";
	private KeystrokeRecorder recorder;
	private int nextSeq = 1;

	public UiBuilderModel() {
		loadDefaultPreset("COMPACTUI APP");
	}

	public void attachRecorder(KeystrokeRecorder recorder) {
		this.recorder = recorder;
	}

	public static int snap(int value) {
		return Math.round(value / (float) GRID) * GRID;
	}

	public static String sanitizeId(String raw) {
		if (raw == null || raw.isBlank()) {
			return "widget";
		}
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < raw.length(); i++) {
			char ch = raw.charAt(i);
			if (Character.isLetterOrDigit(ch) || ch == '_') {
				sb.append(ch);
			} else if (ch == '-' || ch == ' ') {
				sb.append('_');
			}
		}
		if (sb.isEmpty() || Character.isDigit(sb.charAt(0))) {
			sb.insert(0, "w_");
		}
		return sb.toString();
	}

	public static String normalizeHex(String raw) {
		if (raw == null || raw.isBlank()) {
			return "#21E65F";
		}
		String s = raw.trim().toUpperCase(Locale.ROOT);
		if (!s.startsWith("#")) {
			s = "#" + s;
		}
		if (s.length() != 7) {
			return "#21E65F";
		}
		for (int i = 1; i < 7; i++) {
			char c = s.charAt(i);
			boolean hex = (c >= '0' && c <= '9') || (c >= 'A' && c <= 'F');
			if (!hex) {
				return "#21E65F";
			}
		}
		return s;
	}

	public List<WidgetDef> widgets() {
		return Collections.unmodifiableList(widgets);
	}

	public WidgetDef findById(String id) {
		if (id == null) return null;
		for (WidgetDef w : widgets) {
			if (w.id.equals(id)) return w;
		}
		return null;
	}

	public WidgetDef selected() {
		return findById(selectedId);
	}

	public void select(String id) {
		this.selectedId = id;
	}

	public void loadDefaultPreset(String title) {
		widgets.clear();
		nextSeq = 1;
		String t = (title == null || title.isBlank()) ? "COMPACTUI APP" : title;
		widgets.add(new WidgetDef(WidgetType.WINDOW, "win_app", t, "window", 8, 8, 336, 216, "#33558F", 0, 1, 0));
		widgets.add(new WidgetDef(WidgetType.CANVAS, "main_canvas", "CANVAS", "render", 16, 24, 320, 144, "#1B1E24", 0, 1, 0));
		widgets.add(new WidgetDef(WidgetType.BUTTON, "btn_ping", "PING", "ping", 16, 176, 72, 16, "#21E65F", 0, 1, 0));
		widgets.add(new WidgetDef(WidgetType.READOUT, "lcd_status", "READY", "status", 96, 176, 144, 16, "#21E65F", 0, 1, 0));
		selectedId = "main_canvas";
		lastGeneratedSource = generateJavaSource();
	}

	/**
	 * Parses any project's {@code UiLayout.java} source into visual builder widgets.
	 */
	public void parseFromJava(String javaSource, String fallbackTitle) {
		if (javaSource == null || javaSource.isBlank()) {
			loadDefaultPreset(fallbackTitle);
			return;
		}
		widgets.clear();
		nextSeq = 1;

		String winTitle = fallbackTitle != null ? fallbackTitle : "COMPACTUI APP";
		int winW = 336;
		int winH = 224;
		Matcher mt = WIN_TITLE_PAT.matcher(javaSource);
		if (mt.find()) winTitle = mt.group(1);
		Matcher mw = WIN_W_PAT.matcher(javaSource);
		if (mw.find()) winW = Integer.parseInt(mw.group(1));
		Matcher mh = WIN_H_PAT.matcher(javaSource);
		if (mh.find()) winH = Integer.parseInt(mh.group(1));

		int ox = 8;
		int oy = 8;
		widgets.add(new WidgetDef(WidgetType.WINDOW, "win_main", winTitle, "window", ox, oy, winW, winH, "#33558F", 0, 1, 0));

		for (String line : javaSource.split("\n")) {
			Matcher m;
			if ((m = CANVAS_PAT.matcher(line)).find()) {
				widgets.add(new WidgetDef(WidgetType.CANVAS, m.group(1), m.group(1).toUpperCase(Locale.ROOT), "render",
						ox + Integer.parseInt(m.group(2)), oy + Integer.parseInt(m.group(3)),
						Integer.parseInt(m.group(4)), Integer.parseInt(m.group(5)), "#1B1E24", 0, 1, 0));
			} else if ((m = BUTTON_PAT.matcher(line)).find()) {
				widgets.add(new WidgetDef(WidgetType.BUTTON, m.group(1), m.group(6), m.group(7),
						ox + Integer.parseInt(m.group(2)), oy + Integer.parseInt(m.group(3)),
						Integer.parseInt(m.group(4)), Integer.parseInt(m.group(5)), "#CDD6DF", 0, 1, 0));
			} else if ((m = TOGGLE_PAT.matcher(line)).find()) {
				widgets.add(new WidgetDef(WidgetType.TOGGLE, m.group(1), m.group(6), m.group(8),
						ox + Integer.parseInt(m.group(2)), oy + Integer.parseInt(m.group(3)),
						Integer.parseInt(m.group(4)), Integer.parseInt(m.group(5)), "#2F86D6", 0, 1,
						"true".equals(m.group(7)) ? 1.0 : 0.0));
			} else if ((m = SLIDER_PAT.matcher(line)).find()) {
				double norm = Double.parseDouble(m.group(6));
				double min = Double.parseDouble(m.group(8));
				double span = Double.parseDouble(m.group(9));
				widgets.add(new WidgetDef(WidgetType.SLIDER, m.group(1), m.group(7).toUpperCase(Locale.ROOT), m.group(7),
						ox + Integer.parseInt(m.group(2)), oy + Integer.parseInt(m.group(3)),
						Integer.parseInt(m.group(4)), Integer.parseInt(m.group(5)), "#2F86D6",
						min, min + span, min + norm * span));
			} else if ((m = READOUT_PAT.matcher(line)).find()) {
				String hex = m.group(7) != null ? "#" + m.group(7) : "#21E65F";
				widgets.add(new WidgetDef(WidgetType.READOUT, m.group(1), m.group(6), m.group(1),
						ox + Integer.parseInt(m.group(2)), oy + Integer.parseInt(m.group(3)),
						Integer.parseInt(m.group(4)), Integer.parseInt(m.group(5)), hex, 0, 100, 0));
			} else if ((m = LABEL_PAT.matcher(line)).find()) {
				String hex = m.group(6) != null ? "#" + m.group(6) : "#8A94A0";
				widgets.add(new WidgetDef(WidgetType.LABEL, m.group(1), m.group(5), "none",
						ox + Integer.parseInt(m.group(2)), oy + Integer.parseInt(m.group(3)),
						Integer.parseInt(m.group(4)), 16, hex, 0, 1, 0));
			} else if ((m = TREE_PAT.matcher(line)).find()) {
				widgets.add(new WidgetDef(WidgetType.TREEVIEW, m.group(1), m.group(1).toUpperCase(Locale.ROOT), m.group(6),
						ox + Integer.parseInt(m.group(2)), oy + Integer.parseInt(m.group(3)),
						Integer.parseInt(m.group(4)), Integer.parseInt(m.group(5)), "#21E65F", 0, 1, 0));
			}
		}
		selectedId = widgets.size() > 1 ? widgets.get(1).id : widgets.get(0).id;
		lastGeneratedSource = javaSource;
	}

	public WidgetDef addWidget(WidgetType type) {
		String base = type.name().toLowerCase(Locale.ROOT);
		String id = base + "_" + (nextSeq++);
		while (findById(id) != null) {
			id = base + "_" + (nextSeq++);
		}
		int offset = (widgets.size() % 6) * 16;
		WidgetDef def = new WidgetDef(
				type,
				id,
				type.displayName.toUpperCase(Locale.ROOT),
				"on_" + id,
				24 + offset,
				32 + offset,
				type.defaultW,
				type.defaultH,
				type == WidgetType.READOUT ? "#21E65F" : "#CDD6DF",
				0.0,
				100.0,
				type == WidgetType.SLIDER ? 50.0 : 0.0
		);
		widgets.add(def);
		selectedId = def.id;
		emitDelta();
		return def;
	}

	public boolean moveWidget(String id, int newX, int newY) {
		WidgetDef w = findById(id);
		if (w == null) return false;
		int sx = Math.max(0, snap(newX));
		int sy = Math.max(0, snap(newY));
		if (w.x == sx && w.y == sy) return false;
		w.x = sx;
		w.y = sy;
		emitDelta();
		return true;
	}

	public boolean resizeWidget(String id, int newW, int newH) {
		WidgetDef w = findById(id);
		if (w == null) return false;
		int sw = Math.max(GRID * 2, snap(newW));
		int sh = Math.max(GRID * 2, snap(newH));
		if (w.w == sw && w.h == sh) return false;
		w.w = sw;
		w.h = sh;
		emitDelta();
		return true;
	}

	public boolean renameWidget(String oldId, String newId, String newLabel) {
		WidgetDef w = findById(oldId);
		if (w == null) return false;
		String cleanId = sanitizeId(newId);
		if (!cleanId.equals(oldId) && findById(cleanId) != null) return false;
		w.id = cleanId;
		if (newLabel != null) w.label = newLabel;
		if (oldId.equals(selectedId)) selectedId = cleanId;
		emitDelta();
		return true;
	}

	public boolean updateWidget(
			String oldId,
			String newId,
			String label,
			String action,
			String colorHex,
			double min,
			double max,
			double value
	) {
		WidgetDef w = findById(oldId);
		if (w == null) return false;
		String cleanId = sanitizeId(newId);
		if (!cleanId.equals(oldId) && findById(cleanId) != null) return false;
		w.id = cleanId;
		w.label = label == null ? "" : label;
		w.action = action == null ? "" : action;
		w.colorHex = normalizeHex(colorHex);
		w.min = min;
		w.max = Math.max(min + 0.001, max);
		w.value = Math.max(w.min, Math.min(w.max, value));
		if (oldId.equals(selectedId)) selectedId = cleanId;
		emitDelta();
		return true;
	}

	public boolean deleteWidget(String id) {
		WidgetDef w = findById(id);
		if (w == null) return false;
		widgets.remove(w);
		if (id.equals(selectedId)) {
			selectedId = widgets.isEmpty() ? null : widgets.get(0).id;
		}
		emitDelta();
		return true;
	}

	private void emitDelta() {
		String prev = lastGeneratedSource == null ? "" : lastGeneratedSource;
		String next = generateJavaSource();
		lastGeneratedSource = next;
		if (recorder != null && recorder.isRecording() && !prev.equals(next)) {
			int prefix = 0;
			int minLen = Math.min(prev.length(), next.length());
			while (prefix < minLen && prev.charAt(prefix) == next.charAt(prefix)) {
				prefix++;
			}
			int suffix = 0;
			while (suffix < (minLen - prefix)
					&& prev.charAt(prev.length() - 1 - suffix) == next.charAt(next.length() - 1 - suffix)) {
				suffix++;
			}
			String removed = prev.substring(prefix, prev.length() - suffix);
			String inserted = next.substring(prefix, next.length() - suffix);
			if (!removed.isEmpty()) {
				recorder.recordDelete("UiLayout.java", prefix, removed);
			}
			if (!inserted.isEmpty()) {
				recorder.recordInsert("UiLayout.java", prefix, inserted);
			}
		}
	}

	/**
	 * Generates clean, tab-indented, compilable Java source using {@link compactui.CompactUi}.
	 */
	public String generateJavaSource() {
		WidgetDef winDef = null;
		for (WidgetDef w : widgets) {
			if (w.type == WidgetType.WINDOW) {
				winDef = w;
				break;
			}
		}
		String winTitle = winDef != null ? winDef.label : "COMPACTUI APP";
		int winW = winDef != null ? winDef.w : 336;
		int winH = winDef != null ? winDef.h : 224;
		int originX = winDef != null ? winDef.x : 0;
		int originY = winDef != null ? winDef.y : 0;

		StringBuilder sb = new StringBuilder();
		sb.append("package project;\n\n");
		sb.append("import compactui.CompactUi;\n");
		sb.append("import studio.StudioContext;\n");
		sb.append("import java.awt.Color;\n");
		sb.append("import java.util.List;\n");
		sb.append("import java.util.function.BiConsumer;\n\n");
		sb.append("/**\n");
		sb.append(" * Auto-generated by CompactUi Visual UI Builder.\n");
		sb.append(" * Widgets: ").append(widgets.size()).append("\n");
		sb.append(" */\n");
		sb.append("public final class UiLayout {\n\n");
		sb.append("\tpublic static final String WINDOW_TITLE = \"").append(esc(winTitle)).append("\";\n");
		sb.append("\tpublic static final int WINDOW_W = ").append(winW).append(";\n");
		sb.append("\tpublic static final int WINDOW_H = ").append(winH).append(";\n");
		sb.append("\tpublic static final int WIDGET_COUNT = ").append(widgets.size()).append(";\n\n");
		sb.append("\tpublic CompactUi.Window buildWindow(StudioContext ctx, CompactUi.Painter canvasPainter, BiConsumer<String, Object> onControl) {\n");
		sb.append("\t\tCompactUi.Window win = CompactUi.window(WINDOW_TITLE, WINDOW_W, WINDOW_H);\n");

		for (WidgetDef w : widgets) {
			if (w.type == WidgetType.WINDOW) continue;
			int rx = Math.max(4, w.x - originX);
			int ry = Math.max(16, w.y - originY);
			String varName = w.id;
			int rgb = Integer.parseInt(w.colorHex.substring(1), 16);
			String hexLiteral = String.format(Locale.ROOT, "0x%06X", rgb);
			String act = esc(w.action.isEmpty() ? w.id : w.action);

			switch (w.type) {
				case CANVAS -> sb.append("\t\tCompactUi.Canvas ").append(varName)
						.append(" = win.canvas(").append(rx).append(", ").append(ry)
						.append(", ").append(w.w).append(", ").append(w.h)
						.append(", canvasPainter);\n");
				case BUTTON -> sb.append("\t\tCompactUi.Button ").append(varName)
						.append(" = win.button(").append(rx).append(", ").append(ry)
						.append(", ").append(w.w).append(", ").append(w.h)
						.append(", \"").append(esc(w.label)).append("\", () -> onControl.accept(\"")
						.append(act).append("\", Boolean.TRUE));\n");
				case TOGGLE -> sb.append("\t\tCompactUi.Button ").append(varName)
						.append(" = win.toggle(").append(rx).append(", ").append(ry)
						.append(", ").append(w.w).append(", ").append(w.h)
						.append(", \"").append(esc(w.label)).append("\", ").append(w.value >= 0.5)
						.append(", on -> onControl.accept(\"").append(act).append("\", on));\n");
				case SLIDER -> {
					double norm = (w.max > w.min) ? (w.value - w.min) / (w.max - w.min) : 0.5;
					norm = Math.max(0.0, Math.min(1.0, norm));
					sb.append(String.format(Locale.ROOT,
							"\t\tCompactUi.Slider %s = win.slider(%d, %d, %d, %d, %.3f, v -> onControl.accept(\"%s\", %.3f + v * %.3f));\n",
							varName, rx, ry, w.w, w.h, norm, act, w.min, (w.max - w.min)));
				}
				case READOUT -> sb.append("\t\tCompactUi.Readout ").append(varName)
						.append(" = win.readout(").append(rx).append(", ").append(ry)
						.append(", ").append(w.w).append(", ").append(w.h)
						.append(", \"").append(esc(w.label)).append("\").color(new Color(")
						.append(hexLiteral).append("));\n");
				case LABEL -> sb.append("\t\tCompactUi.Label ").append(varName)
						.append(" = win.label(").append(rx).append(", ").append(ry)
						.append(", ").append(w.w).append(", \"").append(esc(w.label))
						.append("\").color(new Color(").append(hexLiteral).append("));\n");
				case TREEVIEW -> sb.append("\t\tCompactUi.TreeView<String> ").append(varName)
						.append(" = win.tree(").append(rx).append(", ").append(ry)
						.append(", ").append(w.w).append(", ").append(w.h)
						.append(", n -> onControl.accept(\"").append(act).append("\", n.value));\n")
						.append("\t\t").append(varName)
						.append(".items(List.of(\"").append(esc(w.label)).append("\"), List.of(\"")
						.append(esc(w.id)).append("\"));\n");
				default -> { }
			}
		}

		sb.append("\t\treturn win;\n");
		sb.append("\t}\n");
		sb.append("}\n");
		return sb.toString();
	}

	private static String esc(String s) {
		return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ");
	}
}
