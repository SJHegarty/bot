import studio.StudioContext;

import java.lang.reflect.Field;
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

/** Verifies the 2D Radiance Cascades GI layer: occlusion shadows, far-to-near merging, cascade scaling, local sensing. */
final class RadianceCascadesTests {
	private RadianceCascadesTests() {}

	static ClassLoader loader;

	static Class<?> cls(String name) throws Exception {
		return Class.forName("project." + name, true, loader);
	}

	static void compileProject(Path proj) throws Exception {
		Path outDir = Files.createTempDirectory("radiance-cascades");
		List<String> args = new ArrayList<>(List.of("-Xlint:all", "-d", outDir.toString(), "-cp", System.getProperty("java.class.path")));
		try (Stream<Path> s = Files.walk(proj.resolve("src"))) {
			for (Path p : s.filter(p -> p.toString().endsWith(".java")).sorted().toList()) args.add(p.toString());
		}
		java.io.ByteArrayOutputStream err = new java.io.ByteArrayOutputStream();
		JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
		int rc = jc.run(null, null, err, args.toArray(new String[0]));
		TestSupport.check(rc == 0, "actor-compositor sources compile: " + err);
		TestSupport.check(!err.toString().contains("warning"), "actor-compositor compiles with zero -Xlint:all warnings: " + err);
		loader = new URLClassLoader(new URL[] {outDir.toUri().toURL()}, RadianceCascadesTests.class.getClassLoader());
	}

	static Object call(Object o, String name, Class<?>[] sig, Object... args) throws Exception {
		Method m = o.getClass().getMethod(name, sig);
		return m.invoke(o, args);
	}

	static double lum(Object rc, double x, double y) throws Exception {
		return (Double) call(rc, "sampleLuminance", new Class<?>[] {double.class, double.class}, x, y);
	}

	static Object newRc() throws Exception {
		return cls("RadianceCascades").getConstructor(double.class, double.class, int.class, int.class).newInstance(960.0, 720.0, 160, 96);
	}

	static void scene(Object rc) throws Exception {
		call(rc, "clearScene", new Class<?>[0]);
	}

	static void emitter(Object rc, double x, double y, double radius, double intensity) throws Exception {
		call(rc, "addEmitter", new Class<?>[] {double.class, double.class, double.class, double.class, double.class, double.class, double.class},
				x, y, radius, 1.0, 1.0, 1.0, intensity);
	}

	static void obstacle(Object rc, double x, double y, double w, double h) throws Exception {
		call(rc, "addObstacle", new Class<?>[] {double.class, double.class, double.class, double.class}, x, y, w, h);
	}

	static void solve(Object rc) throws Exception {
		call(rc, "solve", new Class<?>[0]);
	}

	static int staticInt(String m, int c) throws Exception {
		return (Integer) cls("RadianceCascades").getMethod(m, int.class).invoke(null, c);
	}

	static double staticDouble(String m, int c) throws Exception {
		return (Double) cls("RadianceCascades").getMethod(m, int.class).invoke(null, c);
	}

	static void verifyRadianceCascades(Path workspaceRoot) throws Exception {
		Path proj = workspaceRoot.resolve("projects/actor-compositor");
		compileProject(proj);
		Class<?> rcCls = cls("RadianceCascades");
		int cascades = rcCls.getField("CASCADES").getInt(null);
		TestSupport.check(cascades == 4, "C = 4 cascades, got " + cascades);

		// 1. Cascade spatial / angular scaling invariants and contiguous intervals.
		for (int c = 0; c + 1 < cascades; c++) {
			TestSupport.check(staticInt("probeSpacing", c + 1) == 2 * staticInt("probeSpacing", c),
					"probeSpacing(" + (c + 1) + ") == 2 * probeSpacing(" + c + ")");
			TestSupport.check(staticInt("angleCount", c + 1) > staticInt("angleCount", c),
					"angles(" + (c + 1) + ") > angles(" + c + ")");
			TestSupport.check(Math.abs(staticDouble("intervalStart", c + 1) - staticDouble("intervalEnd", c)) < 1e-9,
					"interval of cascade " + (c + 1) + " starts exactly where cascade " + c + " ends");
			TestSupport.check(staticDouble("intervalEnd", c) > staticDouble("intervalStart", c), "cascade " + c + " interval is non-empty");
		}
		TestSupport.check(staticDouble("intervalStart", 0) == 0, "cascade 0 starts at the probe");
		System.out.println("[PASS] cascade scaling: spacing x2, angles grow, contiguous non-overlapping intervals "
				+ "[0," + staticDouble("intervalEnd", 0) + ") [" + staticDouble("intervalStart", 1) + "," + staticDouble("intervalEnd", 1)
				+ ") [" + staticDouble("intervalStart", 2) + "," + staticDouble("intervalEnd", 2) + ") ["
				+ staticDouble("intervalStart", 3) + "," + staticDouble("intervalEnd", 3) + ") cells");

		// 2. Direct occlusion: wall between emitter and probe vs open floor at the same distance.
		Object rc = newRc();
		scene(rc);
		emitter(rc, 300, 360, 14, 3);
		obstacle(rc, 420, 200, 40, 320); // vertical wall x 420..460, y 200..520
		solve(rc);
		double shadowed = lum(rc, 520, 360); // behind the wall, 220 from emitter
		double lit = lum(rc, 300, 360 - 220); // open floor, same distance above the emitter
		double litSide = lum(rc, 380, 360); // between emitter and wall
		TestSupport.check(lit > 0.01, "unoccluded sample at distance 220 is lit, lum=" + lit);
		TestSupport.check(shadowed < lit * 0.05, "sample behind opaque wall is shadowed: behind=" + shadowed + " open=" + lit);
		TestSupport.check(litSide > lit, "sample between emitter and wall (closer, unoccluded) is brighter than distance-220 open sample");
		// Penumbra: moving sideways out of the shadow the light rises gradually rather than in one step.
		double prev = shadowed;
		int rises = 0;
		for (double y = 360; y >= 40; y -= 10) {
			double v = lum(rc, 520, y);
			if (v > prev + 1e-4) rises++;
			prev = v;
		}
		TestSupport.check(lum(rc, 520, 40) > shadowed + 0.01, "outside the shadow wedge the floor is lit again");
		TestSupport.check(rises >= 3, "shadow edge is a soft penumbra (gradual rise over several samples), rises=" + rises);
		System.out.println("[PASS] direct occlusion: behind wall " + String.format("%.4f", shadowed) + " vs open " + String.format("%.4f", lit)
				+ ", soft penumbra over " + rises + " steps");

		// 3. Far-to-near merge: emitter beyond cascade 0's interval still lights cascade 0.
		double cell = 960.0 / 160.0;
		double c0EndWorld = staticDouble("intervalEnd", 0) * cell;
		Object far = newRc();
		scene(far);
		emitter(far, 700, 360, 14, 3);
		solve(far);
		double d = c0EndWorld * 4; // well beyond cascade 0's reach (and beyond cascade 1's start)
		double[] c0 = (double[]) call(far, "cascade0Radiance", new Class<?>[] {double.class, double.class}, 700 - d, 360.0);
		double mergedLum = lum(far, 700 - d, 360);
		TestSupport.check(d > c0EndWorld, "probe distance " + d + " exceeds cascade 0 interval end " + c0EndWorld);
		TestSupport.check(mergedLum > 0.01, "distant emitter illuminates cascade 0 after far-to-near merge, lum=" + mergedLum);
		TestSupport.check(c0[0] > 0.005, "merged cascade 0 radiance carries the far light, r=" + c0[0]);
		// Direction points back toward the distant emitter (+x from a point left of it).
		double dir = (Double) call(far, "sampleLightDirection", new Class<?>[] {double.class, double.class}, 700 - d, 360.0);
		TestSupport.check(Math.abs(Math.atan2(Math.sin(dir), Math.cos(dir))) < 0.35, "glow direction points toward distant emitter, angle=" + dir);
		// Without the higher cascades' contribution the near interval alone cannot see it: verify by comparing
		// against a point at the same distance that is blocked by a wall.
		scene(far);
		emitter(far, 700, 360, 14, 3);
		obstacle(far, 700 - d + 30, 120, 30, 480);
		solve(far);
		double blocked = lum(far, 700 - d, 360);
		TestSupport.check(blocked < mergedLum * 0.3, "wall between distant emitter and probe removes the merged far light: " + blocked + " vs " + mergedLum);
		System.out.println("[PASS] far-to-near merge: emitter " + (int) d + " units away (cascade 0 ends at " + (int) c0EndWorld
				+ ") lights cascade 0, lum=" + String.format("%.4f", mergedLum) + ", blocked=" + String.format("%.4f", blocked));

		// 4. PerspectiveView receives local cascaded irradiance from the arena's RadianceCascades.
		Object arena = cls("Arena").getConstructor(long.class).newInstance(7L);
		Object radiance = arena.getClass().getField("radiance").get(arena);
		TestSupport.check((Long) call(radiance, "solves", new Class<?>[0]) >= 1, "arena solves radiance cascades on construct");
		for (int i = 0; i < 30; i++) arena.getClass().getMethod("step", double.class).invoke(arena, 1.0 / 60.0);
		@SuppressWarnings("unchecked")
		Map<Integer, Object> perspectives = (Map<Integer, Object>) arena.getClass().getField("perspectives").get(arena);
		@SuppressWarnings("unchecked")
		List<Object> actors = (List<Object>) arena.getClass().getField("actors").get(arena);
		int checked = 0;
		boolean anyLit = false;
		for (Object a : actors) {
			Class<?> ac = a.getClass().getSuperclass();
			if (!ac.getField("alive").getBoolean(a)) continue;
			int id = ac.getField("id").getInt(a);
			Object view = perspectives.get(id);
			if (view == null) continue;
			double x = ac.getField("x").getDouble(a), y = ac.getField("y").getDouble(a);
			double[] irr = (double[]) call(radiance, "sampleIrradiance", new Class<?>[] {double.class, double.class}, x, y);
			Field gr = view.getClass().getField("glowR"), gg = view.getClass().getField("glowG"), gb = view.getClass().getField("glowB");
			TestSupport.check(Math.abs(gr.getDouble(view) - irr[0]) < 1e-9 && Math.abs(gg.getDouble(view) - irr[1]) < 1e-9
					&& Math.abs(gb.getDouble(view) - irr[2]) < 1e-9, "PerspectiveView glow equals RadianceCascades irradiance at the actor");
			double bearing = view.getClass().getField("glowBearing").getDouble(view);
			TestSupport.check(Double.isFinite(bearing) && bearing >= -Math.PI - 1e-9 && bearing <= Math.PI + 1e-9, "glow bearing is a local angle");
			if (gr.getDouble(view) + gg.getDouble(view) + gb.getDouble(view) > 0) anyLit = true;
			for (Method m : view.getClass().getMethods()) {
				TestSupport.check(!m.getReturnType().getSimpleName().equals("RadianceCascades") && !m.getReturnType().getSimpleName().equals("Arena"),
						"PerspectiveView exposes no global field/arena reference");
			}
			checked++;
		}
		TestSupport.check(checked >= 4 && anyLit, "actors perceive local cascaded glow (" + checked + " perspectives)");
		double ms = arena.getClass().getField("radianceMillis").getDouble(arena);
		System.out.println("[PASS] PerspectiveView carries local cascaded irradiance for " + checked + " actors; last solve " + String.format("%.2f", ms) + " ms");

		// 5. Solve time budget on the live arena.
		double sum = 0;
		int n = 0;
		for (int i = 0; i < 90; i++) {
			arena.getClass().getMethod("step", double.class).invoke(arena, 1.0 / 60.0);
			if (i >= 30) {
				sum += arena.getClass().getField("radianceMillis").getDouble(arena);
				n++;
			}
		}
		System.out.println("[INFO] average radiance cascade solve " + String.format("%.2f", sum / n) + " ms over " + n + " frames");
		arena.getClass().getMethod("dispose").invoke(arena);
		System.out.println("[PASS] RadianceCascadesTests");
	}
}
