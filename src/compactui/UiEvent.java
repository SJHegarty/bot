package compactui;

/**
 * Platform-agnostic input event delivered to {@link UiNode}s.
 *
 * <p>Pure Java: no {@code java.awt} or {@code javax.swing} types. A host (Swing, web canvas, ...)
 * translates its native events into these and forwards them to the root node.
 *
 * <p>Pointer coordinates are relative to the node that receives the event; containers translate
 * them before forwarding to children.
 */
public final class UiEvent {
	public enum Type {
		POINTER_DOWN, POINTER_UP, POINTER_MOVE, POINTER_DRAG, POINTER_ENTER, POINTER_EXIT,
		WHEEL,
		KEY_DOWN, KEY_UP, KEY_CHAR,
		FOCUS_GAINED, FOCUS_LOST
	}

	/** Platform-neutral key codes (numeric values match the common desktop/DOM conventions). */
	public static final int KEY_BACKSPACE = 8, KEY_TAB = 9, KEY_ENTER = 10, KEY_ESCAPE = 27, KEY_SPACE = 32;
	public static final int KEY_PAGE_UP = 33, KEY_PAGE_DOWN = 34, KEY_END = 35, KEY_HOME = 36;
	public static final int KEY_LEFT = 37, KEY_UP = 38, KEY_RIGHT = 39, KEY_DOWN = 40, KEY_DELETE = 127;

	public final Type type;
	/** Pointer position, relative to the receiving node. */
	public int x, y;
	/** Pointer button: 1 = primary, 2 = middle, 3 = secondary, 0 = none. */
	public int button;
	public int clickCount;
	/** Wheel deltas in "notches" (positive {@code dy} scrolls down / content up). */
	public double dx, dy;
	/** Raw wheel rotation, same sign convention as {@code dy}. */
	public double wheelDelta;
	public int keyCode;
	public char ch;
	public boolean shift, ctrl, alt, meta;
	private boolean consumed;

	public UiEvent(Type type) { this.type = type; }

	public static UiEvent pointer(Type type, int x, int y, int button, int clickCount) {
		UiEvent e = new UiEvent(type);
		e.x = x; e.y = y; e.button = button; e.clickCount = clickCount;
		return e;
	}

	public static UiEvent wheel(int x, int y, double dx, double dy) {
		UiEvent e = new UiEvent(Type.WHEEL);
		e.x = x; e.y = y; e.dx = dx; e.dy = dy; e.wheelDelta = dy != 0 ? dy : dx;
		return e;
	}

	public static UiEvent key(Type type, int keyCode, char ch) {
		UiEvent e = new UiEvent(type);
		e.keyCode = keyCode; e.ch = ch;
		return e;
	}

	/** Copy with pointer coordinates translated by {@code (dx, dy)}. */
	public UiEvent translated(int dx, int dy) {
		UiEvent e = new UiEvent(type);
		e.x = x - dx; e.y = y - dy;
		e.button = button; e.clickCount = clickCount;
		e.dx = this.dx; e.dy = this.dy; e.wheelDelta = wheelDelta;
		e.keyCode = keyCode; e.ch = ch;
		e.shift = shift; e.ctrl = ctrl; e.alt = alt; e.meta = meta;
		e.consumed = consumed;
		return e;
	}

	public UiEvent modifiers(boolean shift, boolean ctrl, boolean alt, boolean meta) {
		this.shift = shift; this.ctrl = ctrl; this.alt = alt; this.meta = meta;
		return this;
	}

	public boolean isPointer() {
		return type == Type.POINTER_DOWN || type == Type.POINTER_UP || type == Type.POINTER_MOVE
				|| type == Type.POINTER_DRAG || type == Type.POINTER_ENTER || type == Type.POINTER_EXIT;
	}

	public void consume() { consumed = true; }
	public boolean consumed() { return consumed; }

	@Override public String toString() {
		return "UiEvent[" + type + " @" + x + "," + y + (type == Type.WHEEL ? " wheel=" + wheelDelta : "") + "]";
	}
}
