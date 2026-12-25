import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import javax.imageio.ImageIO;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Liero 1⅓ full-level world zoom (n28): the full-height left panel renders the complete live level (not a crop of
 * the hovered viewport), centred on the mouse's world position while the mouse is inside a living worm's viewport
 * and on the tracked living worm otherwise. The zoom fills the whole left panel below the compact header with live
 * level terrain: no letterboxing and no vertical black bars.
 */
final class LieroFullLevelZoomTests {

	private LieroFullLevelZoomTests() {}

	static URLClassLoader loader;

	static Class<?> cls(String name) throws Exception {
		return Class.forName("project." + name, true, loader);
	}

	static Object get(Object o, String field) throws Exception {
		return o.getClass().getField(field).get(o);
	}

	static void set(Object o, String field, Object v) throws Exception {
		o.getClass().getField(field).set(o, v);
	}

	@SuppressWarnings("unchecked")
	static List<Object> list(Object o, String field) throws Exception {
		return (List<Object>) get(o, field);
	}

	static void compileProject(Path proj) throws Exception {
		Path outDir = Files.createTempDirectory("liero13-fulllevelzoom");
		List<String> args = new ArrayList<>(List.of("-d", outDir.toString(), "-cp", System.getProperty("java.class.path")));
		try (Stream<Path> s = Files.walk(proj.resolve("src"))) {
			for (Path p : s.filter(p -> p.toString().endsWith(".java")).sorted().toList()) args.add(p.toString());
		}
		JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
		TestSupport.check(jc != null, "system Java compiler available for Liero 1\u2153 sources");
		int rc = jc.run(null, null, null, args.toArray(new String[0]));
		TestSupport.check(rc == 0, "Liero 1\u2153 sources compile for full-level zoom tests");
		loader = new URLClassLoader(new URL[] {outDir.toUri().toURL(), proj.resolve("resources").toUri().toURL()},
				LieroFullLevelZoomTests.class.getClassLoader());
	}

	static final class App {
		Object app, game, vga, settings, level;
	}

	static App newApp(Path proj, int cols, int rows) throws Exception {
		App a = new App();
		Class<?> appCls = cls("LieroOneThirdApp");
		a.app = appCls.getConstructor().newInstance();
		Class<?> ctxCls = Class.forName("studio.StudioContext");
		Object ctx = ctxCls.getConstructor(Path.class, long.class).newInstance(proj, 4242L);
		appCls.getMethod("init", ctxCls).invoke(a.app, ctx);
		a.game = appCls.getMethod("game").invoke(a.app);
		a.settings = appCls.getMethod("settings").invoke(a.app);
		Field vf = a.game.getClass().getDeclaredField("vga");
		vf.setAccessible(true);
		a.vga = vf.get(a.game);
		a.level = get(a.game, "level");
		for (Object w : (Object[]) get(a.settings, "wormSettings")) set(w, "controller", 1);
		a.settings.getClass().getMethod("setSplitGrid", int.class, int.class).invoke(a.settings, cols, rows);
		set(a.settings, "gameMode", cls("LieroSettings").getField("GM_KILL_EM_ALL").getInt(null));
		set(a.settings, "map", true);
		Path assets = proj.resolve("assets");
		a.game.getClass().getMethod("generateOrLoadLevel", Path.class).invoke(a.game, assets);
		a.game.getClass().getMethod("startNewGame", Path.class).invoke(a.game, assets);
		set(a.game, "gameStarted", true);
		a.game.getClass().getMethod("resizeForGame").invoke(a.game);
		Field sf = appCls.getDeclaredField("state");
		sf.setAccessible(true);
		@SuppressWarnings({"unchecked", "rawtypes"})
		Object inGame = Enum.valueOf((Class<Enum>) sf.getType(), "IN_GAME");
		sf.set(a.app, inGame);
		for (int i = 0; i < 150; i++) a.game.getClass().getMethod("processFrame").invoke(a.game);
		return a;
	}

	static int[] rect(App a, String m, int w, int h) throws Exception {
		return (int[]) a.app.getClass().getMethod(m, int.class, int.class).invoke(a.app, w, h);
	}

	static BufferedImage frame(App a, int w, int h) throws Exception {
		a.game.getClass().getMethod("renderInGame").invoke(a.game);
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		a.app.getClass().getMethod("renderCompositeFrame", Graphics2D.class, int.class, int.class).invoke(a.app, g, w, h);
		g.dispose();
		return img;
	}

	static int hover(App a, int mx, int my, int w, int h) throws Exception {
		return (Integer) a.app.getClass().getMethod("handleMouseMove", int.class, int.class, int.class, int.class)
				.invoke(a.app, mx, my, w, h);
	}

	static int[] call(Object o, String m) throws Exception {
		return (int[]) o.getClass().getMethod(m).invoke(o);
	}

	static int[] viewportRect(App a, int worm) throws Exception {
		return (int[]) a.game.getClass().getMethod("viewportRect", int.class).invoke(a.game, worm);
	}

	/** Panel point for a framebuffer point in the centre column. */
	static int[] panelPoint(App a, double fbX, double fbY, int w, int h) throws Exception {
		// n30: the grid is drawn in its own CompactUi panel above the grid/minimap divider.
		int[] c = rect(a, "gridImageRect", w, h);
		int fbW = (Integer) get(a.vga, "width");
		int gridH = (Integer) a.game.getClass().getMethod("gridHeight").invoke(a.game);
		return new int[] {c[0] + (int) Math.floor(fbX * c[2] / fbW), c[1] + (int) Math.floor(fbY * c[3] / gridH)};
	}

	static int wrap(int x) {
		return ((x % 504) + 504) % 504;
	}

	static int ftoi(int fixed) {
		return fixed >> 16;
	}

	static void verifyFillsPanel(Path proj) throws Exception {
		for (int[] g : new int[][] {{2, 1}, {4, 4}, {8, 8}}) {
			for (int[] size : new int[][] {{1920, 1080}, {2560, 1440}, {1366, 768}}) {
				String tag = g[0] + "x" + g[1] + " @" + size[0] + "x" + size[1];
				App a = newApp(proj, g[0], g[1]);
				BufferedImage img = frame(a, size[0], size[1]);
				int[] zoom = call(a.app, "zoomImageRect");
				int[] left = rect(a, "leftPanelRect", size[0], size[1]);
				TestSupport.check(zoom != null, tag + " left world zoom drawn");
				TestSupport.check(zoom[0] == 0 && zoom[2] == left[2] && zoom[1] + zoom[3] == size[1],
						tag + " zoom canvas spans the full left panel width and reaches the bottom " + Arrays.toString(zoom)
								+ " left " + Arrays.toString(left));
				int scale = (Integer) a.app.getClass().getMethod("zoomScale").invoke(a.app);
				int[] wz = call(a.game, "lastWorldZoom");
				TestSupport.check(scale >= 3, tag + " integer zoom scale >= 3 (got " + scale + ")");
				TestSupport.check(wz[3] <= 350, tag + " visible world height " + wz[3] + " <= level height 350");
				TestSupport.check(wz[3] * scale >= zoom[3], tag + " scaled world covers the canvas height");
				TestSupport.check(wz[5] >= 0 && wz[5] + wz[3] <= 350, tag + " vertical camera clamped inside the level (camY=" + wz[5] + ")");
				// Every canvas row (top, bottom and in between) contains live terrain pixels: no letterbox bars.
				int blackRows = 0;
				for (int y = zoom[1]; y < zoom[1] + zoom[3]; y++) {
					boolean allBlack = true;
					for (int x = zoom[0]; x < zoom[0] + zoom[2] && allBlack; x++) if ((img.getRGB(x, y) & 0xFFFFFF) != 0) allBlack = false;
					if (allBlack) blackRows++;
				}
				TestSupport.check(blackRows == 0, tag + " no fully black rows in the zoom canvas (got " + blackRows + ")");
				int blackCols = 0;
				for (int x = zoom[0]; x < zoom[0] + zoom[2]; x++) {
					boolean allBlack = true;
					for (int y = zoom[1]; y < zoom[1] + zoom[3] && allBlack; y++) if ((img.getRGB(x, y) & 0xFFFFFF) != 0) allBlack = false;
					if (allBlack) blackCols++;
				}
				TestSupport.check(blackCols == 0, tag + " no fully black columns in the zoom canvas (got " + blackCols + ")");
				System.out.println("  " + tag + ": zoom=" + Arrays.toString(zoom) + " scale=" + scale + "x world=" + wz[2] + "x" + wz[3]
						+ " camY=" + wz[5]);
			}
		}
	}

	static void verifyTerrainMatchesLevel(Path proj) throws Exception {
		App a = newApp(proj, 8, 8);
		int W = 1920, H = 1080;
		frame(a, W, H);
		int[] wz = call(a.game, "lastWorldZoom");
		a.game.getClass().getMethod("renderWorldZoom", int.class, int.class, int.class, int.class, int.class)
				.invoke(a.game, wz[0], wz[1], wz[2], wz[3], 0);
		wz = call(a.game, "lastWorldZoom");
		byte[] data = (byte[]) get(a.level, "data");
		int match = 0, total = 0;
		// Compare the zoom's 8-bit index plane with the level terrain (local explosion flashes only tint the RGB output).
		Field zf = a.game.getClass().getDeclaredField("zoomVga");
		zf.setAccessible(true);
		byte[] plane = (byte[]) get(zf.get(a.game), "screen");
		for (int y = 0; y < wz[3]; y += 2) {
			for (int x = 0; x < wz[2]; x += 2) {
				int idx = data[(wz[5] + y) * 504 + wrap(wz[4] + x)] & 0xFF;
				if ((plane[y * wz[2] + x] & 0xFF) == idx) match++;
				total++;
			}
		}
		TestSupport.check(match >= total * 0.75, "world zoom pixels are the level terrain at the zoom camera (" + match + "/" + total + ")");
		System.out.println("  terrain match " + match + "/" + total + " sampled world pixels");
	}

	static void verifyMouseCentering(Path proj) throws Exception {
		App a = newApp(proj, 8, 8);
		int W = 1920, H = 1080;
		frame(a, W, H);
		int worm = 27;
		int[] vp = viewportRect(a, worm);
		Object v = list(a.game, "viewports").get(worm);
		int camX = (Integer) get(v, "x"), camY = (Integer) get(v, "y");
		// Off-centre mouse position inside worm 27's viewport.
		int fbX = vp[0] + vp[2] / 4, fbY = vp[1] + vp[3] * 3 / 4;
		int[] p = panelPoint(a, fbX + 0.5, fbY + 0.5, W, H);
		TestSupport.check(hover(a, p[0], p[1], W, H) == worm, "hovering worm 27 selects it");
		TestSupport.check((Boolean) a.app.getClass().getMethod("zoomFollowsMouse").invoke(a.app), "zoom follows the mouse inside a viewport");
		frame(a, W, H);
		int[] focus = call(a.app, "zoomFocus");
		int wantX = wrap(camX + (fbX - vp[0])), wantY = Math.max(0, Math.min(349, camY + (fbY - vp[1])));
		TestSupport.check(focus[3] == 1 && focus[2] == worm, "focus follows mouse in worm 27's viewport " + Arrays.toString(focus));
		TestSupport.check(Math.abs(wrap(focus[0] - wantX + 252) - 252) <= 1 && Math.abs(focus[1] - wantY) <= 1,
				"focus is the mouse world position (" + wantX + "," + wantY + "), got " + Arrays.toString(focus));
		int[] wz = call(a.game, "lastWorldZoom");
		int centreX = wrap(wz[4] + (wz[2] >> 1));
		TestSupport.check(Math.abs(wrap(centreX - focus[0] + 252) - 252) <= 1, "world zoom camera is centred horizontally on the focus");
		int centreY = wz[5] + (wz[3] >> 1);
		int clampedCentre = Math.max(wz[3] >> 1, Math.min(350 - (wz[3] - (wz[3] >> 1)), focus[1]));
		TestSupport.check(Math.abs(centreY - clampedCentre) <= 1, "world zoom camera is centred vertically on the focus (clamped)");

		// Moving the mouse within the same viewport moves the focus.
		int fbX2 = vp[0] + vp[2] * 3 / 4;
		int[] p2 = panelPoint(a, fbX2 + 0.5, fbY + 0.5, W, H);
		hover(a, p2[0], p2[1], W, H);
		frame(a, W, H);
		int[] focus2 = call(a.app, "zoomFocus");
		TestSupport.check(focus2[3] == 1 && wrap(focus2[0] - focus[0]) != 0, "moving the mouse inside the viewport moves the world focus "
				+ Arrays.toString(focus) + " -> " + Arrays.toString(focus2));

		// Leaving the grid (left panel) keeps the tracked worm but centres on the worm itself.
		int[] left = rect(a, "leftPanelRect", W, H);
		hover(a, left[2] / 2, H / 2, W, H);
		frame(a, W, H);
		int[] focus3 = call(a.app, "zoomFocus");
		Object w = list(a.game, "worms").get(worm);
		int wx = wrap(ftoi((Integer) get(w, "x"))), wy = ftoi((Integer) get(w, "y"));
		TestSupport.check(focus3[3] == 0 && focus3[2] == worm, "outside the grid the zoom tracks worm " + worm + " " + Arrays.toString(focus3));
		TestSupport.check(focus3[0] == wx && focus3[1] == Math.max(0, Math.min(349, wy)),
				"outside the grid the zoom centres on the tracked worm (" + wx + "," + wy + "), got " + Arrays.toString(focus3));
		System.out.println("  mouse focus " + Arrays.toString(focus) + ", moved " + Arrays.toString(focus2) + ", worm-centred " + Arrays.toString(focus3));
	}

	static void verifyWraparoundSeam(Path proj) throws Exception {
		App a = newApp(proj, 4, 4);
		a.game.getClass().getMethod("renderWorldZoom", int.class, int.class, int.class, int.class, int.class)
				.invoke(a.game, 0, 175, 300, 300, 0);
		int[] wz = call(a.game, "lastWorldZoom");
		TestSupport.check(wz[4] == wrap(-(300 >> 1)), "camera wraps across the left seam (camX=" + wz[4] + ")");
		byte[] data = (byte[]) get(a.level, "data");
		int match = 0, total = 0, leftSide = 0;
		Field zf = a.game.getClass().getDeclaredField("zoomVga");
		zf.setAccessible(true);
		byte[] plane = (byte[]) get(zf.get(a.game), "screen");
		for (int y = 0; y < 300; y += 2) {
			for (int x = 0; x < 300; x += 2) {
				int lx = wrap(wz[4] + x);
				if (lx > 252) leftSide++;
				int idx = data[(wz[5] + y) * 504 + lx] & 0xFF;
				if ((plane[y * 300 + x] & 0xFF) == idx) match++;
				total++;
			}
		}
		TestSupport.check(leftSide > 0, "view crosses the seam into the level's right edge");
		TestSupport.check(match >= total * 0.75, "terrain wraps continuously across the seam (" + match + "/" + total + ")");
		System.out.println("  seam view camX=" + wz[4] + " terrain match " + match + "/" + total);
	}

	static void verifyRandUntouched(Path proj) throws Exception {
		App a = newApp(proj, 4, 4);
		Object rand = get(a.game, "rand");
		long before = (Long) rand.getClass().getMethod("state").invoke(rand);
		frame(a, 1920, 1080);
		long after = (Long) rand.getClass().getMethod("state").invoke(rand);
		// renderInGame itself does not draw laser sights deterministically across calls; compare zoom-only rendering.
		a.game.getClass().getMethod("renderWorldZoom", int.class, int.class, int.class, int.class, int.class).invoke(a.game, 100, 100, 250, 330, 0);
		long afterZoom = (Long) rand.getClass().getMethod("state").invoke(rand);
		TestSupport.check(after == afterZoom, "world zoom rendering leaves the game RNG state unchanged");
		System.out.println("  RNG state before frame " + before + ", after zoom " + afterZoom);
	}

	static void preview(Path proj) throws Exception {
		App a = newApp(proj, 8, 8);
		int W = 1920, H = 1080;
		List<Object> ws = list(a.game, "worms");
		for (int i = 0; i < ws.size(); i++) {
			set(ws.get(i), "lives", 1 + (i * 7) % 9);
			set(ws.get(i), "kills", (i * 5) % 13);
		}
		for (int t = 0; t < 200; t++) a.game.getClass().getMethod("processFrame").invoke(a.game);
		frame(a, W, H);
		// Hover near the left edge of a viewport whose camera is close to the seam, else any viewport edge.
		int worm = 18;
		int[] vp = viewportRect(a, worm);
		int[] p = panelPoint(a, vp[0] + 3.5, vp[1] + vp[3] / 2.0, W, H);
		hover(a, p[0], p[1], W, H);
		BufferedImage img = frame(a, W, H);
		Path out = proj.getParent().getParent().resolve("preview-liero-full-level-zoom.png");
		ImageIO.write(img, "png", out.toFile());
		System.out.println("  preview " + out + " focus=" + Arrays.toString(call(a.app, "zoomFocus")) + " zoom="
				+ Arrays.toString(call(a.app, "zoomImageRect")) + " world=" + Arrays.toString(call(a.game, "lastWorldZoom")));
	}

	static void verifyFullLevelZoom(Path workspaceRoot) throws Exception {
		Path proj = workspaceRoot.resolve("projects/liero-1-third");
		compileProject(proj);
		verifyFillsPanel(proj);
		verifyTerrainMatchesLevel(proj);
		verifyMouseCentering(proj);
		verifyWraparoundSeam(proj);
		verifyRandUntouched(proj);
		preview(proj);
		System.out.println("[PASS] Liero 1\u2153 full-level world zoom: left panel renders the complete level edge to edge, mouse/worm centred, seam wrapped");
	}
}
