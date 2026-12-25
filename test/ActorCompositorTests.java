import studio.ProjectLoader;
import studio.StudioContext;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Constructor;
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

/** Verifies the Perspective Actor Compositor project: discovery, perspective isolation, ExecutionDag use, rendering. */
final class ActorCompositorTests {
	private ActorCompositorTests() {}

	static ClassLoader loader;

	static Class<?> cls(String name) throws Exception {
		return Class.forName("project." + name, true, loader);
	}

	static Object field(Object o, String name) throws Exception {
		Field f = o.getClass().getField(name);
		return f.get(o);
	}

	static void compileProject(Path proj) throws Exception {
		Path outDir = Files.createTempDirectory("actor-compositor");
		List<String> args = new ArrayList<>(List.of("-Xlint:all", "-d", outDir.toString(), "-cp", System.getProperty("java.class.path")));
		try (Stream<Path> s = Files.walk(proj.resolve("src"))) {
			for (Path p : s.filter(p -> p.toString().endsWith(".java")).sorted().toList()) args.add(p.toString());
		}
		java.io.ByteArrayOutputStream err = new java.io.ByteArrayOutputStream();
		JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
		int rc = jc.run(null, null, err, args.toArray(new String[0]));
		TestSupport.check(rc == 0, "actor-compositor sources compile: " + err);
		TestSupport.check(!err.toString().contains("warning"), "actor-compositor compiles with zero -Xlint:all warnings: " + err);
		loader = new URLClassLoader(new URL[] {outDir.toUri().toURL()}, ActorCompositorTests.class.getClassLoader());
	}

	@SuppressWarnings("unchecked")
	static List<Object> list(Object o, String f) throws Exception {
		return (List<Object>) field(o, f);
	}

	static Object newApp(Path proj) throws Exception {
		Object app = cls("ActorCompositorApp").getConstructor().newInstance();
		cls("ActorCompositorApp").getMethod("init", StudioContext.class).invoke(app, new StudioContext(proj, 7L));
		return app;
	}

	static void step(Object app, int n) throws Exception {
		Method m = app.getClass().getMethod("step", double.class);
		for (int i = 0; i < n; i++) m.invoke(app, 1.0 / 60.0);
	}

	static double metric(Object app, String k) throws Exception {
		return (Double) app.getClass().getMethod("metric", String.class).invoke(app, k);
	}

	static BufferedImage render(Object app, int w, int h) throws Exception {
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		app.getClass().getMethod("render", Graphics2D.class, int.class, int.class).invoke(app, g, w, h);
		g.dispose();
		return img;
	}

	static void verifyActorCompositor(Path workspaceRoot) throws Exception {
		Path proj = workspaceRoot.resolve("projects/actor-compositor");

		// 1. Generic discovery alongside the other projects.
		List<Path> projects = ProjectLoader.discoverProjects(workspaceRoot);
		boolean found = projects.stream().anyMatch(p -> p.toAbsolutePath().normalize().equals(proj.toAbsolutePath().normalize()));
		TestSupport.check(found, "ProjectLoader discovers projects/actor-compositor generically");
		for (String other : List.of("blank-app", "grooverack", "liero", "liero-1-third", "winamp")) {
			Path o = workspaceRoot.resolve("projects/" + other).toAbsolutePath().normalize();
			TestSupport.check(projects.stream().anyMatch(p -> p.toAbsolutePath().normalize().equals(o)), "still discovers " + other);
		}
		ProjectLoader.LoadedProject lp = ProjectLoader.load(proj);
		TestSupport.check("ActorCompositorApp".equals(lp.entryClass()), "entryClass is ActorCompositorApp");
		TestSupport.check(lp.repo() != null && lp.repo().features().containsKey(new deltavcs.model.NodeId("n0")), "project has DeltaVCS n0");
		TestSupport.check(Files.exists(proj.resolve(".deltavcs/FEATURE_DAG.dvcs")), "project has FEATURE_DAG.dvcs");
		System.out.println("[PASS] actor-compositor discovered generically (" + projects.size() + " projects)");

		compileProject(proj);

		// 2. Occlusion / perspective isolation.
		Class<?> arenaCls = cls("Arena");
		Object arena = arenaCls.getConstructor(long.class).newInstance(7L);
		List<Object> actors = list(arena, "actors");
		List<?> obstacles = list(arena, "obstacles");
		TestSupport.check(actors.size() == 8 && obstacles.size() >= 4, "arena seeded with 8 actors and obstacles");
		java.util.Set<String> kinds = new java.util.TreeSet<>();
		for (Object a : actors) kinds.add(field(a, "kind").toString());
		TestSupport.check(kinds.equals(java.util.Set.of("SCOUT", "TURRET", "FORAGER", "HUNTER")), "four programmable actor kinds: " + kinds);

		// Place observer and a target on opposite sides of the first obstacle (vertical wall at x 250..290, y 120..340).
		Object obs = actors.get(0);
		Object tgt = actors.get(1);
		Class<?> ac = obs.getClass().getSuperclass();
		ac.getField("x").setDouble(obs, 200);
		ac.getField("y").setDouble(obs, 230);
		ac.getField("heading").setDouble(obs, 0); // facing +x toward the wall
		ac.getField("x").setDouble(tgt, 340);
		ac.getField("y").setDouble(tgt, 230);
		int tgtId = ac.getField("id").getInt(tgt);
		Method build = arenaCls.getMethod("buildPerspective", cls("Actor"));
		Object view = build.invoke(arena, obs);
		Method sees = view.getClass().getMethod("sees", int.class);
		TestSupport.check(!(Boolean) sees.invoke(view, tgtId), "target hidden behind obstacle is NOT in the observer's PerspectiveView");
		// Move target out from behind the wall but keep it in range and cone.
		ac.getField("y").setDouble(tgt, 80);
		ac.getField("x").setDouble(tgt, 330);
		ac.getField("y").setDouble(obs, 80);
		view = build.invoke(arena, obs);
		TestSupport.check((Boolean) sees.invoke(view, tgtId), "same target in the open (in cone, clear LOS) IS perceived");
		// Behind the observer: outside the cone.
		ac.getField("x").setDouble(tgt, 120);
		view = build.invoke(arena, obs);
		TestSupport.check(!(Boolean) sees.invoke(view, tgtId), "target behind the observer (outside vision cone) is NOT perceived");
		// Beyond range.
		ac.getField("x").setDouble(tgt, 200 + 600);
		ac.getField("y").setDouble(tgt, 80);
		view = build.invoke(arena, obs);
		TestSupport.check(!(Boolean) sees.invoke(view, tgtId), "target beyond vision range is NOT perceived");
		// Perspective isolation: the view exposes only contacts, no arena reference.
		for (Method m : view.getClass().getMethods()) {
			TestSupport.check(!m.getReturnType().getSimpleName().equals("Arena"), "PerspectiveView exposes no Arena reference");
		}
		for (Field f : view.getClass().getFields()) {
			TestSupport.check(!f.getType().getSimpleName().equals("Arena"), "PerspectiveView holds no Arena reference");
		}
		System.out.println("[PASS] perspective isolation: obstacle occlusion, cone and range limits");

		// 3. ExecutionDag lifecycle gating + daemon + ConstraintMapping.
		Object dag = field(arena, "dag");
		Method open = dag.getClass().getMethod("isLifecycleOpen", String.class);
		TestSupport.check((Boolean) open.invoke(dag, "arena:constructed"), "arena:constructed lifecycle open");
		Object sensor = field(arena, "sensorSub");
		Object combat = field(arena, "combatSub");
		Method active = sensor.getClass().getMethod("isActive");
		TestSupport.check((Boolean) active.invoke(sensor) && (Boolean) active.invoke(combat), "sensor + combat listeners active inside match lifecycle");
		TestSupport.check((Boolean) dag.getClass().getMethod("hasMapping", Class.class, Class.class)
				.invoke(dag, cls("Arena$Sighting"), cls("Arena$LocalPoint")), "ConstraintMapping world -> actor-local registered");
		Object daemon = field(arena, "daemon");
		Method running = daemon.getClass().getMethod("isRunning");
		TestSupport.check((Boolean) running.invoke(daemon), "compositor:daemon running");
		arenaCls.getMethod("step", double.class).invoke(arena, 1.0 / 60.0);
		long dticks = (Long) daemon.getClass().getMethod("ticks").invoke(daemon);
		TestSupport.check(dticks == 1, "daemon received the compositor tick, got " + dticks);
		int passesBefore = (Integer) field(arena, "sensorPasses");
		arenaCls.getMethod("dispose").invoke(arena);
		TestSupport.check(!(Boolean) open.invoke(dag, "arena:constructed"), "arena:disposed closes match lifecycle");
		TestSupport.check(!(Boolean) active.invoke(sensor) && !(Boolean) active.invoke(combat), "gated listeners inactive after arena:disposed");
		TestSupport.check(!(Boolean) running.invoke(daemon), "daemon stopped on dispose");
		dag.getClass().getMethod("fire", String.class).invoke(dag, "sensor:sweep");
		TestSupport.check((Integer) field(arena, "sensorPasses") == passesBefore, "sensor:sweep after dispose does not run gated listener");
		arenaCls.getMethod("step", double.class).invoke(arena, 1.0 / 60.0);
		TestSupport.check((Long) field(arena, "ticks") == 1L, "stepping a disposed arena does not advance");
		System.out.println("[PASS] ExecutionDag lifecycle gating, compositor:daemon ticks and ConstraintMapping");

		// 4. Headless stepping, controls, metrics and rendering at 1280x720.
		Object app = newApp(proj);
		step(app, 240);
		TestSupport.check(metric(app, "ticks") == 240, "app ticks metric");
		TestSupport.check(metric(app, "actors") == 8, "app actors metric");
		TestSupport.check(metric(app, "visibleContacts") >= 0, "visibleContacts metric");
		TestSupport.check(metric(app, "daemonTicks") == 240, "daemon ticks follow app steps");
		app.getClass().getMethod("onControl", String.class, Object.class).invoke(app, "nextActor", null);
		TestSupport.check(metric(app, "selected") == 1, "nextActor cycles inspected perspective");
		BufferedImage img = render(app, 1280, 720);
		java.util.Set<Integer> colors = new java.util.HashSet<>();
		for (int y = 0; y < 720; y += 3) for (int x = 0; x < 1280; x += 3) colors.add(img.getRGB(x, y));
		TestSupport.check(colors.size() > 40, "render produces a rich frame, distinct colours " + colors.size());
		app.getClass().getMethod("onControl", String.class, Object.class).invoke(app, "reset", null);
		TestSupport.check(metric(app, "ticks") == 0 && metric(app, "selected") == 0, "reset reseeds arena");
		step(app, 30);
		render(app, 1280, 720);
		app.getClass().getMethod("dispose").invoke(app);
		System.out.println("[PASS] headless stepping, controls, metrics and 1280x720 rendering");
		System.out.println("[PASS] ActorCompositorTests");
	}
}
