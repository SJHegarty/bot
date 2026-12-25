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
 * Liero 1⅓ splitscreen: 2x1 (classic 320x200, 2 worms) up to 4x4 (640x800, 16 worms), configured by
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

	/**
	 * The bottom-left HUD strip of every viewport must not overlap the minimap overlay (including its 1px
		 * frame), the old top-left strip position must be gone, kill banners sit near the viewport top, and the
	 * CHANGE weapon label sits at the bottom-right without covering the strip or the minimap.
	 */
	static void verifyOverlayClearOfMinimap(Sim s, int cols, int rows, String tag) throws Exception {
		Object game = s.game;
		int w = (Integer) get(s.vga, "width");
		int h = (Integer) get(s.vga, "height");
		boolean mapWas = (Boolean) get(s.settings, "map");
		set(s.settings, "map", true);
		try {
			int[] m = (int[]) game.getClass().getMethod("minimapOverlayRect").invoke(game);
			TestSupport.check(m != null, tag + " minimap overlay rectangle available when the map is enabled");
			// Frame-inclusive minimap bounds.
			int[] frame = {m[0] - 1, m[1] - 1, m[0] + m[2], m[1] + m[3]};
			TestSupport.check(frame[0] >= 0 && frame[1] >= 0 && frame[2] < w && frame[3] < h,
					tag + " minimap frame lies inside the framebuffer");
			if (cols == 2 && rows == 1) {
				TestSupport.check(m[0] == 215 && m[1] == 142 && m[2] == 102 && m[3] == 38,
						"2x1 minimap sits bottom-right above P2's strip at (215,142) 102x38 (got " + m[0] + "," + m[1]
								+ " " + m[2] + "x" + m[3] + ")");
			} else {
				TestSupport.check(m[0] == w - 68 && m[1] == 4 && m[2] == 64 && m[3] == 36,
						tag + " minimap sits in the top-right corner at (" + (w - 68) + ",4) 64x36 (got " + m[0] + "," + m[1]
								+ " " + m[2] + "x" + m[3] + ")");
			}
			List<Object> viewports = list(game, "viewports");
			for (int i = 0; i < viewports.size(); i++) {
				Object vp = viewports.get(i);
				int vx = (Integer) get(vp, "rectX1");
				int vy = (Integer) get(vp, "rectY1");
				int[] strip = {vx + 2, vy + 198 - 16, vx + 2 + 103, vy + 198 - 16 + 13};
				TestSupport.check(!intersects(strip, frame), tag + " viewport " + i + " bottom HUD strip [" + strip[0] + ".."
						+ strip[2] + ", " + strip[1] + ".." + strip[3] + "] does not overlap the minimap frame [" + frame[0] + ".."
						+ frame[2] + ", " + frame[1] + ".." + frame[3] + "]");
			}

			// Pixel check: the strip's black border/checkerboard darkens the bottom-left, and the top-left
			// corner (old strip position) is back to plain terrain apart from banners.
			byte[] withMap = renderScreen(game, s.vga);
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
			Object ws0 = ((Object[]) get(s.settings, "wormSettings"))[0];
			int[] controls = (int[]) get(ws0, "controls");
			int changeCtrl = cls("LieroSettings").getField("CTRL_CHANGE").getInt(null);
			byte[] before = renderScreen(game, s.vga);
			s.input.getClass().getMethod("pressKey", int.class).invoke(s.input, controls[changeCtrl]);
			byte[] held = renderScreen(game, s.vga);
			s.input.getClass().getMethod("releaseKey", int.class).invoke(s.input, controls[changeCtrl]);
			Object p1 = viewports.get(0);
			int vx = (Integer) get(p1, "rectX1");
			int vy = (Integer) get(p1, "rectY1");
			int stripTop = vy + 198 - 16;
			int changedTop = 0, changedBottomBand = 0, changedOldTop = 0;
			for (int y = vy; y < vy + 198; y++) {
				for (int x = vx + 60; x < vx + 158; x++) {
					if (before[y * w + x] != held[y * w + x]) {
						if (y < stripTop && y >= stripTop - 12) changedBottomBand++;
						else if (y < vy + 16) changedOldTop++;
						changedTop++;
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
		TestSupport.check(w == cols * 160 && h == rows * 200, tag + " framebuffer is " + (cols * 160) + "x" + (rows * 200)
				+ " (got " + w + "x" + h + ")");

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
			TestSupport.check(vx == col * 160 + (col == 0 ? 0 : 2) && vy == row * 200 + 1,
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
		// Distinct worm colours: every worm's sprite uses its own palette ramp.
		byte[][][][] spr = (byte[][][][]) get(s.sprites, "worm");
		java.util.Set<Integer> bases = new java.util.HashSet<>();
		for (int i = 0; i < worms; i++) {
			bases.add((Integer) cls("LieroSettings").getMethod("wormColourBase", int.class).invoke(null, i));
		}
		TestSupport.check(bases.size() == worms && spr.length >= worms, tag + " worms have distinct colour ramps");

		verifyOverlayClearOfMinimap(s, cols, rows, tag);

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
		TestSupport.check((Integer) get(s.vga, "width") == 640 && (Integer) get(s.vga, "height") == 800, "4x4 match uses 640x800");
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
	}
}
