package compactui;

import javax.swing.JComponent;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Thin desktop adapter: implements {@link UiSurface} over {@code Graphics2D} and hosts any
 * {@link UiNode} tree inside one lightweight {@link JComponent}, forwarding paint and
 * mouse / wheel / key / focus events as {@link UiEvent}s.
 *
 * <p>A web adapter would implement the same {@link UiSurface} over a {@code <canvas>} 2D context and
 * translate DOM pointer/wheel/keyboard events into {@link UiEvent}s in about the same amount of code.
 */
@SuppressWarnings({"serial", "this-escape"})
public class SwingUiHost extends JComponent {
	protected UiNode root;
	UiNode pointerCapture;

	public SwingUiHost(UiNode root) {
		this.root = root;
		setFocusable(true);
		setOpaque(false);
		if (root != null) root.onRepaintRequest(this::repaint);
		MouseAdapter mouse = new MouseAdapter() {
			@Override public void mousePressed(MouseEvent e) { requestFocusInWindow(); pointerCapture = null; dispatch(pointer(UiEvent.Type.POINTER_DOWN, e)); }
			@Override public void mouseReleased(MouseEvent e) { dispatch(pointer(UiEvent.Type.POINTER_UP, e)); pointerCapture = null; }
			@Override public void mouseDragged(MouseEvent e) { dispatch(pointer(UiEvent.Type.POINTER_DRAG, e)); }
			@Override public void mouseMoved(MouseEvent e) { dispatch(pointer(UiEvent.Type.POINTER_MOVE, e)); }
			@Override public void mouseExited(MouseEvent e) { dispatch(pointer(UiEvent.Type.POINTER_EXIT, e)); }
		};
		addMouseListener(mouse);
		addMouseMotionListener(mouse);
		addMouseWheelListener(this::wheel);
		addKeyListener(new KeyAdapter() {
			@Override public void keyPressed(KeyEvent e) { key(UiEvent.Type.KEY_DOWN, e); }
			@Override public void keyReleased(KeyEvent e) { key(UiEvent.Type.KEY_UP, e); }
			@Override public void keyTyped(KeyEvent e) { key(UiEvent.Type.KEY_CHAR, e); }
		});
		addFocusListener(new FocusAdapter() {
			@Override public void focusGained(FocusEvent e) { if (root != null) root.dispatch(new UiEvent(UiEvent.Type.FOCUS_GAINED)); }
			@Override public void focusLost(FocusEvent e) { if (root != null) root.dispatch(new UiEvent(UiEvent.Type.FOCUS_LOST)); }
		});
	}

	public UiNode root() { return root; }

	public void root(UiNode node) {
		root = node;
		if (root != null) root.onRepaintRequest(this::repaint);
		revalidate();
		repaint();
	}

	static int button(MouseEvent e) {
		return switch (e.getButton()) { case MouseEvent.BUTTON1 -> 1; case MouseEvent.BUTTON2 -> 2; case MouseEvent.BUTTON3 -> 3; default -> 0; };
	}

	UiEvent pointer(UiEvent.Type t, MouseEvent e) {
		return UiEvent.pointer(t, e.getX(), e.getY(), button(e), e.getClickCount()).modifiers(e.isShiftDown(), e.isControlDown(), e.isAltDown(), e.isMetaDown());
	}

	/** Forward an event to the root node, keeping pointer capture during a drag. */
	protected boolean dispatch(UiEvent ev) {
		if (root == null) return false;
		root.layout(0, 0, getWidth(), getHeight());
		boolean handled;
		if (pointerCapture != null && (ev.type == UiEvent.Type.POINTER_DRAG || ev.type == UiEvent.Type.POINTER_UP)) {
			handled = pointerCapture.onEvent(ev.translated(captureX, captureY));
		} else {
			pointerCapture = null;
			handled = root.dispatch(ev);
			// Implicit capture: the deepest node under the pointer keeps receiving the drag/release.
			if (ev.type == UiEvent.Type.POINTER_DOWN) {
				UiNode n = root, deepest = root;
				int ox = 0, oy = 0;
				while ((n = n.childAt(ev.x - ox, ev.y - oy)) != null) { deepest = n; ox += n.x; oy += n.y; }
				pointerCapture = deepest;
				captureX = ox; captureY = oy;
			}
		}
		if (ev.consumed()) handled = true;
		repaint();
		return handled;
	}

	int captureX, captureY;

	/** Route subsequent drag/release events to {@code node} regardless of pointer position. */
	public void capturePointer(UiNode node, int originX, int originY) { pointerCapture = node; captureX = originX; captureY = originY; }

	void wheel(MouseWheelEvent e) {
		double rot = e.getPreciseWheelRotation();
		UiEvent ev = e.isShiftDown() ? UiEvent.wheel(e.getX(), e.getY(), rot, 0) : UiEvent.wheel(e.getX(), e.getY(), 0, rot);
		ev.modifiers(e.isShiftDown(), e.isControlDown(), e.isAltDown(), e.isMetaDown());
		if (dispatch(ev)) e.consume();
		else getParent().dispatchEvent(e);
	}

	void key(UiEvent.Type t, KeyEvent e) {
		UiEvent ev = UiEvent.key(t, e.getKeyCode(), e.getKeyChar()).modifiers(e.isShiftDown(), e.isControlDown(), e.isAltDown(), e.isMetaDown());
		if (dispatch(ev)) e.consume();
	}

	@Override protected void paintComponent(Graphics g0) {
		if (root == null) return;
		Graphics2D g = (Graphics2D) g0.create();
		try {
			root.layout(0, 0, getWidth(), getHeight());
			root.paint(new SwingUiSurface(g));
		} finally { g.dispose(); }
	}

	/** {@link UiSurface} implementation over a {@link Graphics2D}. */
	public static final class SwingUiSurface implements UiSurface {
		final Graphics2D g;
		final Shape baseClip;
		final Deque<Graphics2D> stack = new ArrayDeque<>();
		FontMetrics fm;

		public SwingUiSurface(Graphics2D g) {
			this.g = g;
			this.baseClip = g.getClip();
			g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
			setFont(10, false);
		}

		static Color col(int argb) { return new Color(argb, true); }

		@Override public void fillRect(int x, int y, int w, int h, int argb) { g.setColor(col(argb)); g.fillRect(x, y, w, h); }
		@Override public void drawRect(int x, int y, int w, int h, int argb) { g.setColor(col(argb)); g.drawRect(x, y, w - 1, h - 1); }
		@Override public void drawLine(int x1, int y1, int x2, int y2, int argb) { g.setColor(col(argb)); g.setStroke(new BasicStroke(1f)); g.drawLine(x1, y1, x2, y2); }
		@Override public void drawText(String text, int x, int y, int argb) { g.setColor(col(argb)); g.drawString(text, x, y); }
		@Override public int measureTextWidth(String text) { return fm.stringWidth(text); }
		@Override public int fontHeight() { return fm.getHeight(); }
		@Override public int fontAscent() { return fm.getAscent(); }
		@Override public void setFont(int size, boolean bold) {
			g.setFont(new Font(Font.MONOSPACED, bold ? Font.BOLD : Font.PLAIN, size));
			fm = g.getFontMetrics();
		}
		@Override public void setClip(int x, int y, int w, int h) { g.clipRect(x, y, w, h); }
		@Override public void clearClip() { g.setClip(baseClip); }
		@Override public void save() { stack.push((Graphics2D) g.create()); }
		@Override public void restore() {
			Graphics2D prev = stack.poll();
			if (prev == null) return;
			g.setClip(prev.getClip());
			g.setTransform(prev.getTransform());
			g.setFont(prev.getFont());
			fm = g.getFontMetrics();
			prev.dispose();
		}
		@Override public void translate(int dx, int dy) { g.translate(dx, dy); }
		@Override public void drawPixels(int[] argb, int srcW, int srcH, int x, int y, int w, int h) {
			if (argb == null || srcW <= 0 || srcH <= 0) return;
			BufferedImage img = new BufferedImage(srcW, srcH, BufferedImage.TYPE_INT_ARGB);
			img.setRGB(0, 0, srcW, srcH, argb, 0, srcW);
			g.drawImage(img, x, y, w, h, null);
		}
		public Graphics2D graphics() { return g; }
		public Rectangle clipBounds() { return g.getClipBounds(); }
	}
}
