package project;

import compactui.CompactUi;
import java.util.function.BiConsumer;

/**
 * Declarative CompactUi layout for the CompactRack Lo-Fi Groovebox transport strip.
 * The full multi-panel rack is built by {@link GrooveboxApp#createView()}.
 */
public final class UiLayout {
	public static final String WINDOW_TITLE = "COMPACTRACK LO-FI GROOVEBOX";
	public static final int WINDOW_WIDTH = 548;
	public static final int WINDOW_HEIGHT = 304;
	public static final int WIDGET_COUNT = 6;

	private UiLayout() {}

	public static CompactUi.Window build(BiConsumer<String, Object> onControl) {
		CompactUi.Window win = CompactUi.window(WINDOW_TITLE, WINDOW_WIDTH, WINDOW_HEIGHT);
		CompactUi.Button btn_play = win.button(8, 24, 40, 16, "PLAY", () -> onControl.accept("play", Boolean.TRUE));
		CompactUi.Button btn_stop = win.button(52, 24, 40, 16, "STOP", () -> onControl.accept("stop", Boolean.TRUE));
		CompactUi.Slider sld_bpm = win.slider(100, 26, 90, 12, 0.314, v -> onControl.accept("bpm", 60.0 + v * 70.0));
		CompactUi.Slider sld_warmth = win.slider(198, 26, 90, 12, 0.550, v -> onControl.accept("warmth", v));
		CompactUi.Slider sld_space = win.slider(296, 26, 90, 12, 0.350, v -> onControl.accept("space", v));
		CompactUi.Slider sld_volume = win.slider(394, 26, 90, 12, 0.800, v -> onControl.accept("volume", v));
		return win;
	}
}
