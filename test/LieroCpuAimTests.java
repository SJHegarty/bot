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
 * Regression: the Liero 1\u2153 CPU worm must aim at its target in every direction. Straight down is angle 0,
 * which is the same direction as 128; before the fix a target slightly right of straight down rounded to a tiny
 * negative angle that wrapped to 0, so a right-facing CPU pressed LEFT while walking RIGHT and held UP,
 * locking its aim straight up (64) for most of the match.
 *
 * The Liero 1\u2153 sources live under projects/ and are compiled by the Studio at runtime, so this test
 * compiles them into a temporary directory and drives LieroGame through reflection.
 */
final class LieroCpuAimTests {

	private LieroCpuAimTests() {}

	static URLClassLoader loader;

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

	static int fx(Object worm, String field) throws Exception {
		return ((Integer) get(worm, field)) >> 16;
	}

	@SuppressWarnings("unchecked")
	static List<Object> worms(Object game) throws Exception {
		return (List<Object>) get(game, "worms");
	}

	static Object newGame(Path assets, long seed) throws Exception {
		Object exe = cls("LieroExeData").getMethod("embedded").invoke(null);
		Object sprites = cls("LieroSprites").getMethod("load", Path.class, long.class).invoke(null, assets.resolve("LIERO.CHR"), seed);
		Object sb = cls("LieroSoundBank").getMethod("load", Path.class).invoke(null, assets.resolve("LIERO.SND"));
		Object vga = cls("LieroVga").getConstructor(exe.getClass()).newInstance(exe);
		Object audio = cls("LieroAudio").getConstructor(sb.getClass()).newInstance(sb);
		Object input = cls("LieroInput").getConstructor().newInstance();
		Object settings = cls("LieroSettings").getConstructor().newInstance();
		Object rand = cls("LieroRand").getConstructor(long.class).newInstance(seed);
		cls("LieroSettings").getMethod("load", Path.class, Path.class, rand.getClass())
				.invoke(settings, assets.resolve("LIERO.OPT"), assets.resolve("NAMES.DAT"), rand);
		Object[] ws = (Object[]) get(settings, "wormSettings");
		set(ws[0], "controller", 0);
		set(ws[1], "controller", 1);
		Object game = cls("LieroGame").getConstructors()[0].newInstance(exe, sprites, audio, input, vga, settings, seed);
		game.getClass().getMethod("generateOrLoadLevel", Path.class).invoke(game, assets);
		game.getClass().getMethod("startNewGame", Path.class).invoke(game, assets);
		set(game, "gameStarted", true);
		return game;
	}

	static void frame(Object game) throws Exception {
		game.getClass().getMethod("processFrame").invoke(game);
	}

	static void compileProject(Path proj) throws Exception {
		Path outDir = Files.createTempDirectory("liero13-cpu-aim");
		List<String> args = new ArrayList<>(List.of("-d", outDir.toString(), "-cp", System.getProperty("java.class.path")));
		try (Stream<Path> s = Files.walk(proj.resolve("src"))) {
			for (Path p : s.filter(p -> p.toString().endsWith(".java")).sorted().toList()) args.add(p.toString());
		}
		JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
		TestSupport.check(jc != null, "system Java compiler available for Liero 1\u2153 sources");
		int rc = jc.run(null, null, null, args.toArray(new String[0]));
		TestSupport.check(rc == 0, "Liero 1\u2153 sources compile for CPU aim regression");
		loader = new URLClassLoader(new URL[] {outDir.toUri().toURL()}, LieroCpuAimTests.class.getClassLoader());
	}

	/** Expected aim for a target at (dx, dy) from the CPU: angle in Liero's down-based convention, or down (12 / 116). */
	static boolean aimMatches(int aim, int facing, int dx, int dy) {
		int dir = ((int) Math.round(Math.atan2(-dx, dy) * 64.0 / Math.PI)) & 127;
		if (dy > 0 && Math.abs(dx) * 4 < dy) {
			// Nearly straight down: the worm aims as far down as its facing allows (12 left, 116 right).
			return facing == 0 ? Math.abs(aim - 12) <= 3 : Math.abs(aim - 116) <= 3;
		}
		return Math.abs(aim - dir) <= 6;
	}

	static void verifyCpuAimsAtPlacedTargets(Path assets) throws Exception {
		int[][] offs = {{-60, 0}, {60, 0}, {-40, 40}, {40, 40}, {0, -60}, {0, 60}, {3, 60}, {-3, 60}};
		String[] names = {"left-level", "right-level", "below-left", "below-right", "above", "below", "below slightly right", "below slightly left"};
		for (long seed : new long[] {1337L, 2L}) {
			for (int i = 0; i < offs.length; i++) {
				Object game = newGame(assets, seed);
				Method pf = game.getClass().getMethod("processFrame");
				for (int t = 0; t < 300; t++) pf.invoke(game);
				List<Object> ws = worms(game);
				Object p1 = ws.get(0), cpu = ws.get(1);
				int cx = fx(cpu, "x"), cy = fx(cpu, "y");
				int good = 0, samples = 0;
				StringBuilder seen = new StringBuilder();
				for (int t = 0; t < 360; t++) {
					// Hold both worms at fixed positions so the relative target direction stays constant.
					set(p1, "x", (cx + offs[i][0]) << 16);
					set(p1, "y", (cy + offs[i][1]) << 16);
					set(p1, "velX", 0);
					set(p1, "velY", 0);
					set(cpu, "x", cx << 16);
					set(cpu, "y", cy << 16);
					set(cpu, "velX", 0);
					set(cpu, "velY", 0);
					set(p1, "health", 100);
					set(cpu, "health", 100);
					set(p1, "visible", true);
					set(cpu, "visible", true);
					pf.invoke(game);
					if (t >= 270) {
						samples++;
						int aim = fx(cpu, "aimingAngle"), facing = (Integer) get(cpu, "direction");
						if (aimMatches(aim, facing, offs[i][0], offs[i][1])) good++;
						if (t % 30 == 0) seen.append(aim).append('/').append(facing).append(' ');
					}
				}
				TestSupport.check(good == samples, "CPU aims at " + names[i] + " target (seed " + seed + "): "
						+ good + "/" + samples + " late ticks on target, aim/facing " + seen.toString().trim());
			}
		}
	}

	static void verifyLiveMatchCpuDoesNotLockAimUp(Path assets) throws Exception {
		Object game = newGame(assets, 2L);
		List<Object> ws = worms(game);
		Object p1 = ws.get(0), cpu = ws.get(1);
		// The horizontally looping map generates different terrain, so the seed 2 spawn no longer leaves P1 far
		// below the CPU. Place them explicitly: CPU up high, P1 far below it in the same column.
		for (int t = 0; t < 300; t++) frame(game);
		set(cpu, "x", 250 << 16);
		set(cpu, "y", 60 << 16);
		set(p1, "x", 250 << 16);
		set(p1, "y", 250 << 16);
		for (Object w : new Object[] {p1, cpu}) {
			set(w, "velX", 0);
			set(w, "velY", 0);
			set(w, "visible", true);
			set(w, "health", 100);
		}
		int below = 0, lockedUp = 0, down = 0;
		for (int t = 0; t < 1500; t++) {
			frame(game);
			if (!(Boolean) get(cpu, "visible") || !(Boolean) get(p1, "visible")) continue;
			int dx = fx(p1, "x") - fx(cpu, "x"), dy = fx(p1, "y") - fx(cpu, "y");
			if (dy > 80 && Math.abs(dx) * 4 < dy) {
				below++;
				int aim = fx(cpu, "aimingAngle");
				if (Math.abs(aim - 64) <= 3) lockedUp++;
				if (aim <= 16 || aim >= 112) down++;
			}
		}
		TestSupport.check(below > 200, "seed 2 live match keeps P1 far below the CPU for a while (" + below + " ticks)");
		TestSupport.check(lockedUp * 10 <= below, "CPU above P1 does not lock its aim straight up (" + lockedUp + "/" + below + " ticks near 64)");
		TestSupport.check(down * 10 >= below * 8, "CPU above P1 aims down at P1 (" + down + "/" + below + " ticks near 12 or 116)");
	}

	static void verifyCpuAimTracksTargets(Path workspaceRoot) throws Exception {
		Path proj = workspaceRoot.resolve("projects").resolve("liero-1-third");
		compileProject(proj);
		Path assets = proj.resolve("assets");
		verifyCpuAimsAtPlacedTargets(assets);
		verifyLiveMatchCpuDoesNotLockAimUp(assets);
		System.out.println("PASS Liero 1\u2153 CPU worm aims left, right, below-left, below-right, above and straight down (placed targets + seed 2 live match)");
	}
}
