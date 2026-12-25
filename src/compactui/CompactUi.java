package compactui;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.event.*;
import javax.swing.text.*;
import javax.swing.undo.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.*;
import java.util.List;
import java.util.function.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
@SuppressWarnings({"serial", "this-escape"})
public final class CompactUi {
	private CompactUi() {}
	public static final Color BG = c(0x2E333C), BG_HI = c(0x363C46), BG_LO = c(0x1B1E24);
	public static final Color EDGE_HI = c(0x626B7A), EDGE_LO = c(0x0D0F13);
	public static final Color TITLE_TOP = c(0x33558F), TITLE_BOT = c(0x16294E), TITLE_TEXT = c(0xE2ECFF);
	public static final Color TITLE_OFF_TOP = c(0x3C434E), TITLE_OFF_BOT = c(0x262B33);
	public static final Color LCD_BG = c(0x050806), LED = c(0x21E65F), LED_DIM = c(0x0C3318);
	public static final Color TEXT = c(0xCDD6DF), TEXT_DIM = c(0x8A94A0), ACCENT = c(0xF2C230);
	public static final Color THUMB = c(0xA7AFB9), THUMB_DK = c(0x4C535D), FILL = c(0x2F86D6), SEL = c(0x24467A);
	public static final Color INK = c(0x0B0D10);
	static final List<Window> WINDOWS = new ArrayList<>();
	public static Window window(String title, int w, int h) { Window win = new Window(title, w, h); WINDOWS.add(win); return win; }
	public static Color c(int rgb) { return new Color(rgb); }
	public static Font font(int size, boolean bold) { return new Font(Font.MONOSPACED, bold ? Font.BOLD : Font.PLAIN, size); }
	public static void bevel(Graphics2D g, int x, int y, int w, int h, boolean sunken) {
		g.setColor(sunken ? EDGE_LO : EDGE_HI); g.drawLine(x, y, x + w - 1, y); g.drawLine(x, y, x, y + h - 1);
		g.setColor(sunken ? EDGE_HI : EDGE_LO); g.drawLine(x, y + h - 1, x + w - 1, y + h - 1); g.drawLine(x + w - 1, y, x + w - 1, y + h - 1);
	}
	public static Color blend(Color a, Color b, float t) {
		t = Math.max(0, Math.min(1, t));
		return new Color(Math.round(a.getRed() + (b.getRed() - a.getRed()) * t), Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
				Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
	}
	public interface Painter { void paint(Graphics2D g, int w, int h); }
	public static final class Window {
		static final int TITLE_H = 14;
		final Chrome chrome = new Chrome(this);
		final String title;
		final int fullW, fullH;
		boolean shaded, shown;
		int px, py, curH;
		JFrame frame;                                   // created lazily by show(), so windows can be built headless
		final List<Window> followers = new ArrayList<>();
		Window leader;
		Window(String title, int w, int h) { this.title = title; fullW = w; fullH = h; curH = h; chrome.setSize(w, h); installDrag(); }
		public Window show(int x, int y) { setLocation(x, y); frame().setLocation(px, py); frame.setVisible(true); shown = true; return this; }
		JFrame frame() {
			if (frame == null) {
				frame = new JFrame(title);
				frame.setUndecorated(true);
				frame.setResizable(false);
				chrome.setPreferredSize(new Dimension(fullW, curH));
				frame.setContentPane(chrome);
				frame.pack();
				frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
				frame.addWindowFocusListener(new WindowAdapter() {
					public void windowGainedFocus(WindowEvent e) { chrome.repaint(); }
					public void windowLostFocus(WindowEvent e) { chrome.repaint(); }
				});
			}
			return frame;
		}
		public JPanel panel() { return chrome; }
		public int getX() { return px; }
		public int getY() { return py; }
		public int getWidth() { return fullW; }
		public int getHeight() { return curH; }
		public boolean isVisible() { return shown && frame != null && frame.isVisible(); }
		boolean isActive() { return frame == null || frame.isActive(); }
		public void setLocation(int x, int y) {
			int dx = x - px, dy = y - py;
			px = x; py = y;
			if (frame != null) frame.setLocation(x, y);
			if (dx != 0 || dy != 0) moveFollowers(dx, dy);
		}
		public void setVisible(boolean v) {
			if (v && frame == null) { show(px, py); return; }
			if (frame != null) frame.setVisible(v);
			shown = v;
		}
		public void dispose() { if (frame != null) frame.dispose(); shown = false; }
		public void repaint() { chrome.repaint(); for (Component k : chrome.getComponents()) k.repaint(); }
		void setSize(int w, int h) {
			curH = h;
			chrome.setPreferredSize(new Dimension(w, h));
			chrome.setSize(w, h);
			if (frame != null) frame.setSize(w, h);
			chrome.repaint();
		}
		public Window dockBelow(Window other) { attach(other, other.px, other.py + other.curH); return this; }
		public Window dockRight(Window other) { attach(other, other.px + other.fullW, other.py); return this; }
		public Window dockLeft(Window other) { attach(other, other.px - fullW, other.py); return this; }
		void attach(Window other, int x, int y) { setLocation(x, y); detach(); leader = other; other.followers.add(this); }
		void detach() { if (leader != null) leader.followers.remove(this); leader = null; }
		public void toggleShade() { shaded = !shaded; setSize(fullW, shaded ? TITLE_H : fullH); }
		public Button button(int x, int y, int w, int h, String text, Runnable onClick) {
			Button b = new Button(text, false, null); b.action = onClick; return add(b, x, y, w, h);
		}
		public Button toggle(int x, int y, int w, int h, String text, boolean initial, Consumer<Boolean> onToggle) {
			Button b = new Button(text, true, onToggle); b.on = initial; return add(b, x, y, w, h);
		}
		public Label label(int x, int y, int w, String text) { return label(x, y, w, text, SwingConstants.LEFT); }
		public Label label(int x, int y, int w, String text, int align) { return add(new Label(text, align), x, y, w, 9); }
		public Readout readout(int x, int y, int w, int h, String text) { return add(new Readout(text), x, y, w, h); }
		public Slider slider(int x, int y, int w, int h, double value, DoubleConsumer onChange) { return add(new Slider(h > w, value, onChange), x, y, w, h); }
		public Canvas canvas(int x, int y, int w, int h, Painter painter) { return add(new Canvas(painter), x, y, w, h); }
		public TreeView<Integer> list(int x, int y, int w, int h, IntConsumer onSelect) {
			TreeView<Integer> t = new TreeView<>(null);
			if (onSelect != null) { t.onSelect(n -> onSelect.accept(n.value)); t.onActivate(n -> onSelect.accept(n.value)); }
			return add(t, x, y, w, h);
		}
		public <T> TreeView<T> tree(int x, int y, int w, int h, Consumer<TreeNode<T>> onSelect) { return add(new TreeView<T>(onSelect), x, y, w, h); }
		public TextField textField(int x, int y, int w, int h, String placeholder, Consumer<String> onSubmit) { return add(new TextField(placeholder, onSubmit), x, y, w, h); }
		public TextArea textArea(int x, int y, int w, int h) { return add(new TextArea(), x, y, w, h); }
		public <T extends JComponent> T component(int x, int y, int w, int h, T comp) { return add(comp, x, y, w, h); }
		public Dropdown dropdown(int x, int y, int w, int h, String[] items, Consumer<Integer> onChange) { return add(new Dropdown(items, onChange), x, y, w, h); }
		public Row row(int x, int y, int gap) { return new Row(this, x, y, gap); }
		private <T extends JComponent> T add(T k, int x, int y, int w, int h) { k.setBounds(x, y, w, h); chrome.add(k); return k; }
		private void installDrag() {
			MouseAdapter m = new MouseAdapter() {
				Point grab;
				public void mousePressed(MouseEvent e) {
					grab = null;
					if (e.getButton() != MouseEvent.BUTTON1 || e.getY() >= TITLE_H) return;
					int bx = e.getX(), r = fullW;
					if (bx >= r - 11 && bx < r - 3) { dispose(); return; }
					if (bx >= r - 20 && bx < r - 12) { frame().setExtendedState(Frame.ICONIFIED); return; }
					if (bx >= r - 29 && bx < r - 21) { toggleShade(); return; }
					Point p = e.getLocationOnScreen();
					grab = new Point(p.x - px, p.y - py);
					detach();
				}
				public void mouseClicked(MouseEvent e) { if (e.getClickCount() == 2 && e.getY() < TITLE_H && e.getX() < fullW - 30) toggleShade(); }
				public void mouseDragged(MouseEvent e) {
					if (grab == null) return;
					Point p = e.getLocationOnScreen();
					Point s = snap(p.x - grab.x, p.y - grab.y);
					setLocation(s.x, s.y);
				}
			};
			chrome.addMouseListener(m);
			chrome.addMouseMotionListener(m);
		}
		private void moveFollowers(int dx, int dy) { for (Window f : followers) { f.setLocation(f.px + dx, f.py + dy); } }
		private boolean related(Window o) {
			for (Window f : followers) if (f == o || f.related(o)) return true;
			for (Window l = leader; l != null; l = l.leader) if (l == o) return true;
			return false;
		}
		private Point snap(int nx, int ny) {
			final int D = 10;
			int w = fullW, h = curH;
			if (!GraphicsEnvironment.isHeadless()) {
				Rectangle s = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
				if (Math.abs(nx - s.x) < D) nx = s.x;
				if (Math.abs(ny - s.y) < D) ny = s.y;
				if (Math.abs(nx + w - s.x - s.width) < D) nx = s.x + s.width - w;
				if (Math.abs(ny + h - s.y - s.height) < D) ny = s.y + s.height - h;
			}
			for (Window o : WINDOWS) {
				if (o == this || !o.isVisible() || related(o)) continue;
				boolean xNear = nx < o.px + o.fullW + D && nx + w > o.px - D, yNear = ny < o.py + o.curH + D && ny + h > o.py - D;
				if (Math.abs(nx - o.px) < D && xNear) {
					if (Math.abs(ny - o.py - o.curH) < D) { attach(o, o.px, o.py + o.curH); return new Point(px, py); }
					if (Math.abs(ny + h - o.py) < D) { o.attach(this, nx, ny); return new Point(o.px, ny); }
				}
				if (Math.abs(ny - o.py) < D && yNear) {
					if (Math.abs(nx - o.px - o.fullW) < D) { attach(o, o.px + o.fullW, o.py); return new Point(px, py); }
					if (Math.abs(nx + w - o.px) < D) { o.attach(this, nx, ny); return new Point(nx, o.py); }
				}
			}
			return new Point(nx, ny);
		}
	}
	public static final class Row {
		private final Window win; private int x; private final int y, gap;
		Row(Window win, int x, int y, int gap) { this.win = win; this.x = x; this.y = y; this.gap = gap; }
		public Row button(int w, int h, String t, Runnable a) { win.button(x, y, w, h, t, a); x += w + gap; return this; }
		public Row toggle(int w, int h, String t, boolean on, Consumer<Boolean> a) { win.toggle(x, y, w, h, t, on, a); x += w + gap; return this; }
		public Row skip(int dx) { x += dx; return this; }
		public int x() { return x; }
	}
	static final class Chrome extends JPanel {
		final Window win;
		Chrome(Window win) { this.win = win; setLayout(null); }
		@Override protected void paintComponent(Graphics g0) {
			Graphics2D g = (Graphics2D) g0.create();
			int w = getWidth(), h = getHeight();
			g.setColor(BG); g.fillRect(0, 0, w, h);
			g.setColor(BG_HI);
			for (int y = Window.TITLE_H + 3; y < h - 1; y += 3) g.drawLine(2, y, w - 3, y);
			boolean active = win.isActive() || !win.shown;
			g.setPaint(new GradientPaint(0, 1, active ? TITLE_TOP : TITLE_OFF_TOP, 0, Window.TITLE_H, active ? TITLE_BOT : TITLE_OFF_BOT));
			g.fillRect(1, 1, w - 2, Window.TITLE_H - 1);
			g.setColor(new Color(255, 255, 255, 35)); g.drawLine(1, 1, w - 2, 1);
			g.setColor(EDGE_LO); g.drawLine(1, Window.TITLE_H, w - 2, Window.TITLE_H);
			g.setFont(font(8, true));
			int tw = g.getFontMetrics().stringWidth(win.title), cx = w / 2;
			for (int yy = 4; yy <= 10; yy += 3) {
				grip(g, 7, cx - tw / 2 - 7, yy);
				grip(g, cx + tw / 2 + 7, w - 35, yy);
			}
			g.setColor(new Color(0, 0, 0, 140)); g.drawString(win.title, cx - tw / 2 + 1, 11);
			g.setColor(active ? TITLE_TEXT : TEXT_DIM); g.drawString(win.title, cx - tw / 2, 10);
			titleButton(g, w - 29, 0); titleButton(g, w - 20, 1); titleButton(g, w - 11, 2);
			g.setColor(EDGE_LO); g.drawRect(0, 0, w - 1, h - 1);
			g.setColor(EDGE_HI); g.drawLine(0, 0, w - 2, 0); g.drawLine(0, 0, 0, h - 2);
			g.dispose();
		}
		private void grip(Graphics2D g, int x1, int x2, int yy) {
			if (x2 <= x1) return;
			g.setColor(new Color(0, 0, 0, 90)); g.drawLine(x1, yy + 1, x2, yy + 1);
			g.setColor(new Color(255, 255, 255, 55)); g.drawLine(x1, yy, x2, yy);
		}
		private void titleButton(Graphics2D g, int x, int kind) {
			int y = 3;
			g.setPaint(new GradientPaint(x, y, THUMB, x, y + 8, THUMB_DK)); g.fillRect(x, y, 8, 8);
			g.setColor(EDGE_LO); g.drawRect(x, y, 7, 7);
			g.setColor(INK);
			if (kind == 0) g.drawLine(x + 2, y + 3, x + 5, y + 3);
			if (kind == 1) g.drawLine(x + 2, y + 5, x + 5, y + 5);
			if (kind == 2) { g.drawLine(x + 2, y + 2, x + 5, y + 5); g.drawLine(x + 5, y + 2, x + 2, y + 5); }
		}
	}
	public static final class Label extends JComponent {
		String text; final int align; Color color;
		Label(String t, int a) { text = t; align = a; }
		public Label text(String t) { text = t; repaint(); return this; }
		public String text() { return text; }
		public Label color(Color k) { color = k; repaint(); return this; }
		@Override public Dimension getPreferredSize() {
			if (isPreferredSizeSet()) return super.getPreferredSize();
			FontMetrics fm = getFontMetrics(font(8, true));
			Insets in = getInsets();
			return new Dimension(fm.stringWidth(text) + in.left + in.right + 2, Math.max(11, fm.getHeight()) + in.top + in.bottom);
		}

		@Override protected void paintComponent(Graphics g0) {
			Graphics2D g = (Graphics2D) g0;
			if (isOpaque()) {
				g.setColor(getBackground());
				g.fillRect(0, 0, getWidth(), getHeight());
			}
			Insets in = getInsets();
			g.setFont(font(8, true));
			g.setColor(color != null ? color : TEXT);
			int tw = g.getFontMetrics().stringWidth(text);
			int x = align == SwingConstants.RIGHT ? getWidth() - in.right - tw : align == SwingConstants.CENTER ? (getWidth() - tw) / 2 : in.left;
			FontMetrics fm = g.getFontMetrics();
			g.drawString(text, x, (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
		}
	}
	public static final class Readout extends JComponent {
		String text; int align = SwingConstants.LEFT; Color color = LED;
		Readout(String t) { text = t; }
		public Readout text(String t) { text = t; repaint(); return this; }
		public Readout align(int a) { align = a; repaint(); return this; }
		public Readout color(Color k) { color = k; repaint(); return this; }
		public String text() { return text; }
		@Override protected void paintComponent(Graphics g0) {
			Graphics2D g = (Graphics2D) g0;
			int w = getWidth(), h = getHeight();
			g.setColor(LCD_BG); g.fillRect(0, 0, w, h);
			bevel(g, 0, 0, w, h, true);
			g.setFont(font(h >= 18 ? 11 : 9, true));
			FontMetrics fm = g.getFontMetrics();
			int tw = fm.stringWidth(text);
			int x = align == SwingConstants.RIGHT ? w - 4 - tw : align == SwingConstants.CENTER ? (w - tw) / 2 : 4;
			Shape old = g.getClip(); g.clipRect(2, 1, w - 4, h - 2);
			g.setColor(color); g.drawString(text, x, (h + fm.getAscent() - fm.getDescent()) / 2);
			g.setClip(old);
		}
	}
	public static final class Button extends JComponent {
		String text; final boolean toggle; boolean on, pressed;
		Runnable action; final Consumer<Boolean> onToggle;
		Button(String text, boolean toggle, Consumer<Boolean> cb) {
			this.text = text; this.toggle = toggle; this.onToggle = cb;
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			addMouseListener(new MouseAdapter() {
				public void mousePressed(MouseEvent e) { pressed = true; repaint(); }
				public void mouseReleased(MouseEvent e) {
					if (pressed && contains(e.getPoint())) click();
					pressed = false; repaint();
				}
				public void mouseExited(MouseEvent e) { pressed = false; repaint(); }
			});
		}
		public void click() {
			if (toggle) { on = !on; if (onToggle != null) onToggle.accept(on); }
			else if (action != null) action.run();
			repaint();
		}
		public boolean on() { return on; }
		public Button on(boolean v) { on = v; repaint(); return this; }
		public String text() { return text; }
		public Button text(String t) { text = t; repaint(); return this; }
		public Button onClick(Runnable r) { action = r; return this; }
		@Override protected void paintComponent(Graphics g0) {
			Graphics2D g = (Graphics2D) g0;
			int w = getWidth(), h = getHeight();
			boolean down = pressed || (toggle && on);
			if (toggle) g.setColor(down ? BG_LO : blend(BG, BG_HI, 0.8f));
			else g.setPaint(new GradientPaint(0, 0, down ? THUMB_DK : THUMB, 0, h, down ? BG_LO : THUMB_DK));
			g.fillRect(0, 0, w, h);
			bevel(g, 0, 0, w, h, down);
			if (!toggle) { g.setColor(new Color(0, 0, 0, 120)); g.drawRect(0, 0, w - 1, h - 1); bevel(g, 1, 1, w - 2, h - 2, down); }
			int o = down ? 1 : 0;
			g.setFont(font(h >= 16 ? 8 : 7, true));
			FontMetrics fm = g.getFontMetrics();
			g.setColor(toggle ? (on ? LED : TEXT_DIM) : INK);
			g.drawString(text, (w - fm.stringWidth(text)) / 2 + o, (h + fm.getAscent() - fm.getDescent()) / 2 + o);
		}
	}
	public static final class Slider extends JComponent {
		final boolean vertical; double value; DoubleConsumer onChange;
		Slider(boolean v, double val, DoubleConsumer cb) {
			vertical = v; value = clamp(val); onChange = cb;
			MouseAdapter m = new MouseAdapter() {
				public void mousePressed(MouseEvent e) { update(e); }
				public void mouseDragged(MouseEvent e) { update(e); }
			};
			addMouseListener(m); addMouseMotionListener(m);
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		}
		static double clamp(double v) { return Math.max(0, Math.min(1, v)); }
		void update(MouseEvent e) {
			value = vertical ? clamp(1 - (e.getY() - 5) / (double) (getHeight() - 10)) : clamp((e.getX() - 5) / (double) (getWidth() - 10));
			set(value, true);
		}
		void set(double v, boolean fire) { value = clamp(v); if (fire && onChange != null) onChange.accept(value); repaint(); }
		public double value() { return value; }
		public Slider value(double v) { set(v, false); return this; }
		public Slider change(double v) { set(v, true); return this; }
		public Slider onChange(DoubleConsumer cb) { onChange = cb; return this; }
		@Override protected void paintComponent(Graphics g0) {
			Graphics2D g = (Graphics2D) g0;
			int w = getWidth(), h = getHeight();
			if (!vertical) {
				int ty = h / 2 - 2;
				g.setColor(BG_LO); g.fillRect(0, ty, w, 4);
				bevel(g, 0, ty, w, 4, true);
				int tx = (int) Math.round(value * (w - 10));
				g.setColor(FILL); g.fillRect(2, ty + 1, tx + 4, 2);
				thumb(g, tx, 0, 10, h);
			} else {
				int tx = w / 2 - 2;
				g.setColor(BG_LO); g.fillRect(tx, 0, 4, h);
				bevel(g, tx, 0, 4, h, true);
				g.setColor(EDGE_HI);
				for (int i = 0; i <= 10; i++) { int yy = 5 + Math.round(i * (h - 10) / 10f), len = i == 5 ? 3 : 2; g.drawLine(0, yy, len - 1, yy); g.drawLine(w - len, yy, w - 1, yy); }
				thumb(g, 0, (int) Math.round((1 - value) * (h - 11)), w, 11);
			}
		}
		private void thumb(Graphics2D g, int x, int y, int w, int h) {
			g.setPaint(new GradientPaint(x, y, THUMB, vertical ? x + w : x, vertical ? y : y + h, THUMB_DK));
			g.fillRect(x + 1, y + 1, w - 2, h - 2);
			bevel(g, x, y, w, h, false);
			g.setColor(BG_LO);
			if (vertical) g.drawLine(x + 3, y + h / 2, x + w - 4, y + h / 2); else g.drawLine(x + w / 2, y + 2, x + w / 2, y + h - 3);
		}
	}
	public static final class Canvas extends JComponent {
		Painter painter;
		Canvas(Painter p) { painter = p; }
		public Canvas painter(Painter p) { painter = p; repaint(); return this; }
		@Override protected void paintComponent(Graphics g0) {
			Graphics2D g = (Graphics2D) g0;
			int w = getWidth(), h = getHeight();
			g.setColor(LCD_BG); g.fillRect(0, 0, w, h);
			if (painter != null) {
				Graphics2D in = (Graphics2D) g.create(2, 2, w - 4, h - 4);
				painter.paint(in, w - 4, h - 4);
				in.dispose();
			}
			bevel(g, 0, 0, w, h, true);
		}
	}
	/** CompactUi scroll container for {@code view} (pure {@link ScrollView}; no Swing {@code JScrollPane}). */
	static ScrollView scroll(JComponent view) {
		ScrollView sp = new ScrollView(view);
		sp.setBackground(LCD_BG);
		return sp;
	}
	static final class ScrollBarUi extends javax.swing.plaf.basic.BasicScrollBarUI {
		@Override protected void configureScrollBarColors() { thumbColor = THUMB_DK; trackColor = BG_LO; }
		@Override protected JButton createDecreaseButton(int o) { return zero(); }
		@Override protected JButton createIncreaseButton(int o) { return zero(); }
		private JButton zero() { JButton b = new JButton(); b.setPreferredSize(new Dimension(0, 0)); return b; }
		@Override protected void paintTrack(Graphics g, JComponent c, Rectangle r) { g.setColor(BG_LO); g.fillRect(r.x, r.y, r.width, r.height); }
		@Override protected void paintThumb(Graphics g, JComponent c, Rectangle r) {
			if (r.isEmpty()) return;
			g.setColor(THUMB_DK); g.fillRect(r.x + 1, r.y + 1, r.width - 2, r.height - 2);
			bevel((Graphics2D) g, r.x, r.y, r.width, r.height, false);
		}
	}
	/** A node in a {@link TreeView}. Children may be supplied eagerly or loaded lazily on first expand. */
	public static final class TreeNode<T> {
		public final String label;
		public final T value;
		final List<TreeNode<T>> children = new ArrayList<>();
		Function<TreeNode<T>, List<TreeNode<T>>> lazy;
		TreeNode<T> parent;
		boolean expanded, loaded, branch;
		int depth;
		TreeNode(String label, T value) { this.label = label; this.value = value; }
		public TreeNode<T> add(TreeNode<T> child) { child.parent = this; children.add(child); branch = true; loaded = true; return this; }
		/** Mark as expandable and supply a loader that runs the first time the node is expanded. */
		public TreeNode<T> lazy(Function<TreeNode<T>, List<TreeNode<T>>> loader) { lazy = loader; branch = true; loaded = false; return this; }
		public TreeNode<T> branch(boolean b) { branch = b; return this; }
		public List<TreeNode<T>> children() { return children; }
		public boolean expanded() { return expanded; }
		public TreeNode<T> parent() { return parent; }
	}
	public static <T> TreeNode<T> node(String label, T value) { return new TreeNode<>(label, value); }
	public static <T> TreeView<T> treeView(Consumer<TreeNode<T>> onSelect) { return new TreeView<>(onSelect); }

	/**
	 * Compact retro tree with expand/collapse markers, indent guides, keyboard navigation and a compact scrollbar.
	 * A flat list is simply a tree whose roots are all leaves (see {@code list(...)}).
	 */
	public static class TreeView<T> extends JComponent {
		final List<TreeNode<T>> roots = new ArrayList<>();
		final List<TreeNode<T>> visible = new ArrayList<>();
		final JPanel rows = new Rows();
		final ScrollView sp;
		TreeNode<T> selected;
		Consumer<TreeNode<T>> onSelect, onActivate;
		public static final int ROW_H = 16, INDENT = 12;

		TreeView(Consumer<TreeNode<T>> onSelect) {
			this.onSelect = onSelect;
			setLayout(new BorderLayout());
			setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));
			rows.setBackground(LCD_BG);
			sp = scroll(rows);
			sp.horizontalPolicy(ScrollPolicy.NEVER);
			add(sp, BorderLayout.CENTER);
			rows.setFocusable(true);
			rows.addMouseListener(new MouseAdapter() {
				public void mousePressed(MouseEvent e) {
					handlePointer(e.getX(), e.getY(), e.getClickCount());
				}
			});
			rows.addKeyListener(new KeyAdapter() {
				public void keyPressed(KeyEvent e) { key(e); }
			});
		}

		void handlePointer(int x, int y, int clickCount) {
			rows.requestFocusInWindow();
			TreeNode<T> n = rowAt(y);
			if (n == null) return;
			int markerX = 3 + n.depth * INDENT;
			if (n.branch && x >= markerX - 2 && x < markerX + 11) {
				select(n);
				toggle(n);
				return;
			}
			select(n);
			if (clickCount >= 2) activate(n);
		}

		// ---- data
		public TreeView<T> roots(List<TreeNode<T>> nodes) {
			roots.clear();
			for (TreeNode<T> n : nodes) { n.parent = null; roots.add(n); }
			selected = null;
			rebuild();
			return this;
		}
		/** Replace contents with flat leaf rows (list mode). */
		public TreeView<T> items(List<String> labels, List<T> values) {
			List<TreeNode<T>> nodes = new ArrayList<>();
			for (int i = 0; i < labels.size(); i++) nodes.add(node(labels.get(i), values.get(i)));
			return roots(nodes);
		}
		public List<TreeNode<T>> roots() { return roots; }
		public int visibleCount() { return visible.size(); }
		public TreeNode<T> visibleAt(int i) { return visible.get(i); }
		public TreeNode<T> selected() { return selected; }
		public T selectedValue() { return selected == null ? null : selected.value; }

		public TreeView<T> select(TreeNode<T> n) {
			selected = n;
			rows.repaint();
			if (n != null) {
				int i = visible.indexOf(n);
				if (i >= 0) rows.scrollRectToVisible(new Rectangle(0, i * ROW_H + 1, 1, ROW_H));
				if (onSelect != null) onSelect.accept(n);
			}
			return this;
		}
		/** Highlight the visible node matching {@code value} without firing {@code onSelect}. */
		public TreeView<T> highlightValue(T value) {
			if (value == null) return this;
			for (TreeNode<T> n : visible) {
				if (Objects.equals(n.value, value)) {
					selected = n;
					rows.repaint();
					return this;
				}
			}
			return this;
		}
		/** Select the i-th visible row. */
		public TreeView<T> selectRow(int i) { if (i >= 0 && i < visible.size()) select(visible.get(i)); return this; }
		public int selectedRow() { return selected == null ? -1 : visible.indexOf(selected); }

		public TreeView<T> expand(TreeNode<T> n) {
			if (n == null || !n.branch) return this;
			if (!n.loaded) {
				n.loaded = true;
				if (n.lazy != null) for (TreeNode<T> c : n.lazy.apply(n)) { c.parent = n; n.children.add(c); }
			}
			n.expanded = true;
			rebuild();
			return this;
		}
		public TreeView<T> collapse(TreeNode<T> n) {
			if (n == null) return this;
			n.expanded = false;
			if (selected != null && isDescendant(selected, n)) selected = n;
			rebuild();
			return this;
		}
		public TreeView<T> toggle(TreeNode<T> n) { return n != null && n.expanded ? collapse(n) : expand(n); }
		public TreeView<T> expandAll() { for (TreeNode<T> n : new ArrayList<>(roots)) expandDeep(n); return this; }
		private void expandDeep(TreeNode<T> n) { expand(n); for (TreeNode<T> c : n.children) expandDeep(c); }

		public TreeView<T> onSelect(Consumer<TreeNode<T>> cb) { onSelect = cb; return this; }
		public TreeView<T> onActivate(Consumer<TreeNode<T>> cb) { onActivate = cb; return this; }
		void activate(TreeNode<T> n) { if (n.branch) toggle(n); if (onActivate != null) onActivate.accept(n); }

		static <T> boolean isDescendant(TreeNode<T> n, TreeNode<T> of) { for (TreeNode<T> p = n.parent; p != null; p = p.parent) if (p == of) return true; return false; }

		void rebuild() {
			visible.clear();
			for (TreeNode<T> r : roots) flatten(r, 0);
			rows.revalidate();
			sp.revalidate();
			rows.repaint();
		}
		void flatten(TreeNode<T> n, int depth) {
			n.depth = depth;
			visible.add(n);
			if (n.expanded) for (TreeNode<T> c : n.children) flatten(c, depth + 1);
		}
		public TreeNode<T> rowAt(int y) {
			if (y < 0) return null;
			int i = Math.max(0, y - 1) / ROW_H;
			return i >= 0 && i < visible.size() ? visible.get(i) : null;
		}

		void key(KeyEvent e) {
			int i = selectedRow();
			switch (e.getKeyCode()) {
				case KeyEvent.VK_DOWN -> selectRow(Math.min(visible.size() - 1, i + 1));
				case KeyEvent.VK_UP -> selectRow(Math.max(0, i < 0 ? 0 : i - 1));
				case KeyEvent.VK_RIGHT -> { if (selected != null && selected.branch && !selected.expanded) expand(selected); else if (selected != null && selected.expanded && !selected.children.isEmpty()) select(selected.children.get(0)); }
				case KeyEvent.VK_LEFT -> { if (selected != null && selected.expanded) collapse(selected); else if (selected != null && selected.parent != null) select(selected.parent); }
				case KeyEvent.VK_ENTER -> { if (selected != null) activate(selected); }
				default -> { return; }
			}
			e.consume();
		}

		/** Programmatic key press, handy for tests. */
		public void pressKey(int keyCode) { key(new KeyEvent(rows, KeyEvent.KEY_PRESSED, 0, 0, keyCode, KeyEvent.CHAR_UNDEFINED)); }
		/** Programmatic mouse click at rows-local coordinates, handy for tests. */
		public void clickAt(int x, int y, int clickCount) {
			MouseEvent ev = new MouseEvent(rows, MouseEvent.MOUSE_PRESSED, System.currentTimeMillis(), 0, x, y, clickCount, false, MouseEvent.BUTTON1);
			for (MouseListener ml : rows.getMouseListeners()) ml.mousePressed(ev);
		}
		/** Scroll viewport vertically to {@code viewY} pixels. */
		public void scrollToY(int viewY) {
			sp.setScrollY(Math.max(0, viewY));
		}
		public ScrollView scrollPane() { return sp; }

		final class Rows extends JPanel implements Scrollable {
			@Override public Dimension getPreferredSize() {
				int w = Math.max(10, getParent() == null ? 10 : getParent().getWidth());
				int h = Math.max(1, visible.size()) * ROW_H + 4;
				return new Dimension(w, h);
			}
			@Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
			@Override public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return ROW_H; }
			@Override public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return Math.max(ROW_H, r.height - ROW_H); }
			@Override public boolean getScrollableTracksViewportWidth() { return true; }
			@Override public boolean getScrollableTracksViewportHeight() {
				return getParent() instanceof JViewport vp && vp.getHeight() > getPreferredSize().height;
			}

			@Override protected void paintComponent(Graphics g0) {
				Graphics2D g = (Graphics2D) g0;
				g.setColor(LCD_BG); g.fillRect(0, 0, getWidth(), getHeight());
				g.setFont(font(10, false));
				FontMetrics fm = g.getFontMetrics();
				Rectangle clip = g.getClipBounds();
				for (int i = 0; i < visible.size(); i++) {
					int y = i * ROW_H + 1;
					if (clip != null && (y + ROW_H < clip.y || y > clip.y + clip.height)) continue;
					TreeNode<T> n = visible.get(i);
					boolean sel = n == selected;
					if (sel) { g.setColor(SEL); g.fillRect(0, y, getWidth(), ROW_H); }
					int x = 3 + n.depth * INDENT;
					// indent guides
					g.setColor(c(0x1E3A28));
					for (int d = 0; d < n.depth; d++) { int gx = 3 + d * INDENT + 4; g.drawLine(gx, y, gx, y + ROW_H - 1); }
					if (n.branch) {   // [+] / [-] marker
						g.setColor(ACCENT);
						g.drawRect(x, y + 4, 8, 8);
						g.drawLine(x + 2, y + 8, x + 6, y + 8);
						if (!n.expanded) g.drawLine(x + 4, y + 6, x + 4, y + 10);
					}
					g.setColor(sel ? Color.WHITE : n.branch ? c(0x9BE8FF) : LED);
					g.drawString(n.label, x + 12, y + (ROW_H + fm.getAscent() - fm.getDescent()) / 2 - 1);
				}
			}
		}

		@Override protected void paintComponent(Graphics g) { g.setColor(LCD_BG); g.fillRect(0, 0, getWidth(), getHeight()); }
		@Override protected void paintBorder(Graphics g) { bevel((Graphics2D) g, 0, 0, getWidth(), getHeight(), true); }
		public JComponent widget() { return rows; }
	}

	public static final class TextField extends JComponent {
		final JTextField field = new JTextField();
		final String placeholder;
		TextField(String placeholder, Consumer<String> onSubmit) {
			this.placeholder = placeholder == null ? "" : placeholder;
			setLayout(new BorderLayout());
			field.setBackground(LCD_BG); field.setForeground(LED); field.setCaretColor(LED);
			field.setFont(font(10, false));
			field.setBorder(BorderFactory.createEmptyBorder(0, 3, 0, 3));
			field.setSelectionColor(SEL); field.setSelectedTextColor(Color.WHITE);
			if (onSubmit != null) field.addActionListener(e -> onSubmit.accept(field.getText()));
			add(field, BorderLayout.CENTER);
		}
		@Override public void doLayout() { super.doLayout(); field.setBounds(2, 2, getWidth() - 4, getHeight() - 4); }
		@Override protected void paintComponent(Graphics g) { g.setColor(LCD_BG); g.fillRect(0, 0, getWidth(), getHeight()); }
		@Override protected void paintChildren(Graphics g) {
			super.paintChildren(g);
			if (field.getText().isEmpty() && !placeholder.isEmpty()) {
				g.setFont(font(10, false)); g.setColor(LED_DIM.brighter());
				g.drawString(placeholder, 5, getHeight() / 2 + 4);
			}
			bevel((Graphics2D) g, 0, 0, getWidth(), getHeight(), true);
		}
		public String text() { return field.getText(); }
		public TextField text(String t) { field.setText(t); repaint(); return this; }
		public JTextField widget() { return field; }
	}
	/** A coloured range of text produced by a highlighter tokenizer. */
	public record Span(int start, int end, Color color) {}

	/** Scrollable monospace styled editor with undo/redo, wrap toggle, pluggable syntax highlighting, find/highlight and a caret listener. */
	public static final class TextArea extends JComponent {
		final EditorPane pane = new EditorPane();
		final ScrollView sp;
		boolean wrap = true, loading, styling, restoring, grouping;
		final Deque<String> undoStack = new ArrayDeque<>(), redoStack = new ArrayDeque<>();
		String lastText = "";
		int findFrom = -1;
		Function<String, List<Span>> tokenizer;
		static final Color FG = c(0xD6E2DA);
		/** Tab stops are this many space-widths apart (Swing's own default is 8). */
		int tabSpaces = 4;
		boolean applyingTabs;

		TextArea() {
			setLayout(new BorderLayout());
			pane.setBackground(LCD_BG); pane.setForeground(FG); pane.setCaretColor(LED);
			pane.setFont(font(11, false));
			pane.setSelectionColor(SEL); pane.setSelectedTextColor(Color.WHITE);
			pane.setBorder(BorderFactory.createEmptyBorder(2, 4, 2, 4));
			lastText = "";
			applyTabStops();
		pane.getDocument().addDocumentListener(new DocumentListener() {
			public void insertUpdate(DocumentEvent e) { textChanged(); }
			public void removeUpdate(DocumentEvent e) { textChanged(); }
			public void changedUpdate(DocumentEvent e) { }   // style-only changes (syntax colouring) are never undo steps
		});
		sp = scroll(pane);
			applyWrap();
			add(sp, BorderLayout.CENTER);
		}
		@Override public void doLayout() { super.doLayout(); sp.setBounds(2, 2, getWidth() - 4, getHeight() - 4); }
		@Override protected void paintComponent(Graphics g) { g.setColor(LCD_BG); g.fillRect(0, 0, getWidth(), getHeight()); }
		@Override protected void paintBorder(Graphics g) { bevel((Graphics2D) g, 0, 0, getWidth(), getHeight(), true); }

		/** JTextPane that tracks the viewport width only while wrapping, so long lines scroll horizontally when wrap is off. */
		final class EditorPane extends JTextPane {
			boolean wrap = true;
			@Override public void setFont(Font f) {
				super.setFont(f);
				applyTabStops();   // tab stops are measured in space widths of the current font
			}
			@Override public boolean getScrollableTracksViewportWidth() {
				return wrap ? true : getUI().getPreferredSize(this).width <= getParent().getWidth();
			}
			@Override public void setSize(Dimension d) {
				if (!wrap && getParent() != null) d.width = Math.max(getParent().getWidth(), getPreferredSize().width);
				super.setSize(d);
			}
		}

		public JTextPane widget() { return pane; }

		/** Set how many spaces wide a tab is drawn (default 4). */
		public TextArea tabSize(int spaces) {
			tabSpaces = Math.max(1, spaces);
			applyTabStops();
			return this;
		}
		public int tabSize() { return tabSpaces; }
		/** Pixel distance between consecutive tab stops as currently laid out (for tests). */
		public float tabStopSpacingPx() {
			TabSet ts = currentTabSet();
			return ts == null || ts.getTabCount() < 1 ? -1f : ts.getTab(0).getPosition() - pane.getInsets().left;
		}
		public float spaceWidthPx() { return pane.getFontMetrics(pane.getFont()).charWidth(' '); }
		TabSet currentTabSet() {
			StyledDocument doc = pane.getStyledDocument();
			if (doc.getLength() == 0 && doc.getDefaultRootElement().getElementCount() == 0) return null;
			Object o = doc.getParagraphElement(0).getAttributes().getAttribute(StyleConstants.TabSet);
			return o instanceof TabSet ts ? ts : null;
		}
		/** True when every paragraph carries tab stops spaced tabSize() spaces apart. */
		public boolean tabStopsApplied() {
			StyledDocument doc = pane.getStyledDocument();
			float want = spaceWidthPx() * tabSpaces;
			Element root = doc.getDefaultRootElement();
			for (int i = 0; i < root.getElementCount(); i++) {
				Object o = root.getElement(i).getAttributes().getAttribute(StyleConstants.TabSet);
				if (!(o instanceof TabSet ts) || ts.getTabCount() < 2) return false;
				float inset = pane.getInsets().left;
				if (Math.abs((ts.getTab(0).getPosition() - inset) - want) > 0.01f) return false;
				if (Math.abs((ts.getTab(1).getPosition() - ts.getTab(0).getPosition()) - want) > 0.01f) return false;
			}
			return true;
		}
		void applyTabStops() {
			if (applyingTabs || pane == null) return;   // pane is still being constructed
			applyingTabs = true;
			try {
				float w = spaceWidthPx() * tabSpaces;
				// Swing measures tab positions from the view allocation, which starts at the left inset.
				float inset = pane.getInsets().left;
				TabStop[] stops = new TabStop[128];
				for (int i = 0; i < stops.length; i++) stops[i] = new TabStop(inset + (i + 1) * w);
				SimpleAttributeSet a = new SimpleAttributeSet();
				StyleConstants.setTabSet(a, new TabSet(stops));
				StyledDocument doc = pane.getStyledDocument();
				// +1 so the implicit final paragraph (after a trailing newline) is covered too.
				doc.setParagraphAttributes(0, doc.getLength() + 1, a, false);
			} finally { applyingTabs = false; }
		}
		public String text() { return pane.getText().replace("\r\n", "\n"); }
		public TextArea text(String t) {
			loading = true;
			try { pane.getDocument().remove(0, pane.getDocument().getLength()); pane.getDocument().insertString(0, t, null); } catch (BadLocationException ignored) { }
			loading = false;
			undoStack.clear(); redoStack.clear(); lastText = text();
			pane.setCaretPosition(0);
			rehighlight();
			return this;
		}
		public TextArea editable(boolean e) { pane.setEditable(e); return this; }

		/** Install a tokenizer that colours the text; it is re-run after every text change. */
		public TextArea highlighter(Function<String, List<Span>> t) { tokenizer = t; rehighlight(); return this; }
		public List<Span> spans() { return tokenizer == null ? List.of() : tokenizer.apply(text()); }
		/** Colour of the character at {@code offset} as currently displayed (for tests). */
		public Color colorAt(int offset) {
			AttributeSet a = pane.getStyledDocument().getCharacterElement(offset).getAttributes();
			return StyleConstants.getForeground(a);
		}
		void rehighlight() {
			if (tokenizer == null || styling) return;
			if (pendingHighlight) return;
			pendingHighlight = true;
			SwingUtilities.invokeLater(() -> { pendingHighlight = false; applyHighlight(); });
		}
		boolean pendingHighlight;
		void applyHighlight() {
			if (tokenizer == null || styling) return;
			styling = true;
			try {
				StyledDocument doc = pane.getStyledDocument();
				SimpleAttributeSet base = new SimpleAttributeSet();
				StyleConstants.setForeground(base, FG);
				doc.setCharacterAttributes(0, doc.getLength(), base, true);
				for (Span s : tokenizer.apply(text())) {
					int start = Math.max(0, s.start()), end = Math.min(doc.getLength(), s.end());
					if (end <= start) continue;
					SimpleAttributeSet a = new SimpleAttributeSet();
					StyleConstants.setForeground(a, s.color());
					doc.setCharacterAttributes(start, end - start, a, true);
				}
			} finally { styling = false; }
			applyTabStops();
		}

		void textChanged() {
			String now = text();
			if (loading || restoring) { lastText = now; return; }
			if (!now.equals(lastText) && !(grouping && !undoStack.isEmpty() && undoStack.peek().equals(groupBase))) {
				undoStack.push(lastText);
				redoStack.clear();
			}
			if (grouping && undoStack.isEmpty()) { undoStack.push(lastText); }
			lastText = now;
			rehighlight();
			applyTabStops();
		}
		String groupBase;
		void restore(String t) {
			restoring = true;
			try { ((AbstractDocument) pane.getDocument()).replace(0, pane.getDocument().getLength(), t, null); } catch (BadLocationException ignored) { }
			restoring = false;
			lastText = text();
			rehighlight();
		}
		public void undo() { if (!undoStack.isEmpty()) { redoStack.push(text()); restore(undoStack.pop()); } }
		public void redo() { if (!redoStack.isEmpty()) { undoStack.push(text()); restore(redoStack.pop()); } }
		public boolean canUndo() { return !undoStack.isEmpty(); }
		public boolean canRedo() { return !redoStack.isEmpty(); }

		public boolean wrap() { return wrap; }
		public TextArea wrap(boolean w) { wrap = w; applyWrap(); return this; }
		private void applyWrap() {
			pane.wrap = wrap;
			sp.horizontalPolicy(wrap ? ScrollPolicy.NEVER : ScrollPolicy.AS_NEEDED);
			pane.revalidate();
			revalidate(); repaint();
		}
		public TextArea onCaret(Runnable listener) { pane.addCaretListener(e -> listener.run()); return this; }
		public int caret() { return pane.getCaretPosition(); }
		public int line() { try { return pane.getDocument().getDefaultRootElement().getElementIndex(caret()) + 1; } catch (Exception e) { return 1; } }
		public int column() { Element line = pane.getDocument().getDefaultRootElement().getElement(line() - 1); return caret() - line.getStartOffset() + 1; }
		static final class Highlight extends DefaultHighlighter.DefaultHighlightPainter {
			Highlight(Color k) { super(k); }
		}
		static final Highlighter.HighlightPainter MATCH = new Highlight(c(0x5A4A10)), CURRENT = new Highlight(c(0x9A7A10));
		public int highlight(String q) {
			pane.getHighlighter().removeAllHighlights();
			if (q == null || q.isEmpty()) return 0;
			String t = text().toLowerCase(), s = q.toLowerCase();
			int n = 0;
			for (int i = t.indexOf(s); i >= 0; i = t.indexOf(s, i + s.length())) {
				try { pane.getHighlighter().addHighlight(i, i + s.length(), MATCH); } catch (BadLocationException ignored) { }
				n++;
			}
			return n;
		}
		public void clearHighlights() { pane.getHighlighter().removeAllHighlights(); findFrom = -1; }
		public boolean find(String q) {
			highlight(q);
			if (q == null || q.isEmpty()) return false;
			String t = text().toLowerCase(), s = q.toLowerCase();
			int start = Math.max(pane.getCaretPosition(), findFrom);
			int i = t.indexOf(s, start);
			if (i < 0) i = t.indexOf(s);
			if (i < 0) return false;
			pane.select(i, i + s.length());
			findFrom = i + s.length();
			try { pane.getHighlighter().addHighlight(i, i + s.length(), CURRENT); } catch (BadLocationException ignored) { }
			return true;
		}
		public boolean replace(String q, String with) {
			String sel = pane.getSelectedText();
			if (sel != null && q != null && sel.equalsIgnoreCase(q)) {
				pane.replaceSelection(with);
				findFrom = pane.getCaretPosition();
			}
			return find(q);
		}
		public int replaceAll(String q, String with) {
			if (q == null || q.isEmpty()) return 0;
			String t = text(), tl = t.toLowerCase(), s = q.toLowerCase();
			StringBuilder out = new StringBuilder();
			int n = 0, from = 0;
			for (int i = tl.indexOf(s); i >= 0; i = tl.indexOf(s, from)) { out.append(t, from, i).append(with); from = i + s.length(); n++; }
			if (n > 0) {
				out.append(t.substring(from));
				grouping = true; groupBase = text();
				try { ((AbstractDocument) pane.getDocument()).replace(0, pane.getDocument().getLength(), out.toString(), null); } catch (BadLocationException ignored) { }

				grouping = false;
			}
			highlight(with);
			return n;
		}
	}

	public static DockDesktop dockDesktop() { return new DockDesktop(); }
	public static TabBar tabBar(String... labels) { return new TabBar(labels); }

	// Standalone widget factories, so panels that are not DockPanels (IDE panes, dialogs) can use the
	// same CompactUi chrome instead of raw Swing buttons, labels, readouts, sliders and text fields.
	public static Button button(String text, Runnable onClick) { Button b = new Button(text, false, null); b.action = onClick; return b; }
	public static Button toggle(String text, boolean initial, Consumer<Boolean> onToggle) { Button b = new Button(text, true, onToggle); b.on = initial; return b; }
	public static Label label(String text) { return new Label(text, SwingConstants.LEFT); }
	/** Label whose text is aligned horizontally ({@link SwingConstants#LEFT}, {@code CENTER} or {@code RIGHT}). */
	public static Label label(String text, int align) { return new Label(text, align); }
	public static Readout readout(String text) { return new Readout(text); }
	public static Slider slider(boolean vertical, double value, DoubleConsumer onChange) { return new Slider(vertical, value, onChange); }
	public static TextField textField(String placeholder) { return new TextField(placeholder, null); }

	/**
	 * Composable desktop container supporting magnetically snapping, independently draggable
	 * {@link DockPanel}s with docked-cluster primary-cluster group movement and detach/re-dock.
	 */
	/**
	 * Compact drop-down selector in the shared CompactUi style: a sunken LCD-dark field showing the
	 * selected item, a raised arrow button, and a popup list with hover, keyboard highlight and the
	 * selected row marked. Mouse: click opens/closes, click or drag-release picks a row. Keyboard
	 * (when focused): Up/Down change the selection while closed, Enter/Space/F4 or Alt+Down open,
	 * Up/Down/Home/End/Page move the highlight, Enter picks, Escape closes, typing a letter jumps.
	 * The popup is hosted on the nearest {@link DockDesktop} (or the window content pane) so it can
	 * extend past the panel edge, and it counts as an interactive control for DockPanel dispatch.
	 */
	public static final class Dropdown extends JComponent {
		public static final int ROW_H = 14;
		public static final int MAX_VISIBLE_ROWS = 10;
		/** Upper bound for the open popup list width; longer rows are clipped at the popup edge. */
		public static final int MAX_POPUP_W = 360;
		/** Upper bound for the closed field's natural width. */
		public static final int MAX_CLOSED_W = 280;
		final List<String> items = new ArrayList<>();
		int selected = -1;
		int highlight = -1;
		int scroll = 0;
		boolean open = false;
		boolean hover = false;
		boolean pressed = false;
		Consumer<Integer> onChange;
		Consumer<String> onSelect;
		DropdownPopup popup;
		Container popupHost;

		public Dropdown(String[] items, Consumer<Integer> onChange) {
			this.onChange = onChange;
			setItems(items);
			setFocusable(true);
			enableEvents(AWTEvent.KEY_EVENT_MASK);
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			addMouseListener(new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
				@Override public void mouseExited(MouseEvent e) { hover = false; pressed = false; repaint(); }
				@Override public void mousePressed(MouseEvent e) {
					if (e.getButton() != MouseEvent.BUTTON1) return;
					requestFocusInWindow();
					pressed = true;
					togglePopup();
					repaint();
				}
				@Override public void mouseReleased(MouseEvent e) { pressed = false; repaint(); }
			});
			addMouseMotionListener(new MouseMotionAdapter() {
				@Override public void mouseDragged(MouseEvent e) {
					// Dragging out of the closed field onto the popup list highlights rows under the pointer.
					if (!open || popup == null) return;
					Point p = SwingUtilities.convertPoint(Dropdown.this, e.getPoint(), popup);
					popup.hoverAt(p.x, p.y);
				}
			});
			addFocusListener(new FocusAdapter() {
				@Override public void focusLost(FocusEvent e) { if (open && e.getOppositeComponent() != popup) closePopup(); repaint(); }
				@Override public void focusGained(FocusEvent e) { repaint(); }
			});
			addHierarchyListener(e -> {
				if ((e.getChangeFlags() & HierarchyEvent.DISPLAYABILITY_CHANGED) != 0 && !isDisplayable()) closePopup();
			});
		}

		/** Natural closed width: widest item plus text padding and the arrow button, clamped to a compact range. */
		int preferredClosedWidth() {
			FontMetrics fm = getFontMetrics(font(9, true));
			int w = 0;
			for (String s : items) w = Math.max(w, fm.stringWidth(s));
			return Math.max(60, Math.min(MAX_CLOSED_W, w + 8 + 16));
		}

		@Override public Dimension getPreferredSize() {
			if (isPreferredSizeSet()) return super.getPreferredSize();
			return new Dimension(preferredClosedWidth(), 18);
		}

		@Override public Dimension getMaximumSize() {
			if (isMaximumSizeSet()) return super.getMaximumSize();
			Dimension p = getPreferredSize();
			return new Dimension(p.width, p.height);
		}

		// ------------------------------------------------------------ model
		public List<String> items() { return Collections.unmodifiableList(items); }
		public int itemCount() { return items.size(); }
		public Dropdown setItems(String... next) { return setItems(next == null ? List.of() : Arrays.asList(next)); }
		public Dropdown setItems(List<String> next) {
			items.clear();
			if (next != null) for (String s : next) items.add(s == null ? "" : s);
			if (selected >= items.size()) selected = items.isEmpty() ? -1 : items.size() - 1;
			if (selected < 0 && !items.isEmpty()) selected = 0;
			highlight = selected;
			scroll = 0;
			if (open) layoutPopup();
			repaint();
			return this;
		}
		public int selectedIndex() { return selected; }
		public String selectedItem() { return selected >= 0 && selected < items.size() ? items.get(selected) : null; }
		/** Programmatic selection; does not fire callbacks. */
		public Dropdown setSelectedIndex(int index) {
			if (index < -1 || index >= items.size()) return this;
			selected = index;
			if (!open) highlight = selected;
			repaint();
			if (popup != null) popup.repaint();
			return this;
		}
		public Dropdown setSelectedItem(String item) {
			int i = items.indexOf(item);
			return i >= 0 ? setSelectedIndex(i) : this;
		}
		public Dropdown onChange(Consumer<Integer> cb) { onChange = cb; return this; }
		public Dropdown onSelect(Consumer<String> cb) { onSelect = cb; return this; }
		public boolean isPopupOpen() { return open; }
		public int highlightIndex() { return highlight; }
		/** The open popup list component, or null while closed. */
		public JComponent popupList() { return open ? popup : null; }

		/** User selection: updates the index, closes the popup and fires {@code onChange} / {@code onSelect}. */
		public void choose(int index) {
			if (index < 0 || index >= items.size()) { closePopup(); return; }
			boolean changed = index != selected;
			selected = index;
			highlight = index;
			closePopup();
			repaint();
			if (changed) {
				if (onChange != null) onChange.accept(index);
				if (onSelect != null) onSelect.accept(items.get(index));
			}
		}

		// ------------------------------------------------------------ popup
		public void togglePopup() { if (open) closePopup(); else openPopup(); }

		public void openPopup() {
			if (open || items.isEmpty()) return;
			Container host = popupHostFor();
			if (host == null) return;
			popupHost = host;
			if (popup == null) popup = new DropdownPopup();
			open = true;
			highlight = selected >= 0 ? selected : 0;
			scroll = Math.max(0, Math.min(highlight - visibleRows() / 2, items.size() - visibleRows()));
			if (host instanceof JLayeredPane lp) lp.add(popup, JLayeredPane.POPUP_LAYER);
			else { host.add(popup); host.setComponentZOrder(popup, 0); }
			layoutPopup();
			host.repaint();
			repaint();
		}

		public void closePopup() {
			if (!open) return;
			open = false;
			if (popup != null && popup.getParent() != null) {
				Container p = popup.getParent();
				p.remove(popup);
				p.repaint();
			}
			highlight = selected;
			repaint();
		}

		Container popupHostFor() {
			for (Container c = getParent(); c != null; c = c.getParent()) if (c instanceof DockDesktop) return c;
			java.awt.Window w = SwingUtilities.getWindowAncestor(this);
			// The window's layered pane (POPUP_LAYER), never the content pane: the content pane uses
			// BorderLayout, which stretches an added popup over its whole CENTER area, and it reports
			// optimized drawing even though the popup overlaps its siblings, so sibling repaints (e.g. a
			// live app view repainting every frame) paint straight over the popup and hide it.
			if (w instanceof RootPaneContainer rp) return rp.getLayeredPane();
			Container top = getParent();
			while (top != null && top.getParent() != null && !(top.getParent() instanceof java.awt.Window)) top = top.getParent();
			return top;
		}

		int visibleRows() { return Math.max(1, Math.min(MAX_VISIBLE_ROWS, items.size())); }

		void layoutPopup() {
			if (popup == null || popupHost == null) return;
			Point origin = SwingUtilities.convertPoint(this, 0, 0, popupHost);
			int rows = visibleRows();
			int ph = rows * ROW_H + 4;
			int pw = Math.max(getWidth(), preferredPopupWidth());
			// Keep the list compact: never wider than MAX_POPUP_W unless the closed field itself is wider,
			// and never wider than the host.
			pw = Math.min(pw, Math.max(getWidth(), MAX_POPUP_W));
			if (popupHost.getWidth() > 0) pw = Math.min(pw, popupHost.getWidth());
			int y = origin.y + getHeight();
			if (y + ph > popupHost.getHeight() && origin.y - ph >= 0) y = origin.y - ph;
			int x = Math.max(0, Math.min(origin.x, popupHost.getWidth() - pw));
			popup.setBounds(x, y, pw, ph);
			popup.revalidate();
			popup.repaint();
		}

		int preferredPopupWidth() {
			FontMetrics fm = getFontMetrics(font(8, true));
			int w = 0;
			for (String s : items) w = Math.max(w, fm.stringWidth(s));
			return w + 22;
		}

		void ensureHighlightVisible() {
			int rows = visibleRows();
			if (highlight < scroll) scroll = highlight;
			else if (highlight >= scroll + rows) scroll = highlight - rows + 1;
			scroll = Math.max(0, Math.min(scroll, Math.max(0, items.size() - rows)));
		}

		void moveHighlight(int delta) {
			if (items.isEmpty()) return;
			highlight = Math.max(0, Math.min(items.size() - 1, (highlight < 0 ? 0 : highlight) + delta));
			ensureHighlightVisible();
			if (popup != null) popup.repaint();
		}

		/** Key handling lives in processKeyEvent so it also runs for synthetic events on undisplayed components. */
		@Override protected void processKeyEvent(KeyEvent e) {
			if (e.getID() == KeyEvent.KEY_PRESSED) handleKey(e);
			super.processKeyEvent(e);
		}

		/**
		 * Applies a key press ({@link KeyEvent} VK_* code, modifier mask) exactly as the keyboard does.
		 * Returns true when the dropdown handled the key.
		 */
		public boolean keyPressed(int keyCode, int modifiers) {
			KeyEvent e = new KeyEvent(this, KeyEvent.KEY_PRESSED, System.currentTimeMillis(), modifiers, keyCode, KeyEvent.CHAR_UNDEFINED);
			boolean before = open;
			int sel = selected, hi = highlight;
			handleKey(e);
			return before != open || sel != selected || hi != highlight || e.isConsumed();
		}

		void handleKey(KeyEvent e) {
			int k = e.getKeyCode();
			if (!open) {
				if (k == KeyEvent.VK_ENTER || k == KeyEvent.VK_SPACE || k == KeyEvent.VK_F4
						|| (k == KeyEvent.VK_DOWN && e.isAltDown())) {
					openPopup();
				} else if (k == KeyEvent.VK_DOWN || k == KeyEvent.VK_UP) {
					int next = selected + (k == KeyEvent.VK_DOWN ? 1 : -1);
					if (next >= 0 && next < items.size()) choose(next);
				} else if (k == KeyEvent.VK_HOME && !items.isEmpty()) {
					choose(0);
				} else if (k == KeyEvent.VK_END && !items.isEmpty()) {
					choose(items.size() - 1);
				} else {
					jumpToTyped(e);
				}
			} else {
				switch (k) {
					case KeyEvent.VK_DOWN -> moveHighlight(1);
					case KeyEvent.VK_UP -> moveHighlight(-1);
					case KeyEvent.VK_PAGE_DOWN -> moveHighlight(visibleRows());
					case KeyEvent.VK_PAGE_UP -> moveHighlight(-visibleRows());
					case KeyEvent.VK_HOME -> { highlight = 0; ensureHighlightVisible(); if (popup != null) popup.repaint(); }
					case KeyEvent.VK_END -> { highlight = items.size() - 1; ensureHighlightVisible(); if (popup != null) popup.repaint(); }
					case KeyEvent.VK_ENTER, KeyEvent.VK_SPACE -> choose(highlight);
					case KeyEvent.VK_ESCAPE, KeyEvent.VK_F4 -> closePopup();
					case KeyEvent.VK_TAB -> closePopup();
					default -> jumpToTyped(e);
				}
			}
			e.consume();
		}

		void jumpToTyped(KeyEvent e) {
			char ch = e.getKeyChar();
			if (ch == KeyEvent.CHAR_UNDEFINED || !Character.isLetterOrDigit(ch) || e.isControlDown() || e.isAltDown()) return;
			String prefix = String.valueOf(Character.toLowerCase(ch));
			int start = (open ? highlight : selected) + 1;
			for (int i = 0; i < items.size(); i++) {
				int idx = Math.floorMod(start + i, items.size());
				if (items.get(idx).toLowerCase(Locale.ROOT).startsWith(prefix)) {
					if (open) { highlight = idx; ensureHighlightVisible(); if (popup != null) popup.repaint(); }
					else choose(idx);
					return;
				}
			}
		}

		// ------------------------------------------------------------ painting
		@Override protected void paintComponent(Graphics g0) {
			Graphics2D g = (Graphics2D) g0;
			int w = getWidth(), h = getHeight();
			g.setColor(hover || open ? blend(LCD_BG, BG_HI, 0.35f) : LCD_BG);
			g.fillRect(0, 0, w, h);
			bevel(g, 0, 0, w, h, true);
			int bw = Math.min(h, 14);
			int bx = w - bw - 1;
			// Raised arrow button
			g.setPaint(new GradientPaint(bx, 1, pressed || open ? THUMB_DK : THUMB, bx, h - 1, pressed || open ? BG_LO : THUMB_DK));
			g.fillRect(bx, 2, bw - 1, h - 4);
			bevel(g, bx, 2, bw - 1, h - 4, pressed || open);
			g.setColor(INK);
			int cx = bx + (bw - 1) / 2, cy = h / 2;
			for (int i = 0; i < 3; i++) g.drawLine(cx - 2 + i, cy - 1 + i, cx + 2 - i, cy - 1 + i);
			// Selected text
			String text = selectedItem();
			g.setFont(font(h >= 16 ? 9 : 8, true));
			FontMetrics fm = g.getFontMetrics();
			Shape old = g.getClip();
			g.clipRect(3, 1, Math.max(0, bx - 5), h - 2);
			g.setColor(text == null ? TEXT_DIM : LED);
			g.drawString(text == null ? "-" : text, 4, (h + fm.getAscent() - fm.getDescent()) / 2);
			g.setClip(old);
			if (isFocusOwner()) {
				g.setColor(ACCENT);
				g.drawRect(1, 1, w - 3, h - 3);
			}
		}

		/** Popup list drawn under (or above) the field. */
		final class DropdownPopup extends JComponent {
			int hoverRow = -1;
			DropdownPopup() {
				setFocusable(false);
				setOpaque(true);
				addMouseListener(new MouseAdapter() {
					@Override public void mousePressed(MouseEvent e) { hoverAt(e.getX(), e.getY()); }
					@Override public void mouseReleased(MouseEvent e) {
						int row = rowAt(e.getX(), e.getY());
						if (row >= 0) choose(row);
					}
					@Override public void mouseExited(MouseEvent e) { hoverRow = -1; repaint(); }
				});
				addMouseMotionListener(new MouseMotionAdapter() {
					@Override public void mouseMoved(MouseEvent e) { hoverAt(e.getX(), e.getY()); }
					@Override public void mouseDragged(MouseEvent e) { hoverAt(e.getX(), e.getY()); }
				});
				addMouseWheelListener(e -> {
					scroll += e.getWheelRotation();
					scroll = Math.max(0, Math.min(scroll, Math.max(0, items.size() - visibleRows())));
					repaint();
				});
			}

			int rowAt(int x, int y) {
				if (x < 0 || y < 2 || x >= getWidth() || y >= getHeight() - 2) return -1;
				int row = scroll + (y - 2) / ROW_H;
				return row >= 0 && row < items.size() ? row : -1;
			}

			void hoverAt(int x, int y) {
				int row = rowAt(x, y);
				if (row != hoverRow) { hoverRow = row; repaint(); }
				if (row >= 0 && row != highlight) { highlight = row; repaint(); }
			}

			@Override protected void paintComponent(Graphics g0) {
				Graphics2D g = (Graphics2D) g0;
				int w = getWidth(), h = getHeight();
				g.setColor(LCD_BG);
				g.fillRect(0, 0, w, h);
				g.setFont(font(8, true));
				FontMetrics fm = g.getFontMetrics();
				int rows = visibleRows();
				for (int r = 0; r < rows; r++) {
					int idx = scroll + r;
					if (idx >= items.size()) break;
					int y = 2 + r * ROW_H;
					if (idx == highlight) {
						g.setColor(SEL);
						g.fillRect(2, y, w - 4, ROW_H);
					} else if (idx == hoverRow) {
						g.setColor(blend(LCD_BG, SEL, 0.5f));
						g.fillRect(2, y, w - 4, ROW_H);
					}
					g.setColor(idx == selected ? LED : TEXT);
					if (idx == selected) g.drawString("•", 4, y + (ROW_H + fm.getAscent() - fm.getDescent()) / 2);
					Shape oldClip = g.getClip();
					g.clipRect(12, y, Math.max(0, w - 12 - (items.size() > rows ? 6 : 3)), ROW_H);
					g.drawString(items.get(idx), 12, y + (ROW_H + fm.getAscent() - fm.getDescent()) / 2);
					g.setClip(oldClip);
				}
				if (items.size() > rows) {
					int trackH = h - 4;
					int thumbH = Math.max(6, trackH * rows / items.size());
					int thumbY = 2 + (trackH - thumbH) * scroll / Math.max(1, items.size() - rows);
					g.setColor(BG_LO); g.fillRect(w - 4, 2, 2, trackH);
					g.setColor(THUMB); g.fillRect(w - 4, thumbY, 2, thumbH);
				}
				bevel(g, 0, 0, w, h, false);
				g.setColor(EDGE_LO);
				g.drawRect(0, 0, w - 1, h - 1);
			}
		}
	}

	/**
	 * Reusable styled tab strip for the CompactUi standard library: a row of crisp monospace tabs with an
	 * active-tab highlight, hover state, optional per-tab badge/indicator, mouse selection and keyboard
	 * navigation (Left/Right, Home/End, Enter/Space). Because it handles its own mouse input it counts as an
	 * interactive child control, so presses and drags on it never move or resize a hosting {@link DockPanel}.
	 */
	public static final class TabBar extends JComponent {
		/** One tab: stable id, visible label, optional badge text and optional indicator dot. */
		public static final class Tab {
			final String id;
			String label;
			String badge = "";
			boolean indicator = false;
			Color indicatorColor = LED;
			Tab(String id, String label) { this.id = id; this.label = label; }
			public String id() { return id; }
			public String label() { return label; }
			public String badge() { return badge; }
		}

		public static final int PAD_X = 9;
		public static final int GAP = 2;
		final List<Tab> tabs = new ArrayList<>();
		int selected = -1;
		int focused = -1;
		int hover = -1;
		boolean pressed = false;
		Consumer<String> onSelect;
		Consumer<Integer> onChange;

		public TabBar(String... labels) {
			if (labels != null) for (String l : labels) addTab(l, l);
			setFocusable(true);
			// Left/Right/Home/End belong to the tab strip while it has focus, not to focus traversal.
			setFocusTraversalKeysEnabled(false);
			enableEvents(AWTEvent.KEY_EVENT_MASK);
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			setOpaque(false);
			addMouseListener(new MouseAdapter() {
				@Override public void mousePressed(MouseEvent e) {
					if (e.getButton() != MouseEvent.BUTTON1) return;
					requestFocusInWindow();
					pressed = true;
					int i = tabIndexAt(e.getX(), e.getY());
					if (i >= 0) { focused = i; selectByUser(i); }
					repaint();
				}
				@Override public void mouseReleased(MouseEvent e) {
					pressed = false;
					int i = tabIndexAt(e.getX(), e.getY());
					// A press that slid onto another tab activates it on release.
					if (i >= 0 && i != selected) { focused = i; selectByUser(i); }
					repaint();
				}
				@Override public void mouseExited(MouseEvent e) { hover = -1; pressed = false; repaint(); }
			});
			addMouseMotionListener(new MouseMotionAdapter() {
				@Override public void mouseMoved(MouseEvent e) { setHover(tabIndexAt(e.getX(), e.getY())); }
				@Override public void mouseDragged(MouseEvent e) { setHover(tabIndexAt(e.getX(), e.getY())); }
			});
			addFocusListener(new FocusAdapter() {
				@Override public void focusGained(FocusEvent e) { if (focused < 0) focused = selected; repaint(); }
				@Override public void focusLost(FocusEvent e) { repaint(); }
			});
		}

		void setHover(int i) { if (i != hover) { hover = i; repaint(); } }

		// ------------------------------------------------------------ model
		public TabBar addTab(String id, String label) {
			tabs.add(new Tab(id == null ? "" : id, label == null ? "" : label));
			if (selected < 0) { selected = 0; focused = 0; }
			revalidate();
			repaint();
			return this;
		}
		public TabBar setTabs(String... idsAndLabels) {
			tabs.clear();
			selected = -1;
			focused = -1;
			hover = -1;
			return addAll(idsAndLabels);
		}
		TabBar addAll(String... labels) { if (labels != null) for (String l : labels) addTab(l, l); return this; }
		public int tabCount() { return tabs.size(); }
		public List<String> tabIds() { List<String> out = new ArrayList<>(); for (Tab t : tabs) out.add(t.id); return out; }
		public String tabId(int index) { return index >= 0 && index < tabs.size() ? tabs.get(index).id : null; }
		public String tabLabel(int index) { return index >= 0 && index < tabs.size() ? tabs.get(index).label : null; }
		public TabBar setTabLabel(String id, String label) { int i = indexOf(id); if (i >= 0) { tabs.get(i).label = label == null ? "" : label; repaint(); } return this; }
		public int indexOf(String id) { for (int i = 0; i < tabs.size(); i++) if (tabs.get(i).id.equals(id)) return i; return -1; }
		public int selectedIndex() { return selected; }
		public String selectedId() { return tabId(selected); }
		public int focusedIndex() { return focused; }
		public int hoverIndex() { return hover; }

		/** Optional small badge (for example a count) drawn after a tab's label; empty or null clears it. */
		public TabBar setBadge(String id, String badge) { int i = indexOf(id); if (i >= 0) { tabs.get(i).badge = badge == null ? "" : badge; repaint(); } return this; }
		public String badge(String id) { int i = indexOf(id); return i >= 0 ? tabs.get(i).badge : ""; }
		/** Optional status dot drawn before a tab's label. */
		public TabBar setIndicator(String id, boolean on) { return setIndicator(id, on, LED); }
		public TabBar setIndicator(String id, boolean on, Color color) {
			int i = indexOf(id);
			if (i >= 0) { tabs.get(i).indicator = on; tabs.get(i).indicatorColor = color == null ? LED : color; repaint(); }
			return this;
		}
		public boolean indicator(String id) { int i = indexOf(id); return i >= 0 && tabs.get(i).indicator; }

		public TabBar onSelect(Consumer<String> cb) { onSelect = cb; return this; }
		public TabBar onChange(Consumer<Integer> cb) { onChange = cb; return this; }

		/** Programmatic selection by index; does not fire callbacks. */
		public TabBar setSelectedIndex(int index) {
			if (index < 0 || index >= tabs.size()) return this;
			selected = index;
			focused = index;
			repaint();
			return this;
		}
		/** Programmatic selection by id; does not fire callbacks. Unknown ids are ignored. */
		public TabBar setSelectedId(String id) { return setSelectedIndex(indexOf(id)); }

		/** User selection (mouse or keyboard): updates the selection and fires callbacks when it changed. */
		public void selectByUser(int index) {
			if (index < 0 || index >= tabs.size()) return;
			boolean changed = index != selected;
			selected = index;
			focused = index;
			repaint();
			if (changed) {
				if (onChange != null) onChange.accept(index);
				if (onSelect != null) onSelect.accept(tabs.get(index).id);
			}
		}
		public void selectByUser(String id) { selectByUser(indexOf(id)); }

		// ------------------------------------------------------------ geometry / hit testing
		Font tabFont() { return font(getHeight() >= 16 ? 8 : 7, true); }

		int textWidth(Tab t, FontMetrics fm) {
			int w = fm.stringWidth(t.label);
			if (t.indicator) w += 8;
			if (!t.badge.isEmpty()) w += fm.stringWidth(t.badge) + 7;
			return w;
		}

		/** Bounds of tab {@code index} within the strip; tabs are sized to their content and shrink evenly when cramped. */
		public Rectangle tabBounds(int index) {
			if (index < 0 || index >= tabs.size()) return new Rectangle();
			FontMetrics fm = getFontMetrics(tabFont());
			int n = tabs.size();
			int[] widths = new int[n];
			int total = GAP * (n - 1);
			for (int i = 0; i < n; i++) { widths[i] = textWidth(tabs.get(i), fm) + PAD_X * 2; total += widths[i]; }
			int avail = getWidth();
			if (avail > 0 && total > avail) {
				int each = Math.max(8, (avail - GAP * (n - 1)) / n);
				for (int i = 0; i < n; i++) widths[i] = Math.min(widths[i], each);
			}
			int x = 0;
			for (int i = 0; i < index; i++) x += widths[i] + GAP;
			return new Rectangle(x, 0, widths[index], getHeight());
		}

		/** Index of the tab under a point in this component, or -1 when the point is on no tab. */
		public int tabIndexAt(int x, int y) {
			if (y < 0 || y >= getHeight() || x < 0) return -1;
			for (int i = 0; i < tabs.size(); i++) {
				Rectangle r = tabBounds(i);
				if (x >= r.x && x < r.x + r.width) return i;
			}
			return -1;
		}

		/** Preferred width needed to show every tab at its natural size. */
		public int preferredWidth() {
			FontMetrics fm = getFontMetrics(tabFont());
			int total = 0;
			for (Tab t : tabs) total += textWidth(t, fm) + PAD_X * 2;
			return total + GAP * Math.max(0, tabs.size() - 1);
		}

		@Override public Dimension getPreferredSize() { return new Dimension(preferredWidth(), 18); }

		// ------------------------------------------------------------ keyboard
		/** Key handling lives in processKeyEvent so it also runs for synthetic events on undisplayed components. */
		@Override protected void processKeyEvent(KeyEvent e) {
			if (e.getID() == KeyEvent.KEY_PRESSED) handleKey(e);
			super.processKeyEvent(e);
		}

		/**
		 * Applies a key press ({@link KeyEvent} VK_* code) exactly as the keyboard does.
		 * Returns true when the tab strip handled the key.
		 */
		public boolean keyPressed(int keyCode) {
			KeyEvent e = new KeyEvent(this, KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, keyCode, KeyEvent.CHAR_UNDEFINED);
			return handleKey(e);
		}

		boolean handleKey(KeyEvent e) {
			if (tabs.isEmpty()) return false;
			int k = e.getKeyCode();
			int cur = focused >= 0 ? focused : Math.max(0, selected);
			int next;
			switch (k) {
				case KeyEvent.VK_LEFT -> next = Math.max(0, cur - 1);
				case KeyEvent.VK_RIGHT -> next = Math.min(tabs.size() - 1, cur + 1);
				case KeyEvent.VK_HOME -> next = 0;
				case KeyEvent.VK_END -> next = tabs.size() - 1;
				case KeyEvent.VK_ENTER, KeyEvent.VK_SPACE -> { selectByUser(cur); e.consume(); return true; }
				default -> { return false; }
			}
			// Arrow / Home / End navigation moves focus and activates the tab, like a standard tab strip.
			focused = next;
			selectByUser(next);
			e.consume();
			return true;
		}

		// ------------------------------------------------------------ painting
		@Override protected void paintComponent(Graphics g0) {
			Graphics2D g = (Graphics2D) g0.create();
			int w = getWidth(), h = getHeight();
			g.setFont(tabFont());
			FontMetrics fm = g.getFontMetrics();
			// Baseline rail the tabs sit on.
			g.setColor(EDGE_LO);
			g.drawLine(0, h - 1, w - 1, h - 1);
			for (int i = 0; i < tabs.size(); i++) {
				Tab t = tabs.get(i);
				Rectangle r = tabBounds(i);
				boolean active = i == selected;
				int top = active ? 0 : 2;
				int bottom = active ? h : h - 1;
				if (active) {
					g.setPaint(new GradientPaint(0, top, TITLE_TOP, 0, bottom, TITLE_BOT));
				} else if (i == hover) {
					g.setColor(blend(BG_HI, EDGE_HI, 0.25f));
				} else {
					g.setColor(BG_LO);
				}
				g.fillRect(r.x, top, r.width, bottom - top);
				// Crisp borders: light top/left, dark right; the active tab opens onto the content below.
				g.setColor(active ? EDGE_HI : blend(BG_HI, EDGE_HI, 0.35f));
				g.drawLine(r.x, top, r.x + r.width - 1, top);
				g.drawLine(r.x, top, r.x, bottom - 1);
				g.setColor(EDGE_LO);
				g.drawLine(r.x + r.width - 1, top, r.x + r.width - 1, bottom - 1);
				if (!active) { g.setColor(EDGE_LO); g.drawLine(r.x, h - 1, r.x + r.width - 1, h - 1); }
				if (active) {
					g.setColor(ACCENT);
					g.fillRect(r.x + 1, 0, r.width - 2, 2);
				}
				if (isFocusOwner() && i == focused) {
					g.setColor(blend(active ? TITLE_TEXT : TEXT, ACCENT, 0.5f));
					Stroke old = g.getStroke();
					g.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1f, new float[]{1f, 2f}, 0f));
					g.drawRect(r.x + 2, top + 3, r.width - 5, bottom - top - 6);
					g.setStroke(old);
				}
				int tx = r.x + PAD_X;
				int ty = (top + bottom + fm.getAscent() - fm.getDescent()) / 2 + (active ? 1 : 0);
				Shape clip = g.getClip();
				g.clipRect(r.x + 1, 0, Math.max(0, r.width - 2), h);
				if (t.indicator) {
					g.setColor(t.indicatorColor);
					g.fillRect(tx, ty - fm.getAscent() / 2 - 2, 5, 5);
					g.setColor(EDGE_LO);
					g.drawRect(tx, ty - fm.getAscent() / 2 - 2, 5, 5);
					tx += 8;
				}
				g.setColor(active ? TITLE_TEXT : (i == hover ? TEXT : TEXT_DIM));
				g.drawString(t.label, tx, ty);
				tx += fm.stringWidth(t.label);
				if (!t.badge.isEmpty()) {
					int bw = fm.stringWidth(t.badge) + 5;
					int bh = Math.min(10, h - 6);
					int by = (top + bottom - bh) / 2 + (active ? 1 : 0);
					g.setColor(active ? ACCENT : THUMB_DK);
					g.fillRect(tx + 4, by, bw, bh);
					g.setColor(INK);
					g.drawString(t.badge, tx + 6, by + bh - 2);
				}
				g.setClip(clip);
			}
			g.dispose();
		}
	}

	public static final class DockDesktop extends JLayeredPane {
		public static final int SNAP_DIST = 6;
		private final List<DockPanel> panels = new ArrayList<>();
		private final Map<String, DockPanel> byId = new LinkedHashMap<>();
		private int nextLayer = 10;
		private DockPanel draggingPanel;
		private int dragOffsetX, dragOffsetY;
		private int dragStartPanelX, dragStartPanelY;
		private boolean dragStartedDocked;
		private Rectangle snapGuide;

		/** Kind of the single interaction locked on mouse press. */
		public enum InteractionKind { NONE, CONTROL, RESIZE, MOVE }

		/**
		 * The one exclusive interaction resolved on mouse press and locked until mouse release.
		 * {@code targets} is the single resolved target set: the child control, the panels sharing the
		 * dragged docked wall(s) (or the one panel for a free edge), or the one moving cluster.
		 */
		public static final class InteractionSession {
			final InteractionKind kind;
			final DockPanel panel;
			final Component control;
			final int edges;
			final List<DockPanel> targets;
			InteractionSession(InteractionKind kind, DockPanel panel, Component control, int edges, List<DockPanel> targets) {
				this.kind = kind;
				this.panel = panel;
				this.control = control;
				this.edges = edges;
				this.targets = Collections.unmodifiableList(new ArrayList<>(targets));
			}
			public InteractionKind kind() { return kind; }
			public DockPanel panel() { return panel; }
			public Component control() { return control; }
			public int edges() { return edges; }
			public List<DockPanel> targets() { return targets; }
		}

		private InteractionSession session;
		/** Initial bounds {x, y, w, h} of every panel in the locked move cluster, snapshotted at press. */
		private final Map<DockPanel, int[]> moveOrigins = new IdentityHashMap<>();
		private final List<DockPanel> moveCluster = new ArrayList<>();
		/** Snap candidate locked for the current move, so competing snap targets cannot alternate mid-drag. */
		private int stickySnapKind = 0;
		private DockPanel stickySnapPanel;

		/** The interaction currently locked by a mouse press, or null when idle. */
		public InteractionSession activeInteraction() { return session; }

		void lockSession(InteractionSession s) { session = s; }

		void clearSession(DockPanel p) {
			if (session != null && (p == null || session.panel == p)) session = null;
		}

		/** Locks a child-control interaction: no panel move or resize may start until release. */
		InteractionSession lockControl(DockPanel p, Component control) {
			session = new InteractionSession(InteractionKind.CONTROL, p, control, 0, List.of());
			return session;
		}

		/** Tolerance for treating two panel edges as docked flush on the same seam. */
		static final int SEAM_TOL = 2;

		/**
		 * Panels meeting on one seam: {@code before} panels end at the seam (right / bottom edge),
		 * {@code after} panels start at the seam (left / top edge).
		 */
		static final class SeamGroup {
			final boolean vertical;
			final int seam;
			final List<DockPanel> before = new ArrayList<>();
			final List<DockPanel> after = new ArrayList<>();
			final Map<DockPanel, int[]> origins = new IdentityHashMap<>();
			SeamGroup(boolean vertical, int seam) { this.vertical = vertical; this.seam = seam; }
			boolean contains(DockPanel p) { return before.contains(p) || after.contains(p); }
			List<DockPanel> members() {
				List<DockPanel> all = new ArrayList<>(before);
				for (DockPanel a : after) if (!all.contains(a)) all.add(a);
				return all;
			}
		}

		private static int seamStart(DockPanel p, boolean vertical) { return vertical ? p.px : p.py; }
		private static int seamEnd(DockPanel p, boolean vertical) { return vertical ? p.px + p.fullW : p.py + p.curH; }
		private static int spanStart(DockPanel p, boolean vertical) { return vertical ? p.py : p.px; }
		private static int spanEnd(DockPanel p, boolean vertical) { return vertical ? p.py + p.curH : p.px + p.fullW; }

		private static boolean spansOverlap(DockPanel a, DockPanel b, boolean vertical) {
			return spanStart(a, vertical) < spanEnd(b, vertical) && spanStart(b, vertical) < spanEnd(a, vertical);
		}

		/**
		 * Resolves the single docked wall at {@code seam} that {@code p}'s dragged edge belongs to: the
		 * connected set of visible panels whose edges lie flush on that seam, grown transitively along the
		 * seam so T-junctions (e.g. two side-by-side panes above one wide pane) stay one wall.
		 * Returns null when no other panel sits on the opposite side of that edge (a free edge).
		 * The initial bounds of every wall member are snapshotted here, once, at press time.
		 */
		SeamGroup coupledSeam(DockPanel p, boolean vertical, int seam) {
			List<DockPanel> beforeC = new ArrayList<>(), afterC = new ArrayList<>();
			for (DockPanel o : panels) {
				if (!o.isVisible()) continue;
				if (Math.abs(seamEnd(o, vertical) - seam) <= SEAM_TOL) beforeC.add(o);
				if (Math.abs(seamStart(o, vertical) - seam) <= SEAM_TOL) afterC.add(o);
			}
			boolean pBefore = beforeC.contains(p), pAfter = afterC.contains(p);
			if (!pBefore && !pAfter) return null;
			SeamGroup g = new SeamGroup(vertical, seam);
			if (pBefore) g.before.add(p);
			if (pAfter) g.after.add(p);
			boolean grew = true;
			while (grew) {
				grew = false;
				for (DockPanel b : beforeC) {
					if (g.before.contains(b)) continue;
					for (DockPanel a : g.after) {
						if (a != b && spansOverlap(a, b, vertical)) { g.before.add(b); grew = true; break; }
					}
				}
				for (DockPanel a : afterC) {
					if (g.after.contains(a)) continue;
					for (DockPanel b : g.before) {
						if (a != b && spansOverlap(a, b, vertical)) { g.after.add(a); grew = true; break; }
					}
				}
			}
			boolean opposite = false;
			if (pBefore) for (DockPanel a : g.after) if (a != p) opposite = true;
			if (pAfter) for (DockPanel b : g.before) if (b != p) opposite = true;
			if (!opposite) return null;
			for (DockPanel o : g.members()) o.rememberResizeOrigin();
			return g;
		}

		/** Clamps a seam coordinate once so every panel on the locked wall keeps its minimum size. */
		int clampSeam(SeamGroup g, int seam) {
			int lo = Integer.MIN_VALUE / 2, hi = Integer.MAX_VALUE / 2;
			for (DockPanel b : g.before) {
				int min = g.vertical ? b.minW : b.minH;
				lo = Math.max(lo, b.resizeOrigStart(g.vertical) + min);
			}
			for (DockPanel a : g.after) {
				int min = g.vertical ? a.minW : a.minH;
				hi = Math.min(hi, a.resizeOrigStart(g.vertical) + a.resizeOrigLen(g.vertical) - min);
			}
			int size = g.vertical ? getWidth() : getHeight();
			if (size > 0) {
				lo = Math.max(lo, 0);
				hi = Math.min(hi, size);
			}
			if (lo > hi) return g.seam;
			return Math.max(lo, Math.min(hi, seam));
		}

		public DockDesktop() {
			setLayout(null);
			setOpaque(true);
			setBackground(c(0x11151B));
		}

		public DockPanel addPanel(String id, String title, int x, int y, int w, int h, boolean primary) {
			DockPanel p = new DockPanel(this, id, title, x, y, w, h, primary);
			panels.add(p);
			byId.put(id, p);
			add(p, Integer.valueOf(nextLayer++));
			revalidate();
			repaint();
			return p;
		}

		public DockPanel panel(String id) { return byId.get(id); }
		public List<DockPanel> panels() { return Collections.unmodifiableList(panels); }

		public void bringToFront(DockPanel p) {
			if (p == null) return;
			setLayer(p, nextLayer++);
			moveToFront(p);
			repaint();
		}

		public void setPanelVisible(String id, boolean visible) {
			DockPanel p = byId.get(id);
			if (p != null) p.setPanelVisible(visible);
		}

		public boolean togglePanel(String id) {
			DockPanel p = byId.get(id);
			if (p == null) return false;
			boolean next = !p.isVisible();
			p.setPanelVisible(next);
			return next;
		}

		public void beginDrag(DockPanel p, int desktopX, int desktopY) {
			if (p == null) return;
			bringToFront(p);
			draggingPanel = p;
			dragOffsetX = desktopX - p.px;
			dragOffsetY = desktopY - p.py;
			dragStartPanelX = p.px;
			dragStartPanelY = p.py;
			dragStartedDocked = !p.primary && p.leader != null;
			snapGuide = null;
			stickySnapKind = 0;
			stickySnapPanel = null;
			// Lock the single moving cluster and snapshot its initial bounds once, at press time.
			moveCluster.clear();
			moveOrigins.clear();
			if (dragStartedDocked) {
				moveCluster.add(p);
			} else {
				DockPanel root = p.rootLeader();
				moveCluster.add(root);
				collectFollowers(root, moveCluster);
				if (!moveCluster.contains(p)) moveCluster.add(p);
			}
			for (DockPanel m : moveCluster) moveOrigins.put(m, new int[]{m.px, m.py, m.fullW, m.curH});
			if (session == null || session.kind != InteractionKind.MOVE || session.panel != p) {
				session = new InteractionSession(InteractionKind.MOVE, p, null, 0, moveCluster);
			}
		}

		private static void collectFollowers(DockPanel p, List<DockPanel> out) {
			for (DockPanel f : p.followers) {
				if (!out.contains(f)) {
					out.add(f);
					collectFollowers(f, out);
				}
			}
		}

		private boolean inMoveCluster(DockPanel o) {
			return moveCluster.contains(o);
		}

		public void dragTo(DockPanel p, int desktopX, int desktopY) {
			if (p == null || draggingPanel != p) return;
			int rawX = desktopX - dragOffsetX;
			int rawY = desktopY - dragOffsetY;

			// Secondary docked panel stays attached until pulled past SNAP_DIST, then detaches cleanly.
			if (dragStartedDocked && p.leader != null) {
				int pullX = Math.abs(rawX - dragStartPanelX);
				int pullY = Math.abs(rawY - dragStartPanelY);
				if (pullX <= SNAP_DIST && pullY <= SNAP_DIST) {
					snapGuide = new Rectangle(p.px, p.py, p.fullW, p.curH);
					repaint();
					return;
				}
				p.detach();
				dragStartedDocked = false;
			}

			SnapResult sr = computeSnap(p, rawX, rawY);
			snapGuide = sr.guide;
			translateLockedCluster(p, sr.x, sr.y);
			if (!p.primary) {
				if (sr.target != null) {
					DockPanel anchor = sr.target.rootLeader();
					if (anchor != p && !p.isFollower(anchor)) {
						p.attachTo(anchor);
					}
				} else {
					p.detach();
				}
			}
			repaint();
		}

		/**
		 * Places the dragged panel at (x, y) and every other member of the locked cluster at its
		 * press-time position plus the same delta, computed purely from the snapshot.
		 */
		private void translateLockedCluster(DockPanel p, int x, int y) {
			int[] origin = moveOrigins.get(p);
			if (origin == null || moveCluster.isEmpty()) {
				p.movePanel(x, y);
				return;
			}
			int dx = x - origin[0], dy = y - origin[1];
			for (DockPanel m : moveCluster) {
				int[] b = moveOrigins.get(m);
				if (b == null) continue;
				m.px = b[0] + dx;
				m.py = b[1] + dy;
				m.setBounds(m.px, m.py, m.fullW, m.curH);
			}
		}

		void clearSnapGuide() {
			snapGuide = null;
			repaint();
		}

		/**
		 * Magnetic snapping while resizing: each edge being dragged snaps (within SNAP_DIST) to the
		 * desktop bounds or to a neighbouring visible panel's matching edges.
		 * Returns {x, y, w, h}.
		 */
		int[] snapResizeEdges(DockPanel p, int edges, int x, int y, int w, int h) {
			return snapResizeEdges(p, edges, x, y, w, h, java.util.Set.of());
		}

		/** As above, but panels in {@code ignore} (the locked wall set) are never snap targets. */
		int[] snapResizeEdges(DockPanel p, int edges, int x, int y, int w, int h, java.util.Set<DockPanel> ignore) {
			int snap = SNAP_DIST;
			Rectangle guide = null;
			if ((edges & DockPanel.EDGE_RIGHT) != 0) {
				int right = x + w;
				int best = snap + 1, target = right;
				int dw = getWidth();
				if (dw > 0 && Math.abs(right - dw) < best) { best = Math.abs(right - dw); target = dw; }
				for (DockPanel o : panels) {
					if (o == p || !o.isVisible() || ignore.contains(o)) continue;
					for (int cand : new int[]{o.px, o.px + o.fullW}) {
						int d = Math.abs(right - cand);
						if (d <= snap && d < best) { best = d; target = cand; }
					}
				}
				if (best <= snap) { w = target - x; guide = new Rectangle(target - 1, y, 2, h); }
			}
			if ((edges & DockPanel.EDGE_LEFT) != 0) {
				int best = snap + 1, target = x;
				if (Math.abs(x) < best) { best = Math.abs(x); target = 0; }
				for (DockPanel o : panels) {
					if (o == p || !o.isVisible() || ignore.contains(o)) continue;
					for (int cand : new int[]{o.px, o.px + o.fullW}) {
						int d = Math.abs(x - cand);
						if (d <= snap && d < best) { best = d; target = cand; }
					}
				}
				if (best <= snap) { int right = x + w; x = target; w = right - x; guide = new Rectangle(target - 1, y, 2, h); }
			}
			if ((edges & DockPanel.EDGE_BOTTOM) != 0) {
				int bottom = y + h;
				int best = snap + 1, target = bottom;
				int dh = getHeight();
				if (dh > 0 && Math.abs(bottom - dh) < best) { best = Math.abs(bottom - dh); target = dh; }
				for (DockPanel o : panels) {
					if (o == p || !o.isVisible() || ignore.contains(o)) continue;
					for (int cand : new int[]{o.py, o.py + o.curH}) {
						int d = Math.abs(bottom - cand);
						if (d <= snap && d < best) { best = d; target = cand; }
					}
				}
				if (best <= snap) { h = target - y; guide = new Rectangle(x, target - 1, w, 2); }
			}
			if ((edges & DockPanel.EDGE_TOP) != 0) {
				int best = snap + 1, target = y;
				if (Math.abs(y) < best) { best = Math.abs(y); target = 0; }
				for (DockPanel o : panels) {
					if (o == p || !o.isVisible() || ignore.contains(o)) continue;
					for (int cand : new int[]{o.py, o.py + o.curH}) {
						int d = Math.abs(y - cand);
						if (d <= snap && d < best) { best = d; target = cand; }
					}
				}
				if (best <= snap) { int bottom = y + h; y = target; h = bottom - y; guide = new Rectangle(x, target - 1, w, 2); }
			}
			snapGuide = guide;
			repaint();
			return new int[]{x, y, w, h};
		}

		public void endDrag(DockPanel p) {
			if (draggingPanel == p) {
				draggingPanel = null;
				dragStartedDocked = false;
				snapGuide = null;
				moveCluster.clear();
				moveOrigins.clear();
				stickySnapKind = 0;
				stickySnapPanel = null;
				clearSession(p);
				repaint();
			}
		}

		private record SnapResult(int x, int y, DockPanel target, Rectangle guide) {}

		/** One magnetic snap option for a moving panel: which panel/desktop edge and the resulting position. */
		private record SnapCandidate(int kind, DockPanel target, int dist, int sx, int sy, Rectangle guide) {}

		private SnapResult computeSnap(DockPanel moving, int nx, int ny) {
			int w = moving.fullW, h = moving.curH;
			int sx = nx, sy = ny;

			// Snap to desktop bounds if laid out
			int dw = getWidth(), dh = getHeight();
			if (dw > 0 && dh > 0) {
				if (Math.abs(sx) <= SNAP_DIST) sx = 0;
				else if (Math.abs(sx + w - dw) <= SNAP_DIST) sx = dw - w;
				if (Math.abs(sy) <= SNAP_DIST) sy = 0;
				else if (Math.abs(sy + h - dh) <= SNAP_DIST) sy = dh - h;
			}

			List<SnapCandidate> candidates = new ArrayList<>();
			for (DockPanel o : panels) {
				if (o == moving || !o.isVisible() || moving.isFollower(o) || inMoveCluster(o)) continue;
				boolean xNear = nx < o.px + o.fullW + SNAP_DIST && nx + w > o.px - SNAP_DIST;
				boolean yNear = ny < o.py + o.curH + SNAP_DIST && ny + h > o.py - SNAP_DIST;
				if (xNear) {
					int dBelow = Math.abs(ny - (o.py + o.curH));
					if (dBelow <= SNAP_DIST) {
						int cy = o.py + o.curH, cx = alignAxis(nx, w, o.px, o.fullW);
						candidates.add(new SnapCandidate(1, o, dBelow, cx, cy,
							new Rectangle(Math.min(cx, o.px), cy - 1, Math.max(cx + w, o.px + o.fullW) - Math.min(cx, o.px), 2)));
					}
					int dAbove = Math.abs((ny + h) - o.py);
					if (dAbove <= SNAP_DIST) {
						int cy = o.py - h, cx = alignAxis(nx, w, o.px, o.fullW);
						candidates.add(new SnapCandidate(2, o, dAbove, cx, cy,
							new Rectangle(Math.min(cx, o.px), o.py - 1, Math.max(cx + w, o.px + o.fullW) - Math.min(cx, o.px), 2)));
					}
				}
				if (yNear) {
					int dRight = Math.abs(nx - (o.px + o.fullW));
					if (dRight <= SNAP_DIST) {
						int cx = o.px + o.fullW, cy = alignAxis(ny, h, o.py, o.curH);
						candidates.add(new SnapCandidate(3, o, dRight, cx, cy,
							new Rectangle(cx - 1, Math.min(cy, o.py), 2, Math.max(cy + h, o.py + o.curH) - Math.min(cy, o.py))));
					}
					int dLeft = Math.abs((nx + w) - o.px);
					if (dLeft <= SNAP_DIST) {
						int cx = o.px - w, cy = alignAxis(ny, h, o.py, o.curH);
						candidates.add(new SnapCandidate(4, o, dLeft, cx, cy,
							new Rectangle(o.px - 1, Math.min(cy, o.py), 2, Math.max(cy + h, o.py + o.curH) - Math.min(cy, o.py))));
					}
				}
			}

			// Keep the snap chosen on an earlier frame of this drag while it is still within range, so the
			// panel never jumps back and forth between two competing snap targets.
			SnapCandidate chosen = null;
			if (stickySnapKind != 0) {
				for (SnapCandidate c : candidates) {
					if (c.kind() == stickySnapKind && c.target() == stickySnapPanel) { chosen = c; break; }
				}
			}
			if (chosen == null) {
				int bestDist = SNAP_DIST + 1;
				for (SnapCandidate c : candidates) {
					if (c.dist() < bestDist) { bestDist = c.dist(); chosen = c; }
				}
			}
			if (chosen == null) {
				stickySnapKind = 0;
				stickySnapPanel = null;
				return new SnapResult(sx, sy, null, null);
			}
			stickySnapKind = chosen.kind();
			stickySnapPanel = chosen.target();
			return new SnapResult(chosen.sx(), chosen.sy(), chosen.target(), chosen.guide());
		}

		private static int alignAxis(int pos, int len, int otherPos, int otherLen) {
			if (Math.abs(pos - otherPos) <= SNAP_DIST) return otherPos;
			if (Math.abs((pos + len) - (otherPos + otherLen)) <= SNAP_DIST) return otherPos + otherLen - len;
			return pos;
		}

		@Override protected void paintComponent(Graphics g0) {
			super.paintComponent(g0);
			Graphics2D g = (Graphics2D) g0;
			g.setColor(getBackground());
			g.fillRect(0, 0, getWidth(), getHeight());
			g.setColor(c(0x1D232D));
			for (int x = 8; x < getWidth(); x += 16) {
				for (int y = 8; y < getHeight(); y += 16) g.fillRect(x, y, 1, 1);
			}
		}

		@Override public void paint(Graphics g0) {
			super.paint(g0);
			if (snapGuide != null) {
				Graphics2D g = (Graphics2D) g0;
				g.setColor(ACCENT);
				g.fillRect(snapGuide.x, snapGuide.y, snapGuide.width, snapGuide.height);
			}
		}
	}

	/**
	 * Independent draggable, shadeable, magnetically dockable panel hosted inside a {@link DockDesktop}.
	 */
	public static final class DockPanel extends JPanel {
		public static final int TITLE_H = 16;
		/** Width of the resize hit zone along every edge and corner. */
		public static final int RESIZE_GRIP = 7;
		public static final int MIN_W = 64;
		public static final int MIN_H = 36;
		public static final int EDGE_LEFT = 1, EDGE_RIGHT = 2, EDGE_TOP = 4, EDGE_BOTTOM = 8;
		final DockDesktop desktop;
		final String id;
		final String title;
		final boolean primary;
		int fullW, fullH;
		int px, py, curH;
		boolean shaded;
		int minW = MIN_W, minH = MIN_H;
		int resizeEdges = 0;
		int resizeStartX, resizeStartY, resizeStartW, resizeStartH, resizePressX, resizePressY;
		boolean resizing = false;
		int resizeOrigX, resizeOrigY, resizeOrigW, resizeOrigH;
		/** Docked wall locked at press for the dragged vertical / horizontal edge (null when that edge is free). */
		DockDesktop.SeamGroup resizeSeamX, resizeSeamY;
		/** True while a press that landed on an interactive child control owns the pointer. */
		boolean controlCaptured = false;
		DockPanel leader;
		final List<DockPanel> followers = new ArrayList<>();
		Consumer<Boolean> onVisibilityChange;

		DockPanel(DockDesktop desktop, String id, String title, int x, int y, int w, int h, boolean primary) {
			this.desktop = desktop;
			this.id = id;
			this.title = title;
			this.primary = primary;
			this.px = x;
			this.py = y;
			this.fullW = w;
			this.fullH = h;
			this.curH = h;
			setLayout(null);
			setOpaque(true);
			setBackground(BG);
			setBounds(x, y, w, h);
			installDrag();
		}

		public String id() { return id; }
		public boolean isPrimary() { return primary; }
		public int panelX() { return px; }
		public int panelY() { return py; }
		public int panelW() { return fullW; }
		public int panelH() { return curH; }
		public boolean isShaded() { return shaded; }
		public DockPanel minSize(int w, int h) { minW = Math.max(24, w); minH = Math.max(TITLE_H + 4, h); return this; }
		public int minWidth() { return minW; }
		public int minHeight() { return minH; }
		public boolean isResizing() { return resizing; }

		void rememberResizeOrigin() {
			resizeOrigX = px;
			resizeOrigY = py;
			resizeOrigW = fullW;
			resizeOrigH = shaded ? curH : fullH;
		}
		int resizeOrigStart(boolean vertical) { return vertical ? resizeOrigX : resizeOrigY; }
		int resizeOrigLen(boolean vertical) { return vertical ? resizeOrigW : resizeOrigH; }

		/** Edges (bit mask of EDGE_*) under a point in panel coordinates, or 0 when not on a resize grip. */
		public int resizeEdgeAt(int x, int y) {
			int w = getWidth(), h = getHeight();
			if (x < 0 || y < 0 || x >= w || y >= h) return 0;
			int edges = 0;
			if (x < RESIZE_GRIP) edges |= EDGE_LEFT;
			else if (x >= w - RESIZE_GRIP) edges |= EDGE_RIGHT;
			if (y < RESIZE_GRIP) edges |= EDGE_TOP;
			else if (y >= h - RESIZE_GRIP && !shaded) edges |= EDGE_BOTTOM;
			// The title-bar buttons sit at the top-right; keep them clickable.
			if ((edges & EDGE_TOP) != 0 && x >= w - 24) edges &= ~EDGE_TOP;
			return edges;
		}

		public static int cursorForEdges(int edges) {
			return switch (edges) {
				case EDGE_LEFT -> Cursor.W_RESIZE_CURSOR;
				case EDGE_RIGHT -> Cursor.E_RESIZE_CURSOR;
				case EDGE_TOP -> Cursor.N_RESIZE_CURSOR;
				case EDGE_BOTTOM -> Cursor.S_RESIZE_CURSOR;
				case EDGE_LEFT | EDGE_TOP -> Cursor.NW_RESIZE_CURSOR;
				case EDGE_RIGHT | EDGE_TOP -> Cursor.NE_RESIZE_CURSOR;
				case EDGE_LEFT | EDGE_BOTTOM -> Cursor.SW_RESIZE_CURSOR;
				case EDGE_RIGHT | EDGE_BOTTOM -> Cursor.SE_RESIZE_CURSOR;
				default -> Cursor.DEFAULT_CURSOR;
			};
		}

		/** Starts a resize from {@code edges}; {@code desktopX/Y} are desktop coordinates of the press. */
		public void beginResize(int edges, int desktopX, int desktopY) {
			if (edges == 0) return;
			desktop.bringToFront(this);
			resizing = true;
			resizeEdges = edges;
			resizeStartX = px;
			resizeStartY = py;
			resizeStartW = fullW;
			resizeStartH = fullH;
			resizePressX = desktopX;
			resizePressY = desktopY;
			rememberResizeOrigin();
			// Resolve, once at press time, whether each dragged axis is a docked wall or a free edge.
			resizeSeamX = null;
			resizeSeamY = null;
			if ((edges & (EDGE_LEFT | EDGE_RIGHT)) != 0) {
				int seam = (edges & EDGE_LEFT) != 0 ? px : px + fullW;
				resizeSeamX = desktop.coupledSeam(this, true, seam);
			}
			if ((edges & (EDGE_TOP | EDGE_BOTTOM)) != 0) {
				int seam = (edges & EDGE_TOP) != 0 ? py : py + curH;
				resizeSeamY = desktop.coupledSeam(this, false, seam);
			}
			List<DockPanel> targets = new ArrayList<>();
			targets.add(this);
			if (resizeSeamX != null) for (DockPanel o : resizeSeamX.members()) if (!targets.contains(o)) targets.add(o);
			if (resizeSeamY != null) for (DockPanel o : resizeSeamY.members()) if (!targets.contains(o)) targets.add(o);
			desktop.lockSession(new DockDesktop.InteractionSession(DockDesktop.InteractionKind.RESIZE, this, null, edges, targets));
		}

		/** Panels locked to the current resize (the docked wall set, or just this panel for free edges). */
		public List<DockPanel> resizeTargets() {
			DockDesktop.InteractionSession s = desktop.activeInteraction();
			return s != null && s.kind() == DockDesktop.InteractionKind.RESIZE ? s.targets() : List.of();
		}

		/** Continues a resize; the pointer position is in desktop coordinates. */
		public void resizeTo(int desktopX, int desktopY) {
			if (!resizing) return;
			int dx = desktopX - resizePressX;
			int dy = desktopY - resizePressY;
			if (resizeSeamX != null || resizeSeamY != null) {
				resizeCoupled(dx, dy);
				return;
			}
			int nx = resizeStartX, ny = resizeStartY, nw = resizeStartW, nh = resizeStartH;
			if ((resizeEdges & EDGE_RIGHT) != 0) nw = resizeStartW + dx;
			if ((resizeEdges & EDGE_LEFT) != 0) { nx = resizeStartX + dx; nw = resizeStartW - dx; }
			if ((resizeEdges & EDGE_BOTTOM) != 0) nh = resizeStartH + dy;
			if ((resizeEdges & EDGE_TOP) != 0) { ny = resizeStartY + dy; nh = resizeStartH - dy; }

			if (nw < minW) {
				if ((resizeEdges & EDGE_LEFT) != 0) nx = resizeStartX + resizeStartW - minW;
				nw = minW;
			}
			if (nh < minH) {
				if ((resizeEdges & EDGE_TOP) != 0) ny = resizeStartY + resizeStartH - minH;
				nh = minH;
			}

			int[] snapped = desktop.snapResizeEdges(this, resizeEdges, nx, ny, nw, nh);
			nx = snapped[0]; ny = snapped[1]; nw = snapped[2]; nh = snapped[3];
			if (nw < minW) {
				if ((resizeEdges & EDGE_LEFT) != 0) nx += nw - minW;
				nw = minW;
			}
			if (nh < minH) {
				if ((resizeEdges & EDGE_TOP) != 0) ny += nh - minH;
				nh = minH;
			}
			setPanelBounds(nx, ny, nw, nh);
		}

		/**
		 * Resize when at least one dragged edge belongs to a docked wall: every panel on that wall moves
		 * with the seam. Each frame is computed from the press origin, the current pointer and the
		 * bounds snapshotted at press, and the seam delta is clamped once for the whole locked wall.
		 * A free edge of a corner drag keeps single-panel resizing with magnetic snapping, ignoring
		 * panels that belong to the locked wall set.
		 */
		private void resizeCoupled(int dx, int dy) {
			int nx = resizeStartX, ny = resizeStartY, nw = resizeStartW, nh = resizeStartH;
			int freeEdges = resizeEdges;
			if (resizeSeamX != null) freeEdges &= ~(EDGE_LEFT | EDGE_RIGHT);
			if (resizeSeamY != null) freeEdges &= ~(EDGE_TOP | EDGE_BOTTOM);
			if (freeEdges != 0) {
				if ((freeEdges & EDGE_RIGHT) != 0) nw = resizeStartW + dx;
				if ((freeEdges & EDGE_LEFT) != 0) { nx = resizeStartX + dx; nw = resizeStartW - dx; }
				if ((freeEdges & EDGE_BOTTOM) != 0) nh = resizeStartH + dy;
				if ((freeEdges & EDGE_TOP) != 0) { ny = resizeStartY + dy; nh = resizeStartH - dy; }
				if (nw < minW) { if ((freeEdges & EDGE_LEFT) != 0) nx = resizeStartX + resizeStartW - minW; nw = minW; }
				if (nh < minH) { if ((freeEdges & EDGE_TOP) != 0) ny = resizeStartY + resizeStartH - minH; nh = minH; }
				java.util.Set<DockPanel> locked = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
				if (resizeSeamX != null) locked.addAll(resizeSeamX.members());
				if (resizeSeamY != null) locked.addAll(resizeSeamY.members());
				int[] snapped = desktop.snapResizeEdges(this, freeEdges, nx, ny, nw, nh, locked);
				nx = snapped[0]; ny = snapped[1]; nw = snapped[2]; nh = snapped[3];
				if (nw < minW) {
					if ((freeEdges & EDGE_LEFT) != 0) nx += nw - minW;
					nw = minW;
				}
				if (nh < minH) {
					if ((freeEdges & EDGE_TOP) != 0) ny += nh - minH;
					nh = minH;
				}
			} else {
				desktop.clearSnapGuide();
			}

			int seamX = resizeSeamX != null ? desktop.clampSeam(resizeSeamX, resizeSeamX.seam + dx) : 0;
			int seamY = resizeSeamY != null ? desktop.clampSeam(resizeSeamY, resizeSeamY.seam + dy) : 0;
			if (resizeSeamX != null) {
				if ((resizeEdges & EDGE_LEFT) != 0) { nw = resizeStartX + resizeStartW - seamX; nx = seamX; }
				else nw = seamX - resizeStartX;
			}
			if (resizeSeamY != null) {
				if ((resizeEdges & EDGE_TOP) != 0) { nh = resizeStartY + resizeStartH - seamY; ny = seamY; }
				else nh = seamY - resizeStartY;
			}

			// Every other locked panel: recompute from its own press-time bounds.
			java.util.LinkedHashSet<DockPanel> others = new java.util.LinkedHashSet<>();
			if (resizeSeamX != null) others.addAll(resizeSeamX.members());
			if (resizeSeamY != null) others.addAll(resizeSeamY.members());
			others.remove(this);
			for (DockPanel o : others) {
				int ox = o.resizeOrigX, oy = o.resizeOrigY, ow = o.resizeOrigW, oh = o.resizeOrigH;
				if (resizeSeamX != null) {
					if (resizeSeamX.before.contains(o)) ow = seamX - o.resizeOrigX;
					if (resizeSeamX.after.contains(o)) { ox = seamX; ow = o.resizeOrigX + o.resizeOrigW - seamX; }
				}
				if (resizeSeamY != null) {
					if (resizeSeamY.before.contains(o)) oh = seamY - o.resizeOrigY;
					if (resizeSeamY.after.contains(o)) { oy = seamY; oh = o.resizeOrigY + o.resizeOrigH - seamY; }
				}
				o.setPanelBounds(ox, oy, ow, oh);
				o.doLayout();
			}
			setPanelBounds(nx, ny, nw, nh);
			doLayout();
		}

		public void endResize() {
			resizing = false;
			resizeEdges = 0;
			resizeSeamX = null;
			resizeSeamY = null;
			desktop.clearSession(this);
			desktop.clearSnapGuide();
		}

		/** Sets position and unshaded size. Shaded panels keep the title-bar height on screen. */
		public void setPanelBounds(int x, int y, int w, int h) {
			px = x;
			py = y;
			fullW = Math.max(1, w);
			fullH = Math.max(1, h);
			curH = shaded ? TITLE_H : fullH;
			setBounds(px, py, fullW, curH);
			revalidate();
			repaint();
			desktop.repaint();
		}

		/**
		 * Resize grip under a point, even when a child component covers that point — unless the deepest
		 * child there is an interactive control, which keeps its own mouse events even near the border.
		 */
		@Override public Component getComponentAt(int x, int y) {
			if (resizeEdgeAt(x, y) != 0 && interactiveControlAt(x, y) == null) return this;
			return super.getComponentAt(x, y);
		}

		/** Deepest descendant at a point in this panel's coordinates, or this panel itself. */
		Component deepestAt(int x, int y) {
			Component c = this;
			int cx = x, cy = y;
			while (c instanceof Container ct) {
				Component next = null;
				Component[] kids = ct.getComponents();
				for (Component k : kids) {
					if (k.isVisible() && cx >= k.getX() && cy >= k.getY() && cx < k.getX() + k.getWidth() && cy < k.getY() + k.getHeight()) {
						next = k;
						break;
					}
				}
				if (next == null) break;
				cx -= next.getX();
				cy -= next.getY();
				c = next;
			}
			return c;
		}

		/** The interactive child control under a panel point, or null when the point is panel chrome/background. */
		Component interactiveControlAt(int x, int y) {
			Component c = deepestAt(x, y);
			for (Component k = c; k != null && k != this; k = k.getParent()) {
				if (isInteractiveControl(k)) return k;
			}
			return null;
		}

		/**
		 * Interactive = a CompactUi input widget, a Swing input component, or any component that handles
		 * its own mouse input. The panel's own cursor-tracking hook does not count.
		 */
		static boolean isInteractiveControl(Component c) {
			if (c == null || c instanceof DockPanel || c instanceof DockDesktop) return false;
			if (c instanceof Slider || c instanceof Button || c instanceof TreeView || c instanceof TextField || c instanceof TextArea) return true;
			if (c instanceof javax.swing.JSlider || c instanceof javax.swing.JScrollBar || c instanceof javax.swing.JComboBox
					|| c instanceof javax.swing.text.JTextComponent || c instanceof javax.swing.AbstractButton
					|| c instanceof javax.swing.JList || c instanceof javax.swing.JTable || c instanceof javax.swing.JTree) return true;
			String hook = DockPanel.class.getName();
			for (MouseListener ml : c.getMouseListeners()) if (!ml.getClass().getName().startsWith(hook)) return true;
			for (MouseMotionListener ml : c.getMouseMotionListeners()) if (!ml.getClass().getName().startsWith(hook)) return true;
			return false;
		}
		public DockPanel leader() { return leader; }
		public List<DockPanel> followers() { return Collections.unmodifiableList(followers); }
		public DockPanel onVisibilityChange(Consumer<Boolean> cb) { this.onVisibilityChange = cb; return this; }

		public DockPanel rootLeader() {
			DockPanel cur = this;
			while (cur.leader != null) cur = cur.leader;
			return cur;
		}

		boolean isFollower(DockPanel candidate) {
			for (DockPanel f : followers) if (f == candidate || f.isFollower(candidate)) return true;
			return false;
		}

		public DockPanel dockBelow(DockPanel other) {
			movePanel(other.px, other.py + other.curH);
			attachTo(other.rootLeader());
			return this;
		}
		public DockPanel dockAbove(DockPanel other) {
			movePanel(other.px, other.py - curH);
			attachTo(other.rootLeader());
			return this;
		}
		public DockPanel dockRight(DockPanel other) {
			movePanel(other.px + other.fullW, other.py);
			attachTo(other.rootLeader());
			return this;
		}
		public DockPanel dockLeft(DockPanel other) {
			movePanel(other.px - fullW, other.py);
			attachTo(other.rootLeader());
			return this;
		}

		public void attachTo(DockPanel newLeader) {
			if (newLeader == null || newLeader == this || isFollower(newLeader)) return;
			if (leader == newLeader) return;
			detach();
			leader = newLeader;
			newLeader.followers.add(this);
		}

		public void detach() {
			if (leader != null) {
				leader.followers.remove(this);
				leader = null;
			}
		}

		public void movePanel(int x, int y) {
			int dx = x - px, dy = y - py;
			px = x; py = y;
			setBounds(px, py, fullW, curH);
			if (dx != 0 || dy != 0) {
				for (DockPanel f : new ArrayList<>(followers)) {
					f.movePanel(f.px + dx, f.py + dy);
				}
			}
		}

		public void setPanelVisible(boolean visible) {
			if (isVisible() == visible) return;
			setVisible(visible);
			if (onVisibilityChange != null) onVisibilityChange.accept(visible);
			desktop.repaint();
		}

		public void toggleShade() {
			shaded = !shaded;
			curH = shaded ? TITLE_H : fullH;
			setBounds(px, py, fullW, curH);
			for (Component c : getComponents()) c.setVisible(!shaded);
			repaint();
			desktop.repaint();
		}

		public Button button(int x, int y, int w, int h, String text, Runnable onClick) {
			Button b = new Button(text, false, null); b.action = onClick; return place(b, x, y, w, h);
		}
		public Button toggle(int x, int y, int w, int h, String text, boolean initial, Consumer<Boolean> onToggle) {
			Button b = new Button(text, true, onToggle); b.on = initial; return place(b, x, y, w, h);
		}
		public Label label(int x, int y, int w, String text) { return label(x, y, w, text, SwingConstants.LEFT); }
		public Label label(int x, int y, int w, String text, int align) { return place(new Label(text, align), x, y, w, 10); }
		public Readout readout(int x, int y, int w, int h, String text) { return place(new Readout(text), x, y, w, h); }
		public Slider slider(int x, int y, int w, int h, double value, DoubleConsumer onChange) { return place(new Slider(h > w, value, onChange), x, y, w, h); }
		public Canvas canvas(int x, int y, int w, int h, Painter painter) { return place(new Canvas(painter), x, y, w, h); }
		public <T> TreeView<T> tree(int x, int y, int w, int h, Consumer<TreeNode<T>> onSelect) { return place(new TreeView<T>(onSelect), x, y, w, h); }
		public <T extends JComponent> T component(int x, int y, int w, int h, T comp) { return place(comp, x, y, w, h); }
		public Dropdown dropdown(int x, int y, int w, int h, String[] items, Consumer<Integer> onChange) { return place(new Dropdown(items, onChange), x, y, w, h); }
		public TabBar tabBar(int x, int y, int w, int h, String... labels) { return place(new TabBar(labels), x, y, w, h); }
		private <T extends JComponent> T place(T k, int x, int y, int w, int h) { k.setBounds(x, y, w, h); add(k); return k; }

		private MouseAdapter cursorTracker;

		private void installDrag() {
			MouseAdapter ma = new MouseAdapter() {
				@Override public void mousePressed(MouseEvent e) {
					desktop.bringToFront(DockPanel.this);
					if (e.getButton() != MouseEvent.BUTTON1) return;
					Point local = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), DockPanel.this);
					controlCaptured = false;
					// Priority 1: an interactive child control owns the press; no panel session starts.
					Component hit = e.getComponent() == DockPanel.this ? interactiveControlAt(local.x, local.y) : null;
					if (e.getComponent() != DockPanel.this && isInteractiveSource(e.getComponent())) hit = e.getComponent();
					if (hit != null) {
						controlCaptured = true;
						desktop.lockControl(DockPanel.this, hit);
						return;
					}
					// Priority 2: resize grip (docked wall or free edge, resolved inside beginResize).
					int grip = resizeEdgeAt(local.x, local.y);
					if (grip != 0) {
						Point rp = SwingUtilities.convertPoint(DockPanel.this, local, desktop);
						beginResize(grip, rp.x, rp.y);
						return;
					}
					// Priority 3: title-bar move of the single docked cluster.
					if (local.y >= TITLE_H) return;
					int bx = local.x, r = fullW;
					if (!primary && bx >= r - 12 && bx < r - 3) { setPanelVisible(false); return; }
					if (bx >= r - 22 && bx < r - 13) { toggleShade(); return; }
					if (e.getClickCount() == 2) { toggleShade(); return; }
					Point pt = SwingUtilities.convertPoint(DockPanel.this, local, desktop);
					desktop.beginDrag(DockPanel.this, pt.x, pt.y);
				}
				@Override public void mouseDragged(MouseEvent e) {
					if (controlCaptured) return;
					DockDesktop.InteractionSession s = desktop.activeInteraction();
					if (s != null && s.kind() == DockDesktop.InteractionKind.CONTROL) return;
					Point pt = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), desktop);
					if (resizing) { resizeTo(pt.x, pt.y); return; }
					desktop.dragTo(DockPanel.this, pt.x, pt.y);
				}
				@Override public void mouseReleased(MouseEvent e) {
					if (controlCaptured) {
						controlCaptured = false;
						desktop.clearSession(DockPanel.this);
						return;
					}
					if (resizing) { endResize(); return; }
					desktop.endDrag(DockPanel.this);
				}
				@Override public void mouseMoved(MouseEvent e) {
					updateResizeCursor(e);
				}
			};
			addMouseListener(ma);
			addMouseMotionListener(ma);
			cursorTracker = new MouseAdapter() {
				@Override public void mouseMoved(MouseEvent e) { updateResizeCursor(e); }
			};
			// Children cover most of the panel, so track their motion too for resize cursors near the edges.
			addContainerListener(new java.awt.event.ContainerAdapter() {
				@Override public void componentAdded(java.awt.event.ContainerEvent e) { hookResizeCursor(e.getChild(), ma); }
			});
		}

		private boolean isInteractiveSource(Component c) {
			for (Component k = c; k != null && k != this; k = k.getParent()) {
				if (isInteractiveControl(k)) return true;
			}
			return false;
		}

		private void hookResizeCursor(Component c, MouseAdapter ma) {
			// Children only report pointer motion for resize cursors. Press/drag/release on a child are
			// never forwarded to the panel, so a control drag cannot move or resize the panel behind it.
			c.addMouseMotionListener(cursorTracker);
			if (c instanceof Container ct) {
				for (Component k : ct.getComponents()) hookResizeCursor(k, ma);
				ct.addContainerListener(new java.awt.event.ContainerAdapter() {
					@Override public void componentAdded(java.awt.event.ContainerEvent e) { hookResizeCursor(e.getChild(), ma); }
				});
			}
		}

		private void updateResizeCursor(MouseEvent e) {
			Point pt = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), this);
			int edges = resizeEdgeAt(pt.x, pt.y);
			setCursor(Cursor.getPredefinedCursor(cursorForEdges(edges)));
		}

		@Override protected void paintComponent(Graphics g0) {
			Graphics2D g = (Graphics2D) g0;
			int w = getWidth(), h = getHeight();
			g.setColor(BG); g.fillRect(0, 0, w, h);
			bevel(g, 0, 0, w, h, false);
			g.setPaint(new GradientPaint(0, 1, primary ? TITLE_TOP : TITLE_OFF_TOP, 0, TITLE_H, primary ? TITLE_BOT : TITLE_OFF_BOT));
			g.fillRect(1, 1, w - 2, TITLE_H - 1);
			g.setColor(EDGE_LO); g.drawLine(1, TITLE_H, w - 2, TITLE_H);
			g.setFont(font(9, true));
			String tag = leader != null ? " [DOCKED]" : (primary ? " [ANCHOR]" : "");
			g.setColor(TITLE_TEXT);
			g.drawString(title + tag, 6, 11);
			// Shade button
			miniBtn(g, w - 21, 4, "_");
			// Close/hide button for secondary panels
			if (!primary) miniBtn(g, w - 11, 4, "x");
		}

		private static void miniBtn(Graphics2D g, int x, int y, String sym) {
			g.setColor(BG_HI); g.fillRect(x, y, 8, 8);
			bevel(g, x, y, 8, 8, false);
			g.setColor(TEXT);
			if ("_".equals(sym)) g.drawLine(x + 2, y + 5, x + 5, y + 5);
			else { g.drawLine(x + 2, y + 2, x + 5, y + 5); g.drawLine(x + 5, y + 2, x + 2, y + 5); }
		}
	}

	public static void renderPng(Path out, Window... wins) throws Exception {
		double scale = 2; int pad = 16;
		int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;
		for (Window w : wins) {
			minX = Math.min(minX, w.px); minY = Math.min(minY, w.py);
			maxX = Math.max(maxX, w.px + w.fullW); maxY = Math.max(maxY, w.py + w.curH);
		}
		int W = maxX - minX + pad * 2, H = maxY - minY + pad * 2;
		BufferedImage img = new BufferedImage((int) (W * scale), (int) (H * scale), BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		g.scale(scale, scale);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
		g.setPaint(new GradientPaint(0, 0, c(0x171A20), 0, H, c(0x0B0C0F)));
		g.fillRect(0, 0, W, H);
		for (Window w : wins) {
			Graphics2D gw = (Graphics2D) g.create();
			gw.translate(pad + w.px - minX, pad + w.py - minY);
			for (int i = 4; i >= 1; i--) { gw.setColor(new Color(0, 0, 0, 28)); gw.fillRect(i, i, w.fullW, w.curH); }
			layoutTree(w.chrome);
			w.chrome.printAll(gw);
			gw.dispose();
		}
		g.dispose();
		ImageIO.write(img, "png", out.toFile());
	}
	// ------------------------------------------------------------------
	// Shared Java syntax highlighting (editor + diff panes)
	// ------------------------------------------------------------------
	/** Syntax colours shared by every Java view: comments, strings/chars, numbers, keywords, types and annotations. */
	public static final Color SYNTAX_COMMENT = c(0x6E8574), SYNTAX_STRING = c(0xE8B95B), SYNTAX_NUMBER = c(0x69D6FF),
		SYNTAX_KEYWORD = c(0x7CB8FF), SYNTAX_TYPE = c(0x4EE887), SYNTAX_ANNOTATION = c(0xD7A0FF);

	private static final Set<String> JAVA_KEYWORDS = Set.of(
		"abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const", "continue",
		"default", "do", "double", "else", "enum", "extends", "final", "finally", "float", "for", "goto", "if",
		"implements", "import", "instanceof", "int", "interface", "long", "native", "new", "package", "private",
		"protected", "public", "record", "return", "short", "static", "strictfp", "super", "switch", "synchronized",
		"this", "throw", "throws", "transient", "try", "var", "void", "volatile", "while", "yield",
		"true", "false", "null"
	);

	private static final Pattern JAVA_TOKEN_PATTERN = Pattern.compile(
		"(//[^\\n]*)"                                   // 1 line comment
		+ "|(/\\*[\\s\\S]*?\\*/|/\\*[\\s\\S]*$)"            // 2 block comment (also an unterminated tail)
		+ "|(\"\"\"[\\s\\S]*?\"\"\"|\"(?:\\\\.|[^\"\\\\])*\"?)" // 3 text block or string (tolerates an unterminated tail)
		+ "|('(?:\\\\.|[^'\\\\])*')"                    // 4 char literal
		+ "|(@[A-Za-z_][A-Za-z0-9_]*)"                  // 5 annotation
		+ "|(\\b0[xX][0-9a-fA-F_]+[lL]?\\b|\\b\\d[\\d_]*(?:\\.\\d[\\d_]*)?(?:[eE][+-]?\\d+)?[fFdDlL]?\\b)" // 6 number
		+ "|(\\b[A-Za-z_][A-Za-z0-9_]*\\b)"              // 7 identifier
	);

	/**
	 * Tokenizes Java source into coloured {@link Span}s (offsets into {@code text}). Shared by the
	 * studio code editor and the DAG side-by-side diff panes so both colour code identically.
	 * Pass whole files (not single lines) so block comments and text blocks spanning lines are coloured correctly.
	 */
	public static List<Span> highlightJava(String text) {
		List<Span> spans = new ArrayList<>();
		if (text == null || text.isEmpty()) return spans;
		Matcher m = JAVA_TOKEN_PATTERN.matcher(text);
		while (m.find()) {
			Color color = null;
			if (m.group(1) != null || m.group(2) != null) {
				color = SYNTAX_COMMENT;
			} else if (m.group(3) != null || m.group(4) != null) {
				color = SYNTAX_STRING;
			} else if (m.group(5) != null) {
				color = SYNTAX_ANNOTATION;
			} else if (m.group(6) != null) {
				color = SYNTAX_NUMBER;
			} else if (m.group(7) != null) {
				String word = m.group(7);
				if (JAVA_KEYWORDS.contains(word)) color = SYNTAX_KEYWORD;
				else if (Character.isUpperCase(word.charAt(0))) color = SYNTAX_TYPE;
			}
			if (color != null) spans.add(new Span(m.start(), m.end(), color));
		}
		return spans;
	}

	/** Standalone syntax-highlightable editor; tabs are drawn 4 spaces wide by default. */
	public static TextArea textArea() { return new TextArea(); }
	public static void layoutTree(Container c) { c.doLayout(); for (Component k : c.getComponents()) if (k instanceof Container) layoutTree((Container) k); }

	/** Scrollbar visibility policy shared by {@link ScrollView}. */
	public enum ScrollPolicy { AS_NEEDED, NEVER, ALWAYS }

	static UiScrollView.Policy toPolicy(ScrollPolicy p) {
		return switch (p) { case NEVER -> UiScrollView.Policy.NEVER; case ALWAYS -> UiScrollView.Policy.ALWAYS; default -> UiScrollView.Policy.AS_NEEDED; };
	}

	/**
	 * Pure CompactUi scroll container replacing Swing {@code JScrollPane}: custom horizontal and
	 * vertical scrollbars in the CompactUi style, mouse-wheel scrolling, thumb dragging, track-click
	 * page jumps, hover highlight, and {@link #syncScrollWith(ScrollView)} for two-pane diffs.
	 *
	 * <p>Scrolling logic lives in the platform-agnostic {@link UiScrollView}; this class is the thin
	 * Swing bridge that hosts a Swing content component inside a clipping viewport and paints the
	 * scrollbars through {@link SwingUiHost.SwingUiSurface}.
	 */
	@SuppressWarnings("serial")
	public static class ScrollView extends JComponent {
		final UiScrollView model = new UiScrollView();
		final Viewport viewport = new Viewport();
		JComponent content;
		boolean layingOut;

		public ScrollView(JComponent content) {
			setLayout(null);
			setOpaque(true);
			setBackground(LCD_BG);
			viewport.setLayout(null);
			viewport.setOpaque(true);
			viewport.setBackground(LCD_BG);
			add(viewport);
			if (content != null) content(content);
			MouseAdapter mouse = new MouseAdapter() {
				@Override public void mousePressed(MouseEvent e) { forward(UiEvent.Type.POINTER_DOWN, e); }
				@Override public void mouseReleased(MouseEvent e) { forward(UiEvent.Type.POINTER_UP, e); }
				@Override public void mouseDragged(MouseEvent e) { forward(UiEvent.Type.POINTER_DRAG, e); }
				@Override public void mouseMoved(MouseEvent e) { forward(UiEvent.Type.POINTER_MOVE, e); }
				@Override public void mouseExited(MouseEvent e) { forward(UiEvent.Type.POINTER_EXIT, e); }
			};
			addMouseListener(mouse);
			addMouseMotionListener(mouse);
			addMouseWheelListener(this::wheel);
			model.onScroll(() -> { applyScroll(); viewport.repaint(); repaint(); });
		}

		public ScrollView content(JComponent c) {
			if (content != null) viewport.remove(content);
			content = c;
			if (c != null) viewport.add(c);
			revalidate();
			repaint();
			return this;
		}

		public JComponent content() { return content; }
		public UiScrollView model() { return model; }

		public ScrollView horizontalPolicy(ScrollPolicy p) { model.horizontalPolicy(toPolicy(p)); revalidate(); repaint(); return this; }
		public ScrollView verticalPolicy(ScrollPolicy p) { model.verticalPolicy(toPolicy(p)); revalidate(); repaint(); return this; }
		public ScrollView unitIncrement(int px) { model.unitIncrement(px, px); return this; }
		public ScrollView viewBackground(Color c) { viewport.setBackground(c); model.viewBackground(c.getRGB()); return this; }

		public int scrollX() { syncModel(); return model.scrollX(); }
		public int scrollY() { syncModel(); return model.scrollY(); }
		public int maxScrollX() { syncModel(); return model.maxScrollX(); }
		public int maxScrollY() { syncModel(); return model.maxScrollY(); }
		public int viewportWidth() { syncModel(); return model.viewportWidth(); }
		public int viewportHeight() { syncModel(); return model.viewportHeight(); }
		public int contentWidth() { syncModel(); return model.contentWidth(); }
		public int contentHeight() { syncModel(); return model.contentHeight(); }
		public boolean verticalBarVisible() { syncModel(); return model.verticalBarVisible(); }
		public boolean horizontalBarVisible() { syncModel(); return model.horizontalBarVisible(); }

		public void scrollTo(int x, int y) { syncModel(); model.scrollTo(x, y); applyScroll(); }
		public void scrollBy(int dx, int dy) { scrollTo(model.scrollX() + dx, model.scrollY() + dy); }
		public void setScrollY(int y) { scrollTo(model.scrollX(), y); }
		public void setScrollX(int x) { scrollTo(x, model.scrollY()); }

		/** Keep this view and {@code other} scrolled to the same offsets, in both directions. */
		public ScrollView syncScrollWith(ScrollView other) {
			if (other != null && other != this) {
				model.syncScrollWith(other.model);
				model.onScroll(other::applyScroll);
				other.model.onScroll(this::applyScroll);
			}
			return this;
		}

		public void onScroll(Runnable r) { model.onScroll(r); }

		/** Re-read sizes into the model and clamp the scroll offsets. */
		void syncModel() {
			model.w = getWidth();
			model.h = getHeight();
			Dimension pref = content == null ? new Dimension(0, 0) : content.getPreferredSize();
			model.contentW = Math.max(0, pref.width);
			model.contentH = Math.max(0, pref.height);
			model.clampScroll();
		}

		/** Position the content component according to the model. */
		void applyScroll() {
			if (content == null) return;
			int vw = model.viewportWidth(), vh = model.viewportHeight();
			int cw = Math.max(model.contentW, vw), ch = Math.max(model.contentH, vh);
			content.setBounds(-model.scrollX(), -model.scrollY(), cw, ch);
		}

		@Override public void doLayout() {
			layingOut = true;
			try {
				syncModel();
				viewport.setBounds(0, 0, model.viewportWidth(), model.viewportHeight());
				applyScroll();
				if (content != null) content.doLayout();
			} finally { layingOut = false; }
		}

		@Override public Dimension getPreferredSize() {
			if (isPreferredSizeSet()) return super.getPreferredSize();
			Dimension p = content == null ? new Dimension(40, 40) : content.getPreferredSize();
			return new Dimension(p.width + UiScrollView.BAR, p.height);
		}

		@Override protected void paintComponent(Graphics g0) {
			Graphics2D g = (Graphics2D) g0.create();
			try {
				syncModel();
				g.setColor(viewport.getBackground());
				g.fillRect(0, 0, getWidth(), getHeight());
				model.paintScrollbars(new SwingUiHost.SwingUiSurface(g));
			} finally { g.dispose(); }
		}

		void forward(UiEvent.Type t, MouseEvent e) {
			UiEvent ev = UiEvent.pointer(t, e.getX(), e.getY(), SwingUiHost.button(e), e.getClickCount())
					.modifiers(e.isShiftDown(), e.isControlDown(), e.isAltDown(), e.isMetaDown());
			syncModel();
			model.onEvent(ev);
			repaint();
		}

		void wheel(MouseWheelEvent e) {
			double rot = e.getPreciseWheelRotation();
			UiEvent ev = e.isShiftDown() ? UiEvent.wheel(e.getX(), e.getY(), rot, 0) : UiEvent.wheel(e.getX(), e.getY(), 0, rot);
			syncModel();
			if (model.onEvent(ev)) e.consume();
		}

		/** Clipping viewport that hosts the scrolled content and honours {@code scrollRectToVisible}. */
		final class Viewport extends JComponent {
			@Override public void doLayout() { applyScroll(); }

			@Override public void scrollRectToVisible(Rectangle r) {
				syncModel();
				model.scrollRectToVisible(r.x, r.y, r.width, r.height);
				applyScroll();
			}

			@Override protected void paintComponent(Graphics g) {
				g.setColor(getBackground());
				g.fillRect(0, 0, getWidth(), getHeight());
			}
		}
	}

	public static ScrollView scrollView(JComponent content) { return new ScrollView(content); }

	/**
	 * Pure CompactUi split container replacing Swing {@code JSplitPane}: two Swing children separated
	 * by a crisp draggable CompactUi divider, horizontal or vertical, with minimum pane sizes,
	 * hover/drag highlight and ratio persistence. Geometry and interaction live in {@link UiSplitPane}.
	 */
	@SuppressWarnings("serial")
	public static class SplitPane extends JComponent {
		final UiSplitPane model;

		public SplitPane(boolean horizontal, Component first, Component second) {
			model = new UiSplitPane(horizontal ? UiSplitPane.Orientation.HORIZONTAL : UiSplitPane.Orientation.VERTICAL);
			setLayout(null);
			setOpaque(true);
			setBackground(BG);
			if (first != null) add(first);
			if (second != null) add(second);
			MouseAdapter mouse = new MouseAdapter() {
				@Override public void mousePressed(MouseEvent e) { forward(UiEvent.Type.POINTER_DOWN, e); }
				@Override public void mouseReleased(MouseEvent e) { forward(UiEvent.Type.POINTER_UP, e); updateCursor(e.getX(), e.getY()); }
				@Override public void mouseDragged(MouseEvent e) { forward(UiEvent.Type.POINTER_DRAG, e); }
				@Override public void mouseMoved(MouseEvent e) { forward(UiEvent.Type.POINTER_MOVE, e); updateCursor(e.getX(), e.getY()); }
				@Override public void mouseExited(MouseEvent e) { forward(UiEvent.Type.POINTER_EXIT, e); }
			};
			addMouseListener(mouse);
			addMouseMotionListener(mouse);
		}

		public UiSplitPane model() { return model; }
		public SplitPane dividerSize(int px) { model.dividerSize(px); revalidate(); repaint(); return this; }
		public int dividerSize() { return model.dividerSize(); }
		public SplitPane minSizes(int first, int second) { model.minSizes(first, second); revalidate(); repaint(); return this; }
		public SplitPane dividerLocation(int px) { model.dividerLocation(px); revalidate(); repaint(); return this; }
		public SplitPane dividerRatio(double r) { model.dividerRatio(r); revalidate(); repaint(); return this; }
		public int dividerLocation() { syncModel(); return model.dividerLocation(); }
		public double ratio() { return model.ratio(); }
		public SplitPane onDividerMoved(Runnable r) { model.onDividerMoved(r); return this; }

		public Component first() { return getComponentCount() > 0 ? getComponent(0) : null; }
		public Component second() { return getComponentCount() > 1 ? getComponent(1) : null; }

		void syncModel() { model.w = getWidth(); model.h = getHeight(); }

		@Override public void doLayout() {
			syncModel();
			int[] a = model.firstBounds(), b = model.secondBounds();
			Component f = first(), s = second();
			if (f != null) { f.setBounds(a[0], a[1], a[2], a[3]); if (f instanceof Container fc) fc.doLayout(); }
			if (s != null) { s.setBounds(b[0], b[1], b[2], b[3]); if (s instanceof Container sc) sc.doLayout(); }
		}

		@Override public Dimension getPreferredSize() {
			if (isPreferredSizeSet()) return super.getPreferredSize();
			Component f = first(), s = second();
			Dimension a = f == null ? new Dimension() : f.getPreferredSize();
			Dimension b = s == null ? new Dimension() : s.getPreferredSize();
			int d = model.dividerSize();
			return model.horizontal() ? new Dimension(a.width + b.width + d, Math.max(a.height, b.height))
					: new Dimension(Math.max(a.width, b.width), a.height + b.height + d);
		}

		@Override public Dimension getMinimumSize() {
			int d = model.dividerSize();
			return model.horizontal() ? new Dimension(model.minFirst() + model.minSecond() + d, 10)
					: new Dimension(10, model.minFirst() + model.minSecond() + d);
		}

		@Override protected void paintComponent(Graphics g0) {
			Graphics2D g = (Graphics2D) g0.create();
			try {
				syncModel();
				g.setColor(getBackground());
				g.fillRect(0, 0, getWidth(), getHeight());
				model.paintDivider(new SwingUiHost.SwingUiSurface(g));
			} finally { g.dispose(); }
		}

		void forward(UiEvent.Type t, MouseEvent e) {
			UiEvent ev = UiEvent.pointer(t, e.getX(), e.getY(), SwingUiHost.button(e), e.getClickCount());
			syncModel();
			model.onEvent(ev);
			if (t == UiEvent.Type.POINTER_DRAG && model.dragging()) { revalidate(); doLayout(); }
			repaint();
		}

		void updateCursor(int x, int y) {
			syncModel();
			boolean over = UiScrollView.in(model.dividerBounds(), x, y);
			setCursor(Cursor.getPredefinedCursor(!over ? Cursor.DEFAULT_CURSOR
					: model.horizontal() ? Cursor.E_RESIZE_CURSOR : Cursor.N_RESIZE_CURSOR));
		}
	}

	public static SplitPane splitPane(boolean horizontal, Component first, Component second) { return new SplitPane(horizontal, first, second); }

	// ---- App-driven layout transitions (extensibility hook) ---------------------------------------------------------

	/**
	 * App-driven layout / panel transition hook. CompactUi does not prescribe any animation: an application installs
	 * a hook on a panel or container to interpolate child bounds, slide split seams, or drive a custom close / expand
	 * wipe (for example Liero's sliding-seam viewport close). {@link #runLayoutTransition} invokes the hook once per
	 * frame; returning {@code true} asks CompactUi for another frame, and CompactUi revalidates and repaints the
	 * container so the next frame continues the transition.
	 */
	@FunctionalInterface
	public interface LayoutTransitionHook {
		/**
		 * Advances or applies one frame of the app's transition.
		 * @param container the panel / container the hook is installed on
		 * @param frame the monotonically increasing frame counter of this container's transitions (starts at 1)
		 * @param nowNanos {@link System#nanoTime()} at the start of the frame
		 * @return {@code true} while the transition needs another frame
		 */
		boolean onTransitionFrame(JComponent container, long frame, long nowNanos);
	}

	static final String TRANSITION_HOOK_KEY = "compactui.layoutTransitionHook";
	static final String TRANSITION_FRAME_KEY = "compactui.layoutTransitionFrame";
	static final String TRANSITION_ACTIVE_KEY = "compactui.layoutTransitionActive";

	/** Installs (or, with {@code null}, removes) the app-driven layout transition hook of a panel / container. */
	public static void setLayoutTransitionHook(JComponent container, LayoutTransitionHook hook) {
		if (container == null) return;
		container.putClientProperty(TRANSITION_HOOK_KEY, hook);
		container.putClientProperty(TRANSITION_FRAME_KEY, null);
		container.putClientProperty(TRANSITION_ACTIVE_KEY, hook != null ? Boolean.TRUE : null);
	}

	public static LayoutTransitionHook layoutTransitionHook(JComponent container) {
		if (container == null) return null;
		Object h = container.getClientProperty(TRANSITION_HOOK_KEY);
		return h instanceof LayoutTransitionHook hook ? hook : null;
	}

	/** Frame counter of the container's last transition frame (0 before the first). */
	public static long layoutTransitionFrame(JComponent container) {
		Object f = container == null ? null : container.getClientProperty(TRANSITION_FRAME_KEY);
		return f instanceof Long l ? l : 0L;
	}

	/** True while the container's hook asked for another frame on its last run (or has not run yet). */
	public static boolean layoutTransitionActive(JComponent container) {
		return container != null && Boolean.TRUE.equals(container.getClientProperty(TRANSITION_ACTIVE_KEY));
	}

	/**
	 * Runs one frame of the container's layout transition hook, if installed. When the hook returns {@code true}
	 * the container is revalidated and repainted so hosts that paint on demand schedule the next frame.
	 * Returns {@code true} while another frame is needed.
	 */
	public static boolean runLayoutTransition(JComponent container) {
		LayoutTransitionHook hook = layoutTransitionHook(container);
		if (hook == null) return false;
		long frame = layoutTransitionFrame(container) + 1;
		container.putClientProperty(TRANSITION_FRAME_KEY, frame);
		boolean again = hook.onTransitionFrame(container, frame, System.nanoTime());
		container.putClientProperty(TRANSITION_ACTIVE_KEY, again);
		if (again) requestRelayout(container);
		return again;
	}

	/** Asks for a relayout and repaint of a panel / container (and its children) on the next frame. */
	public static void requestRelayout(JComponent container) {
		if (container == null) return;
		container.revalidate();
		container.repaint();
	}

	/** Eased progress 0..1 of frame {@code frame} out of {@code frames} (smoothstep), clamped. */
	public static double transitionProgress(long frame, long frames) {
		if (frames <= 0) return 1.0;
		double t = Math.max(0.0, Math.min(1.0, (double) frame / (double) frames));
		return t * t * (3.0 - 2.0 * t);
	}

	/** Interpolates a rectangle from {@code from} to {@code to} at {@code t} (clamped to 0..1), rounded to pixels. */
	public static Rectangle interpolateBounds(Rectangle from, Rectangle to, double t) {
		double k = Math.max(0.0, Math.min(1.0, t));
		int x0 = (int) Math.round(from.x + (to.x - from.x) * k);
		int y0 = (int) Math.round(from.y + (to.y - from.y) * k);
		int x1 = (int) Math.round(from.x + from.width + (to.x + to.width - from.x - from.width) * k);
		int y1 = (int) Math.round(from.y + from.height + (to.y + to.height - from.y - from.height) * k);
		return new Rectangle(x0, y0, Math.max(0, x1 - x0), Math.max(0, y1 - y0));
	}

	/**
	 * Plain CompactUi content panel for app-painted content inside {@link SplitPane}s and other containers: fills the
	 * CompactUi panel background and paints an optional {@link Painter}. Apps drive its transitions by calling {@link #runLayoutTransition} once per frame.
	 */
	@SuppressWarnings("serial")
	public static class Panel extends JPanel {
		Painter painter;

		public Panel() { this(null); }

		public Panel(Painter painter) {
			this.painter = painter;
			setLayout(null);
			setOpaque(true);
			setBackground(BG);
		}

		public Panel painter(Painter p) { this.painter = p; repaint(); return this; }
		public Panel transitionHook(LayoutTransitionHook hook) { setLayoutTransitionHook(this, hook); return this; }

		@Override protected void paintComponent(Graphics g0) {
			super.paintComponent(g0);
			if (painter == null) return;
			Graphics2D g = (Graphics2D) g0.create();
			try {
				painter.paint(g, getWidth(), getHeight());
			} finally {
				g.dispose();
			}
		}

	}

	public static Panel panel(Painter painter) { return new Panel(painter); }

}
