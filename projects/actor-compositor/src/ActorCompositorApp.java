package project;

import compactui.CompactUi;
import studio.StudioApp;
import studio.StudioContext;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.util.List;

/**
 * Perspective Actor Compositor: programmable actors with their own AI and procedural animation,
 * acting only on their own occluded vision-cone perspective. Left pane: the live top-down arena.
 * Right pane: the selected actor's local perspective inspector.
 */
public final class ActorCompositorApp implements StudioApp {

	static final Color BACKDROP = new Color(0x14171C);
	static final Color ARENA_BG = new Color(0x1A1F27);
	static final Color GRID = new Color(0x232A35);
	static final Color WALL = new Color(0x4A5364);
	static final Color WALL_HI = new Color(0x6B7689);
	static final Color RESOURCE = new Color(0xFFE066);
	static final Font FONT = new Font(Font.MONOSPACED, Font.PLAIN, 12);
	static final Font FONT_BOLD = new Font(Font.MONOSPACED, Font.BOLD, 13);
	static final Font FONT_SMALL = new Font(Font.MONOSPACED, Font.PLAIN, 11);

	private StudioContext ctx;
	private Arena arena;
	private int selected;
	private boolean showCones = true;
	/** 0 = GI + Cones, 1 = Radiance GI, 2 = Cascade Probes, 3 = Cones Only. */
	private int giMode = 0;
	static final String[] GI_MODES = {"GI + Cones", "Radiance GI", "Cascade Probes", "Cones Only"};
	static final int MODE_W = 104, MODE_H = 20, MODE_GAP = 4;
	private double time;
	private CompactUi.SplitPane split;
	private CompactUi.Panel arenaPanel;
	private CompactUi.Panel inspectorPanel;
	private int laidW = -1, laidH = -1;

	@Override
	public void init(StudioContext ctx) {
		this.ctx = ctx;
		arena = new Arena(ctx == null ? 7L : ctx.seed());
		arenaPanel = CompactUi.panel(this::paintArena);
		inspectorPanel = CompactUi.panel(this::paintInspector);
		arenaPanel.setBackground(ARENA_BG);
		inspectorPanel.setBackground(BACKDROP);
		split = CompactUi.splitPane(true, arenaPanel, inspectorPanel).dividerSize(6).minSizes(0, 0);
		split.setBackground(BACKDROP);
	}

	public Arena arena() {
		return arena;
	}

	public int selectedIndex() {
		return selected;
	}

	@Override
	public void step(double dt) {
		if (arena == null) return;
		arena.step(dt);
		time += dt;
	}

	@Override
	public void onControl(String id, Object value) {
		if (id == null) return;
		switch (id) {
			case "nextActor" -> selected = (selected + 1) % Math.max(1, arena.actors.size());
			case "prevActor" -> selected = (selected + arena.actors.size() - 1) % Math.max(1, arena.actors.size());
			case "reset" -> reset();
			case "cones" -> showCones = value instanceof Boolean b ? b : !showCones;
			case "giMode" -> giMode = value instanceof Number n ? Math.floorMod(n.intValue(), GI_MODES.length) : (giMode + 1) % GI_MODES.length;
			case "cycleGi" -> giMode = (giMode + 1) % GI_MODES.length;
			default -> { }
		}
	}

	public void reset() {
		long seed = (ctx == null ? 7L : ctx.seed()) + arena.ticks + 1;
		arena.dispose();
		arena = new Arena(seed);
		selected = 0;
	}

	@Override
	public void onKey(int keyCode, boolean pressed) {
		if (!pressed) return;
		if (keyCode == java.awt.event.KeyEvent.VK_TAB || keyCode == java.awt.event.KeyEvent.VK_N) onControl("nextActor", null);
		if (keyCode == java.awt.event.KeyEvent.VK_R) reset();
		if (keyCode == java.awt.event.KeyEvent.VK_C) showCones = !showCones;
		if (keyCode == java.awt.event.KeyEvent.VK_G) giMode = (giMode + 1) % GI_MODES.length;
	}

	@Override
	public void onPointer(int x, int y, boolean pressed) {
		if (!pressed || arena == null || laidW <= 0) return;
		int hit = modeButtonAt(x, y, arenaPanel.getWidth());
		if (hit >= 0) {
			giMode = hit;
			return;
		}
		double[] t = arenaTransform(arenaPanel.getWidth(), arenaPanel.getHeight());
		double wx = (x - t[1]) / t[0], wy = (y - t[2]) / t[0];
		int best = -1;
		double bestD = 28;
		for (int i = 0; i < arena.actors.size(); i++) {
			Actor a = arena.actors.get(i);
			double d = Math.hypot(a.x - wx, a.y - wy);
			if (d < bestD) {
				bestD = d;
				best = i;
			}
		}
		if (best >= 0) selected = best;
	}

	@Override
	public double metric(String key) {
		if (arena == null || key == null) return Double.NaN;
		return switch (key) {
			case "ticks" -> arena.ticks;
			case "actors" -> arena.actors.size();
			case "visibleContacts" -> arena.visibleContacts();
			case "selected" -> selected;
			case "daemonTicks" -> arena.daemon == null ? 0 : arena.daemon.ticks();
			case "giMode" -> giMode;
			case "radianceMillis" -> arena.radianceMillis;
			case "radianceSolves" -> arena.radiance.solves();
			default -> Double.NaN;
		};
	}

	@Override
	public String statusLine() {
		if (arena == null) return UiLayout.WINDOW_TITLE;
		Actor a = arena.actors.get(selected);
		return UiLayout.WINDOW_TITLE + "  tick " + arena.ticks + "  actors " + arena.actors.size()
				+ "  inspecting " + a.name + " [" + a.aiState + "]";
	}

	@Override
	public String selfCheck() {
		if (arena == null) return null;
		for (Actor a : arena.actors) {
			if (a.x < 0 || a.y < 0 || a.x > Arena.WIDTH || a.y > Arena.HEIGHT) return "BOUNDS: " + a.name + " left the arena";
		}
		return null;
	}

	@Override
	public void dispose() {
		if (arena != null) arena.dispose();
	}

	private void layout(int w, int h) {
		if (w == laidW && h == laidH) return;
		split.setBounds(0, 0, w, h);
		int inspectorW = Math.max(300, Math.min(420, w / 3));
		split.dividerLocation(Math.max(1, w - inspectorW - 6));
		split.doLayout();
		CompactUi.layoutTree(split);
		laidW = w;
		laidH = h;
	}

	@Override
	public void render(Graphics2D g, int w, int h) {
		if (split == null || w <= 0 || h <= 0) return;
		layout(w, h);
		g.setColor(BACKDROP);
		g.fillRect(0, 0, w, h);
		split.printAll(g);
	}

	// ---- Left pane: live arena --------------------------------------------------------------------

	/** {scale, offsetX, offsetY} fitting the arena into a panel with a header. */
	static double[] arenaTransform(int w, int h) {
		int top = 34;
		double s = Math.min((w - 24) / Arena.WIDTH, (h - top - 12) / Arena.HEIGHT);
		s = Math.max(0.05, s);
		return new double[] {s, (w - Arena.WIDTH * s) / 2, top + (h - top - 12 - Arena.HEIGHT * s) / 2};
	}

	private void paintArena(Graphics2D g, int w, int h) {
		hints(g);
		g.setColor(ARENA_BG);
		g.fillRect(0, 0, w, h);
		g.setFont(FONT_BOLD);
		g.setColor(CompactUi.ACCENT);
		g.drawString("ACTOR COMPOSITOR", 12, 22);
		g.setFont(FONT_SMALL);
		g.setColor(CompactUi.TEXT_DIM);
		String info = "tick " + arena.ticks + "  actors " + arena.actors.size() + "  contacts " + arena.visibleContacts()
				+ String.format("  GI %.1fms", arena.radianceMillis);
		int modesLeft = modeButtonX(0, w);
		int infoX = 150;
		if (infoX + g.getFontMetrics().stringWidth(info) < modesLeft - 10) g.drawString(info, infoX, 19);
		drawModeSelector(g, w);

		double[] t = arenaTransform(w, h);
		AffineTransform old = g.getTransform();
		g.translate(t[1], t[2]);
		g.scale(t[0], t[0]);
		g.clip(new Rectangle2D.Double(0, 0, Arena.WIDTH, Arena.HEIGHT));
		g.setColor(new Color(0x10141A));
		g.fill(new Rectangle2D.Double(0, 0, Arena.WIDTH, Arena.HEIGHT));
		g.setColor(GRID);
		g.setStroke(new BasicStroke((float) (1 / t[0])));
		for (double x = 0; x <= Arena.WIDTH; x += 60) g.draw(new java.awt.geom.Line2D.Double(x, 0, x, Arena.HEIGHT));
		for (double y = 0; y <= Arena.HEIGHT; y += 60) g.draw(new java.awt.geom.Line2D.Double(0, y, Arena.WIDTH, y));

		Actor sel = arena.actors.get(selected);
		if (giMode != 3) drawRadiance(g, t[0]);
		if (giMode == 2) drawCascadeProbes(g, t[0]);
		boolean cones = giMode == 0 ? showCones : giMode == 3 && showCones;
		if (giMode == 2) cones = false;
		if (cones) {
			for (Actor a : arena.actors) {
				if (a.alive) drawCone(g, a, a == sel);
			}
		}
		for (Rectangle2D.Double o : arena.obstacles) drawObstacle(g, o);
		for (Arena.Resource r : arena.resources) {
			if (r.available) drawResource(g, r.x, r.y, time);
		}
		for (Actor a : arena.actors) {
			if (a instanceof Actor.Forager f) {
				g.setColor(new Color(123, 224, 123, 90));
				g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1f, new float[] {4f, 4f}, 0f));
				g.draw(new Rectangle2D.Double(f.depotX - 18, f.depotY - 18, 36, 36));
			}
		}
		for (Arena.Effect fx : arena.effects) {
			float alpha = (float) Math.max(0, fx.life / fx.maxLife);
			g.setColor(new Color(fx.color.getRed() / 255f, fx.color.getGreen() / 255f, fx.color.getBlue() / 255f, alpha));
			g.setStroke(new BasicStroke(2.2f));
			g.draw(new java.awt.geom.Line2D.Double(fx.x0, fx.y0, fx.x1, fx.y1));
			g.fill(new Ellipse2D.Double(fx.x1 - 5, fx.y1 - 5, 10, 10));
		}
		for (LaserBeam lb : arena.lasers) drawLaser(g, lb, 1.0);
		for (Actor a : arena.actors) a.paint(g, a == sel);
		g.setFont(FONT_SMALL.deriveFont(11f));
		for (Actor a : arena.actors) {
			if (!a.alive) continue;
			String tag = a.name + " · " + a.aiState;
			g.setColor(new Color(0, 0, 0, 150));
			int tw = g.getFontMetrics().stringWidth(tag);
			g.fillRect((int) a.x - tw / 2 - 3, (int) a.y - 34, tw + 6, 14);
			g.setColor(a == sel ? CompactUi.ACCENT : a.color());
			g.drawString(tag, (int) a.x - tw / 2, (int) a.y - 23);
		}
		g.setColor(WALL_HI);
		g.setStroke(new BasicStroke(2f));
		g.draw(new Rectangle2D.Double(0, 0, Arena.WIDTH, Arena.HEIGHT));
		g.setTransform(old);
	}

	/** Draws a bouncing laser: crimson bloom, magenta mid-beam, white-hot core, spark rings at bounces / impacts. */
	static void drawLaser(Graphics2D g, LaserBeam lb, double scaleHint) {
		double a = lb.alpha();
		if (a <= 0) return;
		java.awt.Stroke oldStroke = g.getStroke();
		float[][] layers = {
			{11f, 1.0f, 0.10f, 0.30f, 0.22f},
			{6f, 1.0f, 0.18f, 0.45f, 0.45f},
			{3f, 1.0f, 0.30f, 0.85f, 0.85f},
			{1.3f, 1.0f, 0.96f, 1.0f, 1.0f},
		};
		for (float[] L : layers) {
			g.setStroke(new BasicStroke(L[0], BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.setColor(new Color(L[1], L[2], L[3], (float) Math.min(1, L[4] * (0.25 + 0.75 * a))));
			for (LaserBeam.Segment s : lb.segments()) {
				g.draw(new java.awt.geom.Line2D.Double(s.x0(), s.y0(), s.x1(), s.y1()));
			}
		}
		// Spark rings at wall bounces.
		double grow = (1 - a) * 10;
		for (LaserBeam.Bounce b : lb.bounces()) {
			sparkRing(g, b.x(), b.y(), 5 + grow, a, new Color(0xFF5CE0));
		}
		// Impact flare on a struck actor, or a small scorch ring where the beam finally died on a wall.
		if (lb.hitActor()) {
			sparkRing(g, lb.hitX, lb.hitY, 8 + grow * 1.4, a, new Color(0xFFB0F0));
			g.setColor(new Color(1f, 0.95f, 1f, (float) a));
			g.fill(new Ellipse2D.Double(lb.hitX - 4, lb.hitY - 4, 8, 8));
		} else if (!lb.segments().isEmpty()) {
			sparkRing(g, lb.endX(), lb.endY(), 3 + grow * 0.6, a * 0.8, new Color(0xFF3B6C));
		}
		// Muzzle flash.
		if (!lb.segments().isEmpty() && a > 0.5) {
			LaserBeam.Segment s0 = lb.segments().get(0);
			g.setColor(new Color(1f, 0.9f, 1f, (float) ((a - 0.5) * 2)));
			g.fill(new Ellipse2D.Double(s0.x0() - 5, s0.y0() - 5, 10, 10));
		}
		g.setStroke(oldStroke);
	}

	static void sparkRing(Graphics2D g, double x, double y, double r, double a, Color c) {
		g.setColor(new Color(c.getRed() / 255f, c.getGreen() / 255f, c.getBlue() / 255f, (float) Math.min(1, 0.25 * a)));
		g.fill(new Ellipse2D.Double(x - r * 1.8, y - r * 1.8, r * 3.6, r * 3.6));
		g.setStroke(new BasicStroke(2f));
		g.setColor(new Color(c.getRed() / 255f, c.getGreen() / 255f, c.getBlue() / 255f, (float) Math.min(1, 0.9 * a)));
		g.draw(new Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r));
		g.setColor(new Color(1f, 1f, 1f, (float) Math.min(1, a)));
		g.fill(new Ellipse2D.Double(x - 2.2, y - 2.2, 4.4, 4.4));
	}

	// ---- Radiance Cascades GI rendering ------------------------------------------------------------

	static int modeButtonX(int i, int w) {
		int total = GI_MODES.length * MODE_W + (GI_MODES.length - 1) * MODE_GAP;
		return w - 10 - total + i * (MODE_W + MODE_GAP);
	}

	int modeButtonAt(int x, int y, int w) {
		if (y < 5 || y > 5 + MODE_H) return -1;
		for (int i = 0; i < GI_MODES.length; i++) {
			int bx = modeButtonX(i, w);
			if (x >= bx && x < bx + MODE_W) return i;
		}
		return -1;
	}

	private void drawModeSelector(Graphics2D g, int w) {
		g.setFont(FONT_SMALL);
		for (int i = 0; i < GI_MODES.length; i++) {
			int bx = modeButtonX(i, w);
			boolean on = i == giMode;
			g.setColor(on ? new Color(0x2E4A66) : new Color(0x1C222B));
			g.fillRoundRect(bx, 5, MODE_W, MODE_H, 6, 6);
			g.setColor(on ? CompactUi.ACCENT : CompactUi.EDGE_HI);
			g.drawRoundRect(bx, 5, MODE_W, MODE_H, 6, 6);
			g.setColor(on ? Color.WHITE : CompactUi.TEXT_DIM);
			int tw = g.getFontMetrics().stringWidth(GI_MODES[i]);
			g.drawString(GI_MODES[i], bx + (MODE_W - tw) / 2, 19);
		}
	}

	/** Draws the tone-mapped cascade irradiance over the arena floor (bilinear upscale of the 160x96 grid). */
	private void drawRadiance(Graphics2D g, double scale) {
		java.awt.image.BufferedImage gi = arena.radiance.irradianceImage();
		Object oldInterp = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		java.awt.Composite oldComp = g.getComposite();
		if (giMode == 1 || giMode == 2) {
			// Pure GI view: dim the floor grid so the light field dominates.
			g.setColor(new Color(4, 6, 9, 170));
			g.fill(new Rectangle2D.Double(0, 0, Arena.WIDTH, Arena.HEIGHT));
		}
		g.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, giMode == 0 ? 0.82f : 1f));
		g.drawImage(gi, 0, 0, (int) Math.round(Arena.WIDTH), (int) Math.round(Arena.HEIGHT), null);
		g.setComposite(oldComp);
		if (oldInterp != null) g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, oldInterp);
	}

	/** Overlays the cascade probe lattices: cascade 0 dense/coarse-angle, higher cascades sparse. */
	private void drawCascadeProbes(Graphics2D g, double scale) {
		RadianceCascades rc = arena.radiance;
		Color[] level = {new Color(255, 255, 255, 150), new Color(120, 220, 255, 190), new Color(255, 210, 90, 220), new Color(255, 110, 200, 240)};
		double px = 1 / scale;
		for (int c = RadianceCascades.CASCADES - 1; c >= 0; c--) {
			double size = (c == 0 ? 2.2 : 3.0 + c * 1.6);
			for (int py = 0; py < rc.probesY(c); py++) {
				for (int pxi = 0; pxi < rc.probesX(c); pxi++) {
					double x = rc.probeWorldX(c, pxi), y = rc.probeWorldY(c, py);
					double[] col = rc.probeColor(c, pxi, py);
					if (c == 0) {
						g.setColor(new Color((float) col[0], (float) col[1], (float) col[2], 0.75f));
						g.fill(new Ellipse2D.Double(x - size / 2, y - size / 2, size, size));
						continue;
					}
					g.setColor(new Color((float) col[0], (float) col[1], (float) col[2], 0.9f));
					g.fill(new Ellipse2D.Double(x - size / 2, y - size / 2, size, size));
					g.setColor(level[c]);
					g.setStroke(new BasicStroke((float) px));
					g.draw(new Ellipse2D.Double(x - size / 2, y - size / 2, size, size));
					double dir = rc.probeDirection(c, pxi, py);
					double len = 6 + c * 5;
					g.draw(new java.awt.geom.Line2D.Double(x, y, x + Math.cos(dir) * len, y + Math.sin(dir) * len));
				}
			}
		}
		// Legend.
		g.setFont(FONT_SMALL.deriveFont((float) (11 / scale)));
		String[] names = {"c0: spacing " + RadianceCascades.probeSpacing(0) + " cells, " + RadianceCascades.angleCount(0) + " bins",
				"c1: spacing " + RadianceCascades.probeSpacing(1) + ", " + RadianceCascades.angleCount(1) + " bins",
				"c2: spacing " + RadianceCascades.probeSpacing(2) + ", " + RadianceCascades.angleCount(2) + " bins",
				"c3: spacing " + RadianceCascades.probeSpacing(3) + ", " + RadianceCascades.angleCount(3) + " bins"};
		for (int c = 0; c < 4; c++) {
			g.setColor(level[c]);
			g.drawString(names[c], (float) (10 / scale), (float) (Arena.HEIGHT - (10 + (3 - c) * 15) / scale));
		}
	}

	static void drawCone(Graphics2D g, Actor a, boolean selected) {
		double r = a.kind.visionRange;
		double half = Math.toDegrees(a.kind.visionHalfAngle);
		double start = -Math.toDegrees(a.heading) - half;
		Arc2D cone = new Arc2D.Double(a.x - r, a.y - r, 2 * r, 2 * r, start, 2 * half, Arc2D.PIE);
		Color c = a.color();
		g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), selected ? 46 : 18));
		g.fill(cone);
		g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), selected ? 150 : 55));
		g.setStroke(new BasicStroke(selected ? 1.6f : 1f));
		g.draw(cone);
	}

	static void drawObstacle(Graphics2D g, Rectangle2D.Double o) {
		g.setColor(new Color(0, 0, 0, 110));
		g.fill(new Rectangle2D.Double(o.x + 4, o.y + 4, o.width, o.height));
		g.setColor(WALL);
		g.fill(o);
		g.setColor(WALL_HI);
		g.setStroke(new BasicStroke(1.5f));
		g.draw(o);
		g.setColor(new Color(255, 255, 255, 18));
		for (double y = o.y + 8; y < o.y + o.height; y += 10) g.draw(new java.awt.geom.Line2D.Double(o.x + 2, y, o.x + o.width - 2, y));
	}

	static void drawResource(Graphics2D g, double x, double y, double phase) {
		double p = 1 + 0.15 * Math.sin(phase * 3 + x);
		AffineTransform old = g.getTransform();
		g.translate(x, y);
		g.scale(p, p);
		g.rotate(phase * 0.6);
		Path2D d = Actor.poly(0, -7, 6, 0, 0, 7, -6, 0);
		g.setColor(new Color(255, 224, 102, 60));
		g.fill(new Ellipse2D.Double(-11, -11, 22, 22));
		g.setColor(RESOURCE);
		g.fill(d);
		g.setColor(new Color(0xFFF6C8));
		g.draw(d);
		g.setTransform(old);
	}

	static void hints(Graphics2D g) {
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
	}

	// ---- Right pane: perspective inspector --------------------------------------------------------

	private void paintInspector(Graphics2D g, int w, int h) {
		hints(g);
		g.setColor(BACKDROP);
		g.fillRect(0, 0, w, h);
		Actor sel = arena.actors.get(selected);
		PerspectiveView view = arena.perspectives.get(sel.id);

		g.setFont(FONT_BOLD);
		g.setColor(CompactUi.ACCENT);
		g.drawString("PERSPECTIVE INSPECTOR", 14, 22);
		g.setFont(FONT);
		g.setColor(sel.color());
		g.drawString(sel.name + "  (" + sel.kind.label + ")", 14, 42);
		g.setColor(CompactUi.TEXT_DIM);
		g.setFont(FONT_SMALL);
		g.drawString("actor " + (selected + 1) + " / " + arena.actors.size() + "   local frame: forward = up", 14, 58);

		int viewTop = 68;
		int teleH = 318;
		int viewH = Math.max(160, h - viewTop - teleH - 10);
		int vx = 10, vw = w - 20;
		paintLocalView(g, sel, view, vx, viewTop, vw, viewH);
		paintTelemetry(g, sel, view, 14, viewTop + viewH + 20, w - 28);
	}

	/** First-person / local view: the observer sits at the bottom centre, facing up; fog outside its cone. */
	private void paintLocalView(Graphics2D g, Actor sel, PerspectiveView view, int vx, int vy, int vw, int vh) {
		java.awt.Shape clip = g.getClip();
		g.setColor(new Color(0x05070A));
		g.fillRect(vx, vy, vw, vh);
		g.clipRect(vx, vy, vw, vh);
		double range = sel.kind.visionRange;
		double halfA = sel.kind.visionHalfAngle;
		double lateral = halfA >= Math.PI / 2 ? 2 * range : 2 * range * Math.sin(halfA);
		double forward = halfA >= Math.PI / 2 ? range * (1 - Math.cos(halfA)) : range;
		double scale = Math.min((vw - 24) / (lateral + 30), (vh - 44) / (forward + 30));
		double ox = vx + vw / 2.0;
		double oy = vy + vh - 26;
		AffineTransform old = g.getTransform();
		g.translate(ox, oy);
		g.scale(scale, scale);
		g.rotate(-Math.PI / 2); // local +x (forward) points up

		if (sel.alive) {
			double r = range;
			double half = Math.toDegrees(sel.kind.visionHalfAngle);
			Arc2D cone = new Arc2D.Double(-r, -r, 2 * r, 2 * r, -half, 2 * half, Arc2D.PIE);
			g.setColor(new Color(0x1C2531));
			g.fill(cone);
			// Range rings.
			g.setColor(new Color(255, 255, 255, 22));
			g.setStroke(new BasicStroke((float) (1 / scale)));
			for (double rr = 50; rr <= r; rr += 50) {
				g.draw(new Arc2D.Double(-rr, -rr, 2 * rr, 2 * rr, -half, 2 * half, Arc2D.OPEN));
			}
			Color c = sel.color();
			g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 120));
			g.draw(cone);

			if (view != null) {
				// Visible obstacle samples.
				g.setColor(new Color(0x8C97AA));
				double dot = 3.2 / scale * 1.2;
				for (PerspectiveView.WallPoint wp : view.walls()) {
					g.fill(new Rectangle2D.Double(wp.localX() - dot / 2, wp.localY() - dot / 2, dot, dot));
				}
				for (PerspectiveView.Contact ct : view.contacts()) {
					Color cc = contactColor(ct.kind());
					g.setColor(new Color(cc.getRed(), cc.getGreen(), cc.getBlue(), 70));
					g.draw(new java.awt.geom.Line2D.Double(0, 0, ct.localX(), ct.localY()));
					if (ct.kind() == PerspectiveView.TargetKind.RESOURCE) {
						AffineTransform t2 = g.getTransform();
						g.translate(ct.localX(), ct.localY());
						g.setColor(RESOURCE);
						g.fill(Actor.poly(0, -6, 5, 0, 0, 6, -5, 0));
						g.setTransform(t2);
					} else {
						g.setColor(cc);
						g.fill(new Ellipse2D.Double(ct.localX() - 6, ct.localY() - 6, 12, 12));
						g.setColor(Color.WHITE);
						g.setStroke(new BasicStroke(1.2f));
						g.draw(new Ellipse2D.Double(ct.localX() - 9, ct.localY() - 9, 18, 18));
					}
				}
			}
			// Laser segments the inspected actor can actually see (its own shots included).
			for (LaserBeam lb : arena.lasers) {
				LaserBeam local = visibleLaserInLocalFrame(lb, sel);
				if (local != null) drawLaser(g, local, scale);
			}
			// Observer glyph at the origin.
			g.setColor(sel.color());
			g.fill(Actor.poly(12, 0, -7, 7, -3, 0, -7, -7));
		} else {
			g.setTransform(old);
			g.setColor(CompactUi.TEXT_DIM);
			g.setFont(FONT);
			g.drawString("eliminated - respawning", vx + 16, vy + vh / 2);
			g.translate(ox, oy);
		}
		g.setTransform(old);

		// Contact labels in screen space so text stays upright.
		if (view != null && sel.alive) {
			g.setFont(FONT_SMALL);
			for (PerspectiveView.Contact ct : view.contacts()) {
				double sx = ox + ct.localY() * scale;
				double sy = oy - ct.localX() * scale;
				String label = ct.label() + " " + (int) Math.round(ct.distance());
				g.setColor(contactColor(ct.kind()));
				float ly = (float) sy + 4;
				if (Math.hypot(sx - ox, sy - oy) < 40) ly = (float) sy + 22; // keep clear of the observer glyph
				g.drawString(label, (float) sx + 10, ly);
			}
		}
		g.setClip(clip);
		g.setColor(CompactUi.EDGE_HI);
		g.setStroke(new BasicStroke(1f));
		g.drawRect(vx, vy, vw - 1, vh - 1);
		g.setColor(CompactUi.EDGE_LO);
		g.drawRect(vx + 1, vy + 1, vw - 3, vh - 3);
		g.setFont(FONT_SMALL);
		g.setColor(CompactUi.TEXT_DIM);
		g.drawString("fog-of-war: only this actor's cone + line of sight", vx + 8, vy + 14);
	}

	/**
	 * Projects the parts of a laser beam visible to {@code observer} (line of sight from the observer to a
	 * sample on the segment, within extended vision range) into the observer's local frame. Returns null if
	 * nothing of the beam is visible.
	 */
	LaserBeam visibleLaserInLocalFrame(LaserBeam lb, Actor observer) {
		if (!observer.alive) return null;
		double c = Math.cos(-observer.heading), sn = Math.sin(-observer.heading);
		LaserBeam out = new LaserBeam(lb.shooterId, lb.shooterName, lb.maxLife);
		out.ttl = lb.ttl;
		boolean any = false;
		for (LaserBeam.Segment s : lb.segments()) {
			int n = Math.max(2, (int) Math.ceil(s.length() / 6));
			int runStart = -1;
			for (int k = 0; k <= n; k++) {
				double t = (double) k / n;
				double px = s.x0() + (s.x1() - s.x0()) * t, py = s.y0() + (s.y1() - s.y0()) * t;
				boolean vis = laserPointVisible(observer, px, py);
				if (vis && runStart < 0) runStart = k;
				if (runStart >= 0 && (!vis || k == n)) {
					int runEnd = vis ? k : k - 1;
					double ta = (double) runStart / n, tb = (double) runEnd / n;
					double ax = s.x0() + (s.x1() - s.x0()) * ta, ay = s.y0() + (s.y1() - s.y0()) * ta;
					double bx = s.x0() + (s.x1() - s.x0()) * tb, by = s.y0() + (s.y1() - s.y0()) * tb;
					double dax = ax - observer.x, day = ay - observer.y, dbx = bx - observer.x, dby = by - observer.y;
					out.addLocalSegment(dax * c - day * sn, dax * sn + day * c, dbx * c - dby * sn, dbx * sn + dby * c,
							s.dx() * c - s.dy() * sn, s.dx() * sn + s.dy() * c);
					any = true;
					runStart = -1;
				}
			}
		}
		for (LaserBeam.Bounce b : lb.bounces()) {
			if (!laserPointVisible(observer, b.x(), b.y())) continue;
			double dx = b.x() - observer.x, dy = b.y() - observer.y;
			out.addBounceLocal(dx * c - dy * sn, dx * sn + dy * c);
			any = true;
		}
		if (lb.hitActor() && laserPointVisible(observer, lb.hitX, lb.hitY)) {
			double dx = lb.hitX - observer.x, dy = lb.hitY - observer.y;
			out.hitActorId = lb.hitActorId;
			out.hitX = dx * c - dy * sn;
			out.hitY = dx * sn + dy * c;
			any = true;
		}
		return any ? out : null;
	}

	/** A laser sample is visible if it is within extended vision range and not hidden behind an obstacle. */
	boolean laserPointVisible(Actor observer, double px, double py) {
		if (Math.hypot(px - observer.x, py - observer.y) > observer.kind.visionRange * 1.6) return false;
		return !arena.occluded(observer.x, observer.y, px, py);
	}

	static Color contactColor(PerspectiveView.TargetKind k) {
		return switch (k) {
			case SCOUT -> Actor.Kind.SCOUT.color;
			case TURRET -> Actor.Kind.TURRET.color;
			case FORAGER -> Actor.Kind.FORAGER.color;
			case HUNTER -> Actor.Kind.HUNTER.color;
			case RESOURCE -> RESOURCE;
		};
	}

	private void paintTelemetry(Graphics2D g, Actor sel, PerspectiveView view, int x, int y, int w) {
		teleW = w;
		g.setFont(FONT_BOLD);
		g.setColor(CompactUi.TEXT);
		g.drawString("AI STATE", x, y);
		g.setColor(sel.color());
		g.drawString(sel.alive ? sel.aiState : "ELIMINATED", x + 80, y);
		g.setFont(FONT_SMALL);
		g.setColor(CompactUi.TEXT_DIM);
		int yy = y + 18;
		g.drawString(String.format("pos (%.0f, %.0f)  heading %+.0f°  hp %d  score %d%s", sel.x, sel.y, Math.toDegrees(sel.heading),
				Math.max(0, sel.health), sel.score, sel instanceof Actor.Forager ? "  cargo " + sel.cargo : ""), x, yy);
		yy += 16;
		g.drawString(String.format("vision range %.0f  cone ±%.0f°", sel.kind.visionRange, Math.toDegrees(sel.kind.visionHalfAngle)), x, yy);
		yy += 20;
		g.setFont(FONT_BOLD);
		g.setColor(CompactUi.TEXT);
		g.drawString("CASCADED GLOW (local)", x, yy);
		yy += 16;
		g.setFont(FONT_SMALL);
		if (view != null && sel.alive) {
			double lum = view.glowLuminance();
			g.setColor(CompactUi.TEXT_DIM);
			g.drawString(String.format("irradiance %.2f   rgb %.2f / %.2f / %.2f", lum, view.glowR, view.glowG, view.glowB), x, yy);
			yy += 15;
			g.drawString(String.format("glow bearing %+.0f°  directional %.2f  fwd gradient %+.4f",
					Math.toDegrees(view.glowBearing), view.glowDirectionality, view.glowGradient), x, yy);
			// Swatch of the sensed light colour + arrow toward the glow in the local frame.
			double sw = Math.min(1.0, lum * 1.5);
			int sr = (int) Math.round(255 * Math.min(1, RadianceCascades.toneMap(view.glowR * 1.35)));
			int sg = (int) Math.round(255 * Math.min(1, RadianceCascades.toneMap(view.glowG * 1.35)));
			int sb = (int) Math.round(255 * Math.min(1, RadianceCascades.toneMap(view.glowB * 1.35)));
			g.setColor(new Color(sr, sg, sb));
			g.fillRect(x + w - 70, yy - 40, 18, 18);
			g.setColor(CompactUi.EDGE_HI);
			g.drawRect(x + w - 70, yy - 40, 18, 18);
			double ax = x + w - 26, ay = yy - 31;
			double ang = view.glowBearing - Math.PI / 2; // local forward points up
			g.setColor(sw > 0.02 ? new Color(sr, sg, sb) : CompactUi.TEXT_DIM);
			g.setStroke(new BasicStroke(1.6f));
			double ex = ax + Math.cos(ang) * 12, ey = ay + Math.sin(ang) * 12;
			g.draw(new java.awt.geom.Line2D.Double(ax, ay, ex, ey));
			g.fill(new Ellipse2D.Double(ex - 2.5, ey - 2.5, 5, 5));
		} else {
			g.setColor(CompactUi.TEXT_DIM);
			g.drawString("-", x, yy);
			yy += 15;
		}
		yy += 22;
		g.setFont(FONT_BOLD);
		g.setColor(CompactUi.TEXT);
		List<PerspectiveView.Contact> cs = view == null ? List.of() : view.contacts();
		g.drawString("VISIBLE CONTACTS (" + cs.size() + ")", x, yy);
		yy += 16;
		g.setFont(FONT_SMALL);
		if (cs.isEmpty()) {
			g.setColor(CompactUi.TEXT_DIM);
			g.drawString(sel.alive ? "nothing in cone - exploring" : "-", x, yy);
			yy += 15;
		}
		int shown = 0;
		for (PerspectiveView.Contact c : cs) {
			if (shown++ >= 5) {
				g.setColor(CompactUi.TEXT_DIM);
				g.drawString("… +" + (cs.size() - 5) + " more", x, yy);
				yy += 15;
				break;
			}
			g.setColor(contactColor(c.kind()));
			g.drawString(String.format("%-10s d=%3.0f  bearing %+4.0f°  local (%4.0f,%4.0f)", c.label(), c.distance(),
					Math.toDegrees(c.bearing()), c.localX(), c.localY()), x, yy);
			yy += 15;
		}
		yy += 8;
		g.setFont(FONT_BOLD);
		g.setColor(CompactUi.TEXT);
		g.drawString("EXECUTION DAG", x, yy);
		yy += 16;
		g.setFont(FONT_SMALL);
		boolean match = arena.dag.isLifecycleOpen("arena:constructed");
		boolean daemon = arena.daemon != null && arena.daemon.isRunning();
		gate(g, x, yy, match, "arena:constructed → arena:disposed", match ? "OPEN" : "CLOSED");
		yy += 15;
		gate(g, x, yy, arena.sensorSub != null && arena.sensorSub.isActive(), "sensor:sweep listener", "passes " + arena.sensorPasses);
		yy += 15;
		gate(g, x, yy, arena.combatSub != null && arena.combatSub.isActive(), "combat:resolve listener", "passes " + arena.combatPasses);
		yy += 15;
		gate(g, x, yy, daemon, "compositor:daemon (unbounded)", "ticks " + (arena.daemon == null ? 0 : arena.daemon.ticks()));
		yy += 15;
		gate(g, x, yy, arena.dag.hasMapping(Arena.Sighting.class, Arena.LocalPoint.class), "mapping WorldEntity → actor-local", "ConstraintMapping");
	}

	static int teleW;

	static void gate(Graphics2D g, int x, int y, boolean on, String label, String value) {
		g.setColor(on ? new Color(0x7BE07B) : new Color(0xFF5C6C));
		g.fillOval(x, y - 8, 8, 8);
		g.setColor(CompactUi.TEXT);
		g.drawString(label, x + 14, y);
		g.setColor(CompactUi.TEXT_DIM);
		g.drawString(value, x + teleW - g.getFontMetrics().stringWidth(value), y);
	}
}
