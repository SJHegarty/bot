package compactui;

/**
 * Minimal platform-agnostic 2D drawing and text-measurement surface.
 *
 * <p>Pure Java: no {@code java.awt} or {@code javax.swing} types appear here, so every
 * {@link UiNode} widget written against this interface can be rendered by any host:
 * the desktop {@link SwingUiHost} (over {@code Graphics2D}), or a web {@code <canvas>}
 * adapter that implements the same handful of calls.
 *
 * <p>Colours are plain 32-bit ARGB ints ({@code 0xAARRGGBB}). Text {@code y} coordinates are
 * baselines, matching {@code Graphics.drawString}.
 */
public interface UiSurface {
	/** Fill a rectangle with a solid ARGB colour. */
	void fillRect(int x, int y, int w, int h, int argb);

	/** Outline a rectangle (the {@code w} x {@code h} bounds, like {@code Graphics.drawRect}). */
	void drawRect(int x, int y, int w, int h, int argb);

	/** Draw a one-pixel line between two points. */
	void drawLine(int x1, int y1, int x2, int y2, int argb);

	/** Draw text with its baseline at {@code y}. */
	void drawText(String text, int x, int y, int argb);

	/** Width in pixels of {@code text} in the current font. */
	int measureTextWidth(String text);

	/** Line height in pixels of the current font. */
	int fontHeight();

	/** Ascent in pixels of the current font (distance from baseline to the top of capitals). */
	int fontAscent();

	/** Select a monospace font of {@code size} pixels, bold or plain. */
	void setFont(int size, boolean bold);

	/** Restrict drawing to the given rectangle, intersected with the current clip. */
	void setClip(int x, int y, int w, int h);

	/** Remove clipping (back to the surface's full bounds). */
	void clearClip();

	/** Push the current clip (and drawing state) onto the clip stack. */
	void save();

	/** Pop the clip (and drawing state) saved by the matching {@link #save()}. */
	void restore();

	/** Shift the origin for subsequent drawing. */
	void translate(int dx, int dy);

	/**
	 * Blit a packed ARGB pixel buffer ({@code srcW * srcH} entries, row-major) into the
	 * destination rectangle {@code (x, y, w, h)}, scaling if the sizes differ.
	 */
	void drawPixels(int[] argb, int srcW, int srcH, int x, int y, int w, int h);
}
