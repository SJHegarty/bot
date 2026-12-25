import java.awt.geom.Rectangle2D;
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

/** Verifies Hunter wall-bouncing lasers: specular reflection, bounce limits, actor hits and Radiance Cascades emission. */
final class HunterLaserTests {
	private HunterLaserTests() {}

	static ClassLoader loader;

	static Class<?> cls(String name) throws Exception {
		return Class.forName("project." + name, true, loader);
	}

	static void compileProject(Path proj) throws Exception {
		Path outDir = Files.createTempDirectory("hunter-lasers");
		List<String> args = new ArrayList<>(List.of("-Xlint:all", "-d", outDir.toString(), "-cp", System.getProperty("java.class.path")));
		try (Stream<Path> s = Files.walk(proj.resolve("src"))) {
			for (Path p : s.filter(p -> p.toString().endsWith(".java")).sorted().toList()) args.add(p.toString());
		}
		java.io.ByteArrayOutputStream err = new java.io.ByteArrayOutputStream();
		JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
		int rc = jc.run(null, null, err, args.toArray(new String[0]));
		TestSupport.check(rc == 0, "actor-compositor sources compile: " + err);
		TestSupport.check(!err.toString().contains("warning"), "actor-compositor compiles with zero -Xlint:all warnings: " + err);
		loader = new URLClassLoader(new URL[] {outDir.toUri().toURL()}, HunterLaserTests.class.getClassLoader());
	}

	static Object get(Object o, String f) throws Exception {
		Field fd = o.getClass().getField(f);
		return fd.get(o);
	}

	static void set(Object o, String f, Object v) throws Exception {
		o.getClass().getField(f).set(o, v);
	}

	/** Reads a public field, or a record accessor of the same name. */
	static double num(Object o, String f) throws Exception {
		try {
			return ((Number) o.getClass().getField(f).get(o)).doubleValue();
		} catch (NoSuchFieldException e) {
			return ((Number) o.getClass().getMethod(f).invoke(o)).doubleValue();
		}
	}

	@SuppressWarnings("unchecked")
	static List<Object> list(Object o, String f) throws Exception {
		return (List<Object>) get(o, f);
	}

	static Object call(Object o, String name, Class<?>[] sig, Object... args) throws Exception {
		return o.getClass().getMethod(name, sig).invoke(o, args);
	}

	static Object newArena(long seed) throws Exception {
		return cls("Arena").getConstructor(long.class).newInstance(seed);
	}

	static Object hunter(Object arena) throws Exception {
		for (Object a : list(arena, "actors")) {
			if (a.getClass().getSimpleName().equals("Hunter")) return a;
		}
		throw new AssertionError("no hunter");
	}

	/** Places every actor far away in the bottom strip and kills none; tests then position what they need. */
	static void parkActors(Object arena) throws Exception {
		double x = 40;
		for (Object a : list(arena, "actors")) {
			set(a, "x", x);
			set(a, "y", 700.0);
			x += 60;
		}
	}

	static Object trace(Object arena, Object shooter, double dx, double dy) throws Exception {
		return call(arena, "traceBouncingLaser", new Class<?>[] {cls("Actor"), double.class, double.class}, shooter, dx, dy);
	}

	@SuppressWarnings("unchecked")
	static List<Object> segs(Object beam) throws Exception {
		return (List<Object>) call(beam, "segments", new Class<?>[0]);
	}

	@SuppressWarnings("unchecked")
	static List<Object> bounces(Object beam) throws Exception {
		return (List<Object>) call(beam, "bounces", new Class<?>[0]);
	}

	static double lum(Object arena, double x, double y) throws Exception {
		Object rc = get(arena, "radiance");
		return (Double) call(rc, "sampleLuminance", new Class<?>[] {double.class, double.class}, x, y);
	}

	static void verifyHunterLasers(Path workspaceRoot) throws Exception {
		Path proj = workspaceRoot.resolve("projects/actor-compositor");
		compileProject(proj);

		// 1. Specular reflection off an obstacle wall: >= 2 continuous segments, angle of incidence = angle of reflection.
		{
			Object arena = newArena(7L);
			parkActors(arena);
			List<Object> obstacles = list(arena, "obstacles");
			obstacles.clear();
			obstacles.add(new Rectangle2D.Double(500, 100, 40, 400)); // vertical wall, left face x = 500
			Object h = hunter(arena);
			set(h, "x", 300.0);
			set(h, "y", 200.0);
			double ang = Math.toRadians(30);
			Object beam = trace(arena, h, Math.cos(ang), Math.sin(ang));
			List<Object> ss = segs(beam);
			List<Object> bb = bounces(beam);
			TestSupport.check(ss.size() >= 2, "laser reflecting off an obstacle wall has >= 2 segments, got " + ss.size());
			TestSupport.check(!bb.isEmpty(), "laser records its wall bounce");
			Object b0 = bb.get(0);
			TestSupport.check(Math.abs(num(b0, "x") - 500) < 1e-6, "first bounce lies on the wall face x=500, got " + num(b0, "x"));
			TestSupport.check(num(b0, "nx") == -1 && num(b0, "ny") == 0, "left face outward normal is (-1, 0)");
			Object s0 = ss.get(0), s1 = ss.get(1);
			TestSupport.check(Math.hypot(num(s0, "x1") - num(s1, "x0"), num(s0, "y1") - num(s1, "y0")) < 0.5,
					"reflected segment starts where the incident segment ends (continuous polyline)");
			double inDot = num(s0, "dx") * num(b0, "nx") + num(s0, "dy") * num(b0, "ny");
			double outDot = num(s1, "dx") * num(b0, "nx") + num(s1, "dy") * num(b0, "ny");
			TestSupport.check(Math.abs(inDot + outDot) < 1e-9, "incident . n == -reflected . n (" + inDot + " vs " + outDot + ")");
			TestSupport.check(Math.abs(num(s1, "dx") + Math.cos(ang)) < 1e-9 && Math.abs(num(s1, "dy") - Math.sin(ang)) < 1e-9,
					"reflection off a vertical wall flips dx and keeps dy");
			// Grazing reflection off a horizontal face keeps the tangential component.
			obstacles.clear();
			obstacles.add(new Rectangle2D.Double(200, 400, 500, 40));
			set(h, "x", 250.0);
			set(h, "y", 250.0);
			double a2 = Math.toRadians(55);
			Object beam2 = trace(arena, h, Math.cos(a2), Math.sin(a2));
			List<Object> bb2 = bounces(beam2);
			TestSupport.check(!bb2.isEmpty() && num(bb2.get(0), "ny") == -1, "top face outward normal is (0, -1)");
			List<Object> ss2 = segs(beam2);
			TestSupport.check(Math.abs(num(ss2.get(1), "dx") - Math.cos(a2)) < 1e-9 && Math.abs(num(ss2.get(1), "dy") + Math.sin(a2)) < 1e-9,
					"reflection off a horizontal wall flips dy and keeps dx");
		}

		// 2. Multi-bounce ricochet against the arena bounds respects the max bounce count and length cap.
		{
			Object arena = newArena(7L);
			parkActors(arena);
			list(arena, "obstacles").clear();
			Object h = hunter(arena);
			set(h, "x", 480.0);
			set(h, "y", 300.0);
			Object beam = trace(arena, h, Math.cos(Math.toRadians(23)), Math.sin(Math.toRadians(23)));
			int maxB = ((Number) cls("Arena").getField("LASER_MAX_BOUNCES").get(null)).intValue();
			double maxLen = cls("Arena").getField("LASER_MAX_LENGTH").getDouble(null);
			List<Object> bb = bounces(beam);
			List<Object> ss = segs(beam);
			TestSupport.check(bb.size() >= 2, "beam ricochets off the arena bounds at least twice, got " + bb.size());
			TestSupport.check(bb.size() <= maxB, "bounces respect max " + maxB + ", got " + bb.size());
			TestSupport.check(ss.size() == bb.size() + 1, "one segment per bounce plus the final segment");
			TestSupport.check(num(beam, "totalLength") <= maxLen + 1e-6, "total beam length capped at " + maxLen);
			for (Object b : bb) {
				double bx = num(b, "x"), by = num(b, "y");
				boolean onBound = Math.abs(bx) < 1e-6 || Math.abs(bx - 960) < 1e-6 || Math.abs(by) < 1e-6 || Math.abs(by - 720) < 1e-6;
				TestSupport.check(onBound, "bounce lies on an arena bound: " + bx + "," + by);
			}
			for (int i = 1; i < ss.size(); i++) {
				Object p = ss.get(i - 1), q = ss.get(i);
				TestSupport.check(Math.hypot(num(p, "x1") - num(q, "x0"), num(p, "y1") - num(q, "y0")) < 0.5, "ricochet segments are continuous");
			}
			// A shallow beam travels far: total length reaches the cap when bounces run out.
			Object shallow = trace(arena, h, 1, 0.02);
			TestSupport.check(bounces(shallow).size() <= maxB, "shallow beam respects max bounces");
		}

		// 3. Beam terminates on a non-shooter actor and the hit is registered.
		{
			Object arena = newArena(7L);
			parkActors(arena);
			list(arena, "obstacles").clear();
			Object h = hunter(arena);
			set(h, "x", 200.0);
			set(h, "y", 300.0);
			set(h, "heading", 0.0);
			Object prey = null;
			for (Object a : list(arena, "actors")) {
				if (a.getClass().getSimpleName().equals("Scout")) { prey = a; break; }
			}
			set(prey, "x", 420.0);
			set(prey, "y", 300.0);
			int hpBefore = ((Number) get(prey, "health")).intValue();
			int scoreBefore = ((Number) get(h, "score")).intValue();
			Object beam = trace(arena, h, 1, 0);
			TestSupport.check(((Number) get(beam, "hitActorId")).intValue() == ((Number) get(prey, "id")).intValue(), "trace reports the actor hit");
			TestSupport.check(segs(beam).size() == 1, "beam terminates at the actor (single segment)");
			TestSupport.check(Math.abs(num(beam, "hitX") - (420 - num(prey, "radius"))) < 1e-6, "hit point lies on the actor circle");
			// An actor behind a wall is not hit: the wall wins.
			list(arena, "obstacles").add(new Rectangle2D.Double(320, 250, 30, 100));
			Object blocked = trace(arena, h, 1, 0);
			TestSupport.check(((Number) get(blocked, "hitActorId")).intValue() < 0 && !bounces(blocked).isEmpty(), "wall in front of the actor blocks the beam and bounces it");
			list(arena, "obstacles").clear();
			Object fired = call(arena, "fireLaser", new Class<?>[] {cls("Actor"), int.class}, h, get(prey, "id"));
			TestSupport.check(((Number) get(fired, "hitActorId")).intValue() == ((Number) get(prey, "id")).intValue(), "fired laser hits the prey ahead");
			TestSupport.check(((Number) get(prey, "health")).intValue() < hpBefore, "laser hit damages the struck actor");
			TestSupport.check(((Number) get(h, "score")).intValue() == scoreBefore + 1, "laser hit scores for the hunter");
			TestSupport.check(((Number) get(arena, "laserHits")).intValue() == 1 && list(arena, "lasers").size() == 1, "hit and active beam registered");
			TestSupport.check(num(prey, "actionFlash") > 0, "struck actor flashes");
		}

		// 4. An active laser injects radiance, including around a corner via a bounced segment.
		{
			Object arena = newArena(7L);
			List<Object> actors = list(arena, "actors");
			double ax = 40;
			for (Object a : actors) {
				set(a, "x", ax);
				set(a, "y", 20.0); // park everyone along the top edge, away from the test beams
				ax += 50;
			}
			List<Object> obstacles = list(arena, "obstacles");
			obstacles.clear();
			// Vertical wall from the top edge down to y=450, leaving a gap above the bottom edge.
			obstacles.add(new Rectangle2D.Double(500, 0, 30, 640));
			Object h = hunter(arena);
			set(h, "x", 300.0);
			set(h, "y", 560.0);
			set(h, "heading", Math.toRadians(35));
			call(arena, "updateRadiance", new Class<?>[0]);
			// Probe on the far (right) side of the wall, on the path of the segment reflected off the bottom edge.
			double px = 800, py = 530;
			double before = lum(arena, px, py);
			double beforeNear = lum(arena, 420, 640);
			Object beam = call(arena, "fireLaser", new Class<?>[] {cls("Actor"), int.class}, h, -1);
			List<Object> bs = bounces(beam);
			TestSupport.check(!bs.isEmpty(), "test beam bounces off the bottom edge");
			TestSupport.check(Math.abs(num(bs.get(0), "y") - 720) < 1e-6, "first bounce is on the bottom arena edge");
			TestSupport.check(((Number) get(beam, "hitActorId")).intValue() < 0, "test beam does not terminate on an actor: " + get(beam, "hitActorName"));
			boolean occ = (Boolean) call(arena, "occluded", new Class<?>[] {double.class, double.class, double.class, double.class}, 300.0, 560.0, px, py);
			TestSupport.check(occ, "probe point is around the corner (occluded) from the muzzle");
			call(arena, "updateRadiance", new Class<?>[0]);
			double after = lum(arena, px, py);
			double afterNear = lum(arena, 420, 640);
			System.out.println("    radiance around corner: " + before + " -> " + after + "; near first segment: " + beforeNear + " -> " + afterNear
					+ "; bounces " + bs.size() + " segments " + segs(beam).size());
			TestSupport.check(afterNear > beforeNear + 0.05, "active laser brightens the area along its first segment");
			TestSupport.check(after > before + 0.02, "bounced laser segment lights the far side of the wall (" + before + " -> " + after + ")");
			for (int i = 0; i < 40; i++) call(arena, "step", new Class<?>[] {double.class}, 1.0 / 60.0);
			TestSupport.check(list(arena, "lasers").isEmpty(), "laser beams expire after their fade duration");
		}

		// 5. Hunters actually fire during a live simulation, including bouncing shots.
		{
			int shots = 0, bounces = 0, hits = 0;
			for (long seed : new long[] {2, 5, 6, 7}) {
				Object arena = newArena(seed);
				for (int i = 0; i < 1800; i++) call(arena, "step", new Class<?>[] {double.class}, 1.0 / 60.0);
				shots += ((Number) get(arena, "laserShots")).intValue();
				bounces += ((Number) get(arena, "laserBounces")).intValue();
				hits += ((Number) get(arena, "laserHits")).intValue();
			}
			System.out.println("    live simulation (seeds 2,5,6,7; 30 s each): laser shots " + shots + ", wall bounces " + bounces + ", actor hits " + hits);
			TestSupport.check(shots > 0, "hunters fire lasers in live simulation");
			TestSupport.check(bounces > 0, "live hunter lasers bounce off walls");
			TestSupport.check(hits > 0, "live hunter lasers hit actors");
		}
		System.out.println("  HunterLaserTests: specular bounce, ricochet limit, actor hit and cascade emission verified");
	}
}
