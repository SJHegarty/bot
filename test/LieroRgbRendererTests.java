import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import javax.imageio.ImageIO;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Liero 1⅓ 32-bit RGB renderer: LieroVga renders into an {@code int[]} RGB framebuffer, the 8-bit
 * EXTRA_WORM_PALETTE workaround is gone, all 64 worms own distinct 5-shade 32-bit RGB ramps, and worm
 * sprites, minimap dots and scoreboard swatches are drawn with each worm's own RGB colour.
 */
final class LieroRgbRendererTests {

	private LieroRgbRendererTests() {}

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

	static void compileProject(Path proj) throws Exception {
		Path outDir = Files.createTempDirectory("liero13-rgb");
		List<String> args = new ArrayList<>(List.of("-d", outDir.toString(), "-cp", System.getProperty("java.class.path")));
		try (Stream<Path> s = Files.walk(proj.resolve("src"))) {
			for (Path p : s.filter(p -> p.toString().endsWith(".java")).sorted().toList()) args.add(p.toString());
		}
		JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
		TestSupport.check(jc != null, "system Java compiler available for Liero 1\u2153 sources");
		int rc = jc.run(null, null, null, args.toArray(new String[0]));
		TestSupport.check(rc == 0, "Liero 1\u2153 sources compile for RGB renderer tests");
		loader = new URLClassLoader(new URL[] {outDir.toUri().toURL(), proj.resolve("resources").toUri().toURL()},
				LieroRgbRendererTests.class.getClassLoader());
	}

	static final class Sim {
		Object exe, sprites, vga, audio, input, settings, game;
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
		for (Object w : (Object[]) get(s.settings, "wormSettings")) set(w, "controller", 1);
		cls("LieroSettings").getMethod("setSplitGrid", int.class, int.class).invoke(s.settings, cols, rows);
		set(s.settings, "map", true);
		s.game = cls("LieroGame").getConstructors()[0].newInstance(s.exe, s.sprites, s.audio, s.input, s.vga, s.settings, seed);
		s.game.getClass().getMethod("generateOrLoadLevel", Path.class).invoke(s.game, assets);
		s.game.getClass().getMethod("startNewGame", Path.class).invoke(s.game, assets);
		set(s.game, "gameStarted", true);
		return s;
	}

	static int[] rgb(Sim s) throws Exception {
		return ((int[]) get(s.vga, "rgbScreen")).clone();
	}

	static int[] ramp(Sim s, int worm) throws Exception {
		return (int[]) s.settings.getClass().getMethod("wormRampRgb", int.class).invoke(s.settings, worm);
	}

	static int shownBase(Sim s, int worm) throws Exception {
		return (Integer) s.vga.getClass().getMethod("wormBaseRgb", int.class).invoke(s.vga, worm);
	}

	static int chan(int rgb, int ch) {
		return (rgb >> (16 - 8 * ch)) & 0xFF;
	}

	static void verifyFramebufferAndRemoval(Sim s) throws Exception {
		Field rgbField = s.vga.getClass().getField("rgbScreen");
		TestSupport.check(rgbField.getType() == int[].class, "LieroVga.rgbScreen is a 32-bit int[] framebuffer");
		int w = (Integer) get(s.vga, "width"), h = (Integer) get(s.vga, "height");
		TestSupport.check(((int[]) rgbField.get(s.vga)).length == w * h, "rgbScreen matches framebuffer size " + w + "x" + h);
		boolean extra = false;
		for (Field f : cls("LieroSettings").getDeclaredFields()) {
			if (f.getName().contains("EXTRA_WORM_PALETTE")) extra = true;
		}
		TestSupport.check(!extra, "EXTRA_WORM_PALETTE is gone from LieroSettings");
		for (Class<?> c : List.of(cls("LieroVga"), cls("LieroGame"), cls("LieroSprites"))) {
			for (Field f : c.getDeclaredFields()) {
				TestSupport.check(!f.getName().contains("EXTRA_WORM_PALETTE"), "EXTRA_WORM_PALETTE is gone from " + c.getSimpleName());
			}
		}
		String settingsSrc = Files.readString(Path.of("projects/liero-1-third/src/LieroSettings.java"), java.nio.charset.StandardCharsets.ISO_8859_1);
		TestSupport.check(!settingsSrc.contains("EXTRA_WORM_PALETTE"), "EXTRA_WORM_PALETTE source is deleted");
		for (String m : List.of("setPixelRgb", "getPixelRgb", "fillRectRgb", "drawRectRgb", "blendPixelRgb", "addLightRgb")) {
			boolean found = false;
			for (Method mm : s.vga.getClass().getMethods()) if (mm.getName().equals(m)) found = true;
			TestSupport.check(found, "LieroVga provides 32-bit primitive " + m);
		}
		// Direct RGB primitives write straight into the framebuffer.
		s.vga.getClass().getMethod("resetClip").invoke(s.vga);
		s.vga.getClass().getMethod("setPixelRgb", int.class, int.class, int.class).invoke(s.vga, 3, 4, 0xFF123456);
		int got = (Integer) s.vga.getClass().getMethod("getPixelRgb", int.class, int.class).invoke(s.vga, 3, 4);
		TestSupport.check(got == 0xFF123456, "setPixelRgb/getPixelRgb round trip (got " + Integer.toHexString(got) + ")");
		s.vga.getClass().getMethod("blendPixelRgb", int.class, int.class, int.class, int.class).invoke(s.vga, 3, 4, 0xFFFFFFFF, 0);
		got = (Integer) s.vga.getClass().getMethod("getPixelRgb", int.class, int.class).invoke(s.vga, 3, 4);
		TestSupport.check(got == 0xFF123456, "blendPixelRgb with alpha 0 keeps the pixel");
		s.vga.getClass().getMethod("addLightRgb", int.class, int.class, int.class).invoke(s.vga, 3, 4, 255);
		got = (Integer) s.vga.getClass().getMethod("getPixelRgb", int.class, int.class).invoke(s.vga, 3, 4);
		TestSupport.check(got == 0xFFFFFFFF, "addLightRgb 255 turns the pixel white (got " + Integer.toHexString(got) + ")");
		System.out.println("  rgb framebuffer: int[] rgbScreen, EXTRA_WORM_PALETTE removed, RGB primitives ok");
	}

	static void verifyRamps(Sim s) throws Exception {
		Set<Integer> bases = new HashSet<>();
		Object origpal = get(s.vga, "origpal");
		int[] pr = (int[]) get(origpal, "r"), pg = (int[]) get(origpal, "g"), pb = (int[]) get(origpal, "b");
		for (int i = 0; i < 64; i++) {
			int[] r = ramp(s, i);
			TestSupport.check(r.length == 5, "worm " + (i + 1) + " ramp has 5 shades");
			bases.add(r[2] & 0xFFFFFF);
			for (int k = 1; k < 5; k++) {
				for (int ch = 0; ch < 3; ch++) {
					// Liero's highlight shades (base+1 / base+2) can sit a few units below a near-saturated base
					// channel (e.g. 252 -> 248), which counts as clipped.
					boolean nearSaturated = k >= 3 && chan(r[2], ch) >= 240;
					TestSupport.check(chan(r[k - 1], ch) <= chan(r[k], ch) || nearSaturated,
							"worm " + (i + 1) + " ramp is monotonic at shade " + k + " channel " + ch);
				}
			}
			for (int k = 0; k < 5; k++) {
				TestSupport.check((r[k] >>> 24) == 0xFF, "worm " + (i + 1) + " ramp shade " + k + " is opaque 0xFFRRGGBB");
			}
			if (i < 2) {
				int base = i == 0 ? 32 : 41;
				for (int k = 0; k < 5; k++) {
					int idx = base - 2 + k;
					int want = 0xFF000000 | ((pr[idx] << 2) << 16) | ((pg[idx] << 2) << 8) | (pb[idx] << 2);
					TestSupport.check(r[k] == want, "classic worm " + (i + 1) + " ramp shade " + k + " equals palette entry " + idx
							+ " (" + Integer.toHexString(want) + " vs " + Integer.toHexString(r[k]) + ")");
				}
			} else {
				double th = (Double) cls("LieroSettings").getMethod("wormWheelTheta", int.class).invoke(null, i);
				int[] c = (int[]) cls("LieroSettings").getMethod("sineWheelRgb255", double.class).invoke(null, th);
				int[] want = (int[]) cls("LieroVga").getMethod("wormRampFromRgb255", int[].class).invoke(null, (Object) c);
				TestSupport.check(Arrays.equals(want, r), "worm " + (i + 1) + " ramp derives from its exact 8-bit sine-wheel colour");
				TestSupport.check((r[2] & 0xFFFFFF) == ((c[0] << 16) | (c[1] << 8) | c[2]), "worm " + (i + 1) + " base shade is its exact sine-wheel RGB");
			}
		}
		TestSupport.check(bases.size() == 64, "all 64 worms have distinct base RGB colours (got " + bases.size() + ")");
		System.out.println("  ramps: 64 distinct base colours, monotonic 5-shade ramps, P1/P2 identical to classic palette ramps");
	}

	static void verifyWormSprites(Path assets) throws Exception {
		Sim s = newSim(assets, 4242L, 8, 8);
		Object vga = s.vga;
		vga.getClass().getMethod("resize", int.class, int.class).invoke(vga, 320, 200);
		byte[][][][] spr = (byte[][][][]) get(s.sprites, "worm");
		Method blit = vga.getClass().getMethod("blitWormSprite", byte[].class, int.class, int.class, int.class, int.class, int.class);
		Method clear = vga.getClass().getMethod("clear");
		int checked = 0;
		Set<Integer> drawnBase = new HashSet<>();
		for (int wi = 0; wi < 64; wi++) {
			clear.invoke(vga);
			byte[] frame = spr[wi][1][2];
			blit.invoke(vga, frame, 10, 10, 16, 16, wi);
			int[] fb = rgb(s);
			int[] r = ramp(s, wi);
			int body = 0;
			for (int y = 0; y < 16; y++) {
				for (int x = 0; x < 16; x++) {
					int p = frame[y * 16 + x] & 0xFF;
					int shade = (p >= 30 && p <= 34) ? p - 30 : (p >= 39 && p <= 43) ? p - 39 : -1;
					if (shade < 0) continue;
					body++;
					int got = fb[(10 + y) * 320 + 10 + x];
					TestSupport.check(got == r[shade], "worm " + (wi + 1) + " sprite pixel uses its own ramp shade " + shade
							+ " (want " + Integer.toHexString(r[shade]) + ", got " + Integer.toHexString(got) + ")");
				}
			}
			TestSupport.check(body > 10, "worm " + (wi + 1) + " sprite has body shade pixels (" + body + ")");
			drawnBase.add(r[2]);
			checked++;
		}
		TestSupport.check(checked == 64 && drawnBase.size() == 64, "64 worm sprites drawn with 64 distinct ramps");
		System.out.println("  worm sprites: all 64 worms draw their own 32-bit RGB ramp shades");
	}

	static void verifyMinimapAndScoreboard(Path assets, Path workspaceRoot) throws Exception {
		Sim s = newSim(assets, 4242L, 8, 8);
		Object game = s.game;
		for (int t = 0; t < 200; t++) game.getClass().getMethod("processFrame").invoke(game);
		game.getClass().getMethod("setScoreboardVisible", boolean.class).invoke(game, true);
		game.getClass().getMethod("renderInGame").invoke(game);
		int fbW = (Integer) get(s.vga, "width");
		int[] fb = rgb(s);

		// Scoreboard swatches live in the host window's right-hand panel.
		Class<?> appCls = cls("LieroOneThirdApp");
		Object app = appCls.getConstructor().newInstance();
		Class<?> ctxCls = Class.forName("studio.StudioContext");
		Object ctx = ctxCls.getConstructor(Path.class, long.class).newInstance(assets.getParent(), 4242L);
		appCls.getMethod("init", ctxCls).invoke(app, ctx);
		Object ag = appCls.getMethod("game").invoke(app);
		Object aset = appCls.getMethod("settings").invoke(app);
		aset.getClass().getMethod("setSplitGrid", int.class, int.class).invoke(aset, 8, 8);
		set(aset, "map", true);
		ag.getClass().getMethod("startNewGame", Path.class).invoke(ag, assets);
		set(ag, "gameStarted", true);
		java.lang.reflect.Field sf = appCls.getDeclaredField("state");
		sf.setAccessible(true);
		@SuppressWarnings({"unchecked", "rawtypes"})
		Object inGame = Enum.valueOf((Class<Enum>) sf.getType(), "IN_GAME");
		sf.set(app, inGame);
		ag.getClass().getMethod("renderInGame").invoke(ag);
		BufferedImage panelImg = new BufferedImage(1920, 1080, BufferedImage.TYPE_INT_RGB);
		Graphics2D cg = panelImg.createGraphics();
		appCls.getMethod("renderCompositeFrame", Graphics2D.class, int.class, int.class).invoke(app, cg, 1920, 1080);
		cg.dispose();
		@SuppressWarnings("unchecked")
		List<int[]> rows = (List<int[]>) appCls.getMethod("scoreboardRowRects").invoke(app);
		@SuppressWarnings("unchecked")
		List<Object> ranked = (List<Object>) ag.getClass().getMethod("rankedWorms").invoke(ag);
		TestSupport.check(rows.size() == 64 && ranked.size() == 64, "8x8 scoreboard lists 64 worms");
		Object avga = get(ag, "vga");
		int ok = 0;
		for (int i = 0; i < rows.size(); i++) {
			int[] r = rows.get(i);
			int wi = (Integer) get(ranked.get(i), "index");
			int want = (Integer) avga.getClass().getMethod("wormBaseRgb", int.class).invoke(avga, wi);
			boolean found = false;
			for (int y = r[1]; y < r[1] + r[3] && !found; y++) {
				for (int x = r[0]; x < r[0] + r[2]; x++) {
					if (panelImg.getRGB(x, y) == want) { found = true; break; }
				}
			}
			if (found) ok++;
		}
		TestSupport.check(ok == 64, "every scoreboard swatch shows its worm's true 32-bit RGB base colour (" + ok + "/64)");

		// Minimap dots: make every worm visible, and look for each worm's colour near its dot.
		game.getClass().getMethod("setScoreboardVisible", boolean.class).invoke(game, false);
		List<Object> worms = list(game, "worms");
		for (Object w : worms) set(w, "visible", true);
		game.getClass().getMethod("renderInGame").invoke(game);
		fb = rgb(s);
		int[] m = (int[]) game.getClass().getMethod("minimapBandRect").invoke(game);
		int tileW = (Integer) game.getClass().getMethod("minimapWidth").invoke(game);
		int lw = (Integer) get(get(game, "level"), "width");
		int lh = (Integer) get(get(game, "level"), "height");
		int dots = 0;
		for (Object w : worms) {
			int wi = (Integer) get(w, "index");
			int want = shownBase(s, wi);
			int lx = (Integer) game.getClass().getMethod("wrapX", int.class).invoke(game, ftoi((Integer) get(w, "x")));
			int wy = m[1] + (ftoi((Integer) get(w, "y")) * m[3]) / lh;
			boolean found = false;
			for (int cx : new int[] {(lx * tileW) / lw}) {
				for (int y = Math.max(m[1], wy - 3); y <= Math.min(m[1] + m[3] - 1, wy + 3) && !found; y++) {
					for (int x = Math.max(0, cx - 3); x <= Math.min(fbW - 1, cx + 3); x++) {
						if (fb[y * fbW + x] == want) { found = true; break; }
					}
				}
			}
			if (found) dots++;
		}
		TestSupport.check(dots >= 60, "minimap dots use each worm's true 32-bit RGB colour (" + dots + "/64 found; overlaps allowed)");

		// Presented image equals the RGB framebuffer (no palette lookup pass at blit time).
		int w = (Integer) get(s.vga, "width"), h = (Integer) get(s.vga, "height");
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		s.vga.getClass().getMethod("present", Graphics2D.class, int.class, int.class).invoke(s.vga, g, w, h);
		g.dispose();
		int mismatch = 0;
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				if ((img.getRGB(x, y) & 0xFFFFFF) != (fb[y * w + x] & 0xFFFFFF)) mismatch++;
			}
		}
		TestSupport.check(mismatch == 0, "present() copies the 32-bit RGB framebuffer directly (" + mismatch + " mismatches)");

		game.getClass().getMethod("setScoreboardVisible", boolean.class).invoke(game, true);
		game.getClass().getMethod("renderInGame").invoke(game);
		BufferedImage preview = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		Graphics2D pg = preview.createGraphics();
		s.vga.getClass().getMethod("present", Graphics2D.class, int.class, int.class).invoke(s.vga, pg, w, h);
		pg.dispose();
		ImageIO.write(preview, "png", workspaceRoot.resolve("preview-liero-rgb.png").toFile());
		System.out.println("  minimap/scoreboard: swatches " + ok + "/64, dots " + dots + "/64 in true RGB; preview written");
	}

	static int ftoi(int v) {
		return v >> 16;
	}

	static void verifyFadeAndFlash(Path assets) throws Exception {
		Sim s = newSim(assets, 99L, 2, 1);
		Object vga = s.vga;
		Object pal = get(vga, "pal");
		Object origpal = get(vga, "origpal");
		int[] r = ramp(s, 5);
		Method shade = vga.getClass().getMethod("wormShadeRgb", int.class, int.class);
		TestSupport.check((Integer) shade.invoke(vga, 5, 2) == r[2], "unfaded worm colour is its ramp base");
		pal.getClass().getMethod("copyFrom", origpal.getClass()).invoke(pal, origpal);
		pal.getClass().getMethod("fade", int.class).invoke(pal, 0);
		vga.getClass().getMethod("activatePalette").invoke(vga);
		TestSupport.check(((Integer) shade.invoke(vga, 5, 2) & 0xFFFFFF) == 0, "fade to 0 blacks out direct worm RGB colours");
		pal.getClass().getMethod("copyFrom", origpal.getClass()).invoke(pal, origpal);
		pal.getClass().getMethod("lightUp", int.class).invoke(pal, 32);
		vga.getClass().getMethod("activatePalette").invoke(vga);
		TestSupport.check(((Integer) shade.invoke(vga, 5, 2) & 0xFFFFFF) == 0xFFFFFF, "full screen flash turns direct worm RGB colours white");
		pal.getClass().getMethod("copyFrom", origpal.getClass()).invoke(pal, origpal);
		vga.getClass().getMethod("activatePalette").invoke(vga);
		TestSupport.check((Integer) shade.invoke(vga, 5, 2) == r[2], "worm colour restored after fade / flash");
		System.out.println("  fade / flash: direct RGB worm colours follow palette fades and the global flash");
	}

	static void verifyRgbRenderer(Path workspaceRoot) throws Exception {
		Path proj = workspaceRoot.resolve("projects/liero-1-third");
		Path assets = proj.resolve("assets");
		compileProject(proj);
		Sim s = newSim(assets, 4242L, 8, 8);
		s.game.getClass().getMethod("renderInGame").invoke(s.game);
		verifyFramebufferAndRemoval(s);
		verifyRamps(s);
		verifyWormSprites(assets);
		verifyMinimapAndScoreboard(assets, workspaceRoot);
		verifyFadeAndFlash(assets);
		System.out.println("[PASS] Liero 1\u2153 32-bit RGB renderer: int[] framebuffer, no EXTRA_WORM_PALETTE, 64 distinct worm ramps, RGB sprites/minimap/scoreboard");
	}
}
