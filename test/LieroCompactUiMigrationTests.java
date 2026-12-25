import studio.StudioContext;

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
import javax.swing.JComponent;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/** Verifies the Liero 1⅓ CompactUi match panel migration (n30), the sliding-seam viewport close / expand transition and the bordered CompactUi worm viewport panels (n31). */
final class LieroCompactUiMigrationTests {
	private LieroCompactUiMigrationTests() {}

	static ClassLoader loader;

	static Class<?> cls(String name) throws Exception {
		return Class.forName("project." + name, true, loader);
	}

	static Object get(Object o, String field) throws Exception {
		Field f = o.getClass().getField(field);
		return f.get(o);
	}

	static void set(Object o, String field, Object v) throws Exception {
		o.getClass().getField(field).set(o, v);
	}

	@SuppressWarnings("unchecked")
	static List<Object> worms(Object game) throws Exception {
		return (List<Object>) get(game, "worms");
	}

	static int mode(String n) throws Exception {
		return cls("LieroSettings").getField(n).getInt(null);
	}

	static Object call(Object o, String m, Class<?>[] sig, Object... args) throws Exception {
		return o.getClass().getMethod(m, sig).invoke(o, args);
	}

	static int[] rect(Object o, String m, int w, int h) throws Exception {
		return (int[]) call(o, m, new Class<?>[] {int.class, int.class}, w, h);
	}

	static void compileProject(Path proj) throws Exception {
		Path outDir = Files.createTempDirectory("liero13-compactui");
		List<String> args = new ArrayList<>(List.of("-d", outDir.toString(), "-cp", System.getProperty("java.class.path")));
		try (Stream<Path> s = Files.walk(proj.resolve("src"))) {
			for (Path p : s.filter(p -> p.toString().endsWith(".java")).sorted().toList()) args.add(p.toString());
		}
		JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
		TestSupport.check(jc != null, "system Java compiler available for Liero 1⅓ sources");
		int rc = jc.run(null, null, null, args.toArray(new String[0]));
		TestSupport.check(rc == 0, "Liero 1⅓ sources compile for CompactUi migration tests");
		loader = new URLClassLoader(new URL[] {outDir.toUri().toURL(), proj.resolve("resources").toUri().toURL()},
				LieroCompactUiMigrationTests.class.getClassLoader());
	}

	static final class App {
		Object app, game, vga;
	}

	static App newApp(Path proj, int cols, int rows) throws Exception {
		App a = new App();
		Class<?> appCls = cls("LieroOneThirdApp");
		a.app = appCls.getConstructor().newInstance();
		Object ctx = StudioContext.class.getConstructor(Path.class, long.class).newInstance(proj, 4242L);
		appCls.getMethod("init", StudioContext.class).invoke(a.app, ctx);
		a.game = appCls.getMethod("game").invoke(a.app);
		Object settings = appCls.getMethod("settings").invoke(a.app);
		Field vf = a.game.getClass().getDeclaredField("vga");
		vf.setAccessible(true);
		a.vga = vf.get(a.game);
		for (Object w : (Object[]) get(settings, "wormSettings")) set(w, "controller", 1);
		settings.getClass().getMethod("setSplitGrid", int.class, int.class).invoke(settings, cols, rows);
		set(settings, "gameMode", mode("GM_KILL_EM_ALL"));
		set(settings, "map", true);
		Path assets = proj.resolve("assets");
		a.game.getClass().getMethod("generateOrLoadLevel", Path.class).invoke(a.game, assets);
		a.game.getClass().getMethod("startNewGame", Path.class).invoke(a.game, assets);
		set(a.game, "gameStarted", true);
		a.game.getClass().getMethod("resizeForGame").invoke(a.game);
		for (Object w : worms(a.game)) {
			set(w, "lives", 5);
			set(w, "kills", 0);
		}
		for (int i = 0; i < 30; i++) call(a.game, "processFrame", new Class<?>[0]);
		Field sf = appCls.getDeclaredField("state");
		sf.setAccessible(true);
		@SuppressWarnings({"unchecked", "rawtypes"})
		Object inGame = Enum.valueOf((Class<Enum>) sf.getType(), "IN_GAME");
		sf.set(a.app, inGame);
		return a;
	}

	/** One live host frame: app.render (which enables the viewport transition) into a fresh image. */
	static BufferedImage liveFrame(App a, int w, int h) throws Exception {
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		a.app.getClass().getMethod("render", Graphics2D.class, int.class, int.class).invoke(a.app, g, w, h);
		g.dispose();
		return img;
	}

	static String s(int[] r) {
		return Arrays.toString(r);
	}

	static boolean inside(int[] inner, int[] outer) {
		return inner[0] >= outer[0] && inner[1] >= outer[1] && inner[0] + inner[2] <= outer[0] + outer[2]
				&& inner[1] + inner[3] <= outer[1] + outer[3];
	}

	static void verifyPanels(Path proj, int cols, int rows, int W, int H) throws Exception {
		String tag = cols + "x" + rows + " @" + W + "x" + H;
		App a = newApp(proj, cols, rows);
		BufferedImage img = liveFrame(a, W, H);
		int[] left = rect(a.app, "leftPanelRect", W, H);
		int[] centre = rect(a.app, "centerRect", W, H);
		int[] right = rect(a.app, "rightPanelRect", W, H);
		int[] grid = rect(a.app, "gridPanelRect", W, H);
		int[] map = rect(a.app, "minimapPanelRect", W, H);
		int d = cls("LieroOneThirdApp").getField("DIVIDER").getInt(null);
		TestSupport.check(d >= 4, tag + " CompactUi divider is a visible bar (" + d + "px)");
		TestSupport.check(left[2] > 64 && right[2] > 96, tag + " side panels visible " + s(left) + " " + s(right));
		TestSupport.check(left[0] + left[2] + d == centre[0], tag + " CompactUi divider separates left zoom and centre " + s(left) + " " + s(centre));
		TestSupport.check(centre[0] + centre[2] + d == right[0], tag + " CompactUi divider separates centre and right scoreboard " + s(centre) + " " + s(right));
		TestSupport.check(left[3] == H && centre[3] == H && right[3] == H, tag + " all three panels span the full height");
		TestSupport.check(inside(grid, centre) && inside(map, centre), tag + " grid and minimap panels sit inside the centre column");
		TestSupport.check(grid[1] + grid[3] + d == map[1], tag + " CompactUi divider separates grid and minimap " + s(grid) + " " + s(map));
		TestSupport.check(map[1] + map[3] == centre[1] + centre[3] && grid[1] == centre[1], tag + " grid on top, minimap at the bottom of the centre column");
		TestSupport.check(grid[3] > map[3] * 2, tag + " grid panel is the larger part of the centre column");

		JComponent tree = (JComponent) call(a.app, "matchPanelTree", new Class<?>[] {int.class, int.class}, W, H);
		TestSupport.check(tree != null && tree.getClass().getName().equals("compactui.CompactUi$SplitPane"),
				tag + " match layout is hosted by a CompactUi.SplitPane tree (got " + (tree == null ? null : tree.getClass().getName()) + ")");
		Class<?> hookCls = Class.forName("compactui.CompactUi");
		Object hook = hookCls.getMethod("layoutTransitionHook", JComponent.class).invoke(null, tree);
		TestSupport.check(hook != null, tag + " CompactUi layout transition hook installed on the match panel tree");

		// Divider pixels: the CompactUi divider colour 0x2E333C fills the strips between panels.
		int dividerRgb = 0xFF2E333C;
		int hits = 0, samples = 0;
		for (int y = 8; y < H - 8; y += 7) {
			samples += 2;
			if (img.getRGB(left[0] + left[2] + d / 2, y) == dividerRgb) hits++;
			if (img.getRGB(centre[0] + centre[2] + d / 2, y) == dividerRgb) hits++;
		}
		for (int x = centre[0] + 8; x < centre[0] + centre[2] - 8; x += 7) {
			samples++;
			if (img.getRGB(x, grid[1] + grid[3] + d / 2) == dividerRgb) hits++;
		}
		TestSupport.check(hits >= samples * 0.9, tag + " CompactUi divider strips painted between panels (" + hits + "/" + samples + ")");

		// Left zoom still fills the full left panel height below its header.
		int[] zoom = (int[]) call(a.app, "zoomImageRect", new Class<?>[0]);
		TestSupport.check(zoom != null && zoom[0] == left[0] && zoom[2] == left[2] && zoom[1] + zoom[3] == H,
				tag + " full-level left zoom fills the left CompactUi panel " + s(zoom) + " left " + s(left));
		System.out.println("  " + tag + ": left=" + s(left) + " centre=" + s(centre) + " grid=" + s(grid) + " minimap=" + s(map) + " right=" + s(right));
	}

	static int[] vp(App a, int worm) throws Exception {
		return (int[]) call(a.game, "viewportTransitionRect", new Class<?>[] {int.class}, worm);
	}

	static boolean active(App a) throws Exception {
		return (Boolean) call(a.game, "viewportTransitionActive", new Class<?>[0]);
	}

	static void eliminate(App a, int i) throws Exception {
		Object w = worms(a.game).get(i);
		set(w, "lives", 0);
		set(w, "visible", false);
		call(a.game, "updateViewportLayout", new Class<?>[0]);
	}

	static int[] logical(App a, int worm) throws Exception {
		return (int[]) call(a.game, "viewportRect", new Class<?>[] {int.class}, worm);
	}

	static void verifySlide(Path proj, int cols, int rows, int victim, int neighbour) throws Exception {
		String tag = cols + "x" + rows + " worm " + victim;
		App a = newApp(proj, cols, rows);
		int W = 1920, H = 1080;
		liveFrame(a, W, H);
		int[] victimBefore = logical(a, victim);
		int[] neighbourBefore = neighbour >= 0 ? logical(a, neighbour) : null;
		TestSupport.check(victimBefore[2] > 0 && (neighbourBefore == null || neighbourBefore[2] > 0), tag + " both viewports start visible");
		eliminate(a, victim);
		TestSupport.check(active(a), tag + " elimination starts a sliding-seam transition");
		int edge = (Integer) call(a.game, "viewportTransitionCloseEdge", new Class<?>[] {int.class}, victim);
		if (neighbour < 0) {
			for (int i = 0; i < worms(a.game).size(); i++) {
				if (i == victim) continue;
				int[] o = (int[]) call(a.game, "viewportCellRect", new Class<?>[] {int.class}, i);
				if (o != null && (o[2] - o[0] + 1) * (o[3] - o[1] + 1) > 1) { neighbour = i; break; }
			}
			TestSupport.check(neighbour >= 0, tag + " a living neighbour expanded into the freed cell");
		}
		int[] neighbourAfter = logical(a, neighbour);
		if (neighbourBefore == null) neighbourBefore = logical(a, neighbour);
		boolean horizontal = neighbourBefore[0] != neighbourAfter[0] || neighbourBefore[2] != neighbourAfter[2];
		TestSupport.check(edge >= 0 && edge <= 3, tag + " dying viewport has a close edge (got " + edge + ")");
		TestSupport.check(horizontal ? edge <= 1 : edge >= 2, tag + " close axis matches the neighbour expansion axis (edge " + edge + ")");

		int frames = cls("LieroGame").getField("VIEWPORT_TRANSITION_FRAMES").getInt(null);
		TestSupport.check(frames >= 15 && frames <= 20, "transition lasts 15-20 frames (got " + frames + ")");
		int prevVictimSpan = Integer.MAX_VALUE;
		int prevNeighbourSpan = -1;
		int steps = 0;
		int[] firstVictim = null;
		while (active(a) && steps < 40) {
			liveFrame(a, W, H);
			steps++;
			if (!active(a)) break;
			int[] v = vp(a, victim);
			int[] n = vp(a, neighbour);
			if (firstVictim == null) firstVictim = v;
			int vs = horizontal ? v[2] : v[3];
			int ns = horizontal ? n[2] : n[3];
			TestSupport.check(vs <= prevVictimSpan, tag + " dying viewport keeps shrinking (" + vs + " after " + prevVictimSpan + ")");
			TestSupport.check(ns >= prevNeighbourSpan, tag + " expanding neighbour keeps growing (" + ns + " after " + prevNeighbourSpan + ")");
			prevVictimSpan = vs;
			prevNeighbourSpan = ns;
		}
		TestSupport.check(steps >= 15 && steps <= 21, tag + " transition completes in ~15-20 frames (took " + steps + ")");
		TestSupport.check(firstVictim != null && (horizontal ? firstVictim[2] : firstVictim[3]) >= (horizontal ? victimBefore[2] : victimBefore[3]) - 1,
				tag + " first transition frame still shows the dying viewport at full size " + s(firstVictim));
		TestSupport.check(!active(a), tag + " transition finished");
		TestSupport.check(Arrays.equals(logical(a, neighbour), neighbourAfter) && logical(a, victim)[2] == 0,
				tag + " logical layout unchanged by the presentation transition");
		// Settled frame: the neighbour occupies its expanded rectangle.
		liveFrame(a, W, H);
		TestSupport.check(Arrays.equals(vp(a, neighbour), neighbourAfter), tag + " neighbour drawn at its expanded rectangle after the transition");
		System.out.println("  " + tag + ": close edge " + edge + ", " + steps + " frames, neighbour " + s(neighbourBefore) + " -> " + s(neighbourAfter));
	}

	static void verifyDirectRenderSettled(Path proj) throws Exception {
		App a = newApp(proj, 4, 4);
		eliminate(a, 5);
		call(a.game, "renderInGame", new Class<?>[0]);
		TestSupport.check(!(Boolean) call(a.game, "viewportTransitionsEnabled", new Class<?>[0]), "direct renderInGame leaves transitions disabled");
		TestSupport.check(logical(a, 5)[2] == 0, "eliminated worm has no logical viewport");
		System.out.println("  direct renderInGame stays settled; host render drives the transition");
	}

	static void verifyCompactUiHook() throws Exception {
		Class<?> ui = Class.forName("compactui.CompactUi");
		Class<?> hookCls = Class.forName("compactui.CompactUi$LayoutTransitionHook");
		JComponent panel = (JComponent) ui.getMethod("panel", Class.forName("compactui.CompactUi$Painter")).invoke(null, new Object[] {null});
		int[] calls = {0};
		Object hook = java.lang.reflect.Proxy.newProxyInstance(hookCls.getClassLoader(), new Class<?>[] {hookCls},
				(p, m, args) -> {
					if (!m.getName().equals("onTransitionFrame")) return null;
					calls[0]++;
					return ((Long) args[1]) < 3;
				});
		ui.getMethod("setLayoutTransitionHook", JComponent.class, hookCls).invoke(null, panel, hook);
		java.lang.reflect.Method run = ui.getMethod("runLayoutTransition", JComponent.class);
		TestSupport.check((Boolean) run.invoke(null, panel), "hook frame 1 asks for another frame");
		TestSupport.check((Boolean) run.invoke(null, panel), "hook frame 2 asks for another frame");
		TestSupport.check(!(Boolean) run.invoke(null, panel), "hook frame 3 finishes the transition");
		TestSupport.check(calls[0] == 3, "hook invoked once per frame (got " + calls[0] + ")");
		TestSupport.check((Long) ui.getMethod("layoutTransitionFrame", JComponent.class).invoke(null, panel) == 3L, "frame counter counts transition frames");
		java.awt.Rectangle r = (java.awt.Rectangle) ui.getMethod("interpolateBounds", java.awt.Rectangle.class, java.awt.Rectangle.class, double.class)
				.invoke(null, new java.awt.Rectangle(0, 0, 100, 50), new java.awt.Rectangle(10, 10, 200, 100), 0.5);
		TestSupport.check(r.equals(new java.awt.Rectangle(5, 5, 150, 75)), "interpolateBounds midpoint (got " + r + ")");
		System.out.println("  CompactUi layout transition hook: per-frame invocation, relayout requests, bounds interpolation");
	}


	static int px(BufferedImage img, int x, int y) {
		return img.getRGB(x, y) | 0xFF000000;
	}

	static int colour(String field) throws Exception {
		return cls("LieroOneThirdApp").getField(field).getInt(null) | 0xFF000000;
	}

	static int[] panelRect(App a, int worm) throws Exception {
		return (int[]) call(a.app, "wormViewportPanelRect", new Class<?>[] {int.class}, worm);
	}

	static boolean eliminated(App a, int worm) throws Exception {
		return (Boolean) call(a.game, "isEliminated", new Class<?>[] {cls("LieroGame$Worm")}, worms(a.game).get(worm));
	}

	/** Each living worm viewport is backed by its own bordered CompactUi.Panel; the hovered one gets the accent frame. */
	static void verifyBorderedWormPanels(Path proj, int cols, int rows) throws Exception {
		String tag = cols + "x" + rows;
		App a = newApp(proj, cols, rows);
		int W = 1920, H = 1080;
		BufferedImage img = liveFrame(a, W, H);
		int n = worms(a.game).size();
		int count = (Integer) call(a.app, "wormViewportPanelCount", new Class<?>[0]);
		TestSupport.check(count == n, tag + " one CompactUi worm viewport panel per worm (" + count + " of " + n + ")");
		int hi = colour("VIEWPORT_BORDER_HI"), lo = colour("VIEWPORT_BORDER_LO"), accent = colour("VIEWPORT_BORDER_ACCENT");
		int hovered = (Integer) call(a.game, "hoveredWormIndex", new Class<?>[0]);
		int checked = 0;
		for (int i = 0; i < n; i++) {
			Object panel = call(a.app, "wormViewportPanel", new Class<?>[] {int.class}, i);
			TestSupport.check(panel != null && panel.getClass().getName().equals("compactui.CompactUi$Panel"),
					tag + " worm " + i + " viewport is backed by a CompactUi.Panel");
			int[] pr = panelRect(a, i);
			if (eliminated(a, i)) {
				TestSupport.check(pr == null, tag + " eliminated worm " + i + " has no viewport panel");
				continue;
			}
			int[] lr = logical(a, i);
			TestSupport.check(pr != null && lr[2] > 0, tag + " living worm " + i + " viewport panel drawn");
			java.awt.Rectangle b = ((java.awt.Component) panel).getBounds();
			TestSupport.check(b.x == pr[0] && b.y == pr[1] && b.width == pr[2] && b.height == pr[3],
					tag + " worm " + i + " CompactUi panel bounds follow its viewport " + b + " vs " + s(pr));
			int mx = pr[0] + pr[2] / 2, my = pr[1] + pr[3] / 2;
			int top = px(img, mx, pr[1]), left = px(img, pr[0], my);
			int bottom = px(img, mx, pr[1] + pr[3] - 1), right = px(img, pr[0] + pr[2] - 1, my);
			if (i == hovered && n > 1) {
				TestSupport.check(top == accent && left == accent && bottom == accent && right == accent,
						tag + " hovered worm " + i + " panel has the CompactUi accent border");
			} else {
				TestSupport.check(top == hi && left == hi, tag + " worm " + i + " panel top/left CompactUi highlight border (got "
						+ Integer.toHexString(top) + ", " + Integer.toHexString(left) + ")");
				TestSupport.check(bottom == lo && right == lo, tag + " worm " + i + " panel bottom/right CompactUi shadow border");
			}
			checked++;
		}
		TestSupport.check(checked > 0, tag + " checked bordered worm viewport panels");
		System.out.println("  " + tag + ": " + checked + " worm viewports each framed as its own CompactUi panel (hovered " + hovered + " accented)");
	}

	/** During the sliding-seam wipe the shrinking dying panel and the expanding neighbour both keep their own borders. */
	static void verifyBorderedSlide(Path proj, int victim) throws Exception {
		String tag = "slide worm " + victim;
		App a = newApp(proj, 8, 4);
		int W = 1920, H = 1080;
		liveFrame(a, W, H);
		eliminate(a, victim);
		TestSupport.check(active(a), tag + " elimination starts the sliding-seam transition");
		int neighbour = -1;
		for (int i = 0; i < worms(a.game).size(); i++) {
			if (i == victim) continue;
			int[] o = (int[]) call(a.game, "viewportCellRect", new Class<?>[] {int.class}, i);
			if (o != null && (o[2] - o[0] + 1) * (o[3] - o[1] + 1) > 1) { neighbour = i; break; }
		}
		int hi = colour("VIEWPORT_BORDER_HI"), lo = colour("VIEWPORT_BORDER_LO"), accent = colour("VIEWPORT_BORDER_ACCENT");
		int framesSeen = 0;
		int prevSpan = Integer.MAX_VALUE;
		while (active(a) && framesSeen < 40) {
			BufferedImage img = liveFrame(a, W, H);
			if (!active(a)) break;
			int[] d = panelRect(a, victim);
			if (d == null || d[2] <= 2 || d[3] <= 2) continue;
			framesSeen++;
			TestSupport.check(d[2] <= prevSpan, tag + " dying panel keeps shrinking (" + d[2] + " after " + prevSpan + ")");
			prevSpan = d[2];
			int my = d[1] + d[3] / 2;
			// The dying panel's own left/right borders slide toward each other.
			int dl = px(img, d[0], my), dr = px(img, d[0] + d[2] - 1, my);
			boolean leftBorder = dl == hi || dl == lo || dl == accent;
			boolean rightBorder = dr == hi || dr == lo || dr == accent;
			// The expanding neighbour is drawn on top and may already cover part of the dying panel.
			int[] np = neighbour >= 0 ? panelRect(a, neighbour) : null;
			boolean leftCovered = np != null && d[0] >= np[0] && d[0] < np[0] + np[2];
			boolean rightCovered = np != null && d[0] + d[2] - 1 >= np[0] && d[0] + d[2] - 1 < np[0] + np[2];
			TestSupport.check(leftBorder || leftCovered, tag + " dying panel keeps its left border while shrinking (" + Integer.toHexString(dl) + ") " + s(d));
			TestSupport.check(rightBorder || rightCovered, tag + " dying panel keeps its right border while shrinking (" + Integer.toHexString(dr) + ") " + s(d));
			if (np != null) {
				int ny = np[1] + np[3] / 2;
				int nl = px(img, np[0], ny), nr = px(img, np[0] + np[2] - 1, ny);
				TestSupport.check((nl == hi || nl == accent) && (nr == lo || nr == accent),
						tag + " expanding neighbour panel keeps its own border during the wipe " + s(np));
			}
		}
		TestSupport.check(framesSeen >= 8, tag + " dying panel observed across the wipe (" + framesSeen + " frames)");
		TestSupport.check(panelRect(a, victim) == null, tag + " dying panel is gone once the wipe settles");
		System.out.println("  " + tag + ": dying panel and expanding neighbour " + neighbour + " kept their CompactUi borders over " + framesSeen + " frames");
	}

	/** Eliminated worms display 0 lives (never -1) in the scoreboard LIVES column and the left zoom header. */
	static void verifyEliminatedLivesDisplay(Path proj) throws Exception {
		App a = newApp(proj, 4, 4);
		Object w = worms(a.game).get(3);
		set(w, "lives", -1);
		String score = (String) call(a.game, "scoreboardScore", new Class<?>[] {cls("LieroGame$Worm")}, w);
		TestSupport.check(score.endsWith("L:0") && !score.contains("-1"), "left zoom header clamps eliminated lives to 0 (got " + score + ")");
		String src = Files.readString(proj.resolve("src/LieroOneThirdApp.java"));
		TestSupport.check(src.contains("Integer.toString(Math.max(0, w.lives))"), "scoreboard LIVES column clamps displayed lives to Math.max(0, worm.lives)");
		liveFrame(a, 1920, 1080);
		System.out.println("  eliminated worm lives display clamped to 0 (header " + score + ")");
	}

	static void verifyMigration(Path workspaceRoot) throws Exception {
		Path proj = workspaceRoot.resolve("projects/liero-1-third");
		compileProject(proj);
		verifyCompactUiHook();
		for (int[] g : new int[][] {{2, 1}, {4, 4}, {8, 8}}) {
			for (int[] size : new int[][] {{1920, 1080}, {1366, 768}, {2560, 1440}}) verifyPanels(proj, g[0], g[1], size[0], size[1]);
		}
		verifyDirectRenderSettled(proj);
		verifySlide(proj, 2, 1, 1, 0);
		verifySlide(proj, 2, 1, 0, 1);
		verifySlide(proj, 4, 4, 5, -1);
		verifySlide(proj, 8, 8, 27, -1);
		verifyBorderedWormPanels(proj, 8, 4);
		verifyBorderedWormPanels(proj, 4, 4);
		verifyBorderedSlide(proj, 3);
		verifyBorderedSlide(proj, 11);
		verifyEliminatedLivesDisplay(proj);
		System.out.println("[PASS] Liero 1⅓ CompactUi panel migration: CompactUi split panels/dividers and sliding-seam close/expand transition");
	}
}
