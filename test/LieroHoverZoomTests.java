import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.Stream;

import javax.imageio.ImageIO;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Liero 1⅓ full-height 3-panel widescreen match layout: the splitscreen grid and its matching-width tiled
 * minimap stay full size in the centre, a live nearest-neighbour zoom of the hovered viewport fills the
 * full-height left panel, and the always-visible live scoreboard fills the full-height right panel.
 */
final class LieroHoverZoomTests {

	private LieroHoverZoomTests() {}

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
		Path outDir = Files.createTempDirectory("liero13-hoverzoom");
		List<String> args = new ArrayList<>(List.of("-d", outDir.toString(), "-cp", System.getProperty("java.class.path")));
		try (Stream<Path> s = Files.walk(proj.resolve("src"))) {
			for (Path p : s.filter(p -> p.toString().endsWith(".java")).sorted().toList()) args.add(p.toString());
		}
		JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
		TestSupport.check(jc != null, "system Java compiler available for Liero 1\u2153 sources");
		int rc = jc.run(null, null, null, args.toArray(new String[0]));
		TestSupport.check(rc == 0, "Liero 1\u2153 sources compile for hover zoom tests");
		loader = new URLClassLoader(new URL[] {outDir.toUri().toURL(), proj.resolve("resources").toUri().toURL()},
				LieroHoverZoomTests.class.getClassLoader());
	}

	static final class App {
		Object app, game, vga, settings;
	}

	static App newApp(Path proj, int cols, int rows, int mode) throws Exception {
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
		for (Object w : (Object[]) get(a.settings, "wormSettings")) set(w, "controller", 1);
		a.settings.getClass().getMethod("setSplitGrid", int.class, int.class).invoke(a.settings, cols, rows);
		set(a.settings, "gameMode", mode);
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
		for (int i = 0; i < 60; i++) a.game.getClass().getMethod("processFrame").invoke(a.game);
		return a;
	}

	static int mode(String n) throws Exception {
		return cls("LieroSettings").getField(n).getInt(null);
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

	static int hovered(App a) throws Exception {
		return (Integer) a.game.getClass().getMethod("hoveredWormIndex").invoke(a.game);
	}

	/** Panel point at the centre of a worm's viewport in the centre column. */
	static int[] viewportCentre(App a, int worm, int w, int h) throws Exception {
		int[] c = rect(a, "centerRect", w, h);
		int[] vp = (int[]) a.game.getClass().getMethod("viewportRect", int.class).invoke(a.game, worm);
		int fbW = (Integer) get(a.vga, "width"), fbH = (Integer) get(a.vga, "height");
		int mx = c[0] + (int) ((vp[0] + vp[2] / 2.0) * c[2] / fbW);
		int my = c[1] + (int) ((vp[1] + vp[3] / 2.0) * c[3] / fbH);
		return new int[] {mx, my};
	}

	static long hashRegion(BufferedImage img, int[] r) {
		long hsh = 1125899906842597L;
		for (int y = r[1]; y < r[1] + r[3]; y++) {
			for (int x = r[0]; x < r[0] + r[2]; x++) hsh = hsh * 31 + img.getRGB(x, y);
		}
		return hsh;
	}

	static void verifyCenterUnshrunk(Path proj) throws Exception {
		for (int[] g : new int[][] {{2, 1}, {4, 4}, {8, 8}}) {
			App a = newApp(proj, g[0], g[1], mode("GM_KILL_EM_ALL"));
			frame(a, 1920, 1080);
			int fbW = (Integer) get(a.vga, "width");
			int[] m = (int[]) a.game.getClass().getMethod("minimapBandRect").invoke(a.game);
			TestSupport.check(fbW == g[0] * 160, g[0] + "x" + g[1] + " centre framebuffer width is splitCols*160 = " + (g[0] * 160) + " (got " + fbW + ")");
			TestSupport.check(m != null && m[0] == 0 && m[2] == g[0] * 160, g[0] + "x" + g[1] + " tiled minimap is exactly the screens' width " + (g[0] * 160)
					+ " (got " + Arrays.toString(m) + ")");
			for (Object vp : list(a.game, "viewports")) {
				TestSupport.check((Integer) get(vp, "rectW") == 158 && (Integer) get(vp, "rectH") == 198, "viewports stay 158x198");
			}
		}
		System.out.println("  centre framebuffer and tiled minimap widths equal splitCols*160 for 2x1, 4x4 and 8x8");
	}

	static void verifyPanelLayout(Path proj) throws Exception {
		for (int[] g : new int[][] {{2, 1}, {4, 4}, {8, 8}}) {
			String tag = g[0] + "x" + g[1];
			App a = newApp(proj, g[0], g[1], mode("GM_KILL_EM_ALL"));
			frame(a, 1920, 1080);
			int[] c = rect(a, "centerRect", 1920, 1080);
			int[] l = rect(a, "leftPanelRect", 1920, 1080);
			int[] r = rect(a, "rightPanelRect", 1920, 1080);
			TestSupport.check(l[0] == 0 && l[1] == 0 && l[2] == c[0] && l[3] == 1080,
					tag + " left panel spans x 0.." + c[0] + " and the full height (got " + Arrays.toString(l) + ")");
			TestSupport.check(r[0] == c[0] + c[2] && r[1] == 0 && r[0] + r[2] == 1920 && r[3] == 1080,
					tag + " right panel spans x " + (c[0] + c[2]) + "..1920 and the full height (got " + Arrays.toString(r) + ")");
			TestSupport.check(Math.abs(c[3] - 1080) <= 1 && c[1] >= 0 && c[1] <= 1,
					tag + " centre column spans the full height (got " + Arrays.toString(c) + ")");
			TestSupport.check(l[2] >= 64 && r[2] >= 96, tag + " both side panels have room at 1920x1080");
			System.out.println("  " + tag + " @1920x1080: left=" + Arrays.toString(l) + " centre=" + Arrays.toString(c) + " right=" + Arrays.toString(r));
		}
	}

	static void verifyHover(Path proj, int cols, int rows) throws Exception {
		String tag = cols + "x" + rows;
		App a = newApp(proj, cols, rows, mode("GM_KILL_EM_ALL"));
		int W = 1920, H = 1080;
		TestSupport.check(hovered(a) == 0, tag + " hovered worm defaults to 0");
		BufferedImage first = frame(a, W, H);
		int[] zoom = (int[]) a.app.getClass().getMethod("zoomImageRect").invoke(a.app);
		TestSupport.check(zoom != null, tag + " left panel draws the zoomed viewport");
		TestSupport.check(Math.abs(zoom[2] / (double) zoom[3] - 158.0 / 198.0) < 0.02, tag + " zoom keeps the 158:198 aspect ratio " + Arrays.toString(zoom));
		int[] left = rect(a, "leftPanelRect", W, H);
		TestSupport.check(zoom[0] >= left[0] && zoom[0] + zoom[2] <= left[0] + left[2], tag + " zoomed image lies inside the left panel");
		long prev = hashRegion(first, zoom);
		Set<Long> hashes = new HashSet<>();
		hashes.add(prev);
		int[] targets = {cols + 1, cols * rows - 1, cols * (rows - 1) + 2, 3};
		for (int t : targets) {
			int[] p = viewportCentre(a, t, W, H);
			int got = hover(a, p[0], p[1], W, H);
			TestSupport.check(got == t && hovered(a) == t, tag + " hovering viewport " + t + " selects worm " + t + " (got " + got + ")");
			BufferedImage img = frame(a, W, H);
			long hsh = hashRegion(img, zoom);
			TestSupport.check(hsh != prev, tag + " left zoom image changes when hovering viewport " + t);
			hashes.add(hsh);
			prev = hsh;
			// The zoomed image is the hovered viewport: compare against a nearest-neighbour scale of that sub-region.
			int[] vp = (int[]) a.game.getClass().getMethod("viewportRect", int.class).invoke(a.game, t);
			int[] fb = (int[]) get(a.vga, "rgbScreen");
			int fbW = (Integer) get(a.vga, "width");
			int match = 0, total = 0;
			for (int y = 2; y < zoom[3] - 2; y += 3) {
				for (int x = 2; x < zoom[2] - 2; x += 3) {
					int sx = vp[0] + (int) ((x + 0.5) * vp[2] / zoom[2]);
					int sy = vp[1] + (int) ((y + 0.5) * vp[3] / zoom[3]);
					int want = fb[sy * fbW + sx];
					int gotPx = img.getRGB(zoom[0] + x, zoom[1] + y);
					// Allow neighbouring source pixels because of sampling rounding at block edges.
					boolean ok = false;
					for (int dy = -1; dy <= 1 && !ok; dy++) for (int dx = -1; dx <= 1 && !ok; dx++) {
						int qx = Math.max(vp[0], Math.min(vp[0] + vp[2] - 1, sx + dx));
						int qy = Math.max(vp[1], Math.min(vp[1] + vp[3] - 1, sy + dy));
						if (fb[qy * fbW + qx] == want && (gotPx & 0xFFFFFF) == (want & 0xFFFFFF)) ok = true;
						if ((gotPx & 0xFFFFFF) == (fb[qy * fbW + qx] & 0xFFFFFF)) ok = true;
					}
					if (ok) match++;
					total++;
				}
			}
			TestSupport.check(match >= total * 0.9, tag + " zoom shows viewport " + t + " pixels (" + match + "/" + total + " sampled pixels match)");
		}
		// Moving outside the grid (side panels, minimap band) keeps the last hovered worm.
		int last = hovered(a);
		int[] c = rect(a, "centerRect", W, H);
		TestSupport.check(hover(a, left[2] / 2, H / 2, W, H) == last, tag + " mouse over the left panel keeps worm " + last);
		int[] right = rect(a, "rightPanelRect", W, H);
		TestSupport.check(hover(a, right[0] + right[2] / 2, H / 2, W, H) == last, tag + " mouse over the right panel keeps worm " + last);
		int fbH = (Integer) get(a.vga, "height");
		int gridH = (Integer) a.game.getClass().getMethod("gridHeight").invoke(a.game);
		int myBand = c[1] + (int) ((gridH + (fbH - gridH) / 2.0) * c[3] / fbH);
		TestSupport.check(hover(a, c[0] + c[2] / 2, myBand, W, H) == last, tag + " mouse over the minimap band keeps worm " + last);
		TestSupport.check(hover(a, -5, -5, W, H) == last, tag + " mouse outside the panel keeps worm " + last);
		System.out.println("  " + tag + ": hover selection verified for viewports " + Arrays.toString(targets) + ", zoom=" + Arrays.toString(zoom));
	}

	static void verifyRightScoreboard(Path proj) throws Exception {
		App a = newApp(proj, 8, 8, mode("GM_KILL_EM_ALL"));
		Random rnd = new Random(7);
		List<Object> ws = list(a.game, "worms");
		int k = 0;
		for (Object w : ws) {
			set(w, "kills", rnd.nextInt(25));
			set(w, "lives", k++ % 5 == 0 ? 0 : 1 + rnd.nextInt(10));
		}
		set(ws.get(3), "lives", 10);
		set(ws.get(3), "kills", 21);
		int[] p = viewportCentre(a, 27, 1920, 1080);
		hover(a, p[0], p[1], 1920, 1080);
		BufferedImage img = frame(a, 1920, 1080);
		int[] right = rect(a, "rightPanelRect", 1920, 1080);
		@SuppressWarnings("unchecked")
		List<int[]> rows = (List<int[]>) a.app.getClass().getMethod("scoreboardRowRects").invoke(a.app);
		TestSupport.check(rows.size() == 64, "right panel scoreboard lists all 64 worms in 8x8 (got " + rows.size() + ")");
		@SuppressWarnings("unchecked")
		List<Object> ranked = (List<Object>) a.game.getClass().getMethod("rankedWorms").invoke(a.game);
		int swatches = 0;
		Set<Integer> colours = new HashSet<>();
		for (int i = 0; i < rows.size(); i++) {
			int[] r = rows.get(i);
			TestSupport.check(r[0] >= right[0] && r[0] + r[2] <= right[0] + right[2] && r[1] >= 0 && r[1] + r[3] <= 1080,
					"scoreboard row " + i + " " + Arrays.toString(r) + " lies inside the right panel " + Arrays.toString(right));
			int wi = (Integer) get(ranked.get(i), "index");
			int want = (Integer) a.vga.getClass().getMethod("wormBaseRgb", int.class).invoke(a.vga, wi);
			boolean found = false;
			for (int y = r[1]; y < r[1] + r[3] && !found; y++) {
				for (int x = r[0]; x < r[0] + r[2]; x++) if (img.getRGB(x, y) == want) { found = true; break; }
			}
			if (found) swatches++;
			colours.add(want);
		}
		TestSupport.check(swatches == 64, "every right-panel row shows its worm's 32-bit RGB swatch (" + swatches + "/64)");
		TestSupport.check(colours.size() == 64, "64 distinct RGB swatch colours (" + colours.size() + ")");

		// Hover outline on the hovered viewport in the centre grid.
		int[] fb = (int[]) get(a.vga, "rgbScreen");
		int fbW = (Integer) get(a.vga, "width");
		int[] vp = (int[]) a.game.getClass().getMethod("viewportRect", int.class).invoke(a.game, 27);
		TestSupport.check(fb[vp[1] * fbW + vp[0]] == 0xFFE8E8F0, "hovered viewport 27 has the highlight outline");
		int[] vp0 = (int[]) a.game.getClass().getMethod("viewportRect", int.class).invoke(a.game, 0);
		TestSupport.check(fb[vp0[1] * fbW + vp0[0]] != 0xFFE8E8F0, "non-hovered viewport 0 has no highlight outline");

		ImageIO.write(img, "png", proj.getParent().getParent().resolve("preview-liero-widescreen-panels.png").toFile());

		// Game over winner banner in the right panel header.
		for (int i = 0; i < ws.size(); i++) if (i != 3) set(ws.get(i), "lives", 0);
		a.game.getClass().getMethod("processFrame").invoke(a.game);
		TestSupport.check((Boolean) get(a.game, "gameOver"), "8x8 match ends when one worm still has lives");
		BufferedImage over = frame(a, 1920, 1080);
		int winnerRgb = (Integer) a.vga.getClass().getMethod("wormTextRgb", int.class).invoke(a.vga, 3);
		int hits = 0;
		for (int y = 0; y < 140; y++) for (int x = right[0]; x < right[0] + right[2]; x++) if (over.getRGB(x, y) == winnerRgb) hits++;
		TestSupport.check(hits > 20, "game-over winner banner renders in the right panel header in the winner's colour (" + hits + " pixels)");
		@SuppressWarnings("unchecked")
		List<int[]> rowsOver = (List<int[]>) a.app.getClass().getMethod("scoreboardRowRects").invoke(a.app);
		TestSupport.check(rowsOver.size() == 64, "game-over right panel still lists all 64 worms");
		System.out.println("  8x8 right panel: 64 rows, " + swatches + " swatches, winner banner pixels " + hits
				+ ", columns " + a.app.getClass().getMethod("scoreboardColumns").invoke(a.app));
	}

	static void verifyNarrowAndMenus(Path proj) throws Exception {
		App a = newApp(proj, 8, 8, mode("GM_KILL_EM_ALL"));
		BufferedImage img = frame(a, 400, 600);
		int[] c = rect(a, "centerRect", 400, 600);
		TestSupport.check(c[0] >= 0 && c[0] + c[2] <= 400 && c[1] >= 0 && c[1] + c[3] <= 600,
				"narrow 400x600 window keeps the centre column inside the panel " + Arrays.toString(c));
		TestSupport.check(c[2] >= 398, "narrow 400x600 window gives the centre column the full width " + Arrays.toString(c));
		int[] zoom = (int[]) a.app.getClass().getMethod("zoomImageRect").invoke(a.app);
		TestSupport.check(zoom == null, "narrow window draws no left zoom panel when there is no room");
		// The centre column still shows the grid: sample non-background pixels.
		int nonBg = 0;
		for (int y = c[1]; y < c[1] + c[3]; y += 2) for (int x = c[0]; x < c[0] + c[2]; x += 2) if ((img.getRGB(x, y) & 0xFFFFFF) != 0) nonBg++;
		TestSupport.check(nonBg > 1000, "narrow window renders the centre grid (" + nonBg + " non-black samples)");

		// Menus: classic 320x200 centred, no side panels.
		a.game.getClass().getMethod("renderMenuBackdrop").invoke(a.game);
		Field sf = a.app.getClass().getDeclaredField("state");
		sf.setAccessible(true);
		@SuppressWarnings({"unchecked", "rawtypes"})
		Object menu = Enum.valueOf((Class<Enum>) sf.getType(), "MAIN_MENU");
		sf.set(a.app, menu);
		BufferedImage m = new BufferedImage(1920, 1080, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = m.createGraphics();
		a.app.getClass().getMethod("renderCompositeFrame", Graphics2D.class, int.class, int.class).invoke(a.app, g, 1920, 1080);
		g.dispose();
		TestSupport.check((Integer) get(a.vga, "width") == 320 && (Integer) get(a.vga, "height") == 200, "menu framebuffer stays 320x200");
		int[] mc = rect(a, "centerRect", 1920, 1080);
		TestSupport.check(mc[2] == 1728 && mc[3] == 1080, "menu is centred at classic aspect (got " + Arrays.toString(mc) + ")");
		int panelBg = 0;
		for (int y = 0; y < 1080; y += 3) for (int x = 0; x < mc[0]; x += 3) if (m.getRGB(x, y) == 0xFF101218) panelBg++;
		TestSupport.check(panelBg == 0, "menus draw no side panels");
		System.out.println("  narrow 400x600 centre=" + Arrays.toString(c) + "; menus centred classic 320x200 without side panels");
	}

	static void verifyHoverZoom(Path workspaceRoot) throws Exception {
		Path proj = workspaceRoot.resolve("projects/liero-1-third");
		compileProject(proj);
		verifyCenterUnshrunk(proj);
		verifyPanelLayout(proj);
		verifyHover(proj, 4, 4);
		verifyHover(proj, 8, 8);
		verifyRightScoreboard(proj);
		verifyNarrowAndMenus(proj);
		System.out.println("[PASS] Liero 1\u2153 full-height 3-panel widescreen layout: full-size centre grid + matching minimap, left hover zoom, right live scoreboard");
	}
}
