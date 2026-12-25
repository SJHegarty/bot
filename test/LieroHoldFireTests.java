import java.lang.reflect.Field;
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
 * Regression: holding the P1 fire key (Space) must keep firing, like LIERO.EXE's MAIN_GAME loop, which fires
 * every tick that testKey(fire) is true, the weapon is available and delayLeft <= 0.
 *
 * The embedded LIERO.EXE weapon table had been decoded with the wrong field widths and without skipping the
 * 40-byte weapOrder array stored between blowAway and gravity, so e.g. the default BAZOOKA had parts=0 (no
 * projectile spawned), CHAINGUN delay=100 instead of 3 and MINIGUN delay=100 instead of 0. A held fire key
 * therefore produced one visible shot at most, or shots seconds apart.
 */
final class LieroHoldFireTests {

	private LieroHoldFireTests() {}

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

	static void compileProject(Path proj) throws Exception {
		Path outDir = Files.createTempDirectory("liero13-hold-fire");
		List<String> args = new ArrayList<>(List.of("-d", outDir.toString(), "-cp", System.getProperty("java.class.path")));
		try (Stream<Path> s = Files.walk(proj.resolve("src"))) {
			for (Path p : s.filter(p -> p.toString().endsWith(".java")).sorted().toList()) args.add(p.toString());
		}
		JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
		TestSupport.check(jc != null, "system Java compiler available for Liero 1\u2153 sources");
		int rc = jc.run(null, null, null, args.toArray(new String[0]));
		TestSupport.check(rc == 0, "Liero 1\u2153 sources compile for hold-to-fire regression");
		loader = new URLClassLoader(new URL[] {outDir.toUri().toURL()}, LieroHoldFireTests.class.getClassLoader());
	}

	/** Authentic LIERO.EXE 1.33 values (OpenLiero Game::loadWeapons layout). */
	static void verifyEmbeddedWeaponTable() throws Exception {
		Object exe = cls("LieroExeData").getMethod("embedded").invoke(null);
		Object[] w = (Object[]) get(exe, "weapons");
		TestSupport.check(w.length == 40, "embedded weapon table has 40 weapons");
		// id, parts, delay, ammo, loadingTime, speed
		int[][] expect = {
			{0, 15, 57, 5, 235, 250},   // SHOTGUN
			{1, 1, 3, 50, 315, 250},    // CHAINGUN
			{3, 1, 75, 3, 410, 200},    // BAZOOKA
			{9, 2, 2, 100, 320, 140},   // FLAMER
			{14, 1, 0, 70, 500, 260},   // MINIGUN
			{31, 1, 1, 15, 140, 220},   // UZI
			{39, 5, 5, 1, 400, 200},    // GAUSS GUN
		};
		for (int[] e : expect) {
			Object x = w[e[0]];
			String got = "parts=" + get(x, "parts") + " delay=" + get(x, "delay") + " ammo=" + get(x, "ammo")
					+ " loadingTime=" + get(x, "loadingTime") + " speed=" + get(x, "speed");
			boolean ok = (Integer) get(x, "parts") == e[1] && (Integer) get(x, "delay") == e[2]
					&& (Integer) get(x, "ammo") == e[3] && (Integer) get(x, "loadingTime") == e[4]
					&& (Integer) get(x, "speed") == e[5];
			TestSupport.check(ok, get(x, "name") + " matches LIERO.EXE (" + got + ")");
		}
		for (Object x : w) {
			TestSupport.check((Integer) get(x, "parts") >= 1, get(x, "name") + " spawns at least one projectile per shot");
		}
		int[] order = (int[]) get(exe, "weapOrder");
		TestSupport.check(order[0] == 3 && order[7] == 1 && order[39] == 21, "weapOrder matches LIERO.EXE");
	}

	static final class Session {
		Object app;
		Object game;
		List<Object> worms;
		java.lang.reflect.Method onKey;
		java.lang.reflect.Method step;

		void key(int vk, boolean down) throws Exception {
			onKey.invoke(app, vk, down);
		}

		void tick() throws Exception {
			step.invoke(app, 1.0 / 70.0);
		}
	}

	@SuppressWarnings("unchecked")
	static Session startMatch(Path proj) throws Exception {
		Session s = new Session();
		Class<?> appCls = cls("LieroOneThirdApp");
		s.app = appCls.getConstructor().newInstance();
		Class<?> ctxCls = Class.forName("studio.StudioContext");
		Object ctx = ctxCls.getConstructor(Path.class, long.class).newInstance(proj, 1337L);
		appCls.getMethod("init", ctxCls).invoke(s.app, ctx);
		s.onKey = appCls.getMethod("onKey", int.class, boolean.class);
		s.step = appCls.getMethod("step", double.class);
		s.game = appCls.getMethod("game").invoke(s.app);
		s.worms = (List<Object>) get(s.game, "worms");
		for (int i = 0; i < 5; i++) s.tick();
		s.key(10, true); s.tick(); s.key(10, false);
		for (int i = 0; i < 5; i++) s.tick();
		s.key(10, true); s.tick(); s.key(10, false);
		for (int i = 0; i < 30; i++) s.tick();
		Object state = appCls.getMethod("state").invoke(s.app);
		TestSupport.check("IN_GAME".equals(String.valueOf(state)), "match started through menu and weapon select (" + state + ")");
		return s;
	}

	static Object[] weapons(Session s) throws Exception {
		return (Object[]) get(get(s.game, "exe"), "weapons");
	}

	static void equip(Session s, int wid) throws Exception {
		Object p1 = s.worms.get(0);
		Object[] ws = (Object[]) get(p1, "weapons");
		set(ws[0], "id", wid);
		set(ws[0], "ammo", Math.max(1, (Integer) get(weapons(s)[wid], "ammo")));
		set(ws[0], "available", true);
		set(ws[0], "loadingLeft", 0);
		set(ws[0], "delayLeft", 0);
		set(p1, "currentWeapon", 0);
	}

	static int usedWObjects(Session s) throws Exception {
		int n = 0;
		for (Object o : (List<?>) get(s.game, "wobjects")) if ((Boolean) get(o, "used")) n++;
		return n;
	}

	/**
	 * Holds Space for {@code ticks} ticks (with X11-style auto-repeat KEY_PRESSED events when {@code repeats}),
	 * counting shots as drops of the current weapon's ammo. Returns {shots, ticks where a projectile existed,
	 * shots after the weapon reloaded}.
	 */
	static int[] holdFire(Session s, int ticks, boolean repeats) throws Exception {
		Object p1 = s.worms.get(0);
		Object[] ws = (Object[]) get(p1, "weapons");
		Object ww = ws[0];
		int shots = 0, projectileTicks = 0, shotsAfterReload = 0;
		boolean reloaded = false, wasAvailable = true;
		int prevAmmo = (Integer) get(ww, "ammo");
		s.key(32, true);
		for (int t = 0; t < ticks; t++) {
			if (repeats && t > 0 && t % 3 == 0) {
				s.key(32, true); // auto-repeat press while physically held
			}
			set(p1, "health", 100);
			set(p1, "visible", true);
			s.tick();
			boolean avail = (Boolean) get(ww, "available");
			if (!wasAvailable && avail) reloaded = true;
			wasAvailable = avail;
			int ammo = (Integer) get(ww, "ammo");
			if (ammo < prevAmmo) {
				shots++;
				if (reloaded) shotsAfterReload++;
			}
			prevAmmo = ammo;
			if (usedWObjects(s) > 0) projectileTicks++;
		}
		s.key(32, false);
		s.tick();
		return new int[] {shots, projectileTicks, shotsAfterReload};
	}

	static void verifyHoldingSpaceKeepsFiring(Path proj) throws Exception {
		// CHAINGUN (delay 3, ammo 50), MINIGUN (delay 0, ammo 70), UZI (delay 1, ammo 15), FLAMER (delay 2)
		int[] rapid = {1, 14, 31, 9};
		for (int wid : rapid) {
			for (boolean repeats : new boolean[] {false, true}) {
				Session s = startMatch(proj);
				equip(s, wid);
				String name = String.valueOf(get(weapons(s)[wid], "name"));
				int[] r = holdFire(s, 900, repeats);
				String label = name + (repeats ? " (with auto-repeat presses)" : "");
				TestSupport.check(r[0] >= 30, "holding Space keeps firing " + label + ": " + r[0] + " shots in 900 ticks");
				TestSupport.check(r[1] >= 30, "held " + label + " shots spawn visible projectiles (" + r[1] + " ticks with projectiles)");
				TestSupport.check(r[2] >= 10, "held " + label + " resumes firing after reload: " + r[2] + " shots after reload");
			}
		}
		// Single-shot BAZOOKA (the default first weapon, ammo 3, delay 75) fires again after its delay while held.
		Session s = startMatch(proj);
		equip(s, 3);
		int[] r = holdFire(s, 300, false);
		TestSupport.check(r[0] >= 3, "holding Space fires BAZOOKA repeatedly: " + r[0] + " shots in 300 ticks");
		TestSupport.check(r[1] >= 3, "held BAZOOKA shots spawn projectiles (" + r[1] + " ticks with projectiles)");

		// Releasing Space stops firing: one press, release next tick, then wait.
		Session tap = startMatch(proj);
		equip(tap, 14);
		Object p1 = tap.worms.get(0);
		Object ww = ((Object[]) get(p1, "weapons"))[0];
		tap.key(32, true);
		tap.tick();
		tap.key(32, false);
		int ammoAfterTap = (Integer) get(ww, "ammo");
		for (int t = 0; t < 60; t++) {
			set(p1, "health", 100);
			tap.tick();
		}
		TestSupport.check((Integer) get(ww, "ammo") == ammoAfterTap, "releasing Space stops MINIGUN fire (ammo " + ammoAfterTap
				+ " -> " + get(ww, "ammo") + ")");
	}

	static void verifyHoldFire(Path workspaceRoot) throws Exception {
		Path proj = workspaceRoot.resolve("projects").resolve("liero-1-third");
		compileProject(proj);
		verifyEmbeddedWeaponTable();
		verifyHoldingSpaceKeepsFiring(proj);
		System.out.println("PASS Liero 1\u2153 holding Space keeps firing (CHAINGUN, MINIGUN, UZI, FLAMER, BAZOOKA; reload + auto-repeat)");
	}
}
