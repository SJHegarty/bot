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
 * Liero 1⅓ localized explosion flashes: explosions with flash &gt; 0 spawn world-space radial 32-bit RGB
 * flashes instead of the global whole-screen palette whiteout. Nearby viewports show a smooth radial glow,
 * distant viewports and the bottom minimap band are untouched, the glow crosses the left/right seam, and
 * flashes decay and clean themselves up.
 */
final class LieroLocalFlashTests {

	private LieroLocalFlashTests() {}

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
	static List<Object> list(Object o, String field) throws Exception {
		return (List<Object>) get(o, field);
	}

	static Object call(Object o, String m, Class<?>[] sig, Object... args) throws Exception {
		return o.getClass().getMethod(m, sig).invoke(o, args);
	}

	static void compileProject(Path proj) throws Exception {
		Path outDir = Files.createTempDirectory("liero13-flash");
		List<String> args = new ArrayList<>(List.of("-d", outDir.toString(), "-cp", System.getProperty("java.class.path")));
		try (Stream<Path> s = Files.walk(proj.resolve("src"))) {
			for (Path p : s.filter(p -> p.toString().endsWith(".java")).sorted().toList()) args.add(p.toString());
		}
		JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
		TestSupport.check(jc != null, "system Java compiler available for Liero 1\u2153 sources");
		int rc = jc.run(null, null, null, args.toArray(new String[0]));
		TestSupport.check(rc == 0, "Liero 1\u2153 sources compile for local flash tests");
		loader = new URLClassLoader(new URL[] {outDir.toUri().toURL(), proj.resolve("resources").toUri().toURL()},
				LieroLocalFlashTests.class.getClassLoader());
	}

	static final class Sim {
		Object exe, vga, settings, game;
		int levelW, levelH;
	}

	static Sim newSim(Path assets, long seed, int cols, int rows) throws Exception {
		Sim s = new Sim();
		s.exe = cls("LieroExeData").getMethod("embedded").invoke(null);
		Object sprites = cls("LieroSprites").getMethod("load", Path.class, long.class).invoke(null, assets.resolve("LIERO.CHR"), seed);
		Object sb = cls("LieroSoundBank").getMethod("load", Path.class).invoke(null, assets.resolve("LIERO.SND"));
		s.vga = cls("LieroVga").getConstructor(s.exe.getClass()).newInstance(s.exe);
		Object audio = cls("LieroAudio").getConstructor(sb.getClass()).newInstance(sb);
		Object input = cls("LieroInput").getConstructor().newInstance();
		s.settings = cls("LieroSettings").getConstructor().newInstance();
		Object rand = cls("LieroRand").getConstructor(long.class).newInstance(seed);
		cls("LieroSettings").getMethod("load", Path.class, Path.class, rand.getClass())
				.invoke(s.settings, assets.resolve("LIERO.OPT"), assets.resolve("NAMES.DAT"), rand);
		for (Object w : (Object[]) get(s.settings, "wormSettings")) set(w, "controller", 1);
		cls("LieroSettings").getMethod("setSplitGrid", int.class, int.class).invoke(s.settings, cols, rows);
		set(s.settings, "map", true);
		s.game = cls("LieroGame").getConstructors()[0].newInstance(s.exe, sprites, audio, input, s.vga, s.settings, seed);
		call(s.game, "generateOrLoadLevel", new Class<?>[] {Path.class}, assets);
		call(s.game, "startNewGame", new Class<?>[] {Path.class}, assets);
		set(s.game, "gameStarted", true);
		Object level = get(s.game, "level");
		s.levelW = (Integer) get(level, "width");
		s.levelH = (Integer) get(level, "height");
		// Keep the scene static: no explosion sprites / particles that could change between renders.
		for (Object o : list(s.game, "sobjects")) set(o, "used", false);
		return s;
	}

	static int[] rgb(Sim s) throws Exception {
		return ((int[]) get(s.vga, "rgbScreen")).clone();
	}

	static void render(Sim s) throws Exception {
		call(s.game, "renderInGame", new Class<?>[0]);
	}

	static void frame(Sim s) throws Exception {
		call(s.game, "processFrame", new Class<?>[0]);
	}

	static int flashCount(Sim s) throws Exception {
		return (Integer) call(s.game, "activeLocalFlashCount", new Class<?>[0]);
	}

	static void trigger(Sim s, int x, int y, int intensity) throws Exception {
		call(s.game, "triggerLocalFlash", new Class<?>[] {int.class, int.class, int.class}, x, y, intensity);
	}

	static void clearFlashes(Sim s) throws Exception {
		call(s.game, "clearLocalFlashes", new Class<?>[0]);
	}

	static int[] rect(Object vp) throws Exception {
		return new int[] {(Integer) get(vp, "rectX1"), (Integer) get(vp, "rectY1"), (Integer) get(vp, "rectW"), (Integer) get(vp, "rectH")};
	}

	/** Points a viewport's camera so that world (wx, wy) is at the viewport centre. */
	static void lookAt(Sim s, Object vp, int wx, int wy) throws Exception {
		int[] r = rect(vp);
		int vx = ((wx - (r[2] >> 1)) % s.levelW + s.levelW) % s.levelW;
		int vy = Math.max(0, Math.min(s.levelH - r[3], wy - (r[3] >> 1)));
		set(vp, "x", vx);
		set(vp, "y", vy);
		set(vp, "shake", 0);
	}

	/** Screen position of world (wx, wy) in a viewport. */
	static int[] screenOf(Sim s, Object vp, int wx, int wy) throws Exception {
		int[] r = rect(vp);
		int vx = (Integer) get(vp, "x");
		int vy = (Integer) get(vp, "y");
		int d = ((wx - vx) % s.levelW + s.levelW) % s.levelW;
		if (d >= s.levelW / 2) d -= s.levelW;
		return new int[] {r[0] + d, r[1] + wy - vy};
	}

	static int lum(int c) {
		return ((c >> 16) & 0xFF) + ((c >> 8) & 0xFF) + (c & 0xFF);
	}

	static int changedIn(int[] a, int[] b, int w, int x0, int y0, int x1, int y1) {
		int n = 0;
		for (int y = y0; y < y1; y++) {
			for (int x = x0; x < x1; x++) {
				if (a[y * w + x] != b[y * w + x]) n++;
			}
		}
		return n;
	}

	static int width(Sim s) throws Exception {
		return (Integer) get(s.vga, "width");
	}

	static int height(Sim s) throws Exception {
		return (Integer) get(s.vga, "height");
	}

	static int highFlashSObject(Sim s) throws Exception {
		Object[] so = (Object[]) get(s.exe, "sObjects");
		int best = -1, bestFlash = 0;
		for (int i = 0; i < so.length; i++) {
			int f = (Integer) get(so[i], "flash");
			if (f > bestFlash) {
				bestFlash = f;
				best = i;
			}
		}
		TestSupport.check(best >= 0, "an sObject type with flash > 0 exists");
		return best;
	}

	static void verifyNoGlobalFlash(Path assets) throws Exception {
		Sim s = newSim(assets, 77L, 8, 8);
		int id = highFlashSObject(s);
		int flash = (Integer) get(((Object[]) get(s.exe, "sObjects"))[id], "flash");
		render(s);
		int[] before = rgb(s);
		Object pal = get(s.vga, "pal");
		Object origpal = get(s.vga, "origpal");
		call(s.game, "createSObject", new Class<?>[] {int.class, int.class, int.class, cls("LieroGame$Worm")}, id, 250, 170, null);
		TestSupport.check(flashCount(s) == 1, "high-flash explosion spawns one local flash (got " + flashCount(s) + ")");
		TestSupport.check((Integer) get(s.vga, "screenFlash") == 0, "high-flash explosion does not set the global screenFlash");
		frame(s);
		TestSupport.check((Integer) get(s.vga, "screenFlash") == 0, "screenFlash stays 0 after the next tick");
		boolean samePal = true;
		for (int i = 0; i < 256 && samePal; i++) {
			samePal = Array_eq(pal, origpal, i);
		}
		TestSupport.check(samePal, "global palette is not lit up by the explosion flash");
		System.out.println("  no global whiteout: sObject " + id + " flash=" + flash + " -> local flashes=" + flashCount(s) + ", screenFlash=0, palette unchanged");
		// Match reset clears flashes.
		call(s.game, "startNewGame", new Class<?>[] {Path.class}, assets);
		TestSupport.check(flashCount(s) == 0, "match start clears local flashes");
		trigger(s, 10, 10, 5);
		call(s.game, "clearEntities", new Class<?>[0]);
		TestSupport.check(flashCount(s) == 0, "clearEntities clears local flashes");
		TestSupport.check(before.length > 0, "baseline render captured");
	}

	static boolean Array_eq(Object pal, Object orig, int i) throws Exception {
		int[] a = (int[]) get(pal, "r"), b = (int[]) get(orig, "r");
		int[] c = (int[]) get(pal, "g"), d = (int[]) get(orig, "g");
		int[] e = (int[]) get(pal, "b"), f = (int[]) get(orig, "b");
		return a[i] == b[i] && c[i] == d[i] && e[i] == f[i];
	}

	/**
	 * Estimates the additive light strength applied to a pixel from its before/after colours: addLightRgb moves each
	 * channel towards the light colour by amount/255 of the remaining headroom, so this normalises out terrain colour.
	 */
	static int lightAmount(int before, int after) {
		int light = 0xFFF4DC;
		double sum = 0;
		int n = 0;
		for (int ch = 0; ch < 3; ch++) {
			int shift = 16 - 8 * ch;
			int d = (before >> shift) & 0xFF;
			int v = (after >> shift) & 0xFF;
			int target = Math.max(d, (light >> shift) & 0xFF);
			if (target - d < 24) continue;
			sum += (v - d) * 255.0 / (target - d);
			n++;
		}
		return n == 0 ? 0 : (int) Math.round(sum / n);
	}

	static void verifyLocalGlowAndDistantViewports(Path assets) throws Exception {
		Sim s = newSim(assets, 4242L, 8, 8);
		List<Object> vps = list(s.game, "viewports");
		TestSupport.check(vps.size() == 64, "8x8 match has 64 viewports");
		int fx = 250, fy = 175;
		// Viewport 0 looks straight at the blast; every other viewport looks at the opposite side of the map.
		lookAt(s, vps.get(0), fx, fy);
		int farX = (fx + s.levelW / 2) % s.levelW;
		for (int i = 1; i < vps.size(); i++) lookAt(s, vps.get(i), farX, fy);
		clearFlashes(s);
		render(s);
		int[] base = rgb(s);
		trigger(s, fx, fy, 8);
		render(s);
		int[] lit = rgb(s);
		int w = width(s), h = height(s);

		// Falloff is sampled with a smaller flash (intensity 3, radius 28 + 27 + 6 = 61) that fits inside the 158px viewport.
		clearFlashes(s);
		trigger(s, fx, fy, 3);
		render(s);
		int[] lit3 = rgb(s);
		int[] c = screenOf(s, vps.get(0), fx, fy);
		int centre = lum(lit3[c[1] * w + c[0]]) - lum(base[c[1] * w + c[0]]);
		int radius = 28 + 3 * 9 + 6;
		int midX = c[0] + radius / 2;
		int mid = lum(lit3[c[1] * w + midX]) - lum(base[c[1] * w + midX]);
		int outX = c[0] + radius + 4;
		int[] r0 = rect(vps.get(0));
		TestSupport.check(outX < r0[0] + r0[2], "outside-radius sample lies inside viewport 0");
		int outside = lum(lit3[c[1] * w + outX]) - lum(base[c[1] * w + outX]);
		TestSupport.check(centre > 150, "blast centre brightens strongly (delta " + centre + ")");
		TestSupport.check(mid > 0 && mid < centre, "mid-radius brightens less than the centre (mid " + mid + ", centre " + centre + ")");
		TestSupport.check(outside == 0, "pixel outside the flash radius is unchanged (delta " + outside + ")");
		// Monotonic falloff along the row from the centre outwards (allow small rounding noise).
		int prev = lightAmount(base[c[1] * w + c[0]], lit3[c[1] * w + c[0]]);
		int inversions = 0;
		for (int dx = 1; dx <= radius + 2; dx++) {
			int d = lightAmount(base[c[1] * w + c[0] + dx], lit3[c[1] * w + c[0] + dx]);
			if (d > prev + 3) inversions++;
			prev = d;
		}
		TestSupport.check(inversions == 0, "radial falloff decreases smoothly from the centre (" + inversions + " inversions)");
		// Distant / band checks use the big flash (intensity 8) rendered above.
		int nearChanged = changedIn(lit, base, w, r0[0], r0[1], r0[0] + r0[2], r0[1] + r0[3]);
		TestSupport.check(nearChanged > 1000, "viewport looking at the blast shows the glow (" + nearChanged + " px changed)");

		int distantChanged = 0;
		for (int i = 1; i < vps.size(); i++) {
			int[] r = rect(vps.get(i));
			distantChanged += changedIn(lit, base, w, r[0], r[1], r[0] + r[2], r[1] + r[3]);
		}
		TestSupport.check(distantChanged == 0, "distant 8x8 viewports have zero pixel delta (changed " + distantChanged + ")");

		int gridBottom = 8 * 200;
		int bandChanged = changedIn(lit, base, w, 0, gridBottom, w, h);
		TestSupport.check(bandChanged == 0, "bottom minimap band has zero pixel delta (changed " + bandChanged + ")");
		// Nothing outside viewport rectangles at all (dividers included).
		int total = changedIn(lit, base, w, 0, 0, w, h);
		TestSupport.check(total == nearChanged, "flash only changes pixels inside the viewport looking at it (" + total + " vs " + nearChanged + ")");
		System.out.println("  local glow: centre +" + centre + ", mid-radius +" + mid + ", outside +" + outside
				+ "; near viewport px changed " + nearChanged + ", distant viewports changed " + distantChanged + ", minimap band changed " + bandChanged);

		// 4x4 as well.
		Sim s4 = newSim(assets, 99L, 4, 4);
		List<Object> v4 = list(s4.game, "viewports");
		lookAt(s4, v4.get(0), fx, fy);
		for (int i = 1; i < v4.size(); i++) lookAt(s4, v4.get(i), farX, fy);
		clearFlashes(s4);
		render(s4);
		int[] b4 = rgb(s4);
		trigger(s4, fx, fy, 8);
		render(s4);
		int[] l4 = rgb(s4);
		int w4 = width(s4);
		int[] rr = rect(v4.get(0));
		int near4 = changedIn(l4, b4, w4, rr[0], rr[1], rr[0] + rr[2], rr[1] + rr[3]);
		int far4 = 0;
		for (int i = 1; i < v4.size(); i++) {
			int[] r = rect(v4.get(i));
			far4 += changedIn(l4, b4, w4, r[0], r[1], r[0] + r[2], r[1] + r[3]);
		}
		int band4 = changedIn(l4, b4, w4, 0, 4 * 200, w4, height(s4));
		TestSupport.check(near4 > 1000 && far4 == 0 && band4 == 0, "4x4: near viewport lit (" + near4 + "), distant " + far4 + ", band " + band4);
		System.out.println("  4x4: near viewport px changed " + near4 + ", distant changed " + far4 + ", minimap band changed " + band4);
	}

	static void verifySeamWrap(Path assets) throws Exception {
		Sim s = newSim(assets, 31337L, 4, 4);
		List<Object> vps = list(s.game, "viewports");
		Object vp = vps.get(0);
		// Look at the right edge / seam: centre the camera on x = levelW - 2.
		lookAt(s, vp, s.levelW - 2, 175);
		for (int i = 1; i < vps.size(); i++) lookAt(s, vps.get(i), s.levelW / 2, 60);
		clearFlashes(s);
		render(s);
		int[] base = rgb(s);
		trigger(s, 2, 175, 8);
		render(s);
		int[] lit = rgb(s);
		int w = width(s);
		int[] pRight = screenOf(s, vp, s.levelW - 2, 175);
		int[] pLeft = screenOf(s, vp, 2, 175);
		int dRight = lum(lit[pRight[1] * w + pRight[0]]) - lum(base[pRight[1] * w + pRight[0]]);
		int dLeft = lum(lit[pLeft[1] * w + pLeft[0]]) - lum(base[pLeft[1] * w + pLeft[0]]);
		TestSupport.check(dLeft > 150, "flash near x=2 lights its own centre across the seam (delta " + dLeft + ")");
		TestSupport.check(dRight > 100, "flash near x=2 brightens pixels near x=level.width-2 (delta " + dRight + ")");
		TestSupport.check(Math.abs(pLeft[0] - pRight[0]) == 4, "seam samples are 4px apart on screen (" + pRight[0] + ", " + pLeft[0] + ")");
		int[] r = rect(vp);
		int seamX = screenOf(s, vp, 0, 175)[0];
		TestSupport.check(seamX > r[0] && seamX < r[0] + r[2], "viewport straddles the seam (seam at screen x " + seamX + ")");
		System.out.println("  seam wrap: flash x=2 -> delta at x=2 +" + dLeft + ", delta at x=" + (s.levelW - 2) + " +" + dRight);
	}

	static void decay(Sim s) throws Exception {
		java.lang.reflect.Method m = s.game.getClass().getDeclaredMethod("decayLocalFlashes");
		m.setAccessible(true);
		m.invoke(s.game);
	}

	static void verifyDecay(Path assets) throws Exception {
		Sim s = newSim(assets, 5L, 2, 1);
		List<Object> vps = list(s.game, "viewports");
		for (Object v : vps) lookAt(s, v, 200, 150);
		clearFlashes(s);
		render(s);
		int[] base = rgb(s);
		int w = width(s);
		int[] c = screenOf(s, vps.get(0), 200, 150);
		trigger(s, 200, 150, 8);
		TestSupport.check(flashCount(s) == 1, "trigger adds a flash");
		int last = Integer.MAX_VALUE;
		int steps = 0;
		StringBuilder sb = new StringBuilder();
		while (flashCount(s) > 0 && steps < 50) {
			render(s);
			int[] cur = rgb(s);
			int delta = lum(cur[c[1] * w + c[0]]) - lum(base[c[1] * w + c[0]]);
			sb.append(' ').append(delta);
			if (steps == 0) TestSupport.check(delta > 150, "flash is bright on detonation (delta " + delta + ")");
			TestSupport.check(delta <= last, "flash brightness never increases while decaying");
			last = delta;
			steps++;
			decay(s);
		}
		TestSupport.check(flashCount(s) == 0, "flashes clean up after their duration");
		TestSupport.check(steps >= 3 && steps <= 12, "flash 8 decays briskly over a few ticks (ticks " + steps + ")");
		render(s);
		int[] end = rgb(s);
		int left = changedIn(base, end, w, 0, 0, w, height(s));
		TestSupport.check(left == 0, "after decay the frame matches the unflashed frame (changed " + left + ")");

		// Through the real tick: processFrame decays flashes (gameplay may add new ones, so compare counts loosely).
		Sim t = newSim(assets, 6L, 2, 1);
		clearFlashes(t);
		trigger(t, 250, 150, 4);
		for (int i = 0; i < 12; i++) frame(t);
		// Gameplay may spawn its own explosion flashes, so check our flash object is gone rather than the count.
		TestSupport.check(!hasFlashAt(t, 250, 150), "processFrame decays and removes local flashes");
		System.out.println("  decay: centre brightness per tick:" + sb + "; removed after " + steps + " ticks");
	}

	static boolean hasFlashAt(Sim t, int x, int y) throws Exception {
		Field f = t.game.getClass().getDeclaredField("localFlashes");
		f.setAccessible(true);
		Object[] arr = (Object[]) f.get(t.game);
		for (int i = 0; i < flashCount(t); i++) {
			Object lf = arr[i];
			Field fx = lf.getClass().getDeclaredField("x"), fy = lf.getClass().getDeclaredField("y");
			fx.setAccessible(true);
			fy.setAccessible(true);
			if (fx.getInt(lf) == x && fy.getInt(lf) == y) return true;
		}
		return false;
	}

	static void verifyLocalFlash(Path workspaceRoot) throws Exception {
		Path proj = workspaceRoot.resolve("projects/liero-1-third");
		Path assets = proj.resolve("assets");
		compileProject(proj);
		verifyNoGlobalFlash(assets);
		verifyLocalGlowAndDistantViewports(assets);
		verifySeamWrap(assets);
		verifyDecay(assets);
		System.out.println("[PASS] Liero 1\u2153 localized explosion flashes: no global whiteout, radial glow only in nearby viewports, seam wrap, decay");
	}
}
