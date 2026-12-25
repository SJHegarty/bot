package project;

import compactui.CompactUi;
import java.util.function.BiConsumer;

/**
 * Declarative CompactUi layout for Liero 1⅓ (decompiled from Liero 1.33).
 */
public final class UiLayout {
	public static final String WINDOW_TITLE = "LIERO 1⅓";
	public static final int WINDOW_WIDTH = 320;
	public static final int WINDOW_HEIGHT = 200;
	public static final int WIDGET_COUNT = 0;

	private UiLayout() {}

	public static CompactUi.Window build(BiConsumer<String, Object> onControl) {
		return CompactUi.window(WINDOW_TITLE, WINDOW_WIDTH, WINDOW_HEIGHT);
	}
}
