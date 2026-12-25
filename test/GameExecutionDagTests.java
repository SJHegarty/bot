import deltavcs.dag.DagEngine;
import deltavcs.exec.ExecutionDag;
import deltavcs.exec.ExecutionDag.PhaseCycle;
import deltavcs.exec.ExecutionDag.PhaseRecord;
import deltavcs.exec.ExecutionDag.PhaseStatus;
import deltavcs.model.FeatureNode;
import deltavcs.model.NodeId;
import deltavcs.model.RepoState;
import deltavcs.store.RepoStore;

import java.lang.reflect.Method;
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
 * Proof of concept: Actor Compositor (Arena.step) and Liero 1⅓ (LieroGame.processFrame) run their ticks through
 * declared causal phases on an ExecutionDag, expose executionDag() / setPhaseEnabled / lastPhaseCycle, and gate
 * phases at runtime (a closed gate skips its phase and blocks causal dependents).
 */
final class GameExecutionDagTests {
	private GameExecutionDagTests() {}

	static URLClassLoader compileProject(Path proj, String tag) throws Exception {
		Path outDir = Files.createTempDirectory("game-exec-dag-" + tag);
		List<String> args = new ArrayList<>(List.of("-Xlint:all", "-d", outDir.toString(), "-cp", System.getProperty("java.class.path")));
		try (Stream<Path> s = Files.walk(proj.resolve("src"))) {
			for (Path p : s.filter(p -> p.toString().endsWith(".java")).sorted().toList()) args.add(p.toString());
		}
		JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
		TestSupport.check(jc != null, "system Java compiler available");
		int rc = jc.run(null, null, null, args.toArray(new String[0]));
		TestSupport.check(rc == 0, tag + " sources compile with -Xlint:all");
		return new URLClassLoader(new URL[] {outDir.toUri().toURL(), proj.resolve("resources").toUri().toURL()},
				GameExecutionDagTests.class.getClassLoader());
	}

	static Object call(Object target, String method, Class<?>[] types, Object... args) throws Exception {
		Method m = target.getClass().getMethod(method, types);
		return m.invoke(target, args);
	}

	static PhaseCycle lastCycle(Object engine) throws Exception {
		return (PhaseCycle) call(engine, "lastPhaseCycle", new Class<?>[0]);
	}

	static void setEnabled(Object engine, String phase, boolean enabled) throws Exception {
		call(engine, "setPhaseEnabled", new Class<?>[] {String.class, boolean.class}, phase, enabled);
	}

	static PhaseStatus statusOf(PhaseCycle cycle, String phase) {
		for (PhaseRecord r : cycle.records()) if (r.phase().equals(phase)) return r.status();
		throw new AssertionError("FAILED: no record for phase " + phase);
	}

	static void verifyActorCompositor(Path root) throws Exception {
		Path proj = root.resolve("projects/actor-compositor");
		URLClassLoader loader = compileProject(proj, "compositor");
		Class<?> arenaCls = Class.forName("project.Arena", true, loader);
		Object arena = arenaCls.getConstructor(long.class).newInstance(7L);
		ExecutionDag dag = (ExecutionDag) call(arena, "executionDag", new Class<?>[0]);
		List<String> expected = List.of("ai", "movement", "cleanup", "lasers", "radiance", "combat", "sensors");
		TestSupport.check(dag.phaseOrder().equals(expected), "compositor phaseOrder is " + expected + ", got " + dag.phaseOrder());
		TestSupport.check(dag.causalParents("movement").equals(List.of("ai")), "movement causally depends on ai");
		TestSupport.check(dag.causalParents("sensors").equals(List.of("combat")), "sensors causally depends on combat");
		TestSupport.check(dag.causalParents("lasers").isEmpty(), "lasers is an independent branch");
		TestSupport.check(call(arena, "lastPhaseCycle", new Class<?>[0]) == null, "no phase cycle before the first step");

		Method step = arenaCls.getMethod("step", double.class);
		for (int i = 0; i < 120; i++) step.invoke(arena, 1.0 / 60.0);
		PhaseCycle cycle = lastCycle(arena);
		TestSupport.check(cycle.executed().equals(expected), "every compositor phase executed, got " + cycle.executed());
		TestSupport.check(cycle.skipped().isEmpty() && cycle.blocked().isEmpty(), "nothing skipped or blocked with all gates open");
		TestSupport.check(dag.phaseCycles().size() == 120, "one phase cycle per step, got " + dag.phaseCycles().size());
		TestSupport.check(dag.phaseHistory().size() == 120 * expected.size(), "phaseHistory records every phase of every step");
		TestSupport.check(arenaCls.getField("ticks").getLong(arena) == 120L, "arena ticks advanced 120");
		TestSupport.check(arenaCls.getField("combatPasses").getInt(arena) == 120, "gated combat:resolve still fires once per step");
		TestSupport.check(arenaCls.getField("sensorPasses").getInt(arena) == 121, "gated sensor:sweep still fires once per step plus construction");
		TestSupport.check(dag.trace().contains("phase:" + cycle.label() + ":sensors:executed"), "trace records executed phases");

		// Gate ai: ai skipped, causal downstream blocked, independent lasers still executes.
		setEnabled(arena, "ai", false);
		step.invoke(arena, 1.0 / 60.0);
		cycle = lastCycle(arena);
		TestSupport.check(cycle.skipped().equals(List.of("ai")), "gating ai skips ai, got " + cycle.skipped());
		TestSupport.check(cycle.blocked().equals(List.of("movement", "cleanup", "radiance", "combat", "sensors")),
				"gating ai blocks its causal downstream phases, got " + cycle.blocked());
		TestSupport.check(cycle.executed().equals(List.of("lasers")), "independent lasers still executes, got " + cycle.executed());
		TestSupport.check(statusOf(cycle, "sensors") == PhaseStatus.BLOCKED, "sensors blocked transitively");
		TestSupport.check(arenaCls.getField("combatPasses").getInt(arena) == 120, "blocked combat phase does not fire combat:resolve");
		TestSupport.check(arenaCls.getField("ticks").getLong(arena) == 121L, "a gated step still counts as a tick");
		setEnabled(arena, "ai", true);

		// Gate lasers: only the independent branch is skipped.
		setEnabled(arena, "lasers", false);
		step.invoke(arena, 1.0 / 60.0);
		cycle = lastCycle(arena);
		TestSupport.check(cycle.skipped().equals(List.of("lasers")) && cycle.blocked().isEmpty(),
				"gating lasers skips only lasers, skipped=" + cycle.skipped() + " blocked=" + cycle.blocked());
		TestSupport.check(cycle.executed().size() == expected.size() - 1, "all other compositor phases execute with lasers gated");
		setEnabled(arena, "lasers", true);
		step.invoke(arena, 1.0 / 60.0);
		TestSupport.check(lastCycle(arena).executed().equals(expected), "re-enabled gates restore the full cycle");

		boolean rejected = false;
		try {
			setEnabled(arena, "no-such-phase", false);
		} catch (java.lang.reflect.InvocationTargetException e) {
			rejected = e.getCause() instanceof IllegalArgumentException;
		}
		TestSupport.check(rejected, "unknown phase id rejected");

		RepoState repo = RepoStore.load(proj);
		FeatureNode n4 = repo.feature(NodeId.of("n4"));
		TestSupport.check(n4.bases().contains(NodeId.of("n3")), "actor-compositor n4 is based on n3");
		TestSupport.check("grok-bot[prime]".equals(n4.commits().get(0).author()), "actor-compositor n4 author grok-bot[prime]");
		DagEngine.MaterializedState active = DagEngine.replayActive(proj);
		TestSupport.check(active.conflicts().isEmpty(), "actor-compositor replay has no conflicts");
		System.out.println("[PASS] Actor Compositor tick runs on declared ExecutionDag phases " + expected
				+ "; gating ai skips it and blocks movement..sensors while independent lasers executes");
	}

	static void verifyLiero(Path root) throws Exception {
		Path proj = root.resolve("projects/liero-1-third");
		Path assets = proj.resolve("assets");
		URLClassLoader loader = compileProject(proj, "liero");
		Class<?> gameCls = Class.forName("project.LieroGame", true, loader);
		long seed = 4242L;
		Class<?> exeCls = Class.forName("project.LieroExeData", true, loader);
		Object exe = exeCls.getMethod("embedded").invoke(null);
		Object sprites = Class.forName("project.LieroSprites", true, loader).getMethod("load", Path.class, long.class)
				.invoke(null, assets.resolve("LIERO.CHR"), seed);
		Object sb = Class.forName("project.LieroSoundBank", true, loader).getMethod("load", Path.class).invoke(null, assets.resolve("LIERO.SND"));
		Class<?> vgaCls = Class.forName("project.LieroVga", true, loader);
		Object vga = vgaCls.getConstructor(exeCls).newInstance(exe);
		Class<?> audioCls = Class.forName("project.LieroAudio", true, loader);
		Object audio = audioCls.getConstructor(sb.getClass()).newInstance(sb);
		Object input = Class.forName("project.LieroInput", true, loader).getConstructor().newInstance();
		Class<?> settingsCls = Class.forName("project.LieroSettings", true, loader);
		Object settings = settingsCls.getConstructor().newInstance();
		Object rand = Class.forName("project.LieroRand", true, loader).getConstructor(long.class).newInstance(seed);
		settingsCls.getMethod("load", Path.class, Path.class, rand.getClass())
				.invoke(settings, assets.resolve("LIERO.OPT"), assets.resolve("NAMES.DAT"), rand);
		for (Object w : (Object[]) settingsCls.getField("wormSettings").get(settings)) w.getClass().getField("controller").set(w, 1);
		settingsCls.getMethod("setSplitGrid", int.class, int.class).invoke(settings, 2, 2);
		Object game = gameCls.getConstructors()[0].newInstance(exe, sprites, audio, input, vga, settings, seed);
		gameCls.getMethod("generateOrLoadLevel", Path.class).invoke(game, assets);
		gameCls.getMethod("startNewGame", Path.class).invoke(game, assets);
		gameCls.getField("gameStarted").set(game, true);

		ExecutionDag dag = (ExecutionDag) call(game, "executionDag", new Class<?>[0]);
		List<String> expected = List.of("clock", "weapons", "nobjects", "sobjects", "bobjects", "bonuses", "worms",
				"viewport-layout", "cameras", "bonus-drops", "palette", "scoreboard");
		TestSupport.check(dag.phaseOrder().equals(expected), "Liero phaseOrder is " + expected + ", got " + dag.phaseOrder());
		Method frame = gameCls.getMethod("processFrame");
		int cycles0 = gameCls.getField("cycles").getInt(game);
		for (int i = 0; i < 300; i++) frame.invoke(game);
		PhaseCycle cycle = lastCycle(game);
		TestSupport.check(cycle.executed().equals(expected), "every Liero phase executed, got " + cycle.executed());
		TestSupport.check(gameCls.getField("cycles").getInt(game) == cycles0 + 300, "cycles advanced once per frame");
		TestSupport.check(dag.phaseCycles().size() == 300, "one phase cycle per frame, got " + dag.phaseCycles().size());
		for (PhaseRecord r : cycle.records()) TestSupport.check(r.status() == PhaseStatus.EXECUTED, r.phase() + " executed");

		// Gate worms: worms skipped, everything causally after it blocked, upstream phases still execute.
		setEnabled(game, "worms", false);
		frame.invoke(game);
		cycle = lastCycle(game);
		TestSupport.check(cycle.skipped().equals(List.of("worms")), "gating worms skips worms, got " + cycle.skipped());
		TestSupport.check(cycle.blocked().equals(List.of("viewport-layout", "cameras", "bonus-drops", "palette", "scoreboard")),
				"gating worms blocks downstream phases, got " + cycle.blocked());
		TestSupport.check(cycle.executed().equals(List.of("clock", "weapons", "nobjects", "sobjects", "bobjects", "bonuses")),
				"upstream Liero phases still execute, got " + cycle.executed());
		TestSupport.check(gameCls.getField("cycles").getInt(game) == cycles0 + 301, "clock still advances with worms gated");
		setEnabled(game, "worms", true);

		// Gate the first phase: everything downstream is blocked, no crash.
		setEnabled(game, "clock", false);
		frame.invoke(game);
		cycle = lastCycle(game);
		TestSupport.check(cycle.skipped().equals(List.of("clock")) && cycle.blocked().size() == expected.size() - 1,
				"gating clock skips clock and blocks every later phase");
		setEnabled(game, "clock", true);
		for (int i = 0; i < 100; i++) frame.invoke(game);
		TestSupport.check(lastCycle(game).executed().equals(expected), "Liero resumes the full phase cycle after re-enabling gates");
		gameCls.getMethod("renderInGame").invoke(game);

		RepoState repo = RepoStore.load(proj);
		FeatureNode node = null;
		for (FeatureNode f : repo.features().values()) {
			if (f.name().contains("execution-dag")) node = f;
		}
		TestSupport.check(node != null, "Liero 1⅓ DAG has the ExecutionDag phase feature");
		TestSupport.check(NodeId.of("n32").equals(node.parentFeatureId()), "ExecutionDag phase feature is based on n32, got parent " + node.parentFeatureId());
		TestSupport.check("grok-bot[prime]".equals(node.commits().get(0).author()), "Liero ExecutionDag feature author grok-bot[prime]");
		TestSupport.check(!DagEngine.effectivelyDisabledNodeIds(proj).contains(node.id()), "ExecutionDag phase feature stays active while n33/n34 are disabled");
		TestSupport.check(RepoStore.loadDisabled(proj).equals(java.util.Set.of("n33")), "DISABLED still lists n33");
		DagEngine.MaterializedState active = DagEngine.replayActive(proj);
		TestSupport.check(active.conflicts().isEmpty(), "Liero active replay has no conflicts");
		String gameSrc = active.files().get("LieroGame.java");
		TestSupport.check(gameSrc != null && gameSrc.contains("runPhaseCycle"), "active replay includes the ExecutionDag phases in LieroGame");
		String settingsSrc = active.files().get("LieroSettings.java");
		TestSupport.check(settingsSrc != null && !settingsSrc.contains("OkLab"), "active replay keeps the original RGB wheel (n33/n34 disabled)");
		System.out.println("[PASS] Liero 1⅓ processFrame runs on declared ExecutionDag phases " + expected
				+ "; gating skips/blocks cleanly; feature " + node.id() + " based on n32 stays active with n33/n34 disabled");
	}

	static void verifyGameExecutionDag(Path root) throws Exception {
		verifyActorCompositor(root);
		verifyLiero(root);
	}
}
