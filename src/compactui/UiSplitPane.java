package compactui;

/**
 * Pure CompactUi split container: two panes separated by a crisp draggable divider, horizontal
 * (side by side) or vertical (stacked), with minimum pane sizes, hover/drag highlight and ratio
 * persistence across resizes.
 *
 * <p>Pure Java on top of {@link UiSurface} / {@link UiNode}. Hosts that embed Swing components
 * (see {@link SwingUiHost}) use the same geometry through {@link CompactUi.SplitPane}.
 */
public class UiSplitPane extends UiNode {
	public enum Orientation { HORIZONTAL, VERTICAL }

	public static final int C_BG = 0xFF2E333C, C_BG_LO = 0xFF1B1E24, C_EDGE_HI = 0xFF626B7A, C_EDGE_LO = 0xFF0D0F13;
	public static final int C_GRIP = 0xFF8A94A0, C_HOT = 0xFFF2C230;

	Orientation orientation;
	int dividerSize = 6;
	double ratio = 0.5;
	/** Fixed pixel location of the divider, or -1 when the divider follows {@link #ratio}. */
	int fixedLocation = -1;
	int minFirst = 24, minSecond = 24;
	boolean hover, drag;
	Runnable onDividerMoved;

	public UiSplitPane(Orientation orientation) { this.orientation = orientation; }

	public UiSplitPane panes(UiNode first, UiNode second) {
		children.clear();
		if (first != null) add(first);
		if (second != null) add(second);
		return this;
	}

	public Orientation orientation() { return orientation; }
	public boolean horizontal() { return orientation == Orientation.HORIZONTAL; }
	public UiSplitPane dividerSize(int px) { dividerSize = Math.max(1, px); relayout(); return this; }
	public int dividerSize() { return dividerSize; }
	public UiSplitPane minSizes(int first, int second) { minFirst = Math.max(0, first); minSecond = Math.max(0, second); relayout(); return this; }
	public int minFirst() { return minFirst; }
	public int minSecond() { return minSecond; }
	public double ratio() { return ratio; }
	public boolean hovering() { return hover; }
	public boolean dragging() { return drag; }
	public void onDividerMoved(Runnable r) { onDividerMoved = r; }

	int total() { return Math.max(0, (horizontal() ? w : h) - dividerSize); }

	/** Current divider position in pixels from the left/top edge. */
	public int dividerLocation() {
		int t = total();
		int loc = fixedLocation >= 0 ? fixedLocation : (int) Math.round(ratio * t);
		return clampLocation(loc);
	}

	int clampLocation(int loc) {
		int t = total();
		int lo = Math.min(minFirst, t), hi = Math.max(lo, t - minSecond);
		return Math.max(lo, Math.min(loc, hi));
	}

	/** Place the divider at a pixel offset; the offset is kept on resize until a ratio is set. */
	public void dividerLocation(int px) {
		fixedLocation = Math.max(0, px);
		relayout();
		moved();
	}

	/** Place the divider proportionally (0..1); the ratio is kept on resize. */
	public void dividerRatio(double r) {
		ratio = Math.max(0, Math.min(1, r));
		fixedLocation = -1;
		relayout();
		moved();
	}

	void moved() { if (onDividerMoved != null) onDividerMoved.run(); }

	void relayout() {
		layout(x, y, w, h);
		invalidate();
	}

	/** Bounds of the first pane: {x, y, w, h}, local coordinates. */
	public int[] firstBounds() {
		int d = dividerLocation();
		return horizontal() ? new int[]{0, 0, d, h} : new int[]{0, 0, w, d};
	}

	/** Bounds of the second pane: {x, y, w, h}, local coordinates. */
	public int[] secondBounds() {
		int d = dividerLocation();
		return horizontal() ? new int[]{d + dividerSize, 0, Math.max(0, w - d - dividerSize), h}
				: new int[]{0, d + dividerSize, w, Math.max(0, h - d - dividerSize)};
	}

	/** Bounds of the divider: {x, y, w, h}, local coordinates. */
	public int[] dividerBounds() {
		int d = dividerLocation();
		return horizontal() ? new int[]{d, 0, dividerSize, h} : new int[]{0, d, w, dividerSize};
	}

	@Override public void layout(int x, int y, int w, int h) {
		super.layout(x, y, w, h);
		int[] a = firstBounds(), b = secondBounds();
		if (!children.isEmpty()) children.get(0).layout(a[0], a[1], a[2], a[3]);
		if (children.size() > 1) children.get(1).layout(b[0], b[1], b[2], b[3]);
	}

	boolean overDivider(int px, int py) { return UiScrollView.in(dividerBounds(), px, py); }

	@Override public boolean onEvent(UiEvent e) {
		switch (e.type) {
			case POINTER_MOVE -> {
				boolean hv = overDivider(e.x, e.y);
				if (hv != hover) { hover = hv; invalidate(); }
				return hv;
			}
			case POINTER_EXIT -> {
				if (hover && !drag) { hover = false; invalidate(); }
				return false;
			}
			case POINTER_DOWN -> {
				if (overDivider(e.x, e.y)) { drag = true; hover = true; invalidate(); e.consume(); return true; }
				return false;
			}
			case POINTER_DRAG -> {
				if (!drag) return false;
				int p = horizontal() ? e.x : e.y;
				int loc = clampLocation(p - dividerSize / 2);
				int t = total();
				if (fixedLocation >= 0) fixedLocation = loc;
				ratio = t <= 0 ? ratio : (double) loc / t;
				layout(x, y, w, h);
				invalidate();
				moved();
				return true;
			}
			case POINTER_UP -> {
				if (drag) { drag = false; hover = overDivider(e.x, e.y); invalidate(); return true; }
				return false;
			}
			default -> { return false; }
		}
	}

	@Override public void paint(UiSurface s) {
		paintChildren(s);
		paintDivider(s);
	}

	public void paintDivider(UiSurface s) { paintDivider(s, dividerBounds(), horizontal(), hover || drag); }

	/** Paint a CompactUi divider strip with a centred grip; highlighted while hovered or dragged. */
	public static void paintDivider(UiSurface s, int[] d, boolean horizontal, boolean hot) {
		int x = d[0], y = d[1], w = d[2], h = d[3];
		if (w <= 0 || h <= 0) return;
		s.fillRect(x, y, w, h, hot ? 0xFF3A414C : C_BG);
		if (horizontal) {
			s.drawLine(x, y, x, y + h - 1, C_EDGE_LO);
			s.drawLine(x + w - 1, y, x + w - 1, y + h - 1, C_EDGE_HI);
			int cx = x + w / 2, cy = y + h / 2;
			for (int i = -2; i <= 2; i++) s.fillRect(cx - 1, cy + i * 5, 2, 2, hot ? C_HOT : C_GRIP);
		} else {
			s.drawLine(x, y, x + w - 1, y, C_EDGE_LO);
			s.drawLine(x, y + h - 1, x + w - 1, y + h - 1, C_EDGE_HI);
			int cx = x + w / 2, cy = y + h / 2;
			for (int i = -2; i <= 2; i++) s.fillRect(cx + i * 5, cy - 1, 2, 2, hot ? C_HOT : C_GRIP);
		}
	}
}
