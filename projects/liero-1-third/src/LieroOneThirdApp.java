package project;

import compactui.CompactUi;
import studio.StudioApp;
import studio.StudioContext;

import java.awt.AWTEvent;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.AWTEventListener;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.awt.event.MouseMotionListener;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Liero 1⅓ — 1:1 translation of Liero 1.33's MAIN_GAME procedures running on
 * three thin hardware shims:
 *   1. LieroVga   (VGA Mode 13h 320x200 8-bit paletted framebuffer + blitters)
 *   2. LieroAudio (SMIX 8-channel 22,050 Hz mixer -> CompactAudio)
 *   3. LieroInput (DOS 177-scancode keyboard matrix + 70 Hz step loop)
 *
 * During a match the host window uses a full-height 3-panel widescreen layout: the splitscreen grid and its
 * matching-width tiled minimap are centred at full scale, a live nearest-neighbour world zoom of the complete level
 * (centred on the mouse inside the hovered viewport, or on the tracked worm) fills the space on the left, and the always-visible live scoreboard fills the space on the right.
 */
public final class LieroOneThirdApp implements StudioApp {

	public enum State {
		MAIN_MENU,
		WEAPON_SELECT,
		IN_GAME
	}

	private StudioContext ctx;
	private Path assetsDir;
	private LieroExeData exe;
	private LieroSprites sprites;
	private LieroSoundBank soundBank;
	private LieroVga vga;
	private LieroAudio audio;
	private LieroInput input;
	private LieroSettings settings;
	private LieroGame game;
	private LieroMenus menus;
	private LieroWeapSel weapSel;
	private State state = State.MAIN_MENU;
	private double accum = 0.0;
	private long ticks = 0;
	private String loadError;

	@Override
	public void init(StudioContext ctx) {
		this.ctx = ctx;
		try {
			this.assetsDir = ctx.assetPath("LIERO.CHR").getParent();
			this.exe = LieroExeData.embedded();
			this.sprites = LieroSprites.load(ctx.assetPath("LIERO.CHR"), ctx.seed());
			this.soundBank = LieroSoundBank.load(ctx.assetPath("LIERO.SND"));
			this.vga = new LieroVga(exe);
			this.audio = new LieroAudio(soundBank);
			this.input = new LieroInput();
			this.settings = new LieroSettings();
			LieroRand optRand = new LieroRand(ctx.seed());
			this.settings.load(ctx.assetPath("LIERO.OPT"), ctx.assetPath("NAMES.DAT"), optRand);

			// Ensure P1 defaults to human-playable WASD + Space + Shift + E if LIERO.OPT had legacy DOS scancodes
			this.settings.wormSettings[0].controller = 0;
			this.settings.wormSettings[1].controller = 1;
			this.game = new LieroGame(exe, sprites, audio, input, vga, settings, ctx.seed());
			this.game.generateOrLoadLevel(assetsDir);
			this.game.startNewGame(assetsDir);
			this.game.gameStarted = false;

			this.menus = new LieroMenus(game, assetsDir);
			this.weapSel = new LieroWeapSel(game);
			this.menus.enter(false);
			this.state = State.MAIN_MENU;
			this.audio.start();

			ctx.log("Liero 1⅓ (1:1) ready: embedded Liero 1.33 parameters (" + exe.exeSize + " B exe), "
					+ exe.weapons.length + " weapons, " + soundBank.count() + " SFX");
		} catch (IOException ex) {
			this.loadError = ex.getMessage();
			ctx.log("Liero 1⅓ asset load failed: " + loadError);
		}
	}

	@Override
	public void step(double dt) {
		ticks++;
		if (game == null) return;
		accum += Math.min(Math.max(dt, 0.0), 0.05);
		double stepDt = 1.0 / 70.0;
		while (accum >= stepDt) {
			tick70Hz();
			accum -= stepDt;
		}
	}

	private void tick70Hz() {
		switch (state) {
			case MAIN_MENU -> {
				LieroMenus.Action act = menus.tick();
				if (act == LieroMenus.Action.NEW_GAME) {
					if (settings.regenerateLevel) {
						game.generateOrLoadLevel(assetsDir);
					}
					game.startNewGame(assetsDir);
					weapSel.begin();
					state = State.WEAPON_SELECT;
				} else if (act == LieroMenus.Action.RESUME_GAME && game.gameStarted) {
					game.resizeForGame();
					state = State.IN_GAME;
				} else if (act == LieroMenus.Action.QUIT_REQUESTED) {
					menus.enter(game.gameStarted);
				}
			}
			case WEAPON_SELECT -> {
				if (input.testKeyOnce(LieroInput.DOS_ESC)) {
					audio.play(27, -1, 0);
					menus.enter(false);
					state = State.MAIN_MENU;
				} else if (weapSel.tick()) {
					// Apply chosen weapons to worms and launch live match
					for (LieroGame.Worm w : game.worms) {
						for (int j = 0; j < LieroSettings.SELECTABLE_WEAPONS; j++) {
							int wid = exe.weapOrder[w.settings.weapons[j]];
							w.weapons[j].id = wid;
							w.weapons[j].ammo = Math.max(1, exe.weapons[wid].ammo);
							w.weapons[j].available = true;
							w.weapons[j].loadingLeft = 0;
						}
					}
					game.gameStarted = true;
					game.resizeForGame();
					state = State.IN_GAME;
				}
			}
			case IN_GAME -> {
				if (input.testKeyOnce(LieroInput.DOS_ESC)) {
					audio.stopAll();
					audio.play(27, -1, 0);
					menus.enter(!game.gameOver);
					state = State.MAIN_MENU;
					return;
				}
				if (game.gameOver && (input.testKeyOnce(LieroInput.DOS_ENTER) || input.testKeyOnce(LieroInput.DOS_SPACE))) {
					audio.stopAll();
					menus.enter(false);
					state = State.MAIN_MENU;
					return;
				}
				if (input.testKeyOnce(LieroInput.DOS_N)) {
					game.generateOrLoadLevel(assetsDir);
					game.startNewGame(assetsDir);
				}
				game.processFrame();
			}
		}
	}

	@Override
	public void render(Graphics2D g, int width, int height) {
		if (game == null || vga == null) {
			g.setColor(Color.BLACK);
			g.fillRect(0, 0, width, height);
			g.setColor(Color.RED);
			g.drawString("LIERO 1⅓ error: " + loadError, 12, 24);
			return;
		}
		attachCanvasMouseMotion();
		switch (state) {
			case MAIN_MENU -> menus.render();
			case WEAPON_SELECT -> weapSel.render();
			case IN_GAME -> {
				// The live host shows the sliding-seam close / expand transition; direct renderInGame() calls stay settled.
				game.setViewportTransitionsEnabled(true);
				try {
					game.renderInGame();
				} finally {
					game.setViewportTransitionsEnabled(false);
				}
			}
		}
		renderCompositeFrame(g, width, height);
	}

	// ---- Full-height 3-panel widescreen match layout ---------------------------------------------------------------

	static final Color BACKDROP = new Color(0x08080A);
	static final Color PANEL_BG = new Color(0x101218);
	static final Color PANEL_BORDER = new Color(0x3A3F4C);
	static final Color PANEL_LINE = new Color(0x2A2E3A);
	static final Color TEXT_WHITE = new Color(0xF2F2F6);
	static final Color TEXT_RANK = new Color(0xA8A8B8);
	static final Color TEXT_DIM = new Color(0x5C5C68);
	static final Color GOLD = new Color(0xFFD040);
	static final Color HEADER_BG = new Color(0x161922);

	/** Minimum left panel width that shows the hover zoom. */
	public static final int LEFT_PANEL_MIN_W = 64;
	/** Minimum right panel width that shows the scoreboard. */
	public static final int RIGHT_PANEL_MIN_W = 96;

	private final List<int[]> lastScoreboardRows = new ArrayList<>();
	private int lastScoreboardColumns = 1;
	private int[] lastZoomRect;
	/** True while the mouse is over a living worm's viewport in the centre column. */
	private boolean zoomMouseInside;
	/** Framebuffer point of the mouse while {@link #zoomMouseInside}. */
	private int zoomMouseFbX, zoomMouseFbY;
	private int lastZoomScale = 1;
	private int[] lastZoomFocus;

	/** True while the match layout (center grid + side panels) is shown. */
	public boolean panelsActive() {
		return game != null && state == State.IN_GAME;
	}

	/** Thickness of the CompactUi dividers between the match panels. */
	public static final int DIVIDER = 6;

	private CompactUi.SplitPane outerSplit;
	private CompactUi.SplitPane innerSplit;
	private CompactUi.SplitPane centerSplit;
	private CompactUi.Panel leftPane, rightPane, gridPane, minimapPane;
	private int[] laidLeft, laidRight, laidCenter, laidGrid, laidMinimap;
	private int laidW = -1, laidH = -1;
	private boolean laidPanels;

	/** Classic aspect-fit rectangle of the whole framebuffer (menus / weapon select, and the match centre column size). */
	private int[] classicCenterRect(int panelW, int panelH) {
		int fbW = Math.max(1, vga.width);
		int fbH = Math.max(1, vga.height);
		double scale = Math.min((double) panelW / fbW, (double) panelH / fbH);
		int centerW = Math.max(1, (int) Math.round(fbW * scale));
		int centerH = Math.max(1, (int) Math.round(fbH * scale));
		int centerX = (panelW - centerW) / 2;
		int centerY = (panelH - centerH) / 2;
		return new int[] {centerX, centerY, centerW, centerH};
	}

	private void ensurePanelTree() {
		if (outerSplit != null) return;
		leftPane = CompactUi.panel(null);
		rightPane = CompactUi.panel(null);
		gridPane = CompactUi.panel(null);
		minimapPane = CompactUi.panel(null);
		leftPane.setBackground(PANEL_BG);
		rightPane.setBackground(PANEL_BG);
		gridPane.setBackground(Color.BLACK);
		minimapPane.setBackground(Color.BLACK);
		// Centre column: splitscreen grid above the tiled minimap, separated by a CompactUi divider.
		centerSplit = CompactUi.splitPane(false, gridPane, minimapPane).dividerSize(DIVIDER).minSizes(0, 0);
		// Centre column beside the right scoreboard.
		innerSplit = CompactUi.splitPane(true, centerSplit, rightPane).minSizes(0, 0);
		// Left full-level zoom beside the rest.
		outerSplit = CompactUi.splitPane(true, leftPane, innerSplit).minSizes(0, 0);
		outerSplit.setBackground(BACKDROP);
		// Extensibility hook: while Liero's sliding-seam viewport transition runs, ask CompactUi for more frames.
		CompactUi.setLayoutTransitionHook(outerSplit, (c, frame, now) -> game != null && game.viewportTransitionActive());
	}

	private static int[] absBounds(java.awt.Component c, java.awt.Component root) {
		int x = 0, y = 0;
		for (java.awt.Component k = c; k != null && k != root; k = k.getParent()) {
			x += k.getX();
			y += k.getY();
		}
		return new int[] {x, y, c.getWidth(), c.getHeight()};
	}

	/**
	 * Lays out the CompactUi match panel tree for a panel size: left zoom | centre column (grid / minimap) | scoreboard.
	 * The centre column keeps the classic aspect-fit size and position; the CompactUi dividers are taken out of the
	 * side panels beside it.
	 */
	private void layoutPanels(int panelW, int panelH) {
		boolean panels = panelsActive();
		if (laidW == panelW && laidH == panelH && laidPanels == panels && laidCenter != null && vga.width == laidFbW && vga.height == laidFbH) return;
		ensurePanelTree();
		int[] c = classicCenterRect(panelW, panelH);
		if (!panels) {
			laidCenter = c;
			laidLeft = new int[] {0, 0, Math.max(0, c[0]), panelH};
			int x = c[0] + c[2];
			laidRight = new int[] {x, 0, Math.max(0, panelW - x), panelH};
			laidGrid = c;
			laidMinimap = null;
		} else {
			int leftW = Math.max(0, c[0]);
			int rightX = c[0] + c[2];
			int rightW = Math.max(0, panelW - rightX);
			boolean showLeft = leftW >= LEFT_PANEL_MIN_W;
			boolean showRight = rightW >= RIGHT_PANEL_MIN_W;
			outerSplit.setBounds(0, 0, panelW, panelH);
			if (showLeft) {
				outerSplit.dividerSize(DIVIDER);
				outerSplit.dividerLocation(leftW - DIVIDER);
			} else {
				outerSplit.dividerSize(1);
				outerSplit.dividerLocation(0);
			}
			outerSplit.doLayout();
			innerSplit.dividerSize(showRight ? DIVIDER : 1);
			innerSplit.dividerLocation(showRight ? c[2] : innerSplit.getWidth());
			innerSplit.doLayout();
			int gridH = Math.max(1, game.gridHeight());
			int fbH = Math.max(1, vga.height);
			int colH = centerSplit.getHeight();
			int contentH = Math.max(1, colH - DIVIDER);
			int gridPanelH = Math.max(1, (int) Math.round(contentH * (double) gridH / fbH));
			centerSplit.dividerSize(DIVIDER);
			centerSplit.dividerLocation(gridPanelH);
			centerSplit.doLayout();
			CompactUi.layoutTree(outerSplit);
			laidLeft = showLeft ? absBounds(leftPane, outerSplit) : new int[] {0, 0, 0, panelH};
			laidRight = showRight ? absBounds(rightPane, outerSplit) : new int[] {panelW, 0, 0, panelH};
			laidCenter = absBounds(centerSplit, outerSplit);
			laidGrid = absBounds(gridPane, outerSplit);
			laidMinimap = absBounds(minimapPane, outerSplit);
		}
		laidW = panelW;
		laidH = panelH;
		laidPanels = panels;
		laidFbW = vga.width;
		laidFbH = vga.height;
	}

	private int laidFbW = -1, laidFbH = -1;

	/** Center column rectangle {x, y, w, h}: the splitscreen grid, the CompactUi divider and the minimap band. */
	public int[] centerRect(int panelW, int panelH) {
		if (vga == null) return new int[] {0, 0, panelW, panelH};
		layoutPanels(panelW, panelH);
		return laidCenter.clone();
	}

	/** Left panel rectangle {x, y, w, h}: the CompactUi panel left of the centre column's divider. */
	public int[] leftPanelRect(int panelW, int panelH) {
		if (vga == null) return new int[] {0, 0, 0, panelH};
		layoutPanels(panelW, panelH);
		return laidLeft.clone();
	}

	/** Right panel rectangle {x, y, w, h}: the CompactUi panel right of the centre column's divider. */
	public int[] rightPanelRect(int panelW, int panelH) {
		if (vga == null) return new int[] {panelW, 0, 0, panelH};
		layoutPanels(panelW, panelH);
		return laidRight.clone();
	}

	/** Splitscreen grid panel rectangle {x, y, w, h}, or the centre column outside a match. */
	public int[] gridPanelRect(int panelW, int panelH) {
		layoutPanels(panelW, panelH);
		return laidGrid == null ? null : laidGrid.clone();
	}

	/** Minimap panel rectangle {x, y, w, h} below the CompactUi grid/minimap divider, or {@code null}. */
	public int[] minimapPanelRect(int panelW, int panelH) {
		layoutPanels(panelW, panelH);
		return laidMinimap == null ? null : laidMinimap.clone();
	}

	/** The CompactUi split tree hosting the match panels (root split), laid out for the given size. */
	public javax.swing.JComponent matchPanelTree(int panelW, int panelH) {
		layoutPanels(panelW, panelH);
		return outerSplit;
	}

	/** Destination rectangle {x, y, w, h} of a framebuffer region fitted (uniform scale, centred) into a panel. */
	private static int[] fitRect(int[] panel, int srcW, int srcH) {
		if (panel == null || panel[2] <= 0 || panel[3] <= 0) return new int[] {0, 0, 0, 0};
		double scale = Math.min((double) panel[2] / Math.max(1, srcW), (double) panel[3] / Math.max(1, srcH));
		int w = Math.max(1, (int) Math.round(srcW * scale));
		int h = Math.max(1, (int) Math.round(srcH * scale));
		return new int[] {panel[0] + (panel[2] - w) / 2, panel[1] + (panel[3] - h) / 2, w, h};
	}

	/** Where the splitscreen grid image is drawn inside the grid panel. */
	public int[] gridImageRect(int panelW, int panelH) {
		layoutPanels(panelW, panelH);
		return fitRect(laidGrid, vga.width, Math.max(1, game.gridHeight()));
	}

	/** Where the minimap band image is drawn inside the minimap panel. */
	public int[] minimapImageRect(int panelW, int panelH) {
		layoutPanels(panelW, panelH);
		int gridH = Math.max(1, game.gridHeight());
		return fitRect(laidMinimap, vga.width, Math.max(1, vga.height - gridH));
	}

	/**
	 * Paints the whole host panel: menus / weapon select show the classic framebuffer centred on a dark backdrop;
	 * a match shows the CompactUi panel tree with the full-height world-zoom panel on the left, the centre column
	 * (splitscreen grid above the minimap) and the scoreboard on the right, separated by CompactUi dividers.
	 */
	public void renderCompositeFrame(Graphics2D g2, int panelW, int panelH) {
		g2.setColor(BACKDROP);
		g2.fillRect(0, 0, panelW, panelH);
		if (game == null || vga == null || panelW <= 0 || panelH <= 0) return;
		BufferedImage fb = vga.getImage();
		lastScoreboardRows.clear();
		lastZoomRect = null;
		Object oldInterp = g2.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
		g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
		if (!panelsActive()) {
			int[] c = classicCenterRect(panelW, panelH);
			g2.drawImage(fb, c[0], c[1], c[0] + c[2], c[1] + c[3], 0, 0, vga.width, vga.height, null);
			if (oldInterp != null) g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, oldInterp);
			return;
		}
		layoutPanels(panelW, panelH);
		// CompactUi paints the panel backgrounds and the dividers between left zoom, grid, minimap and scoreboard.
		outerSplit.printAll(g2);
		CompactUi.runLayoutTransition(outerSplit);

		int gridH = Math.max(1, game.gridHeight());
		int[] gi = gridImageRect(panelW, panelH);
		if (gi[2] > 0 && gi[3] > 0) {
			Shape clip = g2.getClip();
			g2.clipRect(laidGrid[0], laidGrid[1], laidGrid[2], laidGrid[3]);
			g2.drawImage(fb, gi[0], gi[1], gi[0] + gi[2], gi[1] + gi[3], 0, 0, vga.width, gridH, null);
			g2.setClip(clip);
		}
		// Each worm viewport is its own bordered CompactUi panel (borders follow the sliding-seam close / expand wipe).
		if (gi[2] > 0 && gi[3] > 0) drawWormViewportPanels(g2, gi, gridH);
		int bandH = vga.height - gridH;
		int[] mi = minimapImageRect(panelW, panelH);
		if (bandH > 0 && mi[2] > 0 && mi[3] > 0) {
			Shape clip = g2.getClip();
			g2.clipRect(laidMinimap[0], laidMinimap[1], laidMinimap[2], laidMinimap[3]);
			g2.drawImage(fb, mi[0], mi[1], mi[0] + mi[2], mi[1] + mi[3], 0, gridH, vga.width, vga.height, null);
			g2.setClip(clip);
		}
		if (oldInterp != null) g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, oldInterp);
		if (laidLeft[2] >= LEFT_PANEL_MIN_W - DIVIDER) drawHoverZoomPanel(g2, laidLeft, fb);
		if (laidRight[2] >= RIGHT_PANEL_MIN_W - DIVIDER) drawScoreboardPanel(g2, laidRight);
	}

	// ---- Individual bordered CompactUi panels for each worm viewport ----------------------------------------------

	/** One CompactUi.Panel per worm viewport (index = worm index), laid out over the grid image every frame. */
	private final List<CompactUi.Panel> wormViewportPanels = new ArrayList<>();
	/** Panel-coordinate rectangle {x, y, w, h} of each worm viewport panel as last drawn, or {@code null} when hidden. */
	private final List<int[]> wormViewportPanelRects = new ArrayList<>();
	/** Panel-coordinate rectangles of the framed unclaimed (black) cells as last drawn. */
	private final List<int[]> unclaimedCellPanelRects = new ArrayList<>();

	/** Normal worm viewport panel border: CompactUi bevel highlight / shadow. */
	public static final int VIEWPORT_BORDER_HI = CompactUi.EDGE_HI.getRGB();
	public static final int VIEWPORT_BORDER_LO = CompactUi.EDGE_LO.getRGB();
	/** Border of the hovered / selected worm's viewport panel: CompactUi accent. */
	public static final int VIEWPORT_BORDER_ACCENT = CompactUi.ACCENT.getRGB();

	private void syncWormViewportPanels() {
		int n = game == null ? 0 : game.worms.size();
		while (wormViewportPanels.size() < n) wormViewportPanels.add(CompactUi.panel(null));
		while (wormViewportPanels.size() > n) wormViewportPanels.remove(wormViewportPanels.size() - 1);
		while (wormViewportPanelRects.size() < n) wormViewportPanelRects.add(null);
		while (wormViewportPanelRects.size() > n) wormViewportPanelRects.remove(wormViewportPanelRects.size() - 1);
	}

	/** The CompactUi panel backing worm {@code i}'s viewport, or {@code null}. */
	public CompactUi.Panel wormViewportPanel(int i) {
		syncWormViewportPanels();
		return i >= 0 && i < wormViewportPanels.size() ? wormViewportPanels.get(i) : null;
	}

	/** Number of CompactUi worm viewport panels (one per worm). */
	public int wormViewportPanelCount() {
		syncWormViewportPanels();
		return wormViewportPanels.size();
	}

	/** Panel-coordinate rectangle {x, y, w, h} of worm {@code i}'s bordered viewport panel as last drawn, or {@code null}. */
	public int[] wormViewportPanelRect(int i) {
		syncWormViewportPanels();
		int[] r = i >= 0 && i < wormViewportPanelRects.size() ? wormViewportPanelRects.get(i) : null;
		return r == null ? null : r.clone();
	}

	/** Panel-coordinate rectangles of the framed unclaimed (black) cells as last drawn. */
	public List<int[]> unclaimedCellPanelRects() {
		List<int[]> out = new ArrayList<>();
		for (int[] r : unclaimedCellPanelRects) out.add(r.clone());
		return out;
	}

	/** Maps a framebuffer rectangle {x, y, w, h} of the splitscreen grid onto panel coordinates of the grid image. */
	private static int[] mapGridRect(int[] gi, int gridH, int fbW, int x, int y, int w, int h) {
		double sx = (double) gi[2] / Math.max(1, fbW);
		double sy = (double) gi[3] / Math.max(1, gridH);
		int x0 = gi[0] + (int) Math.round(x * sx);
		int y0 = gi[1] + (int) Math.round(y * sy);
		int x1 = gi[0] + (int) Math.round((x + w) * sx);
		int y1 = gi[1] + (int) Math.round((y + h) * sy);
		return new int[] {x0, y0, Math.max(1, x1 - x0), Math.max(1, y1 - y0)};
	}

	/**
	 * Draws every worm viewport as its own bordered CompactUi panel: a CompactUi bevel frame (highlight on the top /
	 * left edges, shadow on the bottom / right edges) around each living worm's viewport, and a brighter CompactUi
	 * accent frame with a highlight ring around the hovered / selected worm's panel. During the sliding-seam close /
	 * expand wipe the shrinking eliminated worm's panel keeps its own frame, so its borders visibly slide together,
	 * while the expanding neighbour's framed panel is drawn afterwards and wipes over it. Unclaimed dead cells keep a
	 * subtle sunken CompactUi frame on black. Presentation only: hover hit-testing still maps through the grid image.
	 */
	private void drawWormViewportPanels(Graphics2D g2, int[] gi, int gridH) {
		syncWormViewportPanels();
		unclaimedCellPanelRects.clear();
		int n = wormViewportPanels.size();
		for (int i = 0; i < n; i++) wormViewportPanelRects.set(i, null);
		if (n == 0 || game.viewports.isEmpty()) return;
		int fbW = Math.max(1, vga.width);
		Shape clip = g2.getClip();
		g2.clipRect(laidGrid[0], laidGrid[1], laidGrid[2], laidGrid[3]);
		try {
			// Unclaimed cells of eliminated worms: subtle sunken frame, still black inside.
			int cols = Math.max(1, game.splitCols());
			int rows = Math.max(1, game.splitRows());
			for (int r = 0; r < rows; r++) {
				for (int c = 0; c < cols; c++) {
					if (game.cellOwnerAt(r, c) >= 0) continue;
					int[] cell = mapGridRect(gi, gridH, fbW, c * 160 + 1, r * 200 + 1, 158, 198);
					unclaimedCellPanelRects.add(cell);
					if (cell[2] >= 3 && cell[3] >= 3) CompactUi.bevel(g2, cell[0], cell[1], cell[2], cell[3], true);
				}
			}
			int hovered = n > 1 ? game.hoveredWormIndex() : -1;
			boolean transition = game.viewportTransitionActive();
			// Pass 0: panels of worms closing (shrinking) in the current transition. Pass 1: living panels on top.
			for (int pass = 0; pass < 2; pass++) {
				for (int i = 0; i < n; i++) {
					boolean dying = transition && game.viewportTransitionCloseEdge(i) >= 0;
					if ((pass == 0) != dying) continue;
					LieroGame.Worm w = game.worms.get(i);
					if (!dying && game.isEliminated(w)) continue;
					int[] vr = game.viewportTransitionRect(i);
					if (vr == null || vr[2] <= 0 || vr[3] <= 0) continue;
					int[] pr = mapGridRect(gi, gridH, fbW, vr[0], vr[1], vr[2], vr[3]);
					wormViewportPanelRects.set(i, pr);
					CompactUi.Panel panel = wormViewportPanels.get(i);
					panel.setBounds(pr[0], pr[1], pr[2], pr[3]);
					drawWormPanelBorder(g2, pr, !dying && i == hovered);
				}
			}
		} finally {
			g2.setClip(clip);
		}
	}

	/** CompactUi-styled frame on a worm viewport panel rectangle (the frame sits on the panel's outer pixel ring). */
	private static void drawWormPanelBorder(Graphics2D g2, int[] r, boolean selected) {
		int x = r[0], y = r[1], w = r[2], h = r[3];
		if (w <= 2 || h <= 2) {
			// Borders have slid together: the collapsed panel is covered by its own frame.
			g2.setColor(selected ? CompactUi.ACCENT : CompactUi.EDGE_HI);
			g2.fillRect(x, y, w, h);
			return;
		}
		if (selected) {
			g2.setColor(CompactUi.ACCENT);
			g2.drawRect(x, y, w - 1, h - 1);
			if (w >= 6 && h >= 6) {
				g2.setColor(CompactUi.TITLE_TEXT);
				g2.drawRect(x + 1, y + 1, w - 3, h - 3);
			}
			return;
		}
		CompactUi.bevel(g2, x, y, w, h, false);
	}

	/**
	 * Mouse moved inside the host panel (panel coordinates). Over a viewport cell in the center column this selects
	 * that worm for the left zoom panel; anywhere else the last hovered worm is kept.
	 */
	public int handleMouseMove(int mx, int my, int panelW, int panelH) {
		if (game == null || vga == null || !panelsActive()) return game == null ? 0 : game.hoveredWormIndex();
		int[] gi = gridImageRect(panelW, panelH);
		if (gi[2] <= 0 || gi[3] <= 0 || mx < gi[0] || my < gi[1] || mx >= gi[0] + gi[2] || my >= gi[1] + gi[3]) {
			zoomMouseInside = false;
			return game.hoveredWormIndex();
		}
		int fbX = (int) Math.floor((mx - gi[0]) * (double) vga.width / gi[2]);
		int fbY = (int) Math.floor((my - gi[1]) * (double) Math.max(1, game.gridHeight()) / gi[3]);
		int owner = game.wormAtFramebufferPoint(fbX, fbY);
		zoomMouseInside = owner >= 0;
		zoomMouseFbX = fbX;
		zoomMouseFbY = fbY;
		return game.updateHoverAtFramebufferPoint(fbX, fbY);
	}

	/** True while the left world zoom follows the mouse position inside a living worm's viewport. */
	public boolean zoomFollowsMouse() {
		return zoomMouseInside;
	}

	/** Integer nearest-neighbour scale the left world zoom last used. */
	public int zoomScale() {
		return lastZoomScale;
	}

	/** {worldX, worldY, worm, followsMouse} the left world zoom was last centred on, or {@code null}. */
	public int[] zoomFocus() {
		return lastZoomFocus == null ? null : lastZoomFocus.clone();
	}

	public int hoveredWormIndex() {
		return game == null ? 0 : game.hoveredWormIndex();
	}

	/** Row rectangles {x, y, w, h} in panel coordinates, in rank order, from the last drawn scoreboard panel. */
	public List<int[]> scoreboardRowRects() {
		List<int[]> out = new ArrayList<>();
		for (int[] r : lastScoreboardRows) out.add(r.clone());
		return out;
	}

	/** Number of columns the last drawn scoreboard panel used. */
	public int scoreboardColumns() {
		return lastScoreboardColumns;
	}

	/** Rectangle {x, y, w, h} in panel coordinates where the zoomed viewport was last drawn, or {@code null}. */
	public int[] zoomImageRect() {
		return lastZoomRect == null ? null : lastZoomRect.clone();
	}

	private static Font uiFont(int size, boolean bold) {
		return new Font(Font.SANS_SERIF, bold ? Font.BOLD : Font.PLAIN, Math.max(6, size));
	}

	private static String ellipsize(FontMetrics fm, String text, int maxW) {
		if (text == null) return "";
		if (fm.stringWidth(text) <= maxW) return text;
		String t = text;
		while (!t.isEmpty() && fm.stringWidth(t + "…") > maxW) t = t.substring(0, t.length() - 1);
		return t.isEmpty() ? "" : t + "…";
	}

	private static Color rgb(int argb) {
		return new Color(argb, true);
	}

	/**
	 * Left panel: header for the tracked worm plus a nearest-neighbour zoom of the complete live level, centred on
	 * the mouse's world position while the mouse is inside a living worm's viewport, otherwise on the tracked worm.
	 */
	private void drawHoverZoomPanel(Graphics2D g2, int[] left, BufferedImage fb) {
		int px = left[0], py = left[1], pw = left[2], ph = left[3];
		g2.setColor(PANEL_BG);
		g2.fillRect(px, py, pw, ph);

		int innerW = pw;
		int[] focus = game.worldZoomFocus(zoomMouseInside, zoomMouseFbX, zoomMouseFbY);
		int worm = focus[2];
		if (worm >= game.worms.size()) return;
		LieroGame.Worm w = game.worms.get(worm);
		boolean out = game.isEliminated(w);

		int headerH = Math.max(34, Math.min(76, ph / 12));
		int titleSize = Math.max(11, Math.min(26, Math.min(innerW / 12, headerH * 2 / 5)));
		int subSize = Math.max(9, titleSize * 3 / 4);
		g2.setColor(HEADER_BG);
		g2.fillRect(px, py, innerW, headerH);
		g2.setColor(PANEL_LINE);
		g2.fillRect(px, py + headerH - 1, innerW, 1);

		int pad = Math.max(6, innerW / 40);
		int sw = Math.max(10, titleSize);
		int sx = px + pad;
		int sy = py + (headerH - sw) / 2;
		g2.setColor(Color.BLACK);
		g2.fillRect(sx - 1, sy - 1, sw + 2, sw + 2);
		g2.setColor(rgb(game.wormBaseRgb(worm)));
		g2.fillRect(sx, sy, sw, sw);

		int tx = sx + sw + pad;
		int avail = px + innerW - pad - tx;
		Font title = uiFont(titleSize, true);
		Font sub = uiFont(subSize, false);
		g2.setFont(title);
		FontMetrics tfm = g2.getFontMetrics();
		String name = w.settings.name + (out ? " (OUT)" : "");
		g2.setColor(out ? TEXT_DIM : rgb(game.wormTextRgb(worm)));
		int line1 = py + headerH / 2 - 2;
		g2.drawString(ellipsize(tfm, name, avail), tx, line1);
		g2.setFont(sub);
		FontMetrics sfm = g2.getFontMetrics();
		String stats = "#" + game.rankOf(worm) + "   " + game.scoreboardScore(w);
		g2.setColor(out ? TEXT_DIM : TEXT_WHITE);
		g2.drawString(ellipsize(sfm, stats, avail), tx, line1 + sfm.getAscent() + 3);

		// Zoom area below the header: the whole area shows world context.
		int areaX = px;
		int areaY = py + headerH;
		int areaW = innerW;
		int areaH = ph - headerH;
		if (areaW <= 0 || areaH <= 0) return;
		// Crisp integer scale large enough that the visible world height never exceeds the 350px level height,
		// so every pixel of the zoom canvas (full width and full height below the header) is live level terrain.
		int levelH = LieroLevel.HEIGHT;
		int scale = Math.max(3, (areaH + levelH - 1) / levelH);
		while ((areaH + scale - 1) / scale > levelH) scale++;
		int viewW = (areaW + scale - 1) / scale;
		int viewH = (areaH + scale - 1) / scale;
		BufferedImage world = game.renderWorldZoom(focus[0], focus[1], viewW, viewH, worm);
		int zw = viewW * scale;
		int zh = viewH * scale;
		int zx = areaX - (zw - areaW) / 2;
		int zy = areaY - (zh - areaH) / 2;
		Shape oldClip = g2.getClip();
		g2.clipRect(areaX, areaY, areaW, areaH);
		Object oldInterp = g2.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
		g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
		g2.drawImage(world, zx, zy, zx + zw, zy + zh, 0, 0, viewW, viewH, null);
		if (oldInterp != null) g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, oldInterp);
		g2.setClip(oldClip);
		lastZoomRect = new int[] {areaX, areaY, areaW, areaH};
		lastZoomScale = scale;
		lastZoomFocus = focus;
	}

	/** Right panel: always-visible live scoreboard filling the full height and available width. */
	private void drawScoreboardPanel(Graphics2D g2, int[] right) {
		int px = right[0], py = right[1], pw = right[2], ph = right[3];
		g2.setColor(PANEL_BG);
		g2.fillRect(px, py, pw, ph);

		List<LieroGame.Worm> ranked = game.rankedWorms();
		int n = ranked.size();
		int innerX = px;
		int innerW = pw;
		int pad = Math.max(6, Math.min(18, innerW / 30));

		// Header.
		int headerSize = Math.max(11, Math.min(28, Math.min(innerW / 16, ph / 30)));
		boolean over = game.gameOver;
		int headerH = pad + headerSize + (over ? headerSize + 6 : 0) + pad;
		g2.setColor(HEADER_BG);
		g2.fillRect(innerX, py, innerW, headerH);
		g2.setFont(uiFont(headerSize, true));
		FontMetrics hfm = g2.getFontMetrics();
		String title = game.gameModeName() + " SCOREBOARD";
		g2.setColor(TEXT_WHITE);
		String t = ellipsize(hfm, title, innerW - 2 * pad);
		g2.drawString(t, innerX + (innerW - hfm.stringWidth(t)) / 2, py + pad + hfm.getAscent());
		if (over && game.winnerIndex() >= 0) {
			String win = game.winnerName() + " WINS!";
			g2.setColor(rgb(game.wormTextRgb(game.winnerIndex())));
			String wt = ellipsize(hfm, win, innerW - 2 * pad);
			g2.drawString(wt, innerX + (innerW - hfm.stringWidth(wt)) / 2, py + pad + headerSize + 6 + hfm.getAscent());
		}
		g2.setColor(PANEL_LINE);
		g2.fillRect(innerX, py + headerH - 1, innerW, 1);
		if (n == 0) return;

		// Choose the column count: 1 column when every worm fits vertically with a comfortable row height,
		// otherwise more columns when the panel is wide enough.
		// Kill'em All shows tabular PTS / KILLS / LIVES columns under a column-header row in each column.
		boolean keaColumns = "KILL'EM ALL".equals(game.gameModeName());
		int colHeaderH = 0;
		if (keaColumns) {
			FontMetrics cfm = g2.getFontMetrics(uiFont(Math.max(8, Math.min(16, ph / 60)), true));
			colHeaderH = cfm.getHeight() + 4;
		}
		int rowsTop = py + headerH + pad / 2 + colHeaderH;
		int availH = py + ph - pad / 2 - rowsTop;
		// Kill'em All rows carry three stat columns, so keep a single wide column (full worm names) down to 10px rows.
		int comfortable = keaColumns ? 10 : 13;
		int cols = 1;
		while (cols < 4 && (n + cols - 1) / cols > availH / comfortable && innerW >= (cols + 1) * 150) cols++;
		int rows = (n + cols - 1) / cols;
		int rowH = Math.max(8, Math.min(34, availH / Math.max(1, rows)));
		int colGap = Math.max(6, pad);
		int colW = (innerW - 2 * pad - (cols - 1) * colGap) / cols;
		int fontSize = Math.max(8, Math.min(22, rowH * 3 / 5));
		lastScoreboardColumns = cols;

		Font rowFont = uiFont(fontSize, false);
		Font boldFont = uiFont(fontSize, true);
		g2.setFont(rowFont);
		FontMetrics fm = g2.getFontMetrics();
		int scoreW = 0;
		for (LieroGame.Worm w : ranked) scoreW = Math.max(scoreW, fm.stringWidth(game.scoreboardScore(w)));
		// Tabular Kill'em All columns: each is wide enough for its header and the widest value, right-aligned.
		int statGap = Math.max(6, fontSize / 2);
		int ptsW = 0, killsW = 0, livesW = 0;
		if (keaColumns) {
			FontMetrics bfm = g2.getFontMetrics(boldFont);
			ptsW = bfm.stringWidth("PTS");
			killsW = bfm.stringWidth("KILLS");
			livesW = bfm.stringWidth("LIVES");
			for (LieroGame.Worm w : ranked) {
				ptsW = Math.max(ptsW, fm.stringWidth(Integer.toString(w.points())));
				killsW = Math.max(killsW, fm.stringWidth(Integer.toString(w.kills)));
				livesW = Math.max(livesW, fm.stringWidth(Integer.toString(Math.max(0, w.lives))));
			}
			scoreW = ptsW + statGap + killsW + statGap + livesW;
		}
		int rankW = fm.stringWidth("#" + n) + Math.max(6, fontSize / 2);
		int swatch = Math.max(6, Math.min(rowH - 4, fontSize + 2));

		if (keaColumns) {
			int chSize = Math.max(8, Math.min(16, Math.min(ph / 60, fontSize)));
			g2.setFont(uiFont(chSize, true));
			FontMetrics cfm = g2.getFontMetrics();
			int chBase = rowsTop - colHeaderH + cfm.getAscent();
			g2.setColor(TEXT_RANK);
			for (int c = 0; c < cols; c++) {
				int cx = innerX + pad + c * (colW + colGap);
				int rightEdge = cx + colW;
				int livesRight = rightEdge;
				int killsRight = livesRight - livesW - statGap;
				int ptsRight = killsRight - killsW - statGap;
				g2.drawString("PTS", ptsRight - cfm.stringWidth("PTS"), chBase);
				g2.drawString("KILLS", killsRight - cfm.stringWidth("KILLS"), chBase);
				g2.drawString("LIVES", livesRight - cfm.stringWidth("LIVES"), chBase);
			}
			g2.setColor(PANEL_LINE);
			g2.fillRect(innerX + pad / 2, rowsTop - 2, innerW - pad, 1);
		}

		for (int i = 0; i < n; i++) {
			LieroGame.Worm w = ranked.get(i);
			int col = i / rows;
			int row = i % rows;
			int cx = innerX + pad + col * (colW + colGap);
			int ry = rowsTop + row * rowH;
			lastScoreboardRows.add(new int[] {cx, ry, colW, rowH});
			boolean leader = i == 0;
			boolean out = game.isEliminated(w);
			if (leader && rowH >= 10) {
				g2.setColor(GOLD);
				g2.drawRect(cx - 4, ry, colW + 6, rowH - 1);
			}
			int baseY = ry + (rowH - fm.getHeight()) / 2 + fm.getAscent();
			g2.setFont(leader ? boldFont : rowFont);
			g2.setColor(leader ? GOLD : (out ? TEXT_DIM : TEXT_RANK));
			g2.drawString("#" + (i + 1), cx, baseY);

			int sx = cx + rankW;
			int sy = ry + (rowH - swatch) / 2;
			g2.setColor(Color.BLACK);
			g2.fillRect(sx - 1, sy - 1, swatch + 2, swatch + 2);
			g2.setColor(rgb(game.wormBaseRgb(w.index)));
			g2.fillRect(sx, sy, swatch, swatch);

			String score = game.scoreboardScore(w);
			int scoreX = cx + colW - (keaColumns ? scoreW : fm.stringWidth(score));
			int nameX = sx + swatch + Math.max(6, fontSize / 2);
			String name = ellipsize(fm, w.settings.name + (out ? " (OUT)" : ""), scoreX - 6 - nameX);
			Color text = out ? TEXT_DIM : (leader ? TEXT_WHITE : rgb(game.wormTextRgb(w.index)));
			g2.setColor(text);
			g2.drawString(name, nameX, baseY);
			if (keaColumns) {
				FontMetrics rfm = g2.getFontMetrics();
				int livesRight = cx + colW;
				int killsRight = livesRight - livesW - statGap;
				int ptsRight = killsRight - killsW - statGap;
				String pts = Integer.toString(w.points());
				String kills = Integer.toString(w.kills);
				String lives = Integer.toString(Math.max(0, w.lives));
				// Points are the ranking key: highlight them for the leader, keep the other columns in the row colour.
				g2.setColor(leader ? GOLD : text);
				g2.drawString(pts, ptsRight - rfm.stringWidth(pts), baseY);
				g2.setColor(text);
				g2.drawString(kills, killsRight - rfm.stringWidth(kills), baseY);
				g2.drawString(lives, livesRight - rfm.stringWidth(lives), baseY);
			} else {
				g2.drawString(score, scoreX, baseY);
			}
		}
	}

	// ---- Mouse hover tracking on the shared Studio runtime canvas ---------------------------------------------------

	private final Set<Component> hookedCanvases = Collections.newSetFromMap(new IdentityHashMap<>());
	private final List<Component[]> hooked = new ArrayList<>();
	private MouseMotionListener hoverMotionListener;
	private AWTEventListener windowHookListener;
	private long lastHookScanMs;

	/**
	 * The Studio paints this app on its shared runtime canvas, which only forwards clicks. Attach a mouse-motion
	 * listener to that canvas (identified as the CompactUi canvas that already receives mouse clicks) so hovering
		 * over a viewport updates the zoomed worm. Safe to call every frame; does nothing in headless mode.
	 */
	private void attachCanvasMouseMotion() {
		if (GraphicsEnvironment.isHeadless()) return;
		long now = System.currentTimeMillis();
		if (now - lastHookScanMs < 500) return;
		lastHookScanMs = now;
		try {
			if (hoverMotionListener == null) {
				hoverMotionListener = new MouseMotionAdapter() {
					@Override public void mouseMoved(MouseEvent e) {
						handleCanvasMouse(e);
					}
					@Override public void mouseDragged(MouseEvent e) {
						handleCanvasMouse(e);
					}
				};
			}
			for (Window win : Window.getWindows()) hookCanvases(win);
			if (windowHookListener == null) {
				windowHookListener = ev -> {
					if (ev instanceof java.awt.event.WindowEvent we && we.getWindow() != null) hookCanvases(we.getWindow());
				};
				Toolkit.getDefaultToolkit().addAWTEventListener(windowHookListener, AWTEvent.WINDOW_EVENT_MASK);
			}
		} catch (RuntimeException ignored) {
			// Hover tracking is optional; rendering must never fail because of it.
		}
	}

	private void hookCanvases(Component c) {
		if (c == null) return;
		if (c.getClass().getName().equals("compactui.CompactUi$Canvas") && c.getMouseListeners().length > 0
				&& !hookedCanvases.contains(c)) {
			c.addMouseMotionListener(hoverMotionListener);
			hookedCanvases.add(c);
		}
		if (c instanceof Container ct) {
			for (Component child : ct.getComponents()) hookCanvases(child);
		}
	}

	/** Converts canvas coordinates to panel coordinates (the canvas paints the app inset by its 2px bevel). */
	private void handleCanvasMouse(MouseEvent e) {
		Component c = e.getComponent();
		if (c == null) return;
		int inset = 2;
		handleMouseMove(e.getX() - inset, e.getY() - inset, c.getWidth() - 2 * inset, c.getHeight() - 2 * inset);
	}

	private void detachCanvasMouseMotion() {
		for (Component c : hookedCanvases) c.removeMouseMotionListener(hoverMotionListener);
		hookedCanvases.clear();
		if (windowHookListener != null) {
			Toolkit.getDefaultToolkit().removeAWTEventListener(windowHookListener);
			windowHookListener = null;
		}
	}

	@Override
	public void onKey(int keyCode, boolean pressed) {
		if (input == null) return;
		input.onJavaKey(keyCode, pressed);
	}

	public State state() {
		return state;
	}

	public LieroGame game() {
		return game;
	}

	public LieroAudio audio() {
		return audio;
	}

	public LieroSettings settings() {
		return settings;
	}

	@Override
	public String statusLine() {
		if (loadError != null) return "ERROR: " + loadError;
		if (game == null) return "INIT";
		return switch (state) {
			case MAIN_MENU -> "LIERO 1⅓ | MAIN MENU (ENTER: PLAY, ARROWS: NAV, ESC: BACK)";
			case WEAPON_SELECT -> "LIERO 1⅓ | WEAPON SELECT (ARROWS: PICK, SPACE/ENTER: READY)";
			case IN_GAME -> "LIERO 1⅓ | " + game.settings.splitCols + "X" + game.settings.splitRows + " | P1 "
					+ game.worms.get(0).kills + " - " + game.worms.get(1).kills + " P2 (ESC: MENU)";
		};
	}

	@Override
	public double metric(String key) {
		if ("ticks".equals(key)) return ticks;
		if (game == null) return Double.NaN;
		return switch (key) {
			case "cycles" -> game.cycles;
			case "state" -> state.ordinal();
			case "p1_health" -> game.worms.get(0).health;
			case "p2_health" -> game.worms.get(1).health;
			case "p1_kills" -> game.worms.get(0).kills;
			case "p2_kills" -> game.worms.get(1).kills;
			case "sfx_played" -> audio != null ? audio.totalPlayed() : 0.0;
			default -> Double.NaN;
		};
	}

	@Override
	public String selfCheck() {
		if (loadError != null) return "ASSET_ERROR: " + loadError;
		if (exe == null || exe.weapons.length != 40) return "DATA_ERROR: embedded Liero 1.33 weapon table not loaded";
		if (sprites == null || soundBank == null || soundBank.count() < 30) return "ASSET_ERROR: LIERO.CHR/SND incomplete";
		return null;
	}

	@Override
	public void dispose() {
		detachCanvasMouseMotion();
		if (audio != null) {
			audio.close();
		}
	}
}
