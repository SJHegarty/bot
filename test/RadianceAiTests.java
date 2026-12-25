import deltavcs.dag.DagEngine;
import deltavcs.model.DeltaCommit;
import deltavcs.model.FeatureNode;
import deltavcs.model.NodeId;
import deltavcs.model.RepoState;
import deltavcs.replay.CommitReplayer;
import studio.ProjectLoader;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Verifies radiance-driven actor AI (n3): hunters stalk non-red cascaded glow around corners and fire
 * probing bank shots near walls; foragers and scouts duck into shadow when red hunter glow spikes;
 * and the arena resolves sensor:sweep -> think -> combat:resolve in order so combat intents apply.
 */
final class RadianceAiTests {
	private RadianceAiTests() {}

	static ClassLoader loader;

	static Class<?> cls(String name) throws Exception {
		return Class.forName("project." + name, true, loader);
	}

	static void compileProject(Path proj) throws Exception {
		Path outDir = Files.createTempDirectory("radiance-ai");
		List<String> args = new ArrayList<>(List.of("-Xlint:all", "-d", outDir.toString(), "-cp", System.getProperty("java.class.path")));
		try (Stream<Path> s = Files.walk(proj.resolve("src"))) {
			for (Path p : s.filter(p -> p.toString().endsWith(".java")).sorted().toList()) args.add(p.toString());
		}
		java.io.ByteArrayOutputStream err = new java.io.ByteArrayOutputStream();
		JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
		int rc = jc.run(null, null, err, args.toArray(new String[0]));
		TestSupport.check(rc == 0, "actor-compositor sources compile: " + err);
		TestSupport.check(!err.toString().contains("warning"), "actor-compositor compiles with zero -Xlint:all warnings: " + err);
		loader = new URLClassLoader(new URL[] {outDir.toUri().toURL()}, RadianceAiTests.class.getClassLoader());
	}

	static Field field(Object o, String f) throws Exception {
		for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
			try {
				Field fd = c.getDeclaredField(f);
				fd.setAccessible(true);
				return fd;
			} catch (NoSuchFieldException e) {
				// look in the superclass
			}
		}
		throw new NoSuchFieldException(f);
	}

	static Object get(Object o, String f) throws Exception {
		return field(o, f).get(o);
	}

	static void set(Object o, String f, Object v) throws Exception {
		field(o, f).set(o, v);
	}

	@SuppressWarnings("unchecked")
	static List<Object> list(Object o, String f) throws Exception {
		return (List<Object>) get(o, f);
	}

	static Object actorOf(Object arena, String simple, int nth) throws Exception {
		int seen = 0;
		for (Object a : list(arena, "actors")) {
			if (a.getClass().getSimpleName().equals(simple) && seen++ == nth) return a;
		}
		throw new AssertionError("no " + simple + " #" + nth);
	}

	/** Builds a PerspectiveView with no contacts and the given local cascaded glow. */
	static Object view(Object actor, boolean wallAhead, double[] glow, double bearing, double dir) throws Exception {
		Class<?> pv = cls("PerspectiveView");
		Constructor<?> c = pv.getConstructor(cls("Actor"), List.class, List.class, boolean.class, double[].class,
				double.class, double.class, double.class);
		return c.newInstance(actor, new ArrayList<>(), new ArrayList<>(), wallAhead, glow, bearing, dir, 0.0);
	}

	static void think(Object actor, Object view, double dt) throws Exception {
		actor.getClass().getMethod("think", cls("PerspectiveView"), double.class).invoke(actor, view, dt);
	}

	static double wrap(double a) {
		while (a > Math.PI) a -= 2 * Math.PI;
		while (a < -Math.PI) a += 2 * Math.PI;
		return a;
	}

	static void step(Object arena, double dt) throws Exception {
		cls("Arena").getMethod("step", double.class).invoke(arena, dt);
	}

	static void verifyRadianceAi(Path workspaceRoot) throws Exception {
		Path proj = workspaceRoot.resolve("projects/actor-compositor");
		compileProject(proj);
		Class<?> arenaCls = cls("Arena");

		// 1. Hunter with no visible prey but non-red glow leaking around a wall: GLOW_STALK toward glowBearing.
		{
			Object arena = arenaCls.getConstructor(long.class).newInstance(7L);
			Object h = actorOf(arena, "Hunter", 0);
			set(h, "heading", 0.0);
			set(h, "preyMemory", 0.0);
			set(h, "cooldown", 5.0);
			double bearing = 0.9;
			Object v = view(h, false, new double[] {1.0, 4.0, 3.5}, bearing, 0.4);
			double before = Math.abs(wrap(bearing - (Double) get(h, "heading")));
			for (int i = 0; i < 6; i++) think(h, v, 1.0 / 30.0);
			double after = Math.abs(wrap(bearing - (Double) get(h, "heading")));
			TestSupport.check("GLOW_STALK".equals(get(h, "aiState")), "hunter stalks non-red corner glow, state=" + get(h, "aiState"));
			TestSupport.check(after < before - 0.3, "hunter turns toward glowBearing (" + before + " -> " + after + ")");
			TestSupport.check((Double) get(h, "moveIntent") > 0, "stalking hunter moves toward the glow");
			TestSupport.check(((List<?>) v.getClass().getMethod("intents").invoke(v)).isEmpty(), "no bank shot while cooldown is running");

			// Other side: negative bearing turns the other way.
			set(h, "heading", 0.0);
			think(h, view(h, false, new double[] {1.0, 4.0, 3.5}, -0.9, 0.4), 1.0 / 30.0);
			TestSupport.check((Double) get(h, "heading") < 0, "hunter turns toward a glow on its left");

			// Close to a wall, facing the glow: probing bouncing bank shot.
			set(h, "heading", 0.0);
			set(h, "cooldown", 0.0);
			Object vw = view(h, true, new double[] {1.0, 4.0, 3.5}, 0.1, 0.4);
			think(h, vw, 1.0 / 30.0);
			List<?> intents = (List<?>) vw.getClass().getMethod("intents").invoke(vw);
			boolean laser = false;
			for (Object in : intents) laser |= in.toString().contains("LASER");
			TestSupport.check("GLOW_STALK".equals(get(h, "aiState")) && laser, "hunter near a wall fires a probing bank shot toward the corner glow");

			// Red-dominant glow (its own beacon) is not prey glow: stays on patrol.
			set(h, "heading", 0.0);
			set(h, "preyMemory", 0.0);
			think(h, view(h, false, new double[] {6.0, 2.0, 2.0}, 0.9, 0.4), 1.0 / 30.0);
			TestSupport.check(!"GLOW_STALK".equals(get(h, "aiState")), "hunter ignores red-dominant glow, state=" + get(h, "aiState"));
			System.out.println("[PASS] hunter GLOW_STALK: turns toward non-red corner glow and bank-shots near walls");
		}

		// 2. Forager / Scout with a strong red glow spike and no hunter in sight: SHADOW_DUCK away from it.
		{
			Object arena = arenaCls.getConstructor(long.class).newInstance(7L);
			for (String kind : new String[] {"Forager", "Scout"}) {
				Object a = actorOf(arena, kind, 0);
				set(a, "heading", 0.0);
				double bearing = 0.6;
				double away = wrap(bearing + Math.PI);
				double before = Math.abs(wrap(away - 0.0));
				for (int i = 0; i < 16; i++) think(a, view(a, false, new double[] {6.0, 2.0, 1.8}, bearing, 0.4), 1.0 / 30.0);
				double h = (Double) get(a, "heading");
				double after = Math.abs(wrap(away - h));
				TestSupport.check("SHADOW_DUCK".equals(get(a, "aiState")), kind + " ducks from red glow spike, state=" + get(a, "aiState"));
				TestSupport.check(after < before - 0.3, kind + " steers away from the red glow bearing (" + before + " -> " + after + ")");
				TestSupport.check(Math.abs(wrap(h - bearing)) > Math.PI / 2, kind + " heading points away from the red glow");

				// Non-red light does not trigger shadow ducking.
				set(a, "heading", 0.0);
				think(a, view(a, false, new double[] {2.0, 5.0, 4.0}, bearing, 0.4), 1.0 / 30.0);
				TestSupport.check(!"SHADOW_DUCK".equals(get(a, "aiState")), kind + " ignores non-red glow, state=" + get(a, "aiState"));
			}
			System.out.println("[PASS] forager + scout SHADOW_DUCK: steer away from red cascaded glow spikes");
		}

		// 3. Live arena: intents resolve through combat:resolve, no exceptions, DAG replay n0 -> n3.
		{
			Object arena = arenaCls.getConstructor(long.class).newInstance(7L);
			for (Object a : list(arena, "actors")) {
				set(a, "x", 40.0 + 60.0 * list(arena, "actors").indexOf(a));
				set(a, "y", 690.0);
			}
			Object turret = actorOf(arena, "Turret", 0);
			Object victim = actorOf(arena, "Scout", 0);
			set(turret, "x", 150.0);
			set(turret, "y", 60.0);
			set(turret, "heading", 0.0);
			set(turret, "barrelAngle", 0.0);
			set(victim, "x", 260.0);
			set(victim, "y", 60.0);
			set(victim, "heading", 0.0);
			int hp0 = (Integer) get(victim, "health");
			for (int i = 0; i < 90; i++) {
				// Hold the pair in place so the turret keeps a clear line of sight.
				set(victim, "x", 260.0);
				set(victim, "y", 60.0);
				step(arena, 1.0 / 60.0);
			}
			int hp1 = (Integer) get(victim, "health");
			TestSupport.check((Integer) get(turret, "shots") > 0, "turret fires at the scout in its cone");
			TestSupport.check(hp1 < hp0, "turret FIRE intent resolves in combat:resolve (scout hp " + hp0 + " -> " + hp1 + ")");
			int sp = (Integer) get(arena, "sensorPasses"), cp = (Integer) get(arena, "combatPasses");
			TestSupport.check(sp == cp + 1, "one sensor sweep per tick plus the construction sweep (sensor " + sp + ", combat " + cp + ")");

			Map<String, Integer> states = new java.util.TreeMap<>();
			int laserShots = 0;
			for (long seed : new long[] {7L, 3L}) {
				Object live = arenaCls.getConstructor(long.class).newInstance(seed);
				for (int i = 0; i < 300; i++) {
					step(live, 1.0 / 60.0);
					for (Object a : list(live, "actors")) states.merge(a.getClass().getSimpleName() + ":" + get(a, "aiState"), 1, Integer::sum);
				}
				laserShots += (Integer) get(live, "laserShots");
				TestSupport.check((Long) get(live, "ticks") == 300L, "live arena advanced 300 ticks");
				TestSupport.check((Integer) get(live, "combatPasses") == 300, "combat:resolve ran once per tick");
			}
			TestSupport.check(laserShots > 0, "hunter laser intents resolve in the live simulation, shots=" + laserShots);
			System.out.println("    live 300-tick runs (seeds 7, 3): laser shots " + laserShots + ", states " + states);

			RepoState repo = RepoStoreLoad(proj);
			String[] chain = {"n0", "n1", "n2", "n3", "n4"};
			for (int i = 1; i < chain.length; i++) {
				FeatureNode f = repo.feature(new NodeId(chain[i]));
				TestSupport.check(f.bases().contains(new NodeId(chain[i - 1])), chain[i] + " is based on " + chain[i - 1]);
			}
			TestSupport.check(repo.headFeatureId().equals(new NodeId("n4")), "actor-compositor HEAD is n4, got " + repo.headFeatureId());
			for (String id : chain) {
				FeatureNode f = repo.feature(new NodeId(id));
				for (DeltaCommit c : f.commits()) TestSupport.check("grok-bot[prime]".equals(c.author()), id + " commit author grok-bot[prime]");
				Map<String, String> base = DagEngine.replayBaseForFeature(repo, f.id());
				DeltaCommit last = f.commits().get(f.commits().size() - 1);
				CommitReplayer rp = new CommitReplayer(base, last.keystrokes());
				Map<String, String> replayed = rp.frameAtEvent(rp.totalEvents()).files();
				Map<String, String> expected = DagEngine.replayExpectedForFeature(repo, f.id());
				TestSupport.check(replayed.equals(expected), id + " keystroke replay matches its authored state byte-for-byte");
			}
			Map<String, String> tip = DagEngine.authoredState(repo, new NodeId("n4"));
			Map<String, String> work = ProjectLoader.readWorkingTree(proj);
			TestSupport.check(tip.equals(work), "n4 authored state equals the actor-compositor working tree");
			System.out.println("[PASS] live arena combat intents resolve; n0 -> n1 -> n2 -> n3 -> n4 replays byte-for-byte");
		}
		System.out.println("  RadianceAiTests: radiance-driven glow stalking, shadow ducking and ordered combat verified");
	}

	static RepoState RepoStoreLoad(Path proj) throws Exception {
		return deltavcs.store.RepoStore.load(proj);
	}
}
