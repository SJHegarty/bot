package project;

import compactui.CompactUi;
import java.util.function.BiConsumer;

/** Declarative CompactUi layout for the Perspective Actor Compositor. */
public final class UiLayout {
	public static final String WINDOW_TITLE = "PERSPECTIVE ACTOR COMPOSITOR";
	public static final int WINDOW_WIDTH = 1280;
	public static final int WINDOW_HEIGHT = 720;
	public static final int WIDGET_COUNT = 3;

	private UiLayout() {}

	public static CompactUi.Window build(BiConsumer<String, Object> onControl) {
		CompactUi.Window w = CompactUi.window(WINDOW_TITLE, WINDOW_WIDTH, WINDOW_HEIGHT);
		w.button(8, 8, 100, 22, "Next actor", () -> onControl.accept("nextActor", null));
		w.button(114, 8, 70, 22, "Reset", () -> onControl.accept("reset", null));
		w.button(190, 8, 110, 22, "GI mode", () -> onControl.accept("cycleGi", null));
		return w;
	}
}
