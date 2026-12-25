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
 * Liero 1⅓ docked scoreboard sidebar: an always-visible ranked scoreboard to the right of the splitscreen
 * grid (never covering a viewport or the minimap band), with the winner banner at game over, scaling from
 * 2x1 to 8x8 and wrapping to several columns on wide-and-short grids.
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
		// Kill'em All: lives desc, kills desc, index asc.
		Sim s = newSim(assets, 2, 2, mode("GM_KILL_EM_ALL"));
		List<Object> w = worms(s.game);
		int[][] kea = {{3, 5}, {5, 1}, {5, 4}, {3, 5}};
		for (int i = 0; i < 4; i++) {
			set(w.get(i), "lives", kea[i][0]);
			set(w.get(i), "kills", kea[i][1]);
		}
		TestSupport.check(Arrays.equals(rankedIndices(s), new int[] {2, 1, 0, 3}),
				"Kill'em All ranking: lives desc, then kills desc, then index asc (got " + Arrays.toString(rankedIndices(s)) + ")");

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

	static void verifyAlwaysVisible(Path assets) throws Exception {
		Sim s = newSim(assets, 4, 4, mode("GM_KILL_EM_ALL"));
		TestSupport.check(visible(s), "scoreboard sidebar is visible by default when a match starts");
		int tab = cls("LieroInput").getField("DOS_TAB").getInt(null);
		s.input.getClass().getMethod("pressKey", int.class).invoke(s.input, tab);
		step(s);
		TestSupport.check(visible(s), "Tab no longer hides the docked scoreboard");
		s.game.getClass().getMethod("setScoreboardVisible", boolean.class).invoke(s.game, false);
		s.game.getClass().getMethod("toggleScoreboard").invoke(s.game);
		TestSupport.check(visible(s), "setScoreboardVisible(false) / toggleScoreboard() keep the docked scoreboard visible");
		render(s);
		int gridW = call(s.game, "gridWidth");
		int[] p = (int[]) s.game.getClass().getMethod("scoreboardPanelRect").invoke(s.game);
		int[] rgb = screen(s);
		int fbW = (Integer) get(s.vga, "width");
		int drawn = 0;
		for (int y = 0; y < p[3]; y++) {
			for (int x = p[0] + 1; x < p[0] + p[2]; x++) if (rgb[y * fbW + x] != 0xFF000000) drawn++;
		}
		TestSupport.check(drawn > 300, "default-visible sidebar contains scoreboard pixels (" + drawn + ")");
		TestSupport.check(fbW == gridW + call(s.game, "scoreboardSidebarWidth"), "in-game framebuffer width = grid width + sidebar width");

		// Menus keep the classic 320x200 screen.
		s.game.getClass().getMethod("renderMenuBackdrop").invoke(s.game);
		TestSupport.check((Integer) get(s.vga, "width") == 320 && (Integer) get(s.vga, "height") == 200, "menu backdrop stays classic 320x200");
		System.out.println("  always visible by default; Tab/helpers keep it visible; menus stay 320x200");
	}

	static void verifyLayout(Path assets, int cols, int rows, int expectCols) throws Exception {
		String tag = cols + "x" + rows;
		Sim s = newSim(assets, cols, rows, mode("GM_KILL_EM_ALL"));
		int n = worms(s.game).size();
		TestSupport.check(n == Math.max(2, cols * rows), tag + " has " + n + " worms");
		List<Object> ws = worms(s.game);
		for (int i = 0; i < n; i++) {
			set(ws.get(i), "kills", (i * 7) % 23);
			set(ws.get(i), "lives", i % 4 == 0 ? 0 : 1 + i % 9);
		}
		render(s);
		int fbW = (Integer) get(s.vga, "width");
		int fbH = (Integer) get(s.vga, "height");
		int gridW = cols * 160;
		int gridH = rows * 200;
		int used = call(s.game, "scoreboardColumns");
		int[] p = (int[]) s.game.getClass().getMethod("scoreboardPanelRect").invoke(s.game);
		@SuppressWarnings("unchecked")
		List<int[]> rr = (List<int[]>) s.game.getClass().getMethod("scoreboardRowRects").invoke(s.game);
		TestSupport.check(call(s.game, "gridWidth") == gridW && call(s.game, "gridHeight") == gridH, tag + " grid stays " + gridW + "x" + gridH);
		TestSupport.check(used == expectCols, tag + " scoreboard uses " + expectCols + " column(s) (got " + used + ")");
		TestSupport.check(Arrays.equals(p, new int[] {gridW, 0, fbW - gridW, gridH}),
				tag + " scoreboard panel " + Arrays.toString(p) + " is the docked sidebar [" + gridW + ", 0, sidebarWidth, " + gridH + "]");
		TestSupport.check(p[0] >= gridW && p[0] + p[2] == fbW, tag + " sidebar sits to the right of the splitscreen grid");
		TestSupport.check(rr.size() == n, tag + " scoreboard draws one row per worm (" + rr.size() + "/" + n + ")");
		boolean inside = true;
		for (int i = 0; i < rr.size(); i++) {
			int[] r = rr.get(i);
			if (r[0] < p[0] + 1 || r[1] < p[1] || r[0] + r[2] > p[0] + p[2] || r[1] + r[3] > p[1] + p[3]) inside = false;
			if (r[0] < gridW) inside = false; // never overlaps a viewport
			for (int j = i + 1; j < rr.size(); j++) {
				int[] q = rr.get(j);
				boolean overlap = r[0] < q[0] + q[2] && q[0] < r[0] + r[2] && r[1] < q[1] + q[3] && q[1] < r[1] + r[3];
				if (overlap) inside = false;
			}
		}
		TestSupport.check(inside, tag + " every scoreboard row is inside the sidebar, right of every viewport, and rows do not overlap");

		// Each row shows its worm's exact 32-bit RGB swatch; all swatches are distinct.
		int[] rgb = screen(s);
		int[] ranked = rankedIndices(s);
		int swatches = 0;
		java.util.Set<Integer> colours = new java.util.HashSet<>();
		for (int i = 0; i < rr.size(); i++) {
			int[] r = rr.get(i);
			int want = (Integer) s.vga.getClass().getMethod("wormBaseRgb", int.class).invoke(s.vga, ranked[i]);
			boolean found = false;
			for (int y = r[1]; y < r[1] + r[3] && !found; y++) {
				for (int x = r[0] + 18; x < r[0] + 28; x++) {
					if (rgb[y * fbW + x] == want) { found = true; break; }
				}
			}
			if (found) swatches++;
			colours.add(want);
		}
		TestSupport.check(swatches == n, tag + " every row shows its worm's 32-bit RGB colour swatch (" + swatches + "/" + n + ")");
		TestSupport.check(colours.size() == n, tag + " worm swatches use " + n + " distinct RGB colours (" + colours.size() + ")");

		// Minimap band tiles across the full framebuffer width, including under the sidebar.
		int[] m = (int[]) s.game.getClass().getMethod("minimapBandRect").invoke(s.game);
		TestSupport.check(m != null && m[0] == 0 && m[2] == fbW && m[1] >= gridH, tag + " minimap band spans 0.." + (fbW - 1) + " below the grid and sidebar");
		TestSupport.check(p[1] + p[3] <= m[1], tag + " sidebar does not overlap the minimap band");
		int rightTerrain = 0;
		for (int y = m[1] + 2; y < m[1] + m[3] - 2; y++) {
			for (int x = gridW; x < fbW; x++) if (rgb[y * fbW + x] != 0xFF000000) rightTerrain++;
		}
		TestSupport.check(rightTerrain > (fbW - gridW) * (m[3] - 4) / 2, tag + " minimap continues under the right sidebar (" + rightTerrain + " non-black pixels)");
		TestSupport.check(fbH > gridH, tag + " framebuffer includes the minimap band");
		System.out.println("  " + tag + ": fb=" + fbW + "x" + fbH + " grid=" + gridW + "x" + gridH + " sidebar=" + p[2]
				+ " cols=" + used + " panel=" + Arrays.toString(p) + " band=" + Arrays.toString(m));
	}

	static void verifyShortGridColumns(Path assets) throws Exception {
		for (int[] g : new int[][] {{8, 1}, {4, 1}}) {
			Sim s = newSim(assets, g[0], g[1], mode("GM_KILL_EM_ALL"));
			render(s);
			int n = worms(s.game).size();
			int used = call(s.game, "scoreboardColumns");
			@SuppressWarnings("unchecked")
			List<int[]> rr = (List<int[]>) s.game.getClass().getMethod("scoreboardRowRects").invoke(s.game);
			int[] p = (int[]) s.game.getClass().getMethod("scoreboardPanelRect").invoke(s.game);
			boolean inside = rr.size() == n;
			for (int[] r : rr) if (r[1] + r[3] > p[1] + p[3] || r[0] < p[0] || r[0] + r[2] > p[0] + p[2]) inside = false;
			TestSupport.check(inside, g[0] + "x" + g[1] + " all " + n + " rows fit inside the sidebar height (" + used + " column(s))");
			// The same column rule wraps to several columns when the height cannot hold every worm in one column.
			Method choose = s.game.getClass().getDeclaredMethod("chooseScoreboardColumns", int.class, int.class);
			choose.setAccessible(true);
			int c64 = (Integer) choose.invoke(s.game, 64, 200);
			int c32 = (Integer) choose.invoke(s.game, 32, 200);
			TestSupport.check(c64 >= 2 && c64 <= 4 && c32 >= 2, g[0] + "x" + g[1] + " wide-and-short sidebar wraps to multiple columns when needed (64 worms -> "
					+ c64 + ", 32 worms -> " + c32 + ")");
			System.out.println("  " + g[0] + "x" + g[1] + ": " + n + " worms, " + used + " column(s), sidebar " + p[2] + "px; hypothetical 64 worms at height 200 -> " + c64 + " columns");
		}
	}

	static void verifyGameOver(Path assets) throws Exception {
		Sim s = newSim(assets, 4, 4, mode("GM_KILL_EM_ALL"));
		List<Object> ws = worms(s.game);
		for (int i = 1; i < ws.size(); i++) set(ws.get(i), "lives", 0);
		render(s);
		int[] before = screen(s);
		step(s);
		TestSupport.check((Boolean) get(s.game, "gameOver"), "4x4 Kill'em All ends when one worm still has lives");
		TestSupport.check(visible(s), "game over keeps the scoreboard sidebar visible");
		render(s);
		int[] after = screen(s);
		int[] p = (int[]) s.game.getClass().getMethod("scoreboardPanelRect").invoke(s.game);
		@SuppressWarnings("unchecked")
		List<int[]> rr = (List<int[]>) s.game.getClass().getMethod("scoreboardRowRects").invoke(s.game);
		TestSupport.check(rr.size() == ws.size(), "game-over scoreboard lists all " + ws.size() + " worms");
		TestSupport.check(rankedIndices(s)[0] == 0, "game-over scoreboard ranks the surviving worm first");
		int fbW = (Integer) get(s.vga, "width");
		int headerDiff = 0;
		for (int y = 12; y < 26; y++) {
			for (int x = p[0] + 1; x < p[0] + p[2]; x++) if (before[y * fbW + x] != after[y * fbW + x]) headerDiff++;
		}
		TestSupport.check(headerDiff > 20, "game-over winner banner renders in the sidebar header (" + headerDiff + " changed pixels)");
		int winnerRgb = (Integer) s.vga.getClass().getMethod("wormTextRgb", int.class).invoke(s.vga, 0);
		int hits = 0;
		for (int y = 12; y < 26; y++) for (int x = p[0] + 1; x < p[0] + p[2]; x++) if (after[y * fbW + x] == winnerRgb) hits++;
		TestSupport.check(hits > 10, "winner banner uses the winner's RGB text colour (" + hits + " pixels)");

		s = newSim(assets, 8, 8, mode("GM_KILL_EM_ALL"));
		set(s.game, "gameOver", true);
		render(s);
		@SuppressWarnings("unchecked")
		List<int[]> rr64 = (List<int[]>) s.game.getClass().getMethod("scoreboardRowRects").invoke(s.game);
		int[] p64 = (int[]) s.game.getClass().getMethod("scoreboardPanelRect").invoke(s.game);
		TestSupport.check(rr64.size() == 64 && p64[0] == 1280 && p64[1] == 0 && p64[3] == 1600, "8x8 game-over scoreboard lists all 64 worms in the right sidebar");
		System.out.println("  game-over winner banner verified in the sidebar header for 4x4 and 8x8");
	}

	static void verifyScoreboard(Path workspaceRoot) throws Exception {
		Path proj = workspaceRoot.resolve("projects/liero-1-third");
		compileProject(proj);
		Path assets = proj.resolve("assets");
		verifyRanking(assets);
		verifyAlwaysVisible(assets);
		verifyLayout(assets, 2, 1, 1);
		verifyLayout(assets, 4, 4, 1);
		verifyLayout(assets, 8, 8, 1);
		verifyShortGridColumns(assets);
		verifyGameOver(assets);
	}
}
