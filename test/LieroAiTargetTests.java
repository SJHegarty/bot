import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Regression: Liero 1\u2153 CPU worms must not target eliminated worms. In Kill'em All an eliminated worm
 * (lives &lt;= 0, left invisible where it died) used to stay a candidate in {@code processLieroAI}'s nearest-worm
 * target search, so surviving CPU worms locked onto nearby corpses and 1-life 8x4 matches stalled with many
 * worms still alive. Target selection now skips eliminated worms ({@code w != this && !game.isEliminated(w)}).
 *
 * The Liero 1\u2153 sources live under projects/ and are compiled by the Studio at runtime, so this test
 * compiles them into a temporary directory and drives LieroGame through reflection.
 */
final class LieroAiTargetTests {

	private LieroAiTargetTests() {}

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

	static int fx(Object worm, String field) throws Exception {
		return ((Integer) get(worm, field)) >> 16;
	}

	@SuppressWarnings("unchecked")
	static List<Object> worms(Object game) throws Exception {
		return (List<Object>) get(game, "worms");
	}

	static void compileProject(Path proj) throws Exception {
		Path outDir = Files.createTempDirectory("liero13-ai-target");
		List<String> args = new ArrayList<>(List.of("-Xlint:all", "-d", outDir.toString(), "-cp", System.getProperty("java.class.path")));
		try (Stream<Path> s = Files.walk(proj.resolve("src"))) {
			for (Path p : s.filter(p -> p.toString().endsWith(".java")).sorted().toList()) args.add(p.toString());
		}
		JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
		TestSupport.check(jc != null, "system Java compiler available for Liero 1\u2153 sources");
		java.io.ByteArrayOutputStream err = new java.io.ByteArrayOutputStream();
		int rc = jc.run(null, null, err, args.toArray(new String[0]));
		TestSupport.check(rc == 0, "Liero 1\u2153 sources compile for AI target tests: " + err);
		TestSupport.check(!err.toString().contains("warning"), "Liero 1\u2153 sources compile with zero warnings: " + err);
		loader = new URLClassLoader(new URL[] {outDir.toUri().toURL(), proj.resolve("resources").toUri().toURL()},
				LieroAiTargetTests.class.getClassLoader());
	}

	/** Starts a Kill'em All match on a cols x rows grid with every worm CPU-controlled. */
	static Object newCpuGame(Path proj, int cols, int rows, long seed) throws Exception {
		Class<?> appCls = cls("LieroOneThirdApp");
		Object app = appCls.getConstructor().newInstance();
		Class<?> ctxCls = Class.forName("studio.StudioContext");
		Object ctx = ctxCls.getConstructor(Path.class, long.class).newInstance(proj, seed);
		appCls.getMethod("init", ctxCls).invoke(app, ctx);
		Object game = appCls.getMethod("game").invoke(app);
		Object settings = appCls.getMethod("settings").invoke(app);
		for (Object w : (Object[]) get(settings, "wormSettings")) set(w, "controller", 1);
		settings.getClass().getMethod("setSplitGrid", int.class, int.class).invoke(settings, cols, rows);
		set(settings, "gameMode", cls("LieroSettings").getField("GM_KILL_EM_ALL").getInt(null));
		Path assets = proj.resolve("assets");
		game.getClass().getMethod("generateOrLoadLevel", Path.class).invoke(game, assets);
		game.getClass().getMethod("startNewGame", Path.class).invoke(game, assets);
		set(game, "gameStarted", true);
		game.getClass().getMethod("resizeForGame").invoke(game);
		return game;
	}

	static void frame(Object game) throws Exception {
		game.getClass().getMethod("processFrame").invoke(game);
	}

	static boolean eliminated(Object game, Object w) throws Exception {
		return (Boolean) game.getClass().getMethod("isEliminated", w.getClass()).invoke(game, w);
	}

	static void place(Object w, int x, int y) throws Exception {
		set(w, "x", x << 16);
		set(w, "y", y << 16);
		set(w, "velX", 0);
		set(w, "velY", 0);
	}

	/** Liero aim convention: 0 = straight down, 64 = straight up, 32 = left, 96 = right. */
	static int aimToward(int dx, int dy) {
		return ((int) Math.round(Math.atan2(-dx, dy) * 64.0 / Math.PI)) & 127;
	}

	static int angleDiff(int a, int b) {
		int d = Math.abs(a - b) & 127;
		return Math.min(d, 128 - d);
	}

	/**
	 * A 4x1 Kill'em All match: worm 1 is eliminated right next to CPU worm 0, while living CPU worms 2 and 3 are
	 * farther away on the opposite side. Worm 0 must aim at the nearest living worm, not at the corpse.
	 */
	static void verifyEliminatedWormIsNotTargeted(Path proj) throws Exception {
		for (long seed : new long[] {1337L, 26L}) {
			Object game = newCpuGame(proj, 4, 1, seed);
			for (int t = 0; t < 200; t++) frame(game);
			List<Object> ws = worms(game);
			TestSupport.check(ws.size() == 4, "4x1 grid starts 4 worms (got " + ws.size() + ")");
			Object cpu = ws.get(0), corpse = ws.get(1), live = ws.get(2), other = ws.get(3);
			int cx = 250, cy = 150;
			int[][] spots = {{cx, cy}, {cx - 25, cy}, {cx + 90, cy}, {cx + 130, cy}};
			Object[] all = {cpu, corpse, live, other};
			for (int i = 0; i < 4; i++) {
				place(all[i], spots[i][0], spots[i][1]);
				set(all[i], "health", 100);
				set(all[i], "visible", true);
				set(all[i], "lives", 3);
			}
			set(corpse, "lives", 0);
			set(corpse, "visible", false);
			TestSupport.check(eliminated(game, corpse), "worm 1 with lives 0 is eliminated in Kill'em All");
			TestSupport.check(!eliminated(game, cpu) && !eliminated(game, live), "worms 0 and 2 are still living");

			int towardLive = 0, towardCorpse = 0, samples = 0;
			StringBuilder seen = new StringBuilder();
			for (int t = 0; t < 240; t++) {
				// Hold everyone in place so the corpse stays the nearest worm and the living worms stay opposite.
				for (int i = 0; i < 4; i++) place(all[i], spots[i][0], spots[i][1]);
				set(corpse, "lives", 0);
				set(corpse, "visible", false);
				frame(game);
				if (t >= 120) {
					samples++;
					int aim = fx(cpu, "aimingAngle");
					int dLive = angleDiff(aim, aimToward(spots[2][0] - cx, 0));
					int dCorpse = angleDiff(aim, aimToward(spots[1][0] - cx, 0));
					if (dLive <= 12) towardLive++;
					if (dCorpse <= 12) towardCorpse++;
					if (t % 30 == 0) seen.append(aim).append(' ');
				}
			}
			System.out.println("  seed " + seed + ": CPU aim toward living worm " + towardLive + "/" + samples
					+ ", toward eliminated worm " + towardCorpse + "/" + samples + ", aim samples " + seen.toString().trim());
			TestSupport.check(towardCorpse == 0, "CPU worm ignores the nearby eliminated worm (seed " + seed + "): "
					+ towardCorpse + "/" + samples + " late ticks aimed at the corpse");
			TestSupport.check(towardLive * 10 >= samples * 8, "CPU worm targets the remaining living worm instead (seed " + seed + "): "
					+ towardLive + "/" + samples + " late ticks aimed at it, aim " + seen.toString().trim());
		}
	}

	/** An 8x4 (32 worm) 1-life Kill'em All match must play down to at most one living worm instead of stalling. */
	static void verifyOneLifeMatchFinishes(Path proj) throws Exception {
		for (long seed : new long[] {26L, 7L}) {
			Object game = newCpuGame(proj, 8, 4, seed);
			List<Object> ws = worms(game);
			TestSupport.check(ws.size() == 32, "8x4 grid starts 32 worms (got " + ws.size() + ")");
			for (Object w : ws) set(w, "lives", 1);
			Method over = game.getClass().getMethod("isGameOver");
			int limit = 70 * 240; // 4 minutes of 70 Hz ticks
			int t = 0;
			int living = 32;
			while (t < limit) {
				frame(game);
				t++;
				if (t % 70 == 0) {
					living = 0;
					for (Object w : ws) if (!eliminated(game, w)) living++;
					if (living <= 1 || (Boolean) over.invoke(game)) break;
				}
			}
			living = 0;
			for (Object w : ws) if (!eliminated(game, w)) living++;
			System.out.println("  seed " + seed + ": 8x4 1-life match ended after " + t + " ticks ("
					+ String.format("%.1f", t / 70.0) + " s) with " + living + " living worm(s), gameOver=" + over.invoke(game));
			TestSupport.check(living <= 1, "8x4 1-life Kill'em All match (seed " + seed + ") progresses to <= 1 living worm: "
					+ living + " alive after " + t + " ticks");
		}
	}

	static void verifyAiTargeting(Path workspaceRoot) throws Exception {
		Path proj = workspaceRoot.resolve("projects").resolve("liero-1-third");
		compileProject(proj);
		verifyEliminatedWormIsNotTargeted(proj);
		verifyOneLifeMatchFinishes(proj);
		System.out.println("LieroAiTargetTests passed");
	}

	public static void main(String[] args) throws Exception {
		verifyAiTargeting(Path.of(args.length > 0 ? args[0] : ".").toAbsolutePath().normalize());
	}
}
