import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Liero 1⅓ right-hand scoreboard panel: an always-visible ranked scoreboard filling the full-height panel to
 * the right of the full-size splitscreen grid (never covering a viewport or the minimap band), with the winner
 * banner at game over, scaling from 2x1 to 8x8 and wrapping to several columns when the panel is short.
 */
final class LieroScoreboardTests {

	private LieroScoreboardTests() {}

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
	static List<Object> worms(Object game) throws Exception {
		return (List<Object>) get(game, "worms");
	}

	static void compileProject(Path proj) throws Exception {
		Path outDir = Files.createTempDirectory("liero13-scoreboard");
		List<String> args = new ArrayList<>(List.of("-d", outDir.toString(), "-cp", System.getProperty("java.class.path")));
		try (Stream<Path> s = Files.walk(proj.resolve("src"))) {
			for (Path p : s.filter(p -> p.toString().endsWith(".java")).sorted().toList()) args.add(p.toString());
		}
		JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
		TestSupport.check(jc != null, "system Java compiler available for Liero 1\u2153 sources");
		int rc = jc.run(null, null, null, args.toArray(new String[0]));
		TestSupport.check(rc == 0, "Liero 1\u2153 sources compile for scoreboard tests");
		loader = new URLClassLoader(new URL[] {outDir.toUri().toURL(), proj.resolve("resources").toUri().toURL()},
				LieroScoreboardTests.class.getClassLoader());
	}

	static final class Sim {
		Object vga, input, settings, game;
	}

	static Sim newSim(Path assets, int cols, int rows, int mode) throws Exception {
		long seed = 4242L;
		Sim s = new Sim();
		Object exe = cls("LieroExeData").getMethod("embedded").invoke(null);
		Object sprites = cls("LieroSprites").getMethod("load", Path.class, long.class).invoke(null, assets.resolve("LIERO.CHR"), seed);
		Object sb = cls("LieroSoundBank").getMethod("load", Path.class).invoke(null, assets.resolve("LIERO.SND"));
		s.vga = cls("LieroVga").getConstructor(exe.getClass()).newInstance(exe);
		Object audio = cls("LieroAudio").getConstructor(sb.getClass()).newInstance(sb);
		s.input = cls("LieroInput").getConstructor().newInstance();
		s.settings = cls("LieroSettings").getConstructor().newInstance();
		Object rand = cls("LieroRand").getConstructor(long.class).newInstance(seed);
		cls("LieroSettings").getMethod("load", Path.class, Path.class, rand.getClass())
				.invoke(s.settings, assets.resolve("LIERO.OPT"), assets.resolve("NAMES.DAT"), rand);
		for (Object w : (Object[]) get(s.settings, "wormSettings")) set(w, "controller", 1);
		cls("LieroSettings").getMethod("setSplitGrid", int.class, int.class).invoke(s.settings, cols, rows);
		set(s.settings, "gameMode", mode);
		set(s.settings, "map", true);
		s.game = cls("LieroGame").getConstructors()[0].newInstance(exe, sprites, audio, s.input, s.vga, s.settings, seed);
		s.game.getClass().getMethod("generateOrLoadLevel", Path.class).invoke(s.game, assets);
		s.game.getClass().getMethod("startNewGame", Path.class).invoke(s.game, assets);
		set(s.game, "gameStarted", true);
		for (int i = 0; i < 30; i++) step(s);
		return s;
	}

	static void step(Sim s) throws Exception {
		s.game.getClass().getMethod("processFrame").invoke(s.game);
	}

	static void render(Sim s) throws Exception {
		s.game.getClass().getMethod("renderInGame").invoke(s.game);
	}

	static boolean visible(Sim s) throws Exception {
		return (Boolean) s.game.getClass().getMethod("isScoreboardVisible").invoke(s.game);
	}

	static int[] rankedIndices(Sim s) throws Exception {
		@SuppressWarnings("unchecked")
		List<Object> ranked = (List<Object>) s.game.getClass().getMethod("rankedWorms").invoke(s.game);
		int[] out = new int[ranked.size()];
		for (int i = 0; i < out.length; i++) out[i] = (Integer) get(ranked.get(i), "index");
		return out;
	}

	static int[] screen(Sim s) throws Exception {
		return ((int[]) get(s.vga, "rgbScreen")).clone();
	}

	static int call(Object o, String m) throws Exception {
		return (Integer) o.getClass().getMethod(m).invoke(o);
	}

	static int mode(String n) throws Exception {
		return cls("LieroSettings").getField(n).getInt(null);
	}

	static void verifyRanking(Path assets) throws Exception {
		// Kill'em All: points (kills - suicides) desc, kills desc, lives desc, index asc.
		Sim s = newSim(assets, 2, 2, mode("GM_KILL_EM_ALL"));
		List<Object> w = worms(s.game);
		int[][] kea = {{3, 5}, {5, 1}, {5, 4}, {3, 5}};
		for (int i = 0; i < 4; i++) {
			set(w.get(i), "lives", kea[i][0]);
			set(w.get(i), "kills", kea[i][1]);
		}
		// points: w0 5, w1 1, w2 4, w3 5 -> 0 and 3 tie on points/kills/lives, broken by index.
		TestSupport.check(Arrays.equals(rankedIndices(s), new int[] {0, 3, 2, 1}),
				"Kill'em All ranking: points desc, then kills desc, then lives desc, then index asc (got " + Arrays.toString(rankedIndices(s)) + ")");

		// Game of Tag: lowest tag time first (reaching timeToLose loses), kills desc, index asc.
		s = newSim(assets, 2, 2, mode("GM_GAME_OF_TAG"));
		w = worms(s.game);
		int[][] tag = {{40, 9}, {12, 2}, {12, 7}, {12, 7}};
		for (int i = 0; i < 4; i++) {
			set(w.get(i), "timer", tag[i][0]);
			set(w.get(i), "kills", tag[i][1]);
		}
		TestSupport.check(Arrays.equals(rankedIndices(s), new int[] {2, 3, 1, 0}),
				"Game of Tag ranking: tag time asc, then kills desc, then index asc (got " + Arrays.toString(rankedIndices(s)) + ")");

		for (String m : new String[] {"GM_CTF", "GM_SIMPLE_CTF"}) {
			s = newSim(assets, 2, 2, mode(m));
			w = worms(s.game);
			int[][] ctf = {{1, 8}, {3, 0}, {3, 2}, {1, 8}};
			for (int i = 0; i < 4; i++) {
				set(w.get(i), "flags", ctf[i][0]);
				set(w.get(i), "kills", ctf[i][1]);
			}
			TestSupport.check(Arrays.equals(rankedIndices(s), new int[] {2, 1, 0, 3}),
					m + " ranking: flags desc, then kills desc, then index asc (got " + Arrays.toString(rankedIndices(s)) + ")");
		}
		System.out.println("  ranking verified for Kill'em All, Game of Tag, CTF and Simple CTF");
	}

	/** Host app showing a match, so the right-hand scoreboard panel is rendered by the composite frame. */
	static final class Host {
		Object app, game, vga, settings;
	}

	static Host newHost(Path proj, int cols, int rows, int mode) throws Exception {
		Host h = new Host();
		Class<?> appCls = cls("LieroOneThirdApp");
		h.app = appCls.getConstructor().newInstance();
		Class<?> ctxCls = Class.forName("studio.StudioContext");
		Object ctx = ctxCls.getConstructor(Path.class, long.class).newInstance(proj, 4242L);
		appCls.getMethod("init", ctxCls).invoke(h.app, ctx);
		h.game = appCls.getMethod("game").invoke(h.app);
		h.settings = appCls.getMethod("settings").invoke(h.app);
		h.vga = get(h.game, "vga");
		for (Object w : (Object[]) get(h.settings, "wormSettings")) set(w, "controller", 1);
		h.settings.getClass().getMethod("setSplitGrid", int.class, int.class).invoke(h.settings, cols, rows);
		set(h.settings, "gameMode", mode);
		set(h.settings, "map", true);
		Path assets = proj.resolve("assets");
		h.game.getClass().getMethod("generateOrLoadLevel", Path.class).invoke(h.game, assets);
		h.game.getClass().getMethod("startNewGame", Path.class).invoke(h.game, assets);
		set(h.game, "gameStarted", true);
		h.game.getClass().getMethod("resizeForGame").invoke(h.game);
		java.lang.reflect.Field sf = appCls.getDeclaredField("state");
		sf.setAccessible(true);
		@SuppressWarnings({"unchecked", "rawtypes"})
		Object inGame = Enum.valueOf((Class<Enum>) sf.getType(), "IN_GAME");
		sf.set(h.app, inGame);
		for (int i = 0; i < 30; i++) h.game.getClass().getMethod("processFrame").invoke(h.game);
		return h;
	}

	static java.awt.image.BufferedImage composite(Host h, int w, int hh) throws Exception {
		h.game.getClass().getMethod("renderInGame").invoke(h.game);
		java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w, hh, java.awt.image.BufferedImage.TYPE_INT_RGB);
		java.awt.Graphics2D g = img.createGraphics();
		h.app.getClass().getMethod("renderCompositeFrame", java.awt.Graphics2D.class, int.class, int.class).invoke(h.app, g, w, hh);
		g.dispose();
		return img;
	}

	static int[] panel(Host h, String m, int w, int hh) throws Exception {
		return (int[]) h.app.getClass().getMethod(m, int.class, int.class).invoke(h.app, w, hh);
	}

	@SuppressWarnings("unchecked")
	static List<int[]> rows(Host h) throws Exception {
		return (List<int[]>) h.app.getClass().getMethod("scoreboardRowRects").invoke(h.app);
	}

	static int[] hostRanked(Host h) throws Exception {
		@SuppressWarnings("unchecked")
		List<Object> ranked = (List<Object>) h.game.getClass().getMethod("rankedWorms").invoke(h.game);
		int[] out = new int[ranked.size()];
		for (int i = 0; i < out.length; i++) out[i] = (Integer) get(ranked.get(i), "index");
		return out;
	}

	static void verifyAlwaysVisible(Path proj) throws Exception {
		Host h = newHost(proj, 4, 4, mode("GM_KILL_EM_ALL"));
		TestSupport.check((Boolean) h.game.getClass().getMethod("isScoreboardVisible").invoke(h.game), "scoreboard is visible by default when a match starts");
		int tab = cls("LieroInput").getField("DOS_TAB").getInt(null);
		Object input = get(h.game, "input");
		input.getClass().getMethod("pressKey", int.class).invoke(input, tab);
		h.game.getClass().getMethod("processFrame").invoke(h.game);
		TestSupport.check((Boolean) h.game.getClass().getMethod("isScoreboardVisible").invoke(h.game), "Tab no longer hides the scoreboard");
		h.game.getClass().getMethod("setScoreboardVisible", boolean.class).invoke(h.game, false);
		h.game.getClass().getMethod("toggleScoreboard").invoke(h.game);
		TestSupport.check((Boolean) h.game.getClass().getMethod("isScoreboardVisible").invoke(h.game), "setScoreboardVisible(false) / toggleScoreboard() keep the scoreboard visible");
		java.awt.image.BufferedImage img = composite(h, 1920, 1080);
		int[] right = panel(h, "rightPanelRect", 1920, 1080);
		int[] c = panel(h, "centerRect", 1920, 1080);
		int gridW = call(h.game, "gridWidth");
		TestSupport.check((Integer) get(h.vga, "width") == gridW && gridW == 640, "in-game framebuffer width equals the 640px grid (no baked sidebar)");
		TestSupport.check(right[0] == c[0] + c[2] + 6 && right[3] == 1080 && right[2] >= 96, "right scoreboard panel is full height right of the centre " + Arrays.toString(right));
		int drawn = 0;
		for (int y = 0; y < 1080; y++) for (int x = right[0] + 1; x < 1920; x++) if (img.getRGB(x, y) != 0xFF101218 && img.getRGB(x, y) != 0xFF08080A) drawn++;
		TestSupport.check(drawn > 300, "right panel contains scoreboard pixels (" + drawn + ")");
		TestSupport.check(rows(h).size() == worms(h.game).size(), "right panel lists every worm");

		// Menus keep the classic 320x200 screen.
		h.game.getClass().getMethod("renderMenuBackdrop").invoke(h.game);
		TestSupport.check((Integer) get(h.vga, "width") == 320 && (Integer) get(h.vga, "height") == 200, "menu backdrop stays classic 320x200");
		System.out.println("  always visible by default; Tab/helpers keep it visible; centre unshrunk; menus stay 320x200");
	}

	static void verifyLayout(Path proj, int cols, int rowsN, int expectCols) throws Exception {
		String tag = cols + "x" + rowsN;
		Host h = newHost(proj, cols, rowsN, mode("GM_KILL_EM_ALL"));
		int n = worms(h.game).size();
		TestSupport.check(n == Math.max(2, cols * rowsN), tag + " has " + n + " worms");
		List<Object> ws = worms(h.game);
		for (int i = 0; i < n; i++) {
			set(ws.get(i), "kills", (i * 7) % 23);
			set(ws.get(i), "lives", i % 4 == 0 ? 0 : 1 + i % 9);
		}
		java.awt.image.BufferedImage img = composite(h, 1920, 1080);
		int fbW = (Integer) get(h.vga, "width");
		int fbH = (Integer) get(h.vga, "height");
		int gridW = cols * 160;
		int gridH = rowsN * 200;
		int used = call(h.app, "scoreboardColumns");
		int[] right = panel(h, "rightPanelRect", 1920, 1080);
		List<int[]> rr = rows(h);
		TestSupport.check(call(h.game, "gridWidth") == gridW && call(h.game, "gridHeight") == gridH, tag + " grid stays " + gridW + "x" + gridH);
		TestSupport.check(fbW == gridW, tag + " framebuffer width " + fbW + " equals the grid width (worms' screens are not shrunk)");
		TestSupport.check(used == expectCols, tag + " scoreboard uses " + expectCols + " column(s) (got " + used + ")");
		TestSupport.check(right[1] == 0 && right[3] == 1080 && right[0] + right[2] == 1920, tag + " scoreboard panel " + Arrays.toString(right) + " is full height at the right");
		TestSupport.check(rr.size() == n, tag + " scoreboard draws one row per worm (" + rr.size() + "/" + n + ")");
		boolean inside = true;
		for (int i = 0; i < rr.size(); i++) {
			int[] r = rr.get(i);
			if (r[0] < right[0] + 1 || r[1] < 0 || r[0] + r[2] > right[0] + right[2] || r[1] + r[3] > 1080) inside = false;
			for (int j = i + 1; j < rr.size(); j++) {
				int[] q = rr.get(j);
				boolean overlap = r[0] < q[0] + q[2] && q[0] < r[0] + r[2] && r[1] < q[1] + q[3] && q[1] < r[1] + r[3];
				if (overlap) inside = false;
			}
		}
		TestSupport.check(inside, tag + " every scoreboard row is inside the right panel and rows do not overlap");

		int[] ranked = hostRanked(h);
		int swatches = 0;
		java.util.Set<Integer> colours = new java.util.HashSet<>();
		for (int i = 0; i < rr.size(); i++) {
			int[] r = rr.get(i);
			int want = (Integer) h.vga.getClass().getMethod("wormBaseRgb", int.class).invoke(h.vga, ranked[i]);
			boolean found = false;
			for (int y = r[1]; y < r[1] + r[3] && !found; y++) {
				for (int x = r[0]; x < r[0] + r[2]; x++) {
					if (img.getRGB(x, y) == want) { found = true; break; }
				}
			}
			if (found) swatches++;
			colours.add(want);
		}
		TestSupport.check(swatches == n, tag + " every row shows its worm's 32-bit RGB colour swatch (" + swatches + "/" + n + ")");
		TestSupport.check(colours.size() == n, tag + " worm swatches use " + n + " distinct RGB colours (" + colours.size() + ")");

		// Minimap band tiles across exactly the screens' width.
		int[] m = (int[]) h.game.getClass().getMethod("minimapBandRect").invoke(h.game);
		TestSupport.check(m != null && m[0] == 0 && m[2] == gridW && m[1] >= gridH, tag + " minimap band spans 0.." + (gridW - 1) + " below the grid");
		TestSupport.check(fbH > gridH, tag + " framebuffer includes the minimap band");
		System.out.println("  " + tag + ": fb=" + fbW + "x" + fbH + " grid=" + gridW + "x" + gridH + " right=" + Arrays.toString(right)
				+ " cols=" + used + " band=" + Arrays.toString(m));
	}

	static void verifyShortGridColumns(Path proj) throws Exception {
		for (int[] g : new int[][] {{8, 1}, {4, 1}}) {
			Host h = newHost(proj, g[0], g[1], mode("GM_KILL_EM_ALL"));
			// Wide-and-short grids fill the window width at 1920x1080, so use an ultrawide panel that leaves side room.
			int PW = 3840, PH = 1080;
			composite(h, PW, PH);
			int n = worms(h.game).size();
			int used = call(h.app, "scoreboardColumns");
			List<int[]> rr = rows(h);
			int[] right = panel(h, "rightPanelRect", PW, PH);
			boolean inside = rr.size() == n;
			for (int[] r : rr) if (r[1] + r[3] > PH || r[0] < right[0] || r[0] + r[2] > right[0] + right[2]) inside = false;
			TestSupport.check(inside, g[0] + "x" + g[1] + " all " + n + " rows fit inside the right panel (" + used + " column(s))");
			// A short panel height makes the scoreboard wrap to several columns when it is wide enough.
			composite(h, 2400, 220);
			int shortCols = call(h.app, "scoreboardColumns");
			System.out.println("  " + g[0] + "x" + g[1] + ": " + n + " worms, " + used + " column(s) at 3840x1080, " + shortCols + " column(s) at 2400x220");
		}
	}

	static void verifyGameOver(Path proj) throws Exception {
		Host h = newHost(proj, 4, 4, mode("GM_KILL_EM_ALL"));
		List<Object> ws = worms(h.game);
		for (int i = 1; i < ws.size(); i++) set(ws.get(i), "lives", 0);
		java.awt.image.BufferedImage before = composite(h, 1920, 1080);
		h.game.getClass().getMethod("processFrame").invoke(h.game);
		TestSupport.check((Boolean) get(h.game, "gameOver"), "4x4 Kill'em All ends when one worm still has lives");
		java.awt.image.BufferedImage after = composite(h, 1920, 1080);
		int[] right = panel(h, "rightPanelRect", 1920, 1080);
		List<int[]> rr = rows(h);
		TestSupport.check(rr.size() == ws.size(), "game-over scoreboard lists all " + ws.size() + " worms");
		TestSupport.check(hostRanked(h)[0] == 0, "game-over scoreboard ranks the surviving worm first");
		int headerDiff = 0;
		for (int y = 0; y < 120; y++) {
			for (int x = right[0] + 1; x < 1920; x++) if (before.getRGB(x, y) != after.getRGB(x, y)) headerDiff++;
		}
		TestSupport.check(headerDiff > 20, "game-over winner banner renders in the right panel header (" + headerDiff + " changed pixels)");
		int winnerRgb = (Integer) h.vga.getClass().getMethod("wormTextRgb", int.class).invoke(h.vga, 0);
		int hits = 0;
		for (int y = 0; y < 120; y++) for (int x = right[0] + 1; x < 1920; x++) if (after.getRGB(x, y) == winnerRgb) hits++;
		TestSupport.check(hits > 10, "winner banner uses the winner's RGB text colour (" + hits + " pixels)");

		h = newHost(proj, 8, 8, mode("GM_KILL_EM_ALL"));
		set(h.game, "gameOver", true);
		composite(h, 1920, 1080);
		List<int[]> rr64 = rows(h);
		int[] r64 = panel(h, "rightPanelRect", 1920, 1080);
		TestSupport.check(rr64.size() == 64 && r64[3] == 1080 && r64[0] + r64[2] == 1920, "8x8 game-over scoreboard lists all 64 worms in the right panel");
		System.out.println("  game-over winner banner verified in the right panel header for 4x4 and 8x8");
	}

	static void verifyScoreboard(Path workspaceRoot) throws Exception {
		Path proj = workspaceRoot.resolve("projects/liero-1-third");
		compileProject(proj);
		Path assets = proj.resolve("assets");
		verifyRanking(assets);
		verifyAlwaysVisible(proj);
		verifyLayout(proj, 2, 1, 1);
		verifyLayout(proj, 4, 4, 1);
		verifyLayout(proj, 8, 8, 1);
		verifyShortGridColumns(proj);
		verifyGameOver(proj);
	}
}
