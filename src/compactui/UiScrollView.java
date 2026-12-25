package compactui;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure CompactUi scroll container: custom horizontal + vertical scrollbars in the CompactUi style,
 * mouse-wheel scrolling, thumb dragging, track-click page jumps, hover highlight, content size
 * queries and {@link #syncScrollWith(UiScrollView)} for synchronized two-pane diffs.
 *
 * <p>Pure Java on top of {@link UiSurface} / {@link UiNode}. Content is either a child {@link UiNode}
 * or supplied by a host (for example a Swing component bridged by {@link SwingUiHost}); in the
 * latter case the host reads {@link #scrollX()} / {@link #scrollY()} and positions its content.
 */
public class UiScrollView extends UiNode {
	public enum Policy { AS_NEEDED, NEVER, ALWAYS }

	public static final int BAR = 9;
	static final int MIN_THUMB = 14;

	// CompactUi palette as ARGB ints (mirrors CompactUi.LCD_BG, BG_LO, THUMB, THUMB_DK, EDGE_HI, EDGE_LO, ACCENT).
	public static final int C_VIEW_BG = 0xFF050806, C_TRACK = 0xFF1B1E24, C_THUMB = 0xFFA7AFB9, C_THUMB_DK = 0xFF4C535D;
	public static final int C_EDGE_HI = 0xFF626B7A, C_EDGE_LO = 0xFF0D0F13, C_ACCENT = 0xFFF2C230, C_THUMB_HOVER = 0xFFC9D0D8;

	int contentW, contentH;
	int scrollX, scrollY;
	Policy hPolicy = Policy.AS_NEEDED, vPolicy = Policy.AS_NEEDED;
	int unitX = 16, unitY = 16;
	int viewBg = C_VIEW_BG;

	boolean vHover, hHover, vDrag, hDrag;
	int dragGrab;
	final List<UiScrollView> synced = new ArrayList<>();
	final List<Runnable> scrollListeners = new ArrayList<>();
	boolean syncing;

	public UiScrollView() {}

	public UiScrollView content(UiNode node) {
		add(node);
		setContentSize(node.preferredWidth(), node.preferredHeight());
		return this;
	}

	public void setContentSize(int cw, int ch) {
		contentW = Math.max(0, cw);
		contentH = Math.max(0, ch);
		clampScroll();
	}

	public int contentWidth() { return contentW; }
	public int contentHeight() { return contentH; }
	public int scrollX() { return scrollX; }
	public int scrollY() { return scrollY; }

	public UiScrollView policies(Policy horizontal, Policy vertical) { hPolicy = horizontal; vPolicy = vertical; clampScroll(); invalidate(); return this; }
	public UiScrollView horizontalPolicy(Policy p) { hPolicy = p; clampScroll(); invalidate(); return this; }
	public UiScrollView verticalPolicy(Policy p) { vPolicy = p; clampScroll(); invalidate(); return this; }
	public Policy horizontalPolicy() { return hPolicy; }
	public Policy verticalPolicy() { return vPolicy; }
	public UiScrollView unitIncrement(int horizontal, int vertical) { unitX = Math.max(1, horizontal); unitY = Math.max(1, vertical); return this; }
	public UiScrollView viewBackground(int argb) { viewBg = argb; return this; }

	public boolean verticalBarVisible() {
		if (vPolicy == Policy.NEVER) return false;
		if (vPolicy == Policy.ALWAYS) return true;
		if (contentH > h) return true;
		// A horizontal bar eats BAR pixels of height, which can make vertical scrolling necessary.
		return needsHBar(w) && contentH > h - BAR;
	}

	private boolean needsHBar(int vw) { return hPolicy == Policy.ALWAYS || (hPolicy == Policy.AS_NEEDED && contentW > vw); }

	public boolean horizontalBarVisible() {
		if (hPolicy == Policy.NEVER) return false;
		if (hPolicy == Policy.ALWAYS) return true;
		int vw = w - (verticalBarVisible() ? BAR : 0);
		return contentW > vw;
	}

	/** Width of the visible content viewport (excluding the vertical scrollbar). */
	public int viewportWidth() { return Math.max(0, w - (verticalBarVisible() ? BAR : 0)); }
	/** Height of the visible content viewport (excluding the horizontal scrollbar). */
	public int viewportHeight() { return Math.max(0, h - (horizontalBarVisible() ? BAR : 0)); }
	public int maxScrollX() { return Math.max(0, contentW - viewportWidth()); }
	public int maxScrollY() { return Math.max(0, contentH - viewportHeight()); }

	void clampScroll() {
		scrollX = Math.max(0, Math.min(scrollX, maxScrollX()));
		scrollY = Math.max(0, Math.min(scrollY, maxScrollY()));
	}

	@Override public void layout(int x, int y, int w, int h) {
		super.layout(x, y, w, h);
		clampScroll();
		layoutContent();
	}

	void layoutContent() {
		for (UiNode c : children) c.layout(-scrollX, -scrollY, Math.max(contentW, viewportWidth()), Math.max(contentH, viewportHeight()));
	}

	/** Scroll to an absolute content offset, clamped to the scrollable range. */
	public void scrollTo(int sx, int sy) {
		int ox = scrollX, oy = scrollY;
		scrollX = sx; scrollY = sy;
		clampScroll();
		if (ox != scrollX || oy != scrollY) scrolled();
	}

	public void scrollBy(int dx, int dy) { scrollTo(scrollX + dx, scrollY + dy); }

	/** Scroll the minimum amount so the content rectangle is visible. */
	public void scrollRectToVisible(int rx, int ry, int rw, int rh) {
		int sx = scrollX, sy = scrollY;
		if (rx < sx) sx = rx; else if (rx + rw > sx + viewportWidth()) sx = rx + rw - viewportWidth();
		if (ry < sy) sy = ry; else if (ry + rh > sy + viewportHeight()) sy = ry + rh - viewportHeight();
		scrollTo(sx, sy);
	}

	void scrolled() {
		layoutContent();
		invalidate();
		for (Runnable r : scrollListeners) r.run();
		if (syncing) return;
		syncing = true;
		try {
			for (UiScrollView o : synced) o.syncFrom(this);
		} finally { syncing = false; }
	}

	void syncFrom(UiScrollView src) {
		int ox = scrollX, oy = scrollY;
		scrollX = src.scrollX; scrollY = src.scrollY;
		clampScroll();
		if (ox != scrollX || oy != scrollY) {
			layoutContent();
			invalidate();
			for (Runnable r : scrollListeners) r.run();
		}
		for (UiScrollView o : synced) if (o != src && !o.syncing) { o.syncing = true; try { o.syncFrom(this); } finally { o.syncing = false; } }
	}

	/** Keep this view and {@code other} scrolled to the same offsets (both directions). */
	public void syncScrollWith(UiScrollView other) {
		if (other == null || other == this) return;
		if (!synced.contains(other)) synced.add(other);
		if (!other.synced.contains(this)) other.synced.add(this);
	}

	public void onScroll(Runnable r) { if (r != null) scrollListeners.add(r); }

	// ---- scrollbar geometry (local coordinates) ----
	/** Vertical track: {x, y, w, h}. */
	public int[] verticalTrack() { return new int[]{w - BAR, 0, BAR, viewportHeight()}; }
	/** Horizontal track: {x, y, w, h}. */
	public int[] horizontalTrack() { return new int[]{0, h - BAR, viewportWidth(), BAR}; }

	static int thumbLen(int trackLen, int viewport, int content) {
		if (content <= 0) return trackLen;
		return Math.max(MIN_THUMB, Math.min(trackLen, (int) Math.round((double) trackLen * viewport / content)));
	}

	/** Vertical thumb: {x, y, w, h}; empty when the vertical bar is hidden. */
	public int[] verticalThumb() {
		if (!verticalBarVisible()) return new int[]{0, 0, 0, 0};
		int[] t = verticalTrack();
		int len = thumbLen(t[3], viewportHeight(), contentH);
		int max = maxScrollY();
		int pos = max == 0 ? 0 : (int) Math.round((double) (t[3] - len) * scrollY / max);
		return new int[]{t[0], t[1] + pos, BAR, len};
	}

	/** Horizontal thumb: {x, y, w, h}; empty when the horizontal bar is hidden. */
	public int[] horizontalThumb() {
		if (!horizontalBarVisible()) return new int[]{0, 0, 0, 0};
		int[] t = horizontalTrack();
		int len = thumbLen(t[2], viewportWidth(), contentW);
		int max = maxScrollX();
		int pos = max == 0 ? 0 : (int) Math.round((double) (t[2] - len) * scrollX / max);
		return new int[]{t[0] + pos, t[1], len, BAR};
	}

	static boolean in(int[] r, int px, int py) { return r[2] > 0 && r[3] > 0 && px >= r[0] && py >= r[1] && px < r[0] + r[2] && py < r[1] + r[3]; }

	public boolean overVerticalBar(int px, int py) { return verticalBarVisible() && in(verticalTrack(), px, py); }
	public boolean overHorizontalBar(int px, int py) { return horizontalBarVisible() && in(horizontalTrack(), px, py); }

	@Override public boolean onEvent(UiEvent e) {
		switch (e.type) {
			case WHEEL -> {
				double dx = e.dx, dy = e.dy;
				if (e.shift && dx == 0) { dx = dy; dy = 0; }
				int stepY = (int) Math.round(dy * unitY * 3);
				int stepX = (int) Math.round(dx * unitX * 3);
				if (dy != 0 && maxScrollY() == 0 && maxScrollX() > 0 && dx == 0) { stepX = (int) Math.round(dy * unitX * 3); stepY = 0; }
				int ox = scrollX, oy = scrollY;
				scrollBy(stepX, stepY);
				if (ox != scrollX || oy != scrollY) { e.consume(); return true; }
				return false;
			}
			case POINTER_MOVE -> {
				boolean vh = in(verticalThumb(), e.x, e.y), hh = in(horizontalThumb(), e.x, e.y);
				if (vh != vHover || hh != hHover) { vHover = vh; hHover = hh; invalidate(); }
				return overVerticalBar(e.x, e.y) || overHorizontalBar(e.x, e.y);
			}
			case POINTER_EXIT -> {
				if (vHover || hHover) { vHover = hHover = false; invalidate(); }
				return false;
			}
			case POINTER_DOWN -> {
				if (overVerticalBar(e.x, e.y)) {
					int[] th = verticalThumb();
					if (in(th, e.x, e.y)) { vDrag = true; dragGrab = e.y - th[1]; }
					else pageVertical(e.y < th[1] ? -1 : 1);
					vHover = true;
					invalidate();
					e.consume();
					return true;
				}
				if (overHorizontalBar(e.x, e.y)) {
					int[] th = horizontalThumb();
					if (in(th, e.x, e.y)) { hDrag = true; dragGrab = e.x - th[0]; }
					else pageHorizontal(e.x < th[0] ? -1 : 1);
					hHover = true;
					invalidate();
					e.consume();
					return true;
				}
				return false;
			}
			case POINTER_DRAG -> {
				if (vDrag) {
					int[] t = verticalTrack(), th = verticalThumb();
					int span = t[3] - th[3];
					int pos = e.y - dragGrab - t[1];
					scrollTo(scrollX, span <= 0 ? 0 : (int) Math.round((double) pos * maxScrollY() / span));
					return true;
				}
				if (hDrag) {
					int[] t = horizontalTrack(), th = horizontalThumb();
					int span = t[2] - th[2];
					int pos = e.x - dragGrab - t[0];
					scrollTo(span <= 0 ? 0 : (int) Math.round((double) pos * maxScrollX() / span), scrollY);
					return true;
				}
				return false;
			}
			case POINTER_UP -> {
				if (vDrag || hDrag) { vDrag = hDrag = false; invalidate(); return true; }
				return false;
			}
			default -> { return false; }
		}
	}

	public void pageVertical(int dir) { scrollBy(0, dir * Math.max(unitY, viewportHeight() - unitY)); }
	public void pageHorizontal(int dir) { scrollBy(dir * Math.max(unitX, viewportWidth() - unitX), 0); }
	public boolean draggingThumb() { return vDrag || hDrag; }

	@Override public void paint(UiSurface s) {
		s.save();
		s.setClip(0, 0, viewportWidth(), viewportHeight());
		s.fillRect(0, 0, viewportWidth(), viewportHeight(), viewBg);
		paintChildren(s);
		s.restore();
		paintScrollbars(s);
	}

	/** Paint only the scrollbars (used when a host paints the content itself). */
	public void paintScrollbars(UiSurface s) {
		if (verticalBarVisible()) {
			int[] t = verticalTrack();
			s.fillRect(t[0], t[1], t[2], t[3], C_TRACK);
			paintThumb(s, verticalThumb(), true, vHover || vDrag);
		}
		if (horizontalBarVisible()) {
			int[] t = horizontalTrack();
			s.fillRect(t[0], t[1], t[2], t[3], C_TRACK);
			paintThumb(s, horizontalThumb(), false, hHover || hDrag);
		}
		if (verticalBarVisible() && horizontalBarVisible()) s.fillRect(w - BAR, h - BAR, BAR, BAR, C_TRACK);
	}

	static void paintThumb(UiSurface s, int[] r, boolean vertical, boolean hot) {
		if (r[2] <= 0 || r[3] <= 0) return;
		int x = r[0], y = r[1], w = r[2], h = r[3];
		s.fillRect(x + 1, y + 1, w - 2, h - 2, hot ? C_THUMB_HOVER : C_THUMB_DK);
		if (!hot) {
			// subtle two-tone body like the CompactUi slider thumb
			if (vertical) s.fillRect(x + 1, y + 1, Math.max(1, (w - 2) / 2), h - 2, C_THUMB);
			else s.fillRect(x + 1, y + 1, w - 2, Math.max(1, (h - 2) / 2), C_THUMB);
		}
		bevel(s, x, y, w, h, false);
		s.fillRect(vertical ? x + 3 : x + w / 2, vertical ? y + h / 2 : y + 2, vertical ? Math.max(1, w - 6) : 1, vertical ? 1 : Math.max(1, h - 4), C_TRACK);
	}

	/** CompactUi raised/sunken 1px bevel. */
	public static void bevel(UiSurface s, int x, int y, int w, int h, boolean sunken) {
		s.drawLine(x, y, x + w - 1, y, sunken ? C_EDGE_LO : C_EDGE_HI);
		s.drawLine(x, y, x, y + h - 1, sunken ? C_EDGE_LO : C_EDGE_HI);
		s.drawLine(x, y + h - 1, x + w - 1, y + h - 1, sunken ? C_EDGE_HI : C_EDGE_LO);
		s.drawLine(x + w - 1, y, x + w - 1, y + h - 1, sunken ? C_EDGE_HI : C_EDGE_LO);
	}
}
