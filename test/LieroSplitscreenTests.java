import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import javax.imageio.ImageIO;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Liero 1⅓ splitscreen: 2x1 (classic 320-wide, 2 worms) up to 8x8 (1280x1600 grid, 64 worms), configured by
 * SPLITSCREEN COLS / SPLITSCREEN ROWS in the Options menu and persisted as an optional LIERO.OPT extension.
 */
final class LieroSplitscreenTests {

	private LieroSplitscreenTests() {}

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
		Path outDir = Files.createTempDirectory("liero13-splitscreen");
		List<String> args = new ArrayList<>(List.of("-d", outDir.toString(), "-cp", System.getProperty("java.class.path")));
		try (Stream<Path> s = Files.walk(proj.resolve("src"))) {
			for (Path p : s.filter(p -> p.toString().endsWith(".java")).sorted().toList()) args.add(p.toString());
		}
		JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
		TestSupport.check(jc != null, "system Java compiler available for Liero 1\u2153 sources");
		int rc = jc.run(null, null, null, args.toArray(new String[0]));
		TestSupport.check(rc == 0, "Liero 1\u2153 sources compile for splitscreen tests");
		loader = new URLClassLoader(new URL[] {outDir.toUri().toURL(), proj.resolve("resources").toUri().toURL()},
				LieroSplitscreenTests.class.getClassLoader());
	}

	static final class Sim {
		Object exe, sprites, vga, audio, input, settings, game;
		Path assets;
	}

	static Sim newSim(Path assets, long seed) throws Exception {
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
		set(ws[0], "controller", 0);
		set(ws[1], "controller", 1);
		s.game = cls("LieroGame").getConstructors()[0].newInstance(s.exe, s.sprites, s.audio, s.input, s.vga, s.settings, seed);
		s.game.getClass().getMethod("generateOrLoadLevel", Path.class).invoke(s.game, assets);
		return s;
	}

	static void setGrid(Sim s, int cols, int rows) throws Exception {
		cls("LieroSettings").getMethod("setSplitGrid", int.class, int.class).invoke(s.settings, cols, rows);
	}

	static void startGame(Sim s) throws Exception {
		s.game.getClass().getMethod("startNewGame", Path.class).invoke(s.game, s.assets);
		set(s.game, "gameStarted", true);
	}

	static BufferedImage render(Object vga, int cw, int ch) throws Exception {
		BufferedImage img = new BufferedImage(cw, ch, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		vga.getClass().getMethod("present", Graphics2D.class, int.class, int.class).invoke(vga, g, cw, ch);
		g.dispose();
		return img;
	}

	static int distinctColours(byte[] screen, int stride, int x0, int y0, int w, int h) {
		boolean[] seen = new boolean[256];
		int n = 0;
		for (int y = y0; y < y0 + h; y++) {
			for (int x = x0; x < x0 + w; x++) {
				int c = screen[y * stride + x] & 0xFF;
				if (!seen[c]) {
					seen[c] = true;
					n++;
				}
			}
		}
		return n;
	}

	static int countRange(byte[] screen, int stride, int x0, int y0, int w, int h, int lo, int hi) {
		int n = 0;
		for (int y = y0; y < y0 + h; y++) {
			for (int x = x0; x < x0 + w; x++) {
				int c = screen[y * stride + x] & 0xFF;
				if (c >= lo && c <= hi) n++;
			}
		}
		return n;
	}

	static int nonZero(byte[] screen, int stride, int x0, int y0, int w, int h) {
		int n = 0;
		for (int y = y0; y < y0 + h; y++) {
			for (int x = x0; x < x0 + w; x++) {
				if (screen[y * stride + x] != 0) n++;
			}
		}
		return n;
	}

	static boolean intersects(int[] a, int[] b) {
		return a[0] <= b[2] && b[0] <= a[2] && a[1] <= b[3] && b[1] <= a[3];
	}

	static byte[] renderScreen(Object game, Object vga) throws Exception {
		game.getClass().getMethod("renderInGame").invoke(game);
		return ((byte[]) get(vga, "screen")).clone();
	}

	/** Expected dedicated minimap size for a grid width, mirroring the documented formula. */
	static int[] expectedMinimap(int cols, int levelW, int levelH) {
		int fbW = cols * 160;
		int mw = Math.min(252, Math.max(126, (fbW * 4) / 10));
		if (fbW > 640) mw = Math.min(320, 252 + (fbW - 640) * (320 - 252) / (1280 - 640));
		int mh = Math.max(88, (mw * levelH + levelW / 2) / levelW);
		return new int[] {mw, mh};
	}

	/**
	 * The dedicated minimap lives in a band underneath the splitscreen grid: the framebuffer is
	 * rows*200 + minimapH + 4 tall, the minimap is tiled across the full band width (the map loops left <-> right),
	 * framed on top and bottom, shows the terrain and a
	 * dot for every living worm, and nothing (no minimap frame or overlay) is drawn inside the viewports.
	 * The bottom-left HUD strips stay intact and the CHANGE weapon label sits at the bottom-right.
	 */
	static void verifyBottomMinimapBand(Sim s, int cols, int rows, String tag) throws Exception {
		Object game = s.game;
		Object level = get(game, "level");
		int lw = (Integer) get(level, "width");
		int lh = (Integer) get(level, "height");
		int w = (Integer) get(s.vga, "width");
		int h = (Integer) get(s.vga, "height");
		int[] exp = expectedMinimap(cols, lw, lh);
		int mw = exp[0], mh = exp[1];
		int bandH = mh + 4;
		TestSupport.check(w == cols * 160 && h == rows * 200 + bandH, tag + " framebuffer is " + (cols * 160) + "x"
				+ (rows * 200 + bandH) + " (splitscreen grid width, no sidebar, plus the " + bandH + "px minimap band; got " + w + "x" + h + ")");
		TestSupport.check((Integer) game.getClass().getMethod("minimapBandHeight").invoke(game) == bandH,
				tag + " minimap band height is " + bandH);
		boolean mapWas = (Boolean) get(s.settings, "map");
		set(s.settings, "map", true);
		try {
			int[] m = (int[]) game.getClass().getMethod("minimapBandRect").invoke(game);
			TestSupport.check(m != null, tag + " minimap band rectangle available when the map is enabled");
			int mx = 0;
			int my = rows * 200 + 2;
			TestSupport.check(m[0] == mx && m[1] == my && m[2] == w && m[3] == mh, tag + " tiled minimap spans the full "
					+ w + "px band width x " + mh + " at (0," + my + ") (got " + m[0] + "," + m[1] + " " + m[2] + "x" + m[3] + ")");
			TestSupport.check(m[1] - rows * 200 == h - (m[1] + m[3]),
					tag + " minimap is centred vertically within its band");
			TestSupport.check(m[1] + m[3] < h && m[1] > rows * 200,
					tag + " minimap frame lies inside the band below the grid");
			System.out.println("  " + tag + " minimap band: fb=" + w + "x" + h + " tiled minimap " + w + "x" + mh + " (tile " + mw
					+ "px) at (" + m[0] + "," + m[1] + ") bandH=" + bandH);

			List<Object> viewports = list(game, "viewports");
			byte[] withMap = renderScreen(game, s.vga);
			// Laser sights flicker randomly between renders; a second map-on render identifies those pixels.
			byte[] withMapAgain = renderScreen(game, s.vga);
			for (int rep = 0; rep < 6; rep++) {
				byte[] again = renderScreen(game, s.vga);
				for (int k = 0; k < again.length; k++) if (again[k] != withMap[k]) withMapAgain[k] = (byte) (withMap[k] + 1);
			}
			set(s.settings, "map", false);
			byte[] noMap = renderScreen(game, s.vga);
			byte[] noMapAgain = renderScreen(game, s.vga);
			for (int rep = 0; rep < 6; rep++) {
				byte[] again = renderScreen(game, s.vga);
				for (int k = 0; k < again.length; k++) if (again[k] != noMap[k]) noMapAgain[k] = (byte) (noMap[k] + 1);
			}
			set(s.settings, "map", true);
			int diffInGrid = 0;
			for (int y = 0; y < rows * 200; y++) {
				for (int x = 0; x < w; x++) {
					int k = y * w + x;
					if (withMap[k] != noMap[k] && withMap[k] == withMapAgain[k] && noMap[k] == noMapAgain[k]) diffInGrid++;
				}
			}
			TestSupport.check(diffInGrid == 0, tag + " no minimap overlay is drawn inside the splitscreen viewports ("
					+ diffInGrid + " px differ with the map on vs off)");

			// Frame: 1px lines just above and below the content, across the full width.
			int frameOk = 0, frameTotal = 0;
			int f = withMap[(m[1] - 1) * w] & 0xFF;
			TestSupport.check(f != 0, tag + " minimap frame is visible against the black band");
			for (int x = 0; x < w; x++) {
				frameTotal += 2;
				if ((withMap[(m[1] - 1) * w + x] & 0xFF) == f) frameOk++;
				if ((withMap[(m[1] + m[3]) * w + x] & 0xFF) == f) frameOk++;
			}
			TestSupport.check(frameOk == frameTotal, tag + " tiled minimap has complete 1px top/bottom frame lines (" + frameOk + "/" + frameTotal + ")");

			// Band background above the top frame and below the bottom frame is black.
			int bandNonBlack = nonZero(withMap, w, 0, rows * 200, w, 1)
					+ nonZero(withMap, w, 0, m[1] + m[3] + 1, w, h - (m[1] + m[3] + 1));
			TestSupport.check(bandNonBlack == 0, tag + " minimap band background is black outside the frame (" + bandNonBlack + " px)");

			// No black letterbox margins: the leftmost and rightmost columns of the content are terrain.
			int edgeBlack = 0;
			for (int yy = 0; yy < mh; yy++) {
				if (withMap[(m[1] + yy) * w] == 0) edgeBlack++;
				if (withMap[(m[1] + yy) * w + w - 1] == 0) edgeBlack++;
			}
			TestSupport.check(edgeBlack < mh / 2, tag + " tiled minimap reaches both screen edges with no black letterbox bars (" + edgeBlack + " black edge px)");

			// Terrain: the minimap content matches the level sampled at the same scale, repeating every tile.
			byte[] data = (byte[]) get(level, "data");
			int match = 0, total = 0;
			for (int yy = 0; yy < mh; yy++) {
				int ly = (yy * lh) / mh;
				for (int xx = 0; xx < w; xx++) {
					int lx = ((xx * lw) / mw) % lw;
					total++;
					if (withMap[(m[1] + yy) * w + m[0] + xx] == data[lx + ly * lw]) match++;
				}
			}
			int colours = distinctColours(withMap, w, m[0], m[1], mw, mh);
			TestSupport.check(match >= total * 9 / 10 && colours >= 3, tag + " minimap shows the level terrain (" + match + "/"
					+ total + " sampled px match, " + colours + " colours)");

			// Worm dots: every living worm's colour appears (outlined) at its mapped position.
			int dot = mw >= 200 ? 3 : 2;
			int wormsFound = 0, living = 0;
			for (Object worm : list(game, "worms")) {
				if (!(Boolean) get(worm, "visible")) continue;
				living++;
				int wx = ((((Integer) get(worm, "x")) >> 16) % lw * mw) / lw;
				int wy = m[1] + ((((Integer) get(worm, "y")) >> 16) * mh) / lh;
				int col = (Integer) get(get(worm, "settings"), "colour");
				int x0 = Math.max(0, wx - dot / 2 - 2), x1 = Math.min(w, wx + dot / 2 + 3);
				int y0 = Math.max(m[1], wy - dot / 2 - 2), y1 = Math.min(m[1] + mh, wy + dot / 2 + 3);
				if (countRange(withMap, w, x0, y0, x1 - x0, y1 - y0, col, col) >= dot) wormsFound++;
			}
			TestSupport.check(living > 0 && wormsFound == living, tag + " minimap draws a dot for every living worm (" + wormsFound
					+ "/" + living + ", " + dot + "x" + dot + " dots)");

			// Bottom-left HUD strips intact.
			for (int i = 0; i < viewports.size(); i++) {
				Object vp = viewports.get(i);
				int vx = (Integer) get(vp, "rectX1");
				int vy = (Integer) get(vp, "rectY1");
				int stripY = vy + 198 - 16;
				int border = 0;
				for (int px = vx + 2; px < vx + 2 + 104; px++) {
					if (withMap[stripY * w + px] == 0) border++;
					if (withMap[(stripY + 13) * w + px] == 0) border++;
				}
				TestSupport.check(border == 2 * 104, tag + " viewport " + i + " bottom strip has its solid black top/bottom border ("
						+ border + "/208)");
			}

			// Kill banner: force viewport 0's worm dead with its banner fully slid in, and look for the banner
			// text colour (50) near the top of every viewport but not where the old below-strip offset put it.
			Object vp0 = viewports.get(0);
			Object worm0 = get(vp0, "worm");
			int savedHealth = (Integer) get(worm0, "health");
			int savedBanner = (Integer) get(vp0, "bannerY");
			set(worm0, "health", 0);
			set(vp0, "bannerY", 2);
			byte[] banner = renderScreen(game, s.vga);
			set(worm0, "health", savedHealth);
			set(vp0, "bannerY", savedBanner);
			for (int i = 1; i < viewports.size(); i++) {
				Object vp = viewports.get(i);
				int vx = (Integer) get(vp, "rectX1");
				int vy = (Integer) get(vp, "rectY1");
				int top = countRange(banner, w, vx + 2, vy, 150, 11, 50, 50);
				int old = countRange(banner, w, vx + 2, vy + 17, 150, 11, 50, 50);
				TestSupport.check(top >= 8, tag + " viewport " + i + " kill banner drawn near the viewport top (" + top + " px)");
				TestSupport.check(old < top, tag + " viewport " + i + " kill banner no longer offset below a top strip (" + old + " px)");
			}

			// Weapon label while holding CHANGE (human P1): black label box at the bottom-right above the strip.
			// Checked for every viewport's worm so the old 2x1 P2 minimap-lift position is covered too.
			Object ws0 = ((Object[]) get(s.settings, "wormSettings"))[0];
			int[] controls = (int[]) get(ws0, "controls");
			int changeCtrl = cls("LieroSettings").getField("CTRL_CHANGE").getInt(null);
			// The looping map changes the 8x8 battle, so make sure viewport 0's worm is alive to show its label.
			Object labelWorm = get(viewports.get(0), "worm");
			set(labelWorm, "visible", true);
			set(labelWorm, "health", 100);
			byte[] before = renderScreen(game, s.vga);
			s.input.getClass().getMethod("pressKey", int.class).invoke(s.input, controls[changeCtrl]);
			byte[] held = renderScreen(game, s.vga);
			s.input.getClass().getMethod("releaseKey", int.class).invoke(s.input, controls[changeCtrl]);
			Object p1 = viewports.get(0);
			int vx = (Integer) get(p1, "rectX1");
			int vy = (Integer) get(p1, "rectY1");
			int stripTop = vy + 198 - 16;
			int changedBottomBand = 0, changedOldTop = 0;
			for (int y = vy; y < vy + 198; y++) {
				for (int x = vx + 60; x < vx + 158; x++) {
					if (before[y * w + x] != held[y * w + x]) {
						if (y < stripTop && y >= stripTop - 12) changedBottomBand++;
						else if (y < vy + 16) changedOldTop++;
					}
				}
			}
			TestSupport.check(changedBottomBand >= 10, tag + " CHANGE weapon label drawn at the bottom-right above the HUD strip ("
					+ changedBottomBand + " changed px)");
			TestSupport.check(changedOldTop == 0, tag + " CHANGE weapon label no longer drawn at the top-right (" + changedOldTop
					+ " changed px)");
		} finally {
			set(s.settings, "map", mapWas);
			game.getClass().getMethod("renderInGame").invoke(game);
		}
	}

	static void verifyGrid(Path assets, int cols, int rows, Path preview) throws Exception {
		String tag = cols + "x" + rows;
		Sim s = newSim(assets, 4242L);
		setGrid(s, cols, rows);
		startGame(s);
		Object game = s.game;
		game.getClass().getMethod("resizeForGame").invoke(game);
		int worms = list(game, "worms").size();
		int vps = list(game, "viewports").size();
		TestSupport.check(worms == cols * rows, tag + " starts " + (cols * rows) + " worms (got " + worms + ")");
		TestSupport.check(vps == cols * rows, tag + " creates " + (cols * rows) + " viewports (got " + vps + ")");
		int w = (Integer) get(s.vga, "width");
		int h = (Integer) get(s.vga, "height");
		Object lvl = get(game, "level");
		int[] mm = expectedMinimap(cols, (Integer) get(lvl, "width"), (Integer) get(lvl, "height"));
		int expH = rows * 200 + mm[1] + 4;
		TestSupport.check(w == cols * 160 && h == expH, tag + " framebuffer is " + (cols * 160) + "x" + expH
				+ " (splitscreen grid plus minimap band, no sidebar; got " + w + "x" + h + ")");

		Method pf = game.getClass().getMethod("processFrame");
		Method render = game.getClass().getMethod("renderInGame");
		int shots = 0;
		for (int t = 0; t < 400; t++) {
			pf.invoke(game);
			if (t % 50 == 49) render.invoke(game);
		}
		for (Object o : list(game, "wobjects")) {
			if ((Boolean) get(o, "used")) shots++;
		}
		render.invoke(game);
		TestSupport.check(!(Boolean) get(game, "gameOver") || cols * rows > 2, tag + " match still running after 400 ticks");

		byte[] screen = (byte[]) get(s.vga, "screen");
		TestSupport.check(screen.length == w * h, tag + " screen buffer matches framebuffer size");
		List<Object> viewports = list(game, "viewports");
		for (int i = 0; i < viewports.size(); i++) {
			Object vp = viewports.get(i);
			int vx = (Integer) get(vp, "rectX1");
			int vy = (Integer) get(vp, "rectY1");
			int col = i % cols;
			int row = i / cols;
			TestSupport.check(vx == col * 160 + 1 && vy == row * 200 + 1,
					tag + " viewport " + i + " placed at cell (" + col + "," + row + ") got (" + vx + "," + vy + ")");
			int vh = (Integer) get(vp, "rectH");
			TestSupport.check(vh == 198 && (Integer) get(vp, "rectW") == 158,
					tag + " viewport " + i + " is full-height 158x198 (got " + get(vp, "rectW") + "x" + vh + ")");
			int colours = distinctColours(screen, w, vx, vy, 158, 198);
			TestSupport.check(colours >= 4, tag + " viewport " + i + " renders terrain (" + colours + " colours)");
			// Reclaimed bottom region (formerly the 42px black HUD bar) now shows the arena.
			int bottom = nonZero(screen, w, vx, row * 200 + 165, 158, 31);
			int bottomColours = distinctColours(screen, w, vx, row * 200 + 165, 158, 31);
			TestSupport.check(bottom >= 158 * 31 / 4 && bottomColours >= 2,
					tag + " viewport " + i + " draws terrain into the reclaimed bottom region (" + bottom + " px, "
							+ bottomColours + " colours)");
			// Compact overlay in the bottom-left corner (2px inset from the bottom edge): health bar colours
			// 234..244 and ammo bar colours 245..255.
			int stripX = vx + 2;
			int stripY = vy + 198 - 14 - 2;
			int health = countRange(screen, w, stripX, stripY, 60, 14, 234, 244);
			int ammo = countRange(screen, w, stripX, stripY, 60, 14, 245, 255);
			TestSupport.check(health + ammo >= 10, tag + " viewport " + i + " bottom overlay has health/ammo bar pixels (health "
					+ health + ", ammo " + ammo + ")");
			TestSupport.check(stripY + 14 == vy + 198 - 2, tag + " viewport " + i + " overlay strip ends 2px above the viewport bottom");
			Object worm = get(vp, "worm");
			TestSupport.check(get(worm, "viewport") == vp, tag + " worm " + i + " owns its viewport");
		}
		// Distinct worm colours: every worm has its own 32-bit RGB ramp.
		byte[][][][] spr = (byte[][][][]) get(s.sprites, "worm");
		java.util.Set<Integer> bases = new java.util.HashSet<>();
		for (int i = 0; i < worms; i++) {
			bases.add(((int[]) s.settings.getClass().getMethod("wormRampRgb", int.class).invoke(s.settings, i))[2]);
		}
		TestSupport.check(bases.size() == worms && spr.length >= worms, tag + " worms have distinct colour ramps");

		verifyBottomMinimapBand(s, cols, rows, tag);

		BufferedImage img = render(s.vga, w * 2, h * 2);
		if (preview != null) {
			ImageIO.write(img, "png", preview.toFile());
		}
		int distinct = 0;
		boolean[] seen = new boolean[1 << 16];
		for (int y = 0; y < img.getHeight(); y += 2) {
			for (int x = 0; x < img.getWidth(); x += 2) {
				int c = (img.getRGB(x, y) >> 4) & 0xFFFF;
				if (!seen[c]) {
					seen[c] = true;
					distinct++;
				}
			}
		}
		TestSupport.check(distinct >= 8, tag + " presented image is non-blank (" + distinct + " colours)");

		// Back to menus: classic 320x200 backdrop.
		game.getClass().getMethod("renderMenuBackdrop").invoke(game);
		TestSupport.check((Integer) get(s.vga, "width") == 320 && (Integer) get(s.vga, "height") == 200,
				tag + " menu backdrop restores 320x200");
		System.out.println("  splitscreen " + tag + ": worms=" + worms + " fb=" + w + "x" + h + " activeShots=" + shots);
	}

	static void press(Object input, String key) throws Exception {
		int code = cls("LieroInput").getField(key).getInt(null);
		input.getClass().getMethod("pressKey", int.class).invoke(input, code);
	}

	static void verifyMenuConfiguresSplitscreen(Path assets) throws Exception {
		Sim s = newSim(assets, 99L);
		Object menus = cls("LieroMenus").getConstructors()[0].newInstance(s.game, s.assets);
		menus.getClass().getMethod("enter", boolean.class).invoke(menus, false);
		Method tick = menus.getClass().getMethod("tick");
		Method render = menus.getClass().getMethod("render");
		// Main menu selection starts on NEW GAME (1); DOWN -> OPTIONS, ENTER.
		press(s.input, "DOS_DOWN");
		tick.invoke(menus);
		press(s.input, "DOS_ENTER");
		tick.invoke(menus);
		TestSupport.check("OPTIONS".equals(get(menus, "subScreen").toString()), "menu enters OPTIONS");
		int colsItem = cls("LieroMenus").getField("OPT_SPLIT_COLS").getInt(null);
		for (int i = 0; i < colsItem; i++) {
			press(s.input, "DOS_DOWN");
			tick.invoke(menus);
		}
		TestSupport.check((Integer) get(menus, "optSel") == colsItem, "options selection reaches SPLITSCREEN COLS");
		// cols 2 -> 3 -> 4
		press(s.input, "DOS_RIGHT");
		tick.invoke(menus);
		press(s.input, "DOS_RIGHT");
		tick.invoke(menus);
		press(s.input, "DOS_DOWN");
		tick.invoke(menus);
		// rows 1 -> 2 -> 3 -> 4
		for (int i = 0; i < 3; i++) {
			press(s.input, "DOS_RIGHT");
			tick.invoke(menus);
		}
		render.invoke(menus);
		int cols = (Integer) get(s.settings, "splitCols");
		int rows = (Integer) get(s.settings, "splitRows");
		TestSupport.check(cols == 4 && rows == 4, "Options menu sets splitscreen to 4x4 (got " + cols + "x" + rows + ")");
		TestSupport.check((Integer) get(s.vga, "width") == 320, "options menu stays on the 320x200 screen");

		// Persist and reload through LIERO.OPT extension; legacy 155-byte prefix stays compatible.
		Path tmp = Files.createTempDirectory("liero13-opt");
		Path opt = tmp.resolve("LIERO.OPT");
		cls("LieroSettings").getMethod("save", Path.class).invoke(s.settings, opt);
		byte[] saved = Files.readAllBytes(opt);
		TestSupport.check(saved.length == 161, "saved LIERO.OPT keeps 155 legacy bytes plus 6 extension bytes (got " + saved.length + ")");
		Object reloaded = cls("LieroSettings").getConstructor().newInstance();
		Object rand = cls("LieroRand").getConstructor(long.class).newInstance(1L);
		cls("LieroSettings").getMethod("load", Path.class, Path.class, rand.getClass()).invoke(reloaded, opt, assets.resolve("NAMES.DAT"), rand);
		TestSupport.check((Integer) get(reloaded, "splitCols") == 4 && (Integer) get(reloaded, "splitRows") == 4,
				"reloaded LIERO.OPT restores 4x4 splitscreen");
		Path legacy = tmp.resolve("LEGACY.OPT");
		Files.write(legacy, java.util.Arrays.copyOf(saved, 155));
		Object legacySettings = cls("LieroSettings").getConstructor().newInstance();
		set(legacySettings, "splitCols", 3);
		cls("LieroSettings").getMethod("load", Path.class, Path.class, rand.getClass()).invoke(legacySettings, legacy, assets.resolve("NAMES.DAT"), rand);
		TestSupport.check((Integer) get(legacySettings, "splitCols") == 2 && (Integer) get(legacySettings, "splitRows") == 1,
				"legacy 155-byte LIERO.OPT loads as classic 2x1");
		Path shipped = assets.resolve("LIERO.OPT");
		if (Files.isRegularFile(shipped)) {
			byte[] b = Files.readAllBytes(shipped);
			System.out.println("  shipped LIERO.OPT bytes=" + b.length);
		}

		// Start the match from the menu: ESC back, UP to NEW GAME, ENTER -> weapon select -> ENTER -> in game.
		press(s.input, "DOS_ESC");
		tick.invoke(menus);
		press(s.input, "DOS_UP");
		tick.invoke(menus);
		Object act = tickAfter(menus, tick, s.input, "DOS_ENTER");
		TestSupport.check("NEW_GAME".equals(act.toString()), "menu NEW GAME selected after configuring 4x4 (got " + act + ")");
		startGame(s);
		Object weapSel = cls("LieroWeapSel").getConstructors()[0].newInstance(s.game);
		weapSel.getClass().getMethod("begin").invoke(weapSel);
		TestSupport.check((Integer) get(s.vga, "width") == 320 && (Integer) get(s.vga, "height") == 200,
				"weapon select renders on classic 320x200");
		weapSel.getClass().getMethod("render").invoke(weapSel);
		press(s.input, "DOS_ENTER");
		boolean done = (Boolean) weapSel.getClass().getMethod("tick").invoke(weapSel);
		TestSupport.check(done, "weapon select completes for 16 worms (CPU worms auto-ready)");
		s.game.getClass().getMethod("resizeForGame").invoke(s.game);
		TestSupport.check(list(s.game, "worms").size() == 16, "4x4 match from menu has 16 worms");
		TestSupport.check((Integer) get(s.vga, "width") == 640 && (Integer) get(s.vga, "height") == 800 + 175 + 4, "4x4 match uses the 640px grid width and 979px tall (800px grid + 179px minimap band)");
	}

	static Object tickAfter(Object menus, Method tick, Object input, String key) throws Exception {
		press(input, key);
		return tick.invoke(menus);
	}

	static void placeWorm(Object w, int px, int py, boolean visible) throws Exception {
		set(w, "x", px << 16);
		set(w, "y", py << 16);
		set(w, "visible", visible);
	}

	static boolean respawnOk(Object game, Object self, int oldX, int oldY, int x, int y) throws Exception {
		Method m = game.getClass().getMethod("checkRespawnPosition", self.getClass(), int.class, int.class, int.class, int.class);
		return (Boolean) m.invoke(game, self, oldX, oldY, x, y);
	}

	/** Clears the spawn footprint around (x, y) of rock, mirroring the clamped [x-3..x+3) x [y-4..y+4) check. */
	static void clearFootprint(Object level, int x, int y) throws Exception {
		byte[] data = (byte[]) get(level, "data");
		int w = (Integer) get(level, "width");
		int h = (Integer) get(level, "height");
		for (int i = Math.max(0, x - 3); i < Math.min(w - 1, x + 3); i++) {
			for (int j = Math.max(0, y - 4); j < Math.min(h - 1, y + 4); j++) {
				data[i + j * w] = 0;
			}
		}
	}

	static void verifyUnifiedRespawnCheck(Path assets) throws Exception {
		for (int[] grid : new int[][] {{2, 1}, {4, 4}}) {
			String tag = grid[0] + "x" + grid[1];
			Sim s = newSim(assets, 77L);
			setGrid(s, grid[0], grid[1]);
			startGame(s);
			Object game = s.game;
			List<Object> worms = list(game, "worms");
			int n = worms.size();
			TestSupport.check(n == grid[0] * grid[1], tag + " respawn check runs with " + n + " worms");
			for (Method m : game.getClass().getMethods()) {
				TestSupport.check(!m.getName().equals("checkRespawnPositionMulti"), tag + " has no checkRespawnPositionMulti");
				TestSupport.check(!(m.getName().equals("checkRespawnPosition") && m.getParameterCount() != 5),
						tag + " has only the unified 5-arg checkRespawnPosition");
			}
			int distLast = (Integer) get(s.exe, "wormMinSpawnDistLast");
			int distEnemy = (Integer) get(s.exe, "wormMinSpawnDistEnemy");
			Object level = get(game, "level");
			byte[] data = (byte[]) get(level, "data");
			int lw = (Integer) get(level, "width");

			Object self = worms.get(0);
			int cx = 250, cy = 175;
			int oldX = 20, oldY = 20; // far from the candidate on both axes
			clearFootprint(level, cx, cy);
			// Park every worm far away (beyond both spawn distances on the x axis) and visible.
			for (int i = 0; i < n; i++) placeWorm(worms.get(i), 20 + i, 330, true);

			TestSupport.check(respawnOk(game, self, oldX, oldY, cx, cy), tag + " accepts a clear spot far from every worm");
			TestSupport.check(!respawnOk(game, self, cx + distLast, cy - distLast, cx, cy),
					tag + " rejects a spot within wormMinSpawnDistLast of the worm's last position");
			TestSupport.check(respawnOk(game, self, cx + distLast + 1, cy, cx, cy),
					tag + " accepts a spot just beyond wormMinSpawnDistLast of the last position");

			// Every other worm blocks the candidate when nearby, whether visible or respawning (!visible).
			for (int i = 1; i < n; i++) {
				Object other = worms.get(i);
				for (boolean visible : new boolean[] {true, false}) {
					String state = visible ? "visible" : "respawning (!visible)";
					placeWorm(other, cx + distEnemy, cy + distEnemy, visible);
					TestSupport.check(!respawnOk(game, self, oldX, oldY, cx, cy),
							tag + " rejects a spot within wormMinSpawnDistEnemy of worm " + i + " (" + state + ")");
					placeWorm(other, cx + distEnemy + 1, cy, visible);
					TestSupport.check(respawnOk(game, self, oldX, oldY, cx, cy),
							tag + " accepts a spot just beyond wormMinSpawnDistEnemy of worm " + i + " (" + state + ")");
				}
				placeWorm(other, 20 + i, 330, true);
			}

			// The respawning worm's own position never blocks itself.
			placeWorm(self, cx, cy, false);
			TestSupport.check(respawnOk(game, self, oldX, oldY, cx, cy), tag + " ignores the respawning worm itself");

			// Rock inside the footprint rejects; rock just outside the half-open footprint does not.
			data[(cx + 2) + (cy + 3) * lw] = 19; // palette 19 is rock
			TestSupport.check(!respawnOk(game, self, oldX, oldY, cx, cy), tag + " rejects rock inside the spawn footprint");
			data[(cx + 2) + (cy + 3) * lw] = 0;
			data[(cx + 3) + cy * lw] = 19;
			data[cx + (cy + 4) * lw] = 19;
			TestSupport.check(respawnOk(game, self, oldX, oldY, cx, cy), tag + " ignores rock just outside [x-3..x+3) x [y-4..y+4)");
			data[(cx + 3) + cy * lw] = 0;
			data[cx + (cy + 4) * lw] = 0;
		}
	}

	/**
	 * Uniform splitscreen spacing: every viewport has the same rectW and rectH, every gap between adjacent
	 * columns is identical, every gap between adjacent rows is identical, and the rendered black gaps (including
	 * the trailing right margin and the gap before the bottom minimap band) match them.
	 */
	static void verifyUniformGaps(Path assets, int cols, int rows) throws Exception {
		String tag = cols + "x" + rows + " uniform gaps";
		Sim s = newSim(assets, 4242L);
		setGrid(s, cols, rows);
		startGame(s);
		Object game = s.game;
		game.getClass().getMethod("resizeForGame").invoke(game);
		set(s.settings, "map", true);
		List<Object> vps = list(game, "viewports");
		TestSupport.check(vps.size() == cols * rows, tag + " has " + (cols * rows) + " viewports");
		int[][] x1 = new int[rows][cols], y1 = new int[rows][cols], vw = new int[rows][cols], vh = new int[rows][cols];
		for (int i = 0; i < vps.size(); i++) {
			Object vp = vps.get(i);
			int c = i % cols, r = i / cols;
			x1[r][c] = (Integer) get(vp, "rectX1");
			y1[r][c] = (Integer) get(vp, "rectY1");
			vw[r][c] = (Integer) get(vp, "rectW");
			vh[r][c] = (Integer) get(vp, "rectH");
			TestSupport.check(vw[r][c] == vw[0][0] && vh[r][c] == vh[0][0],
					tag + " viewport " + i + " is " + vw[r][c] + "x" + vh[r][c] + ", expected " + vw[0][0] + "x" + vh[0][0]);
		}
		int colGap = -1;
		for (int r = 0; r < rows; r++) {
			for (int c = 0; c + 1 < cols; c++) {
				int gap = x1[r][c + 1] - (x1[r][c] + vw[r][c]);
				if (colGap < 0) colGap = gap;
				TestSupport.check(gap == colGap, tag + " gap between columns " + c + " and " + (c + 1) + " in row " + r
						+ " is " + gap + "px, expected " + colGap + "px");
			}
		}
		int rowGap = -1;
		for (int c = 0; c < cols; c++) {
			for (int r = 0; r + 1 < rows; r++) {
				int gap = y1[r + 1][c] - (y1[r][c] + vh[r][c]);
				if (rowGap < 0) rowGap = gap;
				TestSupport.check(gap == rowGap, tag + " gap between rows " + r + " and " + (r + 1) + " in column " + c
						+ " is " + gap + "px, expected " + rowGap + "px");
			}
		}
		if (rowGap < 0) rowGap = 2;
		if (colGap < 0) colGap = 2;

		// Rendered pixels: black divider runs across the grid.
		int[] rgb = (int[]) get(s.vga, "rgbScreen");
		game.getClass().getMethod("renderInGame").invoke(game);
		rgb = (int[]) get(s.vga, "rgbScreen");
		int w = (Integer) get(s.vga, "width");
		int gridW = (Integer) game.getClass().getMethod("gridWidth").invoke(game);
		int gridH = (Integer) game.getClass().getMethod("gridHeight").invoke(game);
		TestSupport.check(gridW == cols * 160 && gridH == rows * 200, tag + " grid is " + gridW + "x" + gridH);
		for (int c = 0; c + 1 < cols; c++) {
			int from = x1[0][c] + vw[0][c];
			int black = 0;
			for (int x = from; x < x1[0][c + 1]; x++) {
				boolean allBlack = true;
				for (int y = 0; y < gridH; y++) if ((rgb[y * w + x] & 0xFFFFFF) != 0) allBlack = false;
				if (allBlack) black++;
			}
			TestSupport.check(black == colGap && x1[0][c + 1] - from == colGap,
					tag + " rendered gap between columns " + c + " and " + (c + 1) + " is " + black + " black px, expected " + colGap);
		}
		for (int r = 0; r + 1 < rows; r++) {
			int from = y1[r][0] + vh[r][0];
			int black = 0;
			for (int y = from; y < y1[r + 1][0]; y++) {
				boolean allBlack = true;
				for (int x = 0; x < gridW; x++) if ((rgb[y * w + x] & 0xFFFFFF) != 0) allBlack = false;
				if (allBlack) black++;
			}
			TestSupport.check(black == rowGap && y1[r + 1][0] - from == rowGap,
					tag + " rendered gap between rows " + r + " and " + (r + 1) + " is " + black + " black px, expected " + rowGap);
		}
		// Trailing gap below the last row up to the minimap's top frame equals the inter-row gap.
		int lastBottom = y1[rows - 1][0] + vh[rows - 1][0];
		int[] m = (int[]) game.getClass().getMethod("minimapBandRect").invoke(game);
		TestSupport.check(m != null, tag + " minimap band present");
		int below = 0;
		for (int y = lastBottom; y < m[1] - 1; y++) {
			boolean allBlack = true;
			for (int x = 0; x < gridW; x++) if ((rgb[y * w + x] & 0xFFFFFF) != 0) allBlack = false;
			if (allBlack) below++;
		}
		TestSupport.check(below == rowGap && (m[1] - 1) - lastBottom == rowGap,
				tag + " black gap between the last viewport row and the minimap frame is " + ((m[1] - 1) - lastBottom)
						+ "px, expected " + rowGap + "px");
		// Trailing space right of the last column up to the grid edge equals the left outer margin.
		int lastRight = x1[0][cols - 1] + vw[0][cols - 1];
		int rightMargin = gridW - lastRight;
		TestSupport.check(rightMargin == x1[0][0], tag + " right margin at the grid edge is " + rightMargin
				+ "px, left margin is " + x1[0][0] + "px");
		System.out.println("  " + tag + ": viewport " + vw[0][0] + "x" + vh[0][0] + ", column gap " + colGap
				+ "px, row gap " + rowGap + "px, bottom gap " + ((m[1] - 1) - lastBottom) + "px, right margin " + rightMargin + "px");
	}

	static void verifySplitscreen(Path workspaceRoot) throws Exception {
		Path proj = workspaceRoot.resolve("projects").resolve("liero-1-third");
		compileProject(proj);
		Path assets = proj.resolve("assets");
		Sim classic = newSim(assets, 1L);
		TestSupport.check((Integer) classic.settings.getClass().getMethod("wormCount").invoke(classic.settings) == 2,
				"default splitscreen is 2x1 with 2 worms");
		verifyGrid(assets, 2, 1, null);
		verifyGrid(assets, 2, 2, null);
		verifyGrid(assets, 3, 3, null);
		verifyGrid(assets, 4, 4, workspaceRoot.resolve("preview-liero-4x4-overlay.png"));
		verifyMenuConfiguresSplitscreen(assets);
		verifyUnifiedRespawnCheck(assets);
		verifySineWheelColours();
		verifyGrid(assets, 8, 8, workspaceRoot.resolve("preview-liero-8x8.png"));
		verifyEightByEight(assets);
		verifyMenuCyclesToEight(assets);
		verifyUniformGaps(assets, 2, 1);
		verifyUniformGaps(assets, 4, 4);
		verifyUniformGaps(assets, 8, 8);
	}

	static int[] sineRgb(double theta) throws Exception {
		return (int[]) cls("LieroSettings").getMethod("sineWheelRgb255", double.class).invoke(null, theta);
	}

	static void checkRgb(int[] got, int r, int g, int b, String tag) {
		TestSupport.check(got[0] == r && got[1] == g && got[2] == b,
				tag + " sine wheel rgb " + r + "," + g + "," + b + " (got " + got[0] + "," + got[1] + "," + got[2] + ")");
	}

	/** OKLCH colour wheel: uniform perceived lightness and chroma around the wheel, 6-bit scaling, distinct worm colours. */
	static void verifySineWheelColours() throws Exception {
		double pi = Math.PI;
		double wheelL = (Double) cls("LieroSettings").getField("WHEEL_LIGHTNESS").get(null);
		double wheelC = (Double) cls("LieroSettings").getField("WHEEL_CHROMA").get(null);
		compactui.OkLab.WheelPeak peak = compactui.OkLab.peakUniformWheel();
		TestSupport.check(Math.abs(wheelL - peak.L()) < 1e-9 && Math.abs(wheelC - peak.C()) < 1e-9,
				"colour wheel uses the peak uniform-chroma OKLCH wheel L=" + peak.L() + ", C=" + peak.C() + " (got " + wheelL + ", " + wheelC + ")");
		int maxChannel = 0;
		double minL = 9, maxL = -9, minC = 9, maxC = -9;
		for (int k = 0; k < 360; k++) {
			double th = k * 2 * pi / 360;
			int[] c = sineRgb(th);
			int rgb = (c[0] << 16) | (c[1] << 8) | c[2];
			int mx = Math.max(c[0], Math.max(c[1], c[2]));
			maxChannel = Math.max(maxChannel, mx);
			TestSupport.check(mx <= 254, "colour wheel hue " + k + " deg has no channel maxed out at 255 (max " + mx + ")");
			compactui.OkLab.Lab lab = compactui.OkLab.srgbToOkLab(rgb);
			compactui.OkLab.Lch lch = compactui.OkLab.okLabToOkLch(lab);
			minL = Math.min(minL, lab.L());
			maxL = Math.max(maxL, lab.L());
			minC = Math.min(minC, lch.C());
			maxC = Math.max(maxC, lch.C());
			TestSupport.check(Math.abs(lab.L() - wheelL) <= 0.015,
					"colour wheel hue " + k + " deg has OKLab L within 0.015 of " + wheelL + " (got " + lab.L() + ")");
			TestSupport.check(Math.abs(lch.C() - wheelC) <= 0.01,
					"colour wheel hue " + k + " deg keeps OKLCH chroma " + wheelC + " (got " + lch.C() + ")");
			double h = lch.hRadians();
			if (h < 0) h += 2 * pi;
			double dh = Math.abs(h - th);
			dh = Math.min(dh, 2 * pi - dh);
			TestSupport.check(dh < 0.05, "colour wheel angle " + k + " deg is the OKLCH hue (got " + Math.toDegrees(h) + ")");
			int want = compactui.OkLab.okLchToSrgbGamutSafe(wheelL, wheelC, th);
			TestSupport.check(rgb == want, "colour wheel at " + k + " deg equals OkLab.okLchToSrgbGamutSafe");
		}
		TestSupport.check(maxL - minL <= 0.015, "colour wheel perceived lightness spread <= 0.015 (got " + (maxL - minL) + ")");
		// The old three-sine wheel varied widely in perceived lightness; confirm the new wheel is far flatter.
		double sMin = 9, sMax = -9;
		for (int k = 0; k < 360; k++) {
			double th = k * 2 * pi / 360;
			int sr = (int) Math.round((Math.sin(th) + 1) * 0.5 * 255), sg = (int) Math.round((Math.sin(th + 2 * pi / 3) + 1) * 0.5 * 255);
			int sb = (int) Math.round((Math.sin(th + 4 * pi / 3) + 1) * 0.5 * 255);
			double L = compactui.OkLab.srgbToOkLab((sr << 16) | (sg << 8) | sb).L();
			sMin = Math.min(sMin, L);
			sMax = Math.max(sMax, L);
		}
		TestSupport.check(sMax - sMin > 0.3, "old sine wheel lightness spread is large (" + (sMax - sMin) + ")");
		TestSupport.check(maxC - minC <= 0.005, "colour wheel chroma is uniform around the wheel (spread " + (maxC - minC) + ")");
		TestSupport.check(minC >= 0.12, "colour wheel is vibrant: minimum chroma >= 0.12 (got " + minC + ")");
		System.out.println("  colour wheel max channel " + maxChannel);
		System.out.println("  colour wheel OKLab L " + minL + " .. " + maxL + ", chroma " + minC + " .. " + maxC
				+ " (old sine wheel L " + sMin + " .. " + sMax + ")");

		int[] c90 = sineRgb(pi / 2);
		int[] v6 = (int[]) cls("LieroSettings").getMethod("sineWheelVga6", double.class).invoke(null, pi / 2);
		for (int j = 0; j < 3; j++) {
			TestSupport.check(v6[j] == (int) Math.round(c90[j] * 63.0 / 255.0), "sineWheelVga6 scales component " + j + " to 6-bit");
		}

		Object settings = cls("LieroSettings").getConstructor().newInstance();
		Object[] ws = (Object[]) get(settings, "wormSettings");
		TestSupport.check(ws.length == 64, "settings hold 64 worm slots (got " + ws.length + ")");
		int[] p1 = (int[]) get(ws[0], "rgb"), p2 = (int[]) get(ws[1], "rgb");
		TestSupport.check(p1[0] == 26 && p1[1] == 26 && p1[2] == 63 && p2[0] == 15 && p2[1] == 43 && p2[2] == 15,
				"P1/P2 keep classic default colours");
		java.util.Set<Integer> bases = new java.util.HashSet<>();
		java.util.Set<String> rgbs = new java.util.HashSet<>();
		for (int i = 0; i < 64; i++) {
			int base = (Integer) cls("LieroSettings").getMethod("wormColourBase", int.class).invoke(null, i);
			TestSupport.check(base >= 0 && base < 256, "worm " + (i + 1) + " palette index in 0..255");
			bases.add(base);
			int[] c = (int[]) get(ws[i], "rgb");
			rgbs.add(c[0] + "," + c[1] + "," + c[2]);
			if (i >= 2) {
				double th = (Double) cls("LieroSettings").getMethod("wormWheelTheta", int.class).invoke(null, i);
				int[] w6 = (int[]) cls("LieroSettings").getMethod("sineWheelVga6", double.class).invoke(null, th);
				TestSupport.check(c[0] == w6[0] && c[1] == w6[1] && c[2] == w6[2], "worm " + (i + 1) + " uses its sine-wheel colour");
			}
		}
		java.util.Set<Integer> rampBases = new java.util.HashSet<>();
		for (int i = 0; i < 64; i++) {
			rampBases.add(((int[]) settings.getClass().getMethod("wormRampRgb", int.class).invoke(settings, i))[2]);
		}
		TestSupport.check(rampBases.size() == 64, "all 64 worms own distinct 32-bit RGB base colours (got " + rampBases.size() + ")");
		TestSupport.check(rgbs.size() == 64, "all 64 worms have distinct 6-bit colours (got " + rgbs.size() + ")");
		System.out.println("  sine wheel: 64 distinct worm colours and palette slots");
	}

	/** 8x8 specifics: scaled pools, palette integrity after ticking, and fast respawn of all 64 worms. */
	static void verifyEightByEight(Path assets) throws Exception {
		Sim s = newSim(assets, 4242L);
		setGrid(s, 8, 8);
		startGame(s);
		Object game = s.game;
		game.getClass().getMethod("resizeForGame").invoke(game);
		int scale = (Integer) cls("LieroGame").getMethod("objectPoolScale", int.class).invoke(null, 64);
		TestSupport.check(scale == 32, "64 worms scale object pools 32x (got " + scale + ")");
		TestSupport.check((Integer) cls("LieroGame").getMethod("objectPoolScale", int.class).invoke(null, 2) == 1,
				"2 worms keep classic object pool capacities");
		String[] names = {"wobjects", "nobjects", "sobjects", "bobjects"};
		int[] baseSizes = {600, 600, 700, 700};
		for (int i = 0; i < 4; i++) {
			int n = list(game, names[i]).size();
			TestSupport.check(n == baseSizes[i] * 32, "8x8 " + names[i] + " pool is " + (baseSizes[i] * 32) + " (got " + n + ")");
		}
		List<Object> worms = list(game, "worms");
		TestSupport.check(worms.size() == 64 && list(game, "viewports").size() == 64, "8x8 has 64 worms and 64 viewports");

		Method pf = game.getClass().getMethod("processFrame");
		long t0 = System.nanoTime();
		for (int t = 0; t < 1500; t++) pf.invoke(game);
		game.getClass().getMethod("renderInGame").invoke(game);
		long ms = (System.nanoTime() - t0) / 1_000_000;

		// Colour integrity: every extra worm's registered RGB ramp still matches its sine-wheel ramp after ticking.
		Object[] ws = (Object[]) get(s.settings, "wormSettings");
		for (int i = 2; i < 64; i++) {
			int[] want = (int[]) s.settings.getClass().getMethod("wormRampRgb", int.class).invoke(s.settings, i);
			int[] got = (int[]) s.vga.getClass().getMethod("wormRampRgb", int.class).invoke(s.vga, i);
			TestSupport.check(java.util.Arrays.equals(want, got),
					"worm " + (i + 1) + " keeps its own 32-bit RGB ramp after ticking");
		}
		// Classic P1 base colour untouched.
		TestSupport.check((Integer) get(ws[0], "colour") == 32 && (Integer) get(ws[1], "colour") == 41, "P1/P2 keep palette bases 32/41");

		// Fast respawn: time the spawn search (beginRespawn) for every worm; it must not burn the 50,000-trial cap.
		Method beginRespawn = null;
		for (Method m : worms.get(0).getClass().getMethods()) if (m.getName().equals("beginRespawn")) beginRespawn = m;
		TestSupport.check(beginRespawn != null, "Worm.beginRespawn available");
		long r0 = System.nanoTime();
		for (int round = 0; round < 5; round++) {
			for (Object w : worms) beginRespawn.invoke(w, game);
		}
		long respawnMs = (System.nanoTime() - r0) / 1_000_000;
		int inside = 0;
		java.util.Set<String> spots = new java.util.HashSet<>();
		for (Object w : worms) {
			int wx = ((Integer) get(w, "x")) >> 16, wy = ((Integer) get(w, "y")) >> 16;
			if (wx >= 0 && wx < 504 && wy >= 0 && wy < 350) inside++;
			spots.add(wx + "," + wy);
		}
		TestSupport.check(inside == 64, "8x8 respawn places every worm inside the level (" + inside + "/64)");
		TestSupport.check(spots.size() >= 48, "8x8 respawn spreads worms across distinct spots (" + spots.size() + " distinct)");
		TestSupport.check(respawnMs < 5000, "8x8 respawn search for 64 worms x 5 rounds is fast (" + respawnMs + " ms)");
		Method dist = game.getClass().getDeclaredMethod("spawnEnemyDist", int.class);
		dist.setAccessible(true);
		int d64 = (Integer) dist.invoke(game, 0);
		int distEnemy = (Integer) get(s.exe, "wormMinSpawnDistEnemy");
		TestSupport.check(d64 < distEnemy && d64 >= 8, "8x8 enemy spawn distance scales down from " + distEnemy + " to " + d64);
		System.out.println("  8x8: pools x" + scale + ", 1500 ticks in " + ms + " ms, 320 respawn searches in " + respawnMs
				+ " ms, enemy spawn dist " + d64 + ", distinct spots " + spots.size());

		// Pools shrink back to classic size when returning to 2x1.
		setGrid(s, 2, 1);
		game.getClass().getMethod("syncSplitGrid").invoke(game);
		TestSupport.check(list(game, "wobjects").size() == 600 && list(game, "bobjects").size() == 700,
				"returning to 2x1 restores classic pool capacities");
	}

	/** Options menu cycles SPLITSCREEN COLS / ROWS through 1..8 and LIERO.OPT round-trips 8x8. */
	static void verifyMenuCyclesToEight(Path assets) throws Exception {
		Sim s = newSim(assets, 99L);
		Object menus = cls("LieroMenus").getConstructors()[0].newInstance(s.game, s.assets);
		menus.getClass().getMethod("enter", boolean.class).invoke(menus, false);
		Method tick = menus.getClass().getMethod("tick");
		press(s.input, "DOS_DOWN");
		tick.invoke(menus);
		press(s.input, "DOS_ENTER");
		tick.invoke(menus);
		int colsItem = cls("LieroMenus").getField("OPT_SPLIT_COLS").getInt(null);
		for (int i = 0; i < colsItem; i++) {
			press(s.input, "DOS_DOWN");
			tick.invoke(menus);
		}
		java.util.Set<Integer> seenCols = new java.util.TreeSet<>();
		for (int i = 0; i < 8; i++) {
			press(s.input, "DOS_RIGHT");
			tick.invoke(menus);
			seenCols.add((Integer) get(s.settings, "splitCols"));
		}
		TestSupport.check(seenCols.equals(java.util.Set.of(1, 2, 3, 4, 5, 6, 7, 8)) && (Integer) get(s.settings, "splitCols") == 2,
				"SPLITSCREEN COLS cycles 1..8 and wraps back to 2 (saw " + seenCols + ")");
		press(s.input, "DOS_DOWN");
		tick.invoke(menus);
		// Cycling cols through 1x1 bumped rows to 2 (a match needs 2 cells); start the row cycle from a known 2.
		int rowStart = (Integer) get(s.settings, "splitRows");
		java.util.Set<Integer> seenRows = new java.util.TreeSet<>();
		for (int i = 0; i < 8; i++) {
			press(s.input, "DOS_RIGHT");
			tick.invoke(menus);
			seenRows.add((Integer) get(s.settings, "splitRows"));
		}
		TestSupport.check(seenRows.equals(java.util.Set.of(1, 2, 3, 4, 5, 6, 7, 8)) && (Integer) get(s.settings, "splitRows") == rowStart,
				"SPLITSCREEN ROWS cycles 1..8 and wraps back to " + rowStart + " (saw " + seenRows + ")");
		// Back to cols: set cols to 2 and rows to 1.
		press(s.input, "DOS_UP");
		tick.invoke(menus);
		while ((Integer) get(s.settings, "splitCols") != 2) {
			press(s.input, "DOS_RIGHT");
			tick.invoke(menus);
		}
		press(s.input, "DOS_DOWN");
		tick.invoke(menus);
		while ((Integer) get(s.settings, "splitRows") != 1) {
			press(s.input, "DOS_RIGHT");
			tick.invoke(menus);
		}
		// Set 8x8: cols 2 -> 8 is 6 rights (2..8), rows 1 -> 8 is 7 rights.
		press(s.input, "DOS_UP");
		tick.invoke(menus);
		for (int i = 0; i < 6; i++) {
			press(s.input, "DOS_RIGHT");
			tick.invoke(menus);
		}
		press(s.input, "DOS_DOWN");
		tick.invoke(menus);
		for (int i = 0; i < 7; i++) {
			press(s.input, "DOS_RIGHT");
			tick.invoke(menus);
		}
		int cols = (Integer) get(s.settings, "splitCols"), rows = (Integer) get(s.settings, "splitRows");
		TestSupport.check(cols == 8 && rows == 8, "Options menu sets splitscreen to 8x8 (got " + cols + "x" + rows + ")");
		Path tmp = Files.createTempDirectory("liero13-opt8");
		Path opt = tmp.resolve("LIERO.OPT");
		cls("LieroSettings").getMethod("save", Path.class).invoke(s.settings, opt);
		Object reloaded = cls("LieroSettings").getConstructor().newInstance();
		Object rand = cls("LieroRand").getConstructor(long.class).newInstance(1L);
		cls("LieroSettings").getMethod("load", Path.class, Path.class, rand.getClass()).invoke(reloaded, opt, assets.resolve("NAMES.DAT"), rand);
		TestSupport.check((Integer) get(reloaded, "splitCols") == 8 && (Integer) get(reloaded, "splitRows") == 8,
				"reloaded LIERO.OPT restores 8x8 splitscreen");
		startGame(s);
		s.game.getClass().getMethod("resizeForGame").invoke(s.game);
		TestSupport.check(list(s.game, "worms").size() == 64, "8x8 match from menu has 64 worms");
	}
}
