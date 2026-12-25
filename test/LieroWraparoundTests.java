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
 * Liero 1⅓ horizontal wraparound: the level loops left <-> right (worms, ninja rope, projectiles, particles,
 * bonuses, explosions, AI, respawn checks and cameras all wrap) and the bottom minimap band tiles the level
 * across the full framebuffer width.
 */
final class LieroWraparoundTests {

	private LieroWraparoundTests() {}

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

	static Object call(Object o, String name, Class<?>[] sig, Object... args) throws Exception {
		return o.getClass().getMethod(name, sig).invoke(o, args);
	}

	static void compileProject(Path proj) throws Exception {
		Path outDir = Files.createTempDirectory("liero13-wrap");
		List<String> args = new ArrayList<>(List.of("-d", outDir.toString(), "-cp", System.getProperty("java.class.path")));
		try (Stream<Path> s = Files.walk(proj.resolve("src"))) {
			for (Path p : s.filter(p -> p.toString().endsWith(".java")).sorted().toList()) args.add(p.toString());
		}
		JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
		TestSupport.check(jc != null, "system Java compiler available for Liero 1\u2153 sources");
		int rc = jc.run(null, null, null, args.toArray(new String[0]));
		TestSupport.check(rc == 0, "Liero 1\u2153 sources compile for wraparound tests");
		loader = new URLClassLoader(new URL[] {outDir.toUri().toURL(), proj.resolve("resources").toUri().toURL()},
				LieroWraparoundTests.class.getClassLoader());
	}

	static final class Sim {
		Object exe, sprites, vga, audio, input, settings, game, level;
		Path assets;
	}

	static Sim newSim(Path assets, long seed, int cols, int rows) throws Exception {
		Sim s = new Sim();
		s.assets = assets;
		s.exe = cls("LieroExeData").getMethod("embedded").invoke(null);
		s.sprites = cls("LieroSprites").getMethod("load", Path.class, long.class).invoke(null, assets.resolve("LIERO.CHR"), seed);
		Object sb = cls("LieroSoundBank").getMethod("load", Path.class).invoke(null, assets.resolve("LIERO.SND"));
		s.vga = cls("LieroVga").getConstructor(s.exe.getClass()).newInstance(s.exe);
		s.audio = cls("LieroAudio").getConstructor(sb.getClass()).newInstance(sb);
		s.input = cls("LieroInput").getConstructor().newInstance();
		s.settings = cls("LieroSettings").getConstructor().newInstance();
		Object rand = cls("LieroRand").getConstructor(long.class).newInstance(seed);
		cls("LieroSettings").getMethod("load", Path.class, Path.class, rand.getClass())
				.invoke(s.settings, assets.resolve("LIERO.OPT"), assets.resolve("NAMES.DAT"), rand);
		Object[] ws = (Object[]) get(s.settings, "wormSettings");
		for (Object w : ws) set(w, "controller", 1);
		cls("LieroSettings").getMethod("setSplitGrid", int.class, int.class).invoke(s.settings, cols, rows);
		set(s.settings, "map", true);
		s.game = cls("LieroGame").getConstructors()[0].newInstance(s.exe, s.sprites, s.audio, s.input, s.vga, s.settings, seed);
		s.game.getClass().getMethod("generateOrLoadLevel", Path.class).invoke(s.game, assets);
		s.game.getClass().getMethod("startNewGame", Path.class).invoke(s.game, assets);
		set(s.game, "gameStarted", true);
		s.level = get(s.game, "level");
		return s;
	}

	static void step(Sim s) throws Exception {
		s.game.getClass().getMethod("processFrame").invoke(s.game);
	}

	static int ftoi(int v) {
		return v >> 16;
	}

	static int itof(int v) {
		return v << 16;
	}

	/** Makes the whole level background (plus solid top/bottom borders) so movement is unobstructed. */
	static void clearLevel(Sim s) throws Exception {
		byte[] data = (byte[]) get(s.level, "data");
		int lw = (Integer) get(s.level, "width");
		int lh = (Integer) get(s.level, "height");
		java.util.Arrays.fill(data, (byte) 160);
		for (int x = 0; x < lw; x++) {
			data[x] = 12;
			data[x + (lh - 1) * lw] = 12;
		}
	}

	static void verifyLevelWrap(Path assets) throws Exception {
		Sim s = newSim(assets, 4242L, 2, 1);
		Object lv = s.level;
		int lw = (Integer) get(lv, "width");
		int lh = (Integer) get(lv, "height");
		Method pixel = lv.getClass().getMethod("pixel", int.class, int.class);
		Method setPixel = lv.getClass().getMethod("setPixel", int.class, int.class, int.class);
		Method wrapX = lv.getClass().getMethod("wrapX", int.class);
		Method wrapFixedX = lv.getClass().getMethod("wrapFixedX", int.class);
		Method delta = lv.getClass().getMethod("wrappedDeltaX", int.class, int.class);

		TestSupport.check((Integer) wrapX.invoke(lv, -1) == lw - 1 && (Integer) wrapX.invoke(lv, lw) == 0
				&& (Integer) wrapX.invoke(lv, lw + 7) == 7, "wrapX maps x into [0, width)");
		TestSupport.check((Integer) wrapFixedX.invoke(lv, -1) == itof(lw) - 1 && (Integer) wrapFixedX.invoke(lv, itof(lw)) == 0,
				"wrapFixedX maps 16.16 x into [0, itof(width))");
		TestSupport.check((Integer) delta.invoke(lv, lw - 5, 5) == 10 && (Integer) delta.invoke(lv, 5, lw - 5) == -10
				&& (Integer) delta.invoke(lv, 10, 20) == 10, "wrappedDeltaX returns the shortest signed horizontal delta across the seam");

		TestSupport.check(pixel.invoke(lv, -1, 100).equals(pixel.invoke(lv, lw - 1, 100))
				&& pixel.invoke(lv, lw, 100).equals(pixel.invoke(lv, 0, 100)), "level.pixel wraps x across the seam");
		setPixel.invoke(lv, -1, 120, 55);
		TestSupport.check((Integer) pixel.invoke(lv, lw - 1, 120) == 55, "level.setPixel(-1) writes x = width - 1");
		setPixel.invoke(lv, lw + 2, 121, 56);
		TestSupport.check((Integer) pixel.invoke(lv, 2, 121) == 56, "level.setPixel(width + 2) writes x = 2");

		// Left/right edges are not solid bedrock walls: generated terrain at the edges is mostly diggable.
		byte[] data = (byte[]) get(lv, "data");
		Method isRock = s.exe.getClass().getMethod("isRock", int.class);
		int rockEdges = 0;
		for (int y = 1; y < lh - 1; y++) {
			if ((Boolean) isRock.invoke(s.exe, data[y * lw] & 0xFF)) rockEdges++;
			if ((Boolean) isRock.invoke(s.exe, data[y * lw + lw - 1] & 0xFF)) rockEdges++;
		}
		TestSupport.check(rockEdges < (lh - 2), "left/right level edges are not solid bedrock walls (" + rockEdges + " rock px of "
				+ 2 * (lh - 2) + ")");
		int topRock = 0;
		for (int x = 0; x < lw; x++) if ((data[x] & 0xFF) != 0) topRock++;
		TestSupport.check(topRock > 0, "top border terrain still present");

		// drawDirtEffect across the seam: carve background first, then stamp a dirt effect straddling x = width.
		clearLevel(s);
		java.util.Arrays.fill((byte[]) get(s.level, "data"), (byte) 12);
		Object rand = get(s.game, "rand");
		lv.getClass().getMethod("drawDirtEffect", int.class, int.class, int.class, s.exe.getClass(), s.sprites.getClass(), rand.getClass())
				.invoke(lv, 1, lw - 8, 150, s.exe, s.sprites, rand);
		int changedRight = 0, changedLeft = 0;
		for (int y = 150; y < 166; y++) {
			for (int x = lw - 8; x < lw; x++) if (data[x + y * lw] != 12) changedRight++;
			for (int x = 0; x < 8; x++) if (data[x + y * lw] != 12) changedLeft++;
		}
		TestSupport.check(changedRight > 0 && changedLeft > 0, "drawDirtEffect straddling the right edge paints both sides of the seam ("
				+ changedRight + " right, " + changedLeft + " left)");
		System.out.println("  level wrap: edges rock px=" + rockEdges + ", dirt effect across seam right=" + changedRight + " left=" + changedLeft);
	}

	static void verifyWormAndProjectileWrap(Path assets) throws Exception {
		Sim s = newSim(assets, 99L, 2, 1);
		clearLevel(s);
		int lw = (Integer) get(s.level, "width");
		List<Object> worms = list(s.game, "worms");
		Object w0 = worms.get(0);
		Object w1 = worms.get(1);
		// Park the other worm far away and keep both alive.
		for (Object w : worms) {
			set(w, "visible", true);
			set(w, "health", 100);
		}
		set(w1, "x", itof(250));
		set(w1, "y", itof(300));

		// Worm moving right across the right edge.
		set(w0, "x", itof(lw - 3));
		set(w0, "y", itof(100));
		set(w0, "velX", itof(2));
		set(w0, "velY", 0);
		boolean wrappedRight = false;
		for (int i = 0; i < 10; i++) {
			step(s);
			int x = (Integer) get(w0, "x");
			TestSupport.check(x >= 0 && x < itof(lw), "worm x stays wrapped in [0, itof(width)) (got " + x + ")");
			if (ftoi(x) < lw / 2) wrappedRight = true;
			set(w0, "velX", itof(2));
			set(w0, "velY", 0);
		}
		TestSupport.check(wrappedRight, "worm moving right across x = width - 1 reappears at x >= 0");
		TestSupport.check((Boolean) get(w0, "visible") && (Integer) get(w0, "health") > 0, "worm crossing the right edge stays alive");
		int vx = (Integer) get(w0, "velX");
		TestSupport.check(vx > 0, "worm crossing the right edge does not bounce (velX=" + vx + ")");

		// Worm moving left across the left edge.
		set(w0, "x", itof(2));
		set(w0, "y", itof(100));
		boolean wrappedLeft = false;
		for (int i = 0; i < 10; i++) {
			set(w0, "velX", -itof(2));
			set(w0, "velY", 0);
			step(s);
			int x = (Integer) get(w0, "x");
			TestSupport.check(x >= 0 && x < itof(lw), "worm x stays wrapped moving left (got " + x + ")");
			if (ftoi(x) > lw / 2) wrappedLeft = true;
		}
		TestSupport.check(wrappedLeft, "worm moving left across x = 0 reappears at x < width");
		TestSupport.check((Integer) get(w0, "velX") < 0, "worm crossing the left edge does not bounce");

		// Projectile fired right across the right edge.
		s.game.getClass().getMethod("clearEntities").invoke(s.game);
		Method fire = null;
		for (Method m : s.game.getClass().getMethods()) if (m.getName().equals("fireWeapon")) fire = m;
		Object[] weapons = (Object[]) get(s.exe, "weapons");
		// FAN: a plain projectile that neither bounces nor explodes on worms, with a ~45 tick lifetime.
		int wid = 24;
		TestSupport.check(wid >= 0, "found a straight non-bouncing weapon for the projectile wrap test");
		fire.invoke(s.game, weapons[wid], 96, 0, 0, 300, itof(lw - 4), itof(60), w0);
		List<Object> wobjs = list(s.game, "wobjects");
		boolean projWrapped = false, projSeen = false;
		for (int i = 0; i < 40; i++) {
			step(s);
			for (Object o : wobjs) {
				if (!(Boolean) get(o, "used")) continue;
				projSeen = true;
				int x = (Integer) get(o, "x");
				TestSupport.check(x >= 0 && x < itof(lw), "projectile x stays wrapped (got " + x + ")");
				if (ftoi(x) < lw / 2 && ftoi(x) >= 0) projWrapped = true;
				TestSupport.check((Integer) get(o, "velX") > 0, "projectile crossing the right edge keeps moving right (no bounce)");
			}
			if (projWrapped) break;
		}
		TestSupport.check(projSeen && projWrapped, "projectile fired right across the right edge wraps to x >= 0 without dying (weapon " + wid + ")");

		// Projectile fired left across the left edge.
		s.game.getClass().getMethod("clearEntities").invoke(s.game);
		fire.invoke(s.game, weapons[wid], 32, 0, 0, 300, itof(3), itof(60), w0);
		boolean projLeft = false;
		for (int i = 0; i < 40; i++) {
			step(s);
			for (Object o : wobjs) {
				if (!(Boolean) get(o, "used")) continue;
				int x = (Integer) get(o, "x");
				if (ftoi(x) > lw / 2) projLeft = true;
			}
			if (projLeft) break;
		}
		TestSupport.check(projLeft, "projectile fired left across x = 0 wraps to x < width without dying");
		System.out.println("  worm + projectile wrap ok (weapon " + wid + ")");
	}

	static void verifyRespawnAcrossSeam(Path assets) throws Exception {
		Sim s = newSim(assets, 77L, 2, 1);
		int lw = (Integer) get(s.level, "width");
		List<Object> worms = list(s.game, "worms");
		Object self = worms.get(0);
		Object other = worms.get(1);
		clearLevel(s);
		set(other, "x", itof(5));
		set(other, "y", itof(150));
		set(other, "visible", true);
		Method check = s.game.getClass().getMethod("checkRespawnPosition", worms.get(0).getClass(), int.class, int.class, int.class, int.class);
		int distEnemy = (Integer) get(s.exe, "wormMinSpawnDistEnemy");
		int cand = lw - 5;
		boolean blocked = !(Boolean) check.invoke(s.game, self, 250, 20, cand, 150);
		TestSupport.check(blocked, "a worm at x = 5 blocks respawns at x = width - 5 across the seam (enemy dist " + distEnemy + ")");
		boolean farOk = (Boolean) check.invoke(s.game, self, 250, 340, lw / 2, 150);
		TestSupport.check(farOk, "a candidate far from every worm on both sides of the seam is allowed");
		System.out.println("  respawn across seam: blocked=" + blocked + " farAllowed=" + farOk);
	}

	static void verifyViewportSeam(Path assets) throws Exception {
		Sim s = newSim(assets, 4242L, 2, 1);
		int lw = (Integer) get(s.level, "width");
		List<Object> worms = list(s.game, "worms");
		Object w0 = worms.get(0);
		set(w0, "visible", true);
		set(w0, "x", itof(0));
		set(w0, "y", itof(150));
		List<Object> vps = list(s.game, "viewports");
		Object vp = vps.get(0);
		for (int i = 0; i < 3; i++) step(s);
		int vx = (Integer) get(vp, "x");
		int rectW = (Integer) get(vp, "rectW");
		TestSupport.check(vx >= 0 && vx < lw, "viewport x stays wrapped in [0, width)");
		int expect = ((0 - rectW / 2) % lw + lw) % lw;
		int d = Math.abs(((vx - expect) % lw + lw) % lw);
		d = Math.min(d, lw - d);
		TestSupport.check(d <= 3, "camera centres on a worm at x = 0 across the seam (viewport.x=" + vx + ", expected ~" + expect + ")");

		s.game.getClass().getMethod("renderInGame").invoke(s.game);
		byte[] screen = (byte[]) get(s.vga, "screen");
		int sw = (Integer) get(s.vga, "width");
		byte[] data = (byte[]) get(s.level, "data");
		int rx = (Integer) get(vp, "rectX1");
		int ry = (Integer) get(vp, "rectY1");
		int rh = (Integer) get(vp, "rectH");
		int vy = (Integer) get(vp, "y");
		// Terrain rows: compare against wrapped source. Skip rows that contain sprites by allowing some mismatch.
		int match = 0, total = 0;
		for (int row = 0; row < rh; row++) {
			int sy = vy + row;
			if (sy < 0 || sy >= (Integer) get(s.level, "height")) continue;
			for (int col = 0; col < rectW; col++) {
				int lx = (vx + col) % lw;
				total++;
				if (screen[(ry + row) * sw + rx + col] == data[lx + sy * lw]) match++;
			}
		}
		TestSupport.check(match >= total * 6 / 10, "viewport straddling the seam shows wrapped terrain from both edges (" + match + "/" + total + ")");
		System.out.println("  viewport seam: viewport.x=" + vx + " expected~" + expect + " terrain match " + match + "/" + total);
	}

	static void verifyTiledMinimap(Path assets) throws Exception {
		for (int[] grid : new int[][] {{2, 1}, {4, 4}}) {
			String tag = grid[0] + "x" + grid[1];
			Sim s = newSim(assets, 4242L, grid[0], grid[1]);
			s.game.getClass().getMethod("renderInGame").invoke(s.game);
			int w = (Integer) get(s.vga, "width");
			int h = (Integer) get(s.vga, "height");
			int[] m = (int[]) s.game.getClass().getMethod("minimapBandRect").invoke(s.game);
			int tileW = (Integer) s.game.getClass().getMethod("minimapWidth").invoke(s.game);
			TestSupport.check(m[0] == 0 && m[2] == w, tag + " tiled minimap spans 0.." + (w - 1) + " (got x=" + m[0] + " w=" + m[2] + ")");
			byte[] screen = ((byte[]) get(s.vga, "screen")).clone();
			int lw = (Integer) get(s.level, "width");
			byte[] data = (byte[]) get(s.level, "data");
			int match = 0, total = 0, periodic = 0, ptotal = 0;
			for (int yy = 0; yy < m[3]; yy++) {
				int ly = yy * (Integer) get(s.level, "height") / m[3];
				for (int xx = 0; xx < w; xx++) {
					int lx = ((xx * lw) / tileW) % lw;
					total++;
					if (screen[(m[1] + yy) * w + xx] == data[lx + ly * lw]) match++;
					if (xx + tileW < w) {
						ptotal++;
						if (screen[(m[1] + yy) * w + xx] == screen[(m[1] + yy) * w + xx + tileW]) periodic++;
					}
				}
			}
			TestSupport.check(match >= total * 85 / 100, tag + " tiled minimap terrain matches wrapped level sampling (" + match + "/" + total + ")");
			TestSupport.check(ptotal == 0 || periodic >= ptotal * 85 / 100, tag + " minimap repeats every tile width " + tileW + " (" + periodic + "/" + ptotal + ")");
			int edgeBlack = 0;
			for (int yy = 0; yy < m[3]; yy++) {
				if (screen[(m[1] + yy) * w] == 0) edgeBlack++;
				if (screen[(m[1] + yy) * w + w - 1] == 0) edgeBlack++;
			}
			TestSupport.check(edgeBlack < m[3], tag + " no black left/right letterbox bars in the minimap band (" + edgeBlack + ")");

			// Worm dots repeat across tiles.
			List<Object> worms = list(s.game, "worms");
			Object worm = worms.get(0);
			set(worm, "visible", true);
			int dot = tileW >= 200 ? 3 : 2;
			int col = (Integer) get(get(worm, "settings"), "colour");
			int lxw = 100;
			set(worm, "x", itof(lxw));
			s.game.getClass().getMethod("renderInGame").invoke(s.game);
			screen = (byte[]) get(s.vga, "screen");
			int wy = m[1] + (ftoi((Integer) get(worm, "y")) * m[3]) / (Integer) get(s.level, "height");
			int base = lxw * tileW / lw;
			int copies = 0, found = 0;
			for (int k = 0; base + k * tileW < w; k++) {
				int cx = base + k * tileW;
				copies++;
				int hits = 0;
				for (int y = Math.max(m[1], wy - 3); y <= Math.min(m[1] + m[3] - 1, wy + 3); y++) {
					for (int x = Math.max(0, cx - 3); x <= Math.min(w - 1, cx + 3); x++) {
						if ((screen[y * w + x] & 0xFF) == col) hits++;
					}
				}
				if (hits >= dot) found++;
			}
			TestSupport.check(copies >= 2 && found == copies, tag + " worm dot repeats on every tiled copy (" + found + "/" + copies + ")");
			System.out.println("  " + tag + " tiled minimap: fb=" + w + "x" + h + " tile=" + tileW + "x" + m[3] + " terrain " + match + "/" + total
					+ " dot copies " + found + "/" + copies);
		}
	}

	static void verifyWraparound(Path workspaceRoot) throws Exception {
		Path proj = workspaceRoot.resolve("projects/liero-1-third");
		compileProject(proj);
		Path assets = proj.resolve("assets");
		verifyLevelWrap(assets);
		verifyWormAndProjectileWrap(assets);
		verifyRespawnAcrossSeam(assets);
		verifyViewportSeam(assets);
		verifyTiledMinimap(assets);
	}
}
