package project;

import compactui.CompactUi;
import java.util.function.BiConsumer;

/**
 * Declarative CompactUi layout for CompactAmp Media Player.
 */
public final class UiLayout {
	public static final String WINDOW_TITLE = "COMPACTAMP 2.91";
	public static final int WINDOW_WIDTH = 540;
	public static final int WINDOW_HEIGHT = 270;
	public static final int WIDGET_COUNT = 13;

	private UiLayout() {}

	public static CompactUi.Window build(BiConsumer<String, Object> onControl) {
		CompactUi.Window win = CompactUi.window(WINDOW_TITLE, WINDOW_WIDTH, WINDOW_HEIGHT);
		CompactUi.Readout lcd_time = win.readout(8, 24, 72, 24, "00:00");
		CompactUi.Readout lcd_track = win.readout(88, 24, 240, 24, "01. NEON PULSE - CHIPWAVE");
		CompactUi.Slider sld_seek = win.slider(8, 168, 184, 16, 0.000, v -> onControl.accept("seek", 0.000 + v * 1.000));
		CompactUi.Slider sld_vol = win.slider(200, 168, 64, 16, 0.800, v -> onControl.accept("volume", 0.000 + v * 1.000));
		CompactUi.Slider sld_bal = win.slider(272, 168, 56, 16, 0.500, v -> onControl.accept("balance", -1.000 + v * 2.000));
		CompactUi.Button btn_prev = win.button(8, 192, 40, 16, "PREV", () -> onControl.accept("prev", Boolean.TRUE));
		CompactUi.Button btn_play = win.button(52, 192, 40, 16, "PLAY", () -> onControl.accept("play", Boolean.TRUE));
		CompactUi.Button btn_pause = win.button(96, 192, 44, 16, "PAUSE", () -> onControl.accept("pause", Boolean.TRUE));
		CompactUi.Button btn_stop = win.button(144, 192, 40, 16, "STOP", () -> onControl.accept("stop", Boolean.TRUE));
		CompactUi.Button btn_next = win.button(188, 192, 40, 16, "NEXT", () -> onControl.accept("next", Boolean.TRUE));
		CompactUi.Button tog_mode = win.toggle(236, 192, 30, 16, "VIS", true, on -> onControl.accept("mode", on));
		CompactUi.Button tog_eq = win.toggle(270, 192, 26, 16, "EQ", true, on -> onControl.accept("eqPanel", on));
		CompactUi.Button tog_pl = win.toggle(300, 192, 26, 16, "PL", true, on -> onControl.accept("plPanel", on));
		return win;
	}
}
