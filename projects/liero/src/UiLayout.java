package project;

import compactui.CompactUi;
import studio.StudioContext;
import java.awt.Color;
import java.util.function.BiConsumer;

/**
 * CompactUi layout for Liero 1.33 Mockup.
 */
public final class UiLayout {

	public static final String WINDOW_TITLE = "LIERO ARENA 1.33";
	public static final int WINDOW_W = 336;
	public static final int WINDOW_H = 232;
	public static final int WIDGET_COUNT = 8;

	public CompactUi.Window buildWindow(StudioContext ctx, CompactUi.Painter canvasPainter, BiConsumer<String, Object> onControl) {
		CompactUi.Window win = CompactUi.window(WINDOW_TITLE, WINDOW_W, WINDOW_H);
		CompactUi.Canvas arena_view = win.canvas(8, 16, 320, 168, canvasPainter);
		CompactUi.Readout hud_p1 = win.readout(8, 184, 80, 16, "P1 100%").color(new Color(0x21E65F));
		CompactUi.Readout hud_p2 = win.readout(96, 184, 80, 16, "P2 100%").color(new Color(0xF2C230));
		CompactUi.Button tog_ai = win.toggle(184, 184, 64, 16, "AI P1", true, on -> onControl.accept("toggleAi", on));
		CompactUi.Button btn_reset = win.button(256, 184, 72, 16, "RESET", () -> onControl.accept("resetRound", Boolean.TRUE));
		CompactUi.Slider sld_grav = win.slider(8, 208, 144, 16, 0.444, v -> onControl.accept("setGravity", 0.200 + v * 1.800));
		CompactUi.Label lbl_weap = win.label(160, 208, 168, "BAZOOKA / ROPE").color(new Color(0x8A94A0));
		return win;
	}
}
