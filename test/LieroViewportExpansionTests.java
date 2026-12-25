import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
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
 * Liero 1⅓ viewport expansion: when a Kill'em All worm is eliminated its screen goes black and living worms
 * expand their screens as rectangles into the freed grid cells, highest-ranked worm first.
 */
final class LieroViewportExpansionTests {

	private LieroViewportExpansionTests() {}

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
	static List<Object> worms(App a) throws Exception {
		return (List<Object>) get(a.game, "worms");
	}

	static void compileProject(Path proj) throws Exception {
		Path outDir = Files.createTempDirectory("liero13-vpexpand");
		List<String> args = new ArrayList<>(List.of("-Xlint:all", "-d", outDir.toString(), "-cp", System.getProperty("java.class.path")));
		try (Stream<Path> s = Files.walk(proj.resolve("src"))) {
			for (Path p : s.filter(p -> p.toString().endsWith(".java")).sorted().toList()) args.add(p.toString());
		}
		JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
		TestSupport.check(jc != null, "system Java compiler available for Liero 1\u2153 sources");
		java.io.ByteArrayOutputStream err = new java.io.ByteArrayOutputStream();
		int rc = jc.run(null, null, err, args.toArray(new String[0]));
		TestSupport.check(rc == 0, "Liero 1\u2153 sources compile for viewport expansion tests: " + err);
		TestSupport.check(!err.toString().contains("warning"), "Liero 1\u2153 sources compile with zero warnings: " + err);
		loader = new URLClassLoader(new URL[] {outDir.toUri().toURL(), proj.resolve("resources").toUri().toURL()},
				LieroViewportExpansionTests.class.getClassLoader());
	}

	static final class App {
		Object app, game, vga, settings;
		Path proj;
		int cols, rows;
	}

	static App newApp(Path proj, int cols, int rows, int mode) throws Exception {
		App a = new App();
		a.proj = proj;
		a.cols = cols;
		a.rows = rows;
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
		restart(a);
		Field sf = appCls.getDeclaredField("state");
		sf.setAccessible(true);
		@SuppressWarnings({"unchecked", "rawtypes"})
		Object inGame = Enum.valueOf((Class<Enum>) sf.getType(), "IN_GAME");
		sf.set(a.app, inGame);
		return a;
	}

	static void restart(App a) throws Exception {
		Path assets = a.proj.resolve("assets");
		a.game.getClass().getMethod("generateOrLoadLevel", Path.class).invoke(a.game, assets);
		a.game.getClass().getMethod("startNewGame", Path.class).invoke(a.game, assets);
		set(a.game, "gameStarted", true);
		a.game.getClass().getMethod("resizeForGame").invoke(a.game);
		for (Object w : worms(a)) {
			set(w, "lives", 5);
			set(w, "kills", 0);
		}
		for (int i = 0; i < 30; i++) a.game.getClass().getMethod("processFrame").invoke(a.game);
	}

	static int mode(String n) throws Exception {
		return cls("LieroSettings").getField(n).getInt(null);
	}

	static void eliminate(App a, int... idx) throws Exception {
		List<Object> ws = worms(a);
		for (int i : idx) {
			set(ws.get(i), "lives", 0);
			set(ws.get(i), "visible", false);
		}
		a.game.getClass().getMethod("updateViewportLayout").invoke(a.game);
	}

	static void render(App a) throws Exception {
		a.game.getClass().getMethod("renderInGame").invoke(a.game);
	}

	static int[] cells(App a, int worm) throws Exception {
		return (int[]) a.game.getClass().getMethod("viewportCellRect", int.class).invoke(a.game, worm);
	}

	static int[] vp(App a, int worm) throws Exception {
		return (int[]) a.game.getClass().getMethod("viewportRect", int.class).invoke(a.game, worm);
	}

	static int owner(App a, int row, int col) throws Exception {
		return (Integer) a.game.getClass().getMethod("cellOwnerAt", int.class, int.class).invoke(a.game, row, col);
	}

	static int at(App a, int x, int y) throws Exception {
		return (Integer) a.game.getClass().getMethod("wormAtFramebufferPoint", int.class, int.class).invoke(a.game, x, y);
	}

	static int[] fb(App a) throws Exception {
		return (int[]) get(a.vga, "rgbScreen");
	}

	static int fbW(App a) throws Exception {
		return (Integer) get(a.vga, "width");
	}

	/** Counts non-black pixels in a framebuffer rectangle. */
	static int nonBlack(App a, int x, int y, int w, int h) throws Exception {
		int[] f = fb(a);
		int fw = fbW(a);
		int n = 0;
		for (int yy = y; yy < y + h; yy++) for (int xx = x; xx < x + w; xx++) if ((f[yy * fw + xx] & 0xFFFFFF) != 0) n++;
		return n;
	}

	static String cellStr(int[] c) {
		return c == null ? "null" : Arrays.toString(c);
	}

	static void verifyInitial(Path proj) throws Exception {
		App a = newApp(proj, 4, 4, mode("GM_KILL_EM_ALL"));
		render(a);
		for (int i = 0; i < 16; i++) {
			int[] c = cells(a, i);
			TestSupport.check(c != null && Arrays.equals(c, new int[] {i % 4, i / 4, i % 4, i / 4}), "worm " + i + " starts in its own cell (got " + cellStr(c) + ")");
			int[] r = vp(a, i);
			TestSupport.check(r[0] == (i % 4) * 160 + 1 && r[1] == (i / 4) * 200 + 1 && r[2] == 158 && r[3] == 198,
					"worm " + i + " starts with a 158x198 viewport (got " + Arrays.toString(r) + ")");
		}
		System.out.println("  initial 4x4 layout: every worm owns its own 158x198 cell");
	}

	static void verifyExpansionAndPriority(Path proj) throws Exception {
		// 2x2: eliminate worm 1 (top-right). Left neighbour 0 and below neighbour 3 can both claim it.
		App a = newApp(proj, 2, 2, mode("GM_KILL_EM_ALL"));
		List<Object> ws = worms(a);
		set(ws.get(0), "lives", 2);
		set(ws.get(3), "lives", 4); // worm 3 ranks higher
		eliminate(a, 1);
		TestSupport.check(cells(a, 1) == null && vp(a, 1)[2] == 0 && vp(a, 1)[3] == 0, "eliminated worm 1 has no viewport");
		TestSupport.check(Arrays.equals(cells(a, 3), new int[] {1, 0, 1, 1}), "higher-scoring worm 3 expands up into worm 1's cell (got " + cellStr(cells(a, 3)) + ")");
		TestSupport.check(Arrays.equals(cells(a, 0), new int[] {0, 0, 0, 0}), "lower-scoring worm 0 keeps its own cell (got " + cellStr(cells(a, 0)) + ")");
		int[] r3 = vp(a, 3);
		TestSupport.check(Arrays.equals(r3, new int[] {161, 1, 158, 398}), "worm 3 viewport is 1x2 = 158x398 (got " + Arrays.toString(r3) + ")");
		TestSupport.check(owner(a, 0, 1) == 3 && owner(a, 1, 1) == 3 && owner(a, 0, 0) == 0, "cell ownership after priority expansion");

		// Same layout, but worm 0 ranks higher (tie on lives broken by kills).
		restart(a);
		ws = worms(a);
		set(ws.get(0), "lives", 3);
		set(ws.get(0), "kills", 7);
		set(ws.get(3), "lives", 3);
		set(ws.get(3), "kills", 1);
		eliminate(a, 1);
		TestSupport.check(Arrays.equals(cells(a, 0), new int[] {0, 0, 1, 0}), "higher-scoring worm 0 expands right into worm 1's cell (got " + cellStr(cells(a, 0)) + ")");
		TestSupport.check(Arrays.equals(cells(a, 3), new int[] {1, 1, 1, 1}), "lower-scoring worm 3 keeps its own cell (got " + cellStr(cells(a, 3)) + ")");
		int[] r0 = vp(a, 0);
		TestSupport.check(Arrays.equals(r0, new int[] {1, 1, 318, 198}), "worm 0 viewport is 2x1 = 318x198, absorbing the interior divider (got " + Arrays.toString(r0) + ")");
		render(a);
		// Interior divider column x=159..160 between the merged cells is now part of the drawn viewport (terrain), not a black gap.
		TestSupport.check(nonBlack(a, 1, 1, 318, 198) > 318 * 198 / 2, "expanded 2x1 viewport draws terrain across both cells");
		// Outer gaps stay black: column 0 left margin and the 2px gap below row 0 / above row 1 are untouched by the merge.
		TestSupport.check(nonBlack(a, 0, 0, 1, 400) == 0, "left outer margin stays black");

		// 2x1: eliminate worm 1, worm 0 expands to the full 318x198 grid.
		App b = newApp(proj, 2, 1, mode("GM_KILL_EM_ALL"));
		eliminate(b, 1);
		TestSupport.check(Arrays.equals(vp(b, 0), new int[] {1, 1, 318, 198}), "2x1 survivor expands to 318x198 (got " + Arrays.toString(vp(b, 0)) + ")");
		System.out.println("  expansion + highest-score priority verified in 2x2 and 2x1");
	}

	static void verifyBlackCells(Path proj) throws Exception {
		App a = newApp(proj, 4, 4, mode("GM_KILL_EM_ALL"));
		for (int i = 0; i < 16; i++) eliminate(a, i);
		render(a);
		for (int r = 0; r < 4; r++) for (int c = 0; c < 4; c++) {
			TestSupport.check(owner(a, r, c) == -1, "all eliminated: cell " + r + "," + c + " unclaimed");
		}
		int nb = nonBlack(a, 0, 0, 640, 800);
		TestSupport.check(nb == 0, "all eliminated: the whole 4x4 grid renders pure black (" + nb + " non-black pixels)");
		for (int i = 0; i < 16; i++) TestSupport.check(vp(a, i)[2] == 0 && vp(a, i)[3] == 0, "eliminated worm " + i + " has no viewport");
		TestSupport.check(at(a, 80, 100) == -1, "hovering a black cell returns -1");

		// Temporary death (lives remain) keeps the screen.
		App b = newApp(proj, 4, 4, mode("GM_KILL_EM_ALL"));
		Object w5 = worms(b).get(5);
		set(w5, "visible", false);
		set(w5, "lives", 2);
		b.game.getClass().getMethod("updateViewportLayout").invoke(b.game);
		TestSupport.check(Arrays.equals(cells(b, 5), new int[] {1, 1, 1, 1}), "temporarily dead worm with lives keeps its cell");

		// Other modes never permanently eliminate worms.
		App c = newApp(proj, 4, 4, mode("GM_GAME_OF_TAG"));
		set(worms(c).get(5), "lives", 0);
		c.game.getClass().getMethod("updateViewportLayout").invoke(c.game);
		TestSupport.check(cells(c, 5) != null, "Game of Tag worms keep their screens");
		System.out.println("  eliminated cells render pure black; temporary deaths and respawning modes keep screens");
	}

	static void verifyHover(Path proj) throws Exception {
		App a = newApp(proj, 4, 4, mode("GM_KILL_EM_ALL"));
		List<Object> ws = worms(a);
		// Worm 0 is the clear leader; eliminate worms 1 and 4 (right and below worm 0) and 10.
		for (int i = 0; i < 16; i++) { set(ws.get(i), "lives", 3); set(ws.get(i), "kills", 0); }
		set(ws.get(0), "lives", 9);
		a.game.getClass().getMethod("setHoveredWormIndex", int.class).invoke(a.game, 4);
		eliminate(a, 1, 4, 10);
		int[] c0 = cells(a, 0);
		TestSupport.check(c0 != null && (c0[2] - c0[0] + 1) * (c0[3] - c0[1] + 1) >= 2, "leader worm 0 expanded into freed cells (got " + cellStr(c0) + ")");
		for (int r = c0[1]; r <= c0[3]; r++) {
			for (int c = c0[0]; c <= c0[2]; c++) {
				TestSupport.check(at(a, c * 160 + 80, r * 200 + 100) == 0, "hover over cell " + r + "," + c + " of expanded worm 0 returns 0");
				TestSupport.check(at(a, c * 160 + 159, r * 200 + 199) == 0, "hover over the divider edge of cell " + r + "," + c + " returns 0");
			}
		}
		for (int r = 0; r < 4; r++) for (int c = 0; c < 4; c++) {
			int o = owner(a, r, c);
			int got = at(a, c * 160 + 80, r * 200 + 100);
			TestSupport.check(got == o, "hover at cell " + r + "," + c + " returns owner " + o + " (got " + got + ")");
			if (o >= 0) {
				int[] oc = cells(a, o);
				TestSupport.check(c >= oc[0] && c <= oc[2] && r >= oc[1] && r <= oc[3], "owner " + o + " rectangle contains cell " + r + "," + c);
			}
		}
		int hovered = (Integer) a.game.getClass().getMethod("hoveredWormIndex").invoke(a.game);
		TestSupport.check(hovered == 0, "hovered eliminated worm 4 switches to the highest-ranked living worm 0 (got " + hovered + ")");
		System.out.println("  hover hit-testing follows expanded rectangles; eliminated hover falls back to leader; worm 0 cells " + cellStr(c0));
	}

	static void verifyLargeExpansions(Path proj) throws Exception {
		for (int[] g : new int[][] {{4, 4}, {8, 8}}) {
			String tag = g[0] + "x" + g[1];
			App a = newApp(proj, g[0], g[1], mode("GM_KILL_EM_ALL"));
			List<Object> ws = worms(a);
			int n = g[0] * g[1];
			for (int i = 0; i < n; i++) { set(ws.get(i), "lives", 2); set(ws.get(i), "kills", 0); }
			set(ws.get(0), "lives", 9);
			// Eliminate every worm except worm 0: it should take the whole grid.
			for (int i = 1; i < n; i++) eliminate(a, i);
			int[] c0 = cells(a, 0);
			TestSupport.check(Arrays.equals(c0, new int[] {0, 0, g[0] - 1, g[1] - 1}), tag + " last survivor owns the whole grid (got " + cellStr(c0) + ")");
			int[] r0 = vp(a, 0);
			TestSupport.check(r0[2] == g[0] * 160 - 2 && r0[3] == g[1] * 200 - 2, tag + " full-grid viewport size (got " + Arrays.toString(r0) + ")");
			// Spawn a local flash near the worm so flash rendering runs on the huge viewport.
			Object worm0 = ws.get(0);
			int wx = ((Integer) get(worm0, "x")) >> 16;
			int wy = ((Integer) get(worm0, "y")) >> 16;
			try {
				Method m = a.game.getClass().getDeclaredMethod("spawnLocalFlash", int.class, int.class, int.class, int.class);
				m.setAccessible(true);
				m.invoke(a.game, wx, wy, 8, 40);
			} catch (NoSuchMethodException e) {
				// Optional: flashes still spawn naturally during play.
			}
			for (int t = 0; t < 5; t++) a.game.getClass().getMethod("processFrame").invoke(a.game);
			render(a);
			int drawn = nonBlack(a, r0[0], r0[1], r0[2], r0[3]);
			TestSupport.check(drawn > r0[2] * r0[3] / 8, tag + " full-grid viewport renders terrain (" + drawn + " non-black pixels)");
			if (r0[3] > 350) {
				// Level (350px tall) is centred vertically: top bar inside the viewport is black.
				int topBar = nonBlack(a, r0[0] + 4, r0[1] + 60, r0[2] - 8, 40);
				TestSupport.check(topBar == 0, tag + " tall viewport centres the level with black bars above (" + topBar + " non-black)");
			}
			if (r0[2] > 504) {
				// Wider than the level: terrain repeats, so a column and the same column + 504 look alike on most rows.
				int[] f = fb(a);
				int fw = fbW(a);
				int same = 0, total = 0;
				int midY = r0[1] + r0[3] / 2;
				for (int y = midY - 100; y < midY + 100; y++) {
					for (int x = r0[0]; x < r0[0] + 60; x++) {
						total++;
						if (f[y * fw + x] == f[y * fw + x + 504]) same++;
					}
				}
				TestSupport.check(same > total * 0.6, tag + " wide viewport tiles the level horizontally (" + same + "/" + total + " pixels repeat after 504px)");
			}
			// HUD strip drawn inside the expanded viewport bottom-left.
			System.out.println("  " + tag + ": last survivor viewport " + Arrays.toString(r0) + " rendered " + drawn + " non-black pixels");
		}
	}

	static void verifyZoomPanel(Path proj) throws Exception {
		App a = newApp(proj, 8, 8, mode("GM_KILL_EM_ALL"));
		List<Object> ws = worms(a);
		for (int i = 0; i < 64; i++) { set(ws.get(i), "lives", 2); set(ws.get(i), "kills", i % 5); }
		set(ws.get(9), "lives", 9);
		set(ws.get(27), "lives", 8);
		set(ws.get(54), "lives", 7);
		int[] kill = {1, 8, 10, 17, 2, 3, 11, 18, 19, 26, 28, 35, 36, 45, 46, 53, 55, 62, 63, 6, 7, 14, 15, 22, 23, 30, 31, 38, 39, 47, 48};
		for (int k : kill) eliminate(a, k);
		a.game.getClass().getMethod("setHoveredWormIndex", int.class).invoke(a.game, 9);
		render(a);
		int[] r9 = vp(a, 9);
		TestSupport.check(r9 != null && (r9[2] > 158 || r9[3] > 198), "worm 9 expanded (got " + Arrays.toString(r9) + ")");
		BufferedImage img = new BufferedImage(1920, 1080, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		a.app.getClass().getMethod("renderCompositeFrame", Graphics2D.class, int.class, int.class).invoke(a.app, g, 1920, 1080);
		g.dispose();
		int[] zoom = (int[]) a.app.getClass().getMethod("zoomImageRect").invoke(a.app);
		TestSupport.check(zoom != null, "left zoom panel draws the world zoom for the expanded hovered viewport");
		// n28: the left panel is a full-level world zoom filling the whole panel below the header.
		TestSupport.check(zoom[1] > 0 && zoom[1] + zoom[3] == 1080, "world zoom fills the left panel height (zoom " + Arrays.toString(zoom) + ")");
		int[] left = (int[]) a.app.getClass().getMethod("leftPanelRect", int.class, int.class).invoke(a.app, 1920, 1080);
		TestSupport.check(zoom[0] >= left[0] && zoom[0] + zoom[2] <= left[0] + left[2] && zoom[1] >= 0 && zoom[1] + zoom[3] <= 1080,
				"zoomed expanded viewport lies inside the left panel");
		System.out.println("  1920x1080 left zoom panel aspect-fits expanded worm 9 " + Arrays.toString(r9) + " -> " + Arrays.toString(zoom));
	}

	static void verifyViewportExpansion(Path workspaceRoot) throws Exception {
		Path proj = workspaceRoot.resolve("projects/liero-1-third");
		compileProject(proj);
		verifyInitial(proj);
		verifyExpansionAndPriority(proj);
		verifyBlackCells(proj);
		verifyHover(proj);
		verifyLargeExpansions(proj);
		verifyZoomPanel(proj);
		System.out.println("[PASS] Liero 1\u2153 viewport expansion: eliminated screens go black, living worms expand by score priority");
	}
}
