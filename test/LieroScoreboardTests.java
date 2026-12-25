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
 * Liero 1⅓ live multi-column scoreboard: Tab toggles a translucent ranked scoreboard over the splitscreen
 * grid, game over shows the same scoreboard with the winner banner, and the layout scales from 2x1 to 8x8.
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

	static byte[] screen(Sim s) throws Exception {
		return ((byte[]) get(s.vga, "screen")).clone();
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

	static void verifyTabToggle(Path assets) throws Exception {
		Sim s = newSim(assets, 4, 4, mode("GM_KILL_EM_ALL"));
		int tab = cls("LieroInput").getField("DOS_TAB").getInt(null);
		Method press = s.input.getClass().getMethod("pressKey", int.class);
		Method release = s.input.getClass().getMethod("releaseKey", int.class);
		int gridH = 4 * 200;
		TestSupport.check(!visible(s), "live scoreboard starts hidden");
		render(s);
		byte[] hidden = screen(s);
		int w = (Integer) get(s.vga, "width");

		press.invoke(s.input, tab);
		step(s);
		release.invoke(s.input, tab);
		TestSupport.check(visible(s), "Tab shows the live scoreboard");

		// Pixel comparison without advancing the simulation, so only the scoreboard itself differs.
		s.game.getClass().getMethod("setScoreboardVisible", boolean.class).invoke(s.game, false);
		render(s);
		hidden = screen(s);
		s.game.getClass().getMethod("setScoreboardVisible", boolean.class).invoke(s.game, true);
		render(s);
		byte[] shown = screen(s);
		int gridDiff = 0, bandDiff = 0;
		for (int y = 0; y < shown.length / w; y++) {
			for (int x = 0; x < w; x++) {
				if (shown[y * w + x] != hidden[y * w + x]) {
					if (y < gridH) gridDiff++; else bandDiff++;
				}
			}
		}
		TestSupport.check(gridDiff > 500, "showing the scoreboard changes pixels inside the splitscreen grid (" + gridDiff + ")");
		TestSupport.check(bandDiff == 0, "scoreboard never touches the bottom minimap band (" + bandDiff + " changed pixels)");

		// Holding Tab does not flicker: one toggle per press.
		press.invoke(s.input, tab);
		step(s);
		TestSupport.check(!visible(s), "second Tab press hides the live scoreboard");
		step(s);
		TestSupport.check(!visible(s), "holding Tab does not toggle again");
		release.invoke(s.input, tab);

		s.game.getClass().getMethod("toggleScoreboard").invoke(s.game);
		TestSupport.check(visible(s), "toggleScoreboard() shows the scoreboard");
		s.game.getClass().getMethod("toggleScoreboard").invoke(s.game);
		TestSupport.check(!visible(s), "toggleScoreboard() hides the scoreboard");
		s.game.getClass().getMethod("setScoreboardVisible", boolean.class).invoke(s.game, true);
		TestSupport.check(visible(s), "setScoreboardVisible(true) shows the scoreboard");
		s.game.getClass().getMethod("setScoreboardVisible", boolean.class).invoke(s.game, false);
		TestSupport.check(!visible(s), "setScoreboardVisible(false) hides the scoreboard");
		System.out.println("  Tab / toggleScoreboard: grid pixels changed " + gridDiff + ", minimap band changed " + bandDiff);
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
		s.game.getClass().getMethod("setScoreboardVisible", boolean.class).invoke(s.game, true);
		render(s);
		int fbW = (Integer) get(s.vga, "width");
		int gridH = rows * 200;
		int used = (Integer) s.game.getClass().getMethod("scoreboardColumns").invoke(s.game);
		int[] p = (int[]) s.game.getClass().getMethod("scoreboardPanelRect").invoke(s.game);
		@SuppressWarnings("unchecked")
		List<int[]> rr = (List<int[]>) s.game.getClass().getMethod("scoreboardRowRects").invoke(s.game);
		TestSupport.check(used == expectCols, tag + " scoreboard uses " + expectCols + " column(s) (got " + used + ")");
		TestSupport.check(p != null && p[0] >= 0 && p[1] >= 0 && p[0] + p[2] <= fbW && p[1] + p[3] <= gridH,
				tag + " scoreboard panel " + Arrays.toString(p) + " lies inside the " + fbW + "x" + gridH + " grid");
		TestSupport.check(Math.abs((p[0] + p[2] / 2) - fbW / 2) <= 1 && Math.abs((p[1] + p[3] / 2) - gridH / 2) <= 1,
				tag + " scoreboard panel is centred on the grid");
		TestSupport.check(rr.size() == n, tag + " scoreboard draws one row per worm (" + rr.size() + "/" + n + ")");
		boolean inside = true;
		for (int i = 0; i < rr.size(); i++) {
			int[] r = rr.get(i);
			if (r[0] < p[0] || r[1] < p[1] || r[0] + r[2] > p[0] + p[2] || r[1] + r[3] > p[1] + p[3]) inside = false;
			for (int j = i + 1; j < rr.size(); j++) {
				int[] q = rr.get(j);
				boolean overlap = r[0] < q[0] + q[2] && q[0] < r[0] + r[2] && r[1] < q[1] + q[3] && q[1] < r[1] + r[3];
				if (overlap) inside = false;
			}
		}
		TestSupport.check(inside, tag + " every scoreboard row is inside the panel and rows do not overlap");

		// Each row shows its worm's colour swatch.
		byte[] scr = screen(s);
		int[] ranked = rankedIndices(s);
		int swatches = 0;
		for (int i = 0; i < rr.size(); i++) {
			int[] r = rr.get(i);
			int want = (Integer) cls("LieroSettings").getMethod("wormColourBase", int.class).invoke(null, ranked[i]);
			boolean found = false;
			for (int y = r[1]; y < r[1] + r[3] && !found; y++) {
				for (int x = r[0] + 18; x < r[0] + 28; x++) {
					if ((scr[y * fbW + x] & 0xFF) == want) { found = true; break; }
				}
			}
			if (found) swatches++;
		}
		TestSupport.check(swatches == n, tag + " every row shows its worm colour swatch (" + swatches + "/" + n + ")");

		// Panel border is the light frame colour.
		int border = 0;
		for (int x = p[0]; x < p[0] + p[2]; x++) if ((scr[p[1] * fbW + x] & 0xFF) == 7) border++;
		TestSupport.check(border == p[2], tag + " scoreboard panel has a 1px light top border (" + border + "/" + p[2] + ")");
		System.out.println("  " + tag + " scoreboard: " + n + " worms, " + used + " column(s), panel " + Arrays.toString(p));
	}

	static void verifyGameOver(Path assets) throws Exception {
		Sim s = newSim(assets, 4, 4, mode("GM_KILL_EM_ALL"));
		List<Object> ws = worms(s.game);
		for (int i = 1; i < ws.size(); i++) set(ws.get(i), "lives", 0);
		step(s);
		TestSupport.check((Boolean) get(s.game, "gameOver"), "4x4 Kill'em All ends when one worm still has lives");
		TestSupport.check(visible(s), "game over shows the scoreboard without pressing Tab");
		render(s);
		int[] p = (int[]) s.game.getClass().getMethod("scoreboardPanelRect").invoke(s.game);
		@SuppressWarnings("unchecked")
		List<int[]> rr = (List<int[]>) s.game.getClass().getMethod("scoreboardRowRects").invoke(s.game);
		TestSupport.check(p != null && rr.size() == ws.size(), "game-over scoreboard lists all " + ws.size() + " worms");
		TestSupport.check(rankedIndices(s)[0] == 0, "game-over scoreboard ranks the surviving worm first");
		int w = (Integer) get(s.vga, "width");
		byte[] scr = screen(s);
		int border = 0;
		for (int x = p[0]; x < p[0] + p[2]; x++) if ((scr[p[1] * w + x] & 0xFF) == 7) border++;
		TestSupport.check(border == p[2], "game-over scoreboard panel is drawn with its light border");

		// 8x8 game over also lists all 64 worms.
		s = newSim(assets, 8, 8, mode("GM_KILL_EM_ALL"));
		set(s.game, "gameOver", true);
		render(s);
		@SuppressWarnings("unchecked")
		List<int[]> rr64 = (List<int[]>) s.game.getClass().getMethod("scoreboardRowRects").invoke(s.game);
		int[] p64 = (int[]) s.game.getClass().getMethod("scoreboardPanelRect").invoke(s.game);
		TestSupport.check(rr64.size() == 64 && p64[1] + p64[3] <= 1600, "8x8 game-over scoreboard lists all 64 worms inside the grid");
		System.out.println("  game-over scoreboard verified for 4x4 and 8x8");
	}

	static void verifyScoreboard(Path workspaceRoot) throws Exception {
		Path proj = workspaceRoot.resolve("projects/liero-1-third");
		compileProject(proj);
		Path assets = proj.resolve("assets");
		verifyRanking(assets);
		verifyTabToggle(assets);
		verifyLayout(assets, 2, 1, 1);
		verifyLayout(assets, 4, 4, 1);
		verifyLayout(assets, 8, 8, 4);
		verifyGameOver(assets);
	}
}
