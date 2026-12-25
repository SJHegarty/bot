import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import javax.imageio.ImageIO;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Liero 1⅓ Kill'em All points ranking (n29): every worm tracks suicides (deaths caused by its own weapon,
 * projectile or explosion), points = kills - suicides, and rankedWorms() sorts Kill'em All by points desc,
 * then kills desc, then lives desc, then worm index. The right scoreboard panel shows right-aligned
 * PTS / KILLS / LIVES columns under a column header row, and the left zoom header shows P:n K:n L:n.
 */
final class LieroPointsRankingTests {

	private LieroPointsRankingTests() {}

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
	static List<Object> worms(Object game) throws Exception {
		return (List<Object>) get(game, "worms");
	}

	static int mode(String n) throws Exception {
		return cls("LieroSettings").getField(n).getInt(null);
	}

	static void compileProject(Path proj) throws Exception {
		Path outDir = Files.createTempDirectory("liero13-points");
		List<String> args = new ArrayList<>(List.of("-d", outDir.toString(), "-cp", System.getProperty("java.class.path")));
		try (Stream<Path> s = Files.walk(proj.resolve("src"))) {
			for (Path p : s.filter(p -> p.toString().endsWith(".java")).sorted().toList()) args.add(p.toString());
		}
		JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
		TestSupport.check(jc != null, "system Java compiler available for Liero 1\u2153 sources");
		int rc = jc.run(null, null, null, args.toArray(new String[0]));
		TestSupport.check(rc == 0, "Liero 1\u2153 sources compile for points ranking tests");
		loader = new URLClassLoader(new URL[] {outDir.toUri().toURL(), proj.resolve("resources").toUri().toURL()},
				LieroPointsRankingTests.class.getClassLoader());
	}

	static final class App {
		Object app, game, vga, settings;
	}

	static App newApp(Path proj, int cols, int rows, int mode) throws Exception {
		App a = new App();
		Class<?> appCls = cls("LieroOneThirdApp");
		a.app = appCls.getConstructor().newInstance();
		Class<?> ctxCls = Class.forName("studio.StudioContext");
		Object ctx = ctxCls.getConstructor(Path.class, long.class).newInstance(proj, 4242L);
		appCls.getMethod("init", ctxCls).invoke(a.app, ctx);
		a.game = appCls.getMethod("game").invoke(a.app);
		a.settings = appCls.getMethod("settings").invoke(a.app);
		Field vf = a.game.getClass().getDeclaredField("vga");
		vf.setAccessible(true);
		a.vga = vf.get(a.game);
		for (Object w : (Object[]) get(a.settings, "wormSettings")) set(w, "controller", 1);
		a.settings.getClass().getMethod("setSplitGrid", int.class, int.class).invoke(a.settings, cols, rows);
		set(a.settings, "gameMode", mode);
		set(a.settings, "map", true);
		restart(a, proj);
		Field sf = appCls.getDeclaredField("state");
		sf.setAccessible(true);
		@SuppressWarnings({"unchecked", "rawtypes"})
		Object inGame = Enum.valueOf((Class<Enum>) sf.getType(), "IN_GAME");
		sf.set(a.app, inGame);
		return a;
	}

	static void restart(App a, Path proj) throws Exception {
		Path assets = proj.resolve("assets");
		a.game.getClass().getMethod("generateOrLoadLevel", Path.class).invoke(a.game, assets);
		a.game.getClass().getMethod("startNewGame", Path.class).invoke(a.game, assets);
		set(a.game, "gameStarted", true);
		a.game.getClass().getMethod("resizeForGame").invoke(a.game);
		for (int i = 0; i < 30; i++) step(a);
	}

	static void step(App a) throws Exception {
		a.game.getClass().getMethod("processFrame").invoke(a.game);
	}

	static int ftoi(int v) {
		return v >> 16;
	}

	static int points(Object w) throws Exception {
		return (Integer) w.getClass().getMethod("points").invoke(w);
	}

	static int[] ranked(Object game) throws Exception {
		@SuppressWarnings("unchecked")
		List<Object> r = (List<Object>) game.getClass().getMethod("rankedWorms").invoke(game);
		int[] out = new int[r.size()];
		for (int i = 0; i < out.length; i++) out[i] = (Integer) get(r.get(i), "index");
		return out;
	}

	/** Finds an sObject type that damages worms. */
	static int damagingSObject(Object game) throws Exception {
		Object exe = get(game, "exe");
		Object[] so = (Object[]) get(exe, "sObjects");
		for (int i = 0; i < so.length; i++) {
			if ((Integer) get(so[i], "damage") > 0 && (Integer) get(so[i], "detectRange") > 0) return i;
		}
		throw new AssertionError("no damaging sObject type");
	}

	/** Blows up a damaging explosion owned by {@code owner} on top of worm {@code victim} until it dies. */
	static void explodeOn(App a, int victim, Object owner, int sid) throws Exception {
		Object v = worms(a.game).get(victim);
		for (int guard = 0; guard < 200 && (Integer) get(v, "health") > 0; guard++) {
			a.game.getClass().getMethod("createSObject", int.class, int.class, int.class, cls("LieroGame$Worm"))
					.invoke(a.game, sid, ftoi((Integer) get(v, "x")), ftoi((Integer) get(v, "y")), owner);
		}
		TestSupport.check((Integer) get(v, "health") <= 0, "explosion killed worm " + victim);
		// Death is processed on the next frame the worm is visible.
		for (int i = 0; i < 3 && (Boolean) get(v, "visible"); i++) step(a);
		TestSupport.check(!(Boolean) get(v, "visible"), "worm " + victim + " death processed");
	}

	static void verifySuicidesAndKills(Path proj) throws Exception {
		App a = newApp(proj, 2, 2, mode("GM_KILL_EM_ALL"));
		List<Object> ws = worms(a.game);
		for (Object w : ws) {
			TestSupport.check((Integer) get(w, "suicides") == 0 && (Integer) get(w, "kills") == 0 && points(w) == 0,
					"new match starts every worm with 0 kills, 0 suicides and 0 points");
		}
		int sid = damagingSObject(a.game);
		Object w0 = ws.get(0), w1 = ws.get(1), w2 = ws.get(2);

		// Worm 1 kills worm 2 with its own explosion: worm 1 gains a kill and a point, no suicide anywhere.
		explodeOn(a, 2, w1, sid);
		TestSupport.check((Integer) get(w1, "kills") == 1 && (Integer) get(w1, "suicides") == 0 && points(w1) == 1,
				"enemy kill: worm 1 kills=1 suicides=0 points=1 (got k=" + get(w1, "kills") + " s=" + get(w1, "suicides") + ")");
		TestSupport.check((Integer) get(w2, "suicides") == 0 && (Integer) get(w2, "kills") == 0,
				"enemy kill is not counted as a suicide for the victim");

		// Worm 0 blows itself up: one suicide, points -1.
		explodeOn(a, 0, w0, sid);
		TestSupport.check((Integer) get(w0, "suicides") == 1 && (Integer) get(w0, "kills") == 0 && points(w0) == -1,
				"self-kill: worm 0 suicides=1 kills=0 points=-1 (got k=" + get(w0, "kills") + " s=" + get(w0, "suicides") + ")");
		TestSupport.check((Integer) get(w1, "kills") == 1 && (Integer) get(w1, "suicides") == 0,
				"worm 0's suicide does not change worm 1's stats");

		// Dead worm stays dead for a while: suicides must not be double-counted on later frames.
		for (int i = 0; i < 60; i++) step(a);
		TestSupport.check((Integer) get(w0, "suicides") == 1, "suicide counted once per death (got " + get(w0, "suicides") + ")");

		// Respawn worm 0 and let it kill itself again: points go further negative.
		for (int i = 0; i < 400 && !(Boolean) get(w0, "visible"); i++) step(a);
		TestSupport.check((Boolean) get(w0, "visible"), "worm 0 respawned");
		explodeOn(a, 0, w0, sid);
		TestSupport.check((Integer) get(w0, "suicides") == 2 && points(w0) == -2,
				"second self-kill: worm 0 suicides=2 points=-2 (got s=" + get(w0, "suicides") + " p=" + points(w0) + ")");

		String score = (String) a.game.getClass().getMethod("scoreboardScore", cls("LieroGame$Worm")).invoke(a.game, w0);
		TestSupport.check(score.equals("P:-2 K:0 L:" + Math.max(0, (Integer) get(w0, "lives"))),
				"Kill'em All score text shows points, kills and lives (got " + score + ")");

		// Restart resets suicides alongside kills.
		restart(a, proj);
		for (Object w : worms(a.game)) {
			TestSupport.check((Integer) get(w, "suicides") == 0 && (Integer) get(w, "kills") == 0 && points(w) == 0,
					"restart resets suicides, kills and points");
		}
		System.out.println("  suicides counted once per self-kill, enemy kills add kills/points, restart resets suicides");
	}

	static void setStats(Object w, int kills, int suicides, int lives) throws Exception {
		set(w, "kills", kills);
		set(w, "suicides", suicides);
		set(w, "lives", lives);
	}

	static void verifyRanking(Path proj) throws Exception {
		App a = newApp(proj, 2, 2, mode("GM_KILL_EM_ALL"));
		List<Object> ws = worms(a.game);
		// index: kills, suicides, lives -> points
		// 0: 5-3=2 lives 9 | 1: 7-1=6 lives 1 | 2: 2-4=-2 lives 9 | 3: 4-2=2 lives 2
		setStats(ws.get(0), 5, 3, 9);
		setStats(ws.get(1), 7, 1, 1);
		setStats(ws.get(2), 2, 4, 9);
		setStats(ws.get(3), 4, 2, 2);
		int[] r = ranked(a.game);
		TestSupport.check(Arrays.equals(r, new int[] {1, 0, 3, 2}),
				"Kill'em All ranks by points desc (6, 2, 2, -2), points tie broken by kills desc (got " + Arrays.toString(r) + ")");

		// Points tie and kills tie: lives desc decides; negative points rank below zero.
		setStats(ws.get(0), 3, 1, 2);
		setStats(ws.get(1), 3, 1, 5);
		setStats(ws.get(2), 0, 0, 9);
		setStats(ws.get(3), 1, 3, 9);
		r = ranked(a.game);
		TestSupport.check(Arrays.equals(r, new int[] {1, 0, 2, 3}),
				"points tie + kills tie broken by lives desc; 0 points above negative points (got " + Arrays.toString(r) + ")");

		// Full tie: worm index ascending.
		for (int i = 0; i < 4; i++) setStats(ws.get(i), 2, 1, 3);
		r = ranked(a.game);
		TestSupport.check(Arrays.equals(r, new int[] {0, 1, 2, 3}), "full tie broken by worm index asc (got " + Arrays.toString(r) + ")");

		// A worm with fewer lives but more points outranks a worm with more lives (the old lives-first bug).
		setStats(ws.get(0), 0, 0, 5);
		setStats(ws.get(1), 7, 0, 3);
		setStats(ws.get(2), 0, 0, 5);
		setStats(ws.get(3), 0, 0, 5);
		r = ranked(a.game);
		TestSupport.check(r[0] == 1, "worm with 7 kills / 3 lives ranks above worms with 0 kills / 5 lives (got " + Arrays.toString(r) + ")");

		// Game of Tag and CTF keep their own ordering.
		set(a.settings, "gameMode", mode("GM_GAME_OF_TAG"));
		set(ws.get(0), "timer", 30); set(ws.get(1), "timer", 5); set(ws.get(2), "timer", 12); set(ws.get(3), "timer", 5);
		for (int i = 0; i < 4; i++) setStats(ws.get(i), 0, 0, 3);
		set(ws.get(3), "kills", 2);
		r = ranked(a.game);
		TestSupport.check(Arrays.equals(r, new int[] {3, 1, 2, 0}), "Game of Tag still ranks by tag time asc, kills desc (got " + Arrays.toString(r) + ")");
		for (String m : new String[] {"GM_CTF", "GM_SIMPLE_CTF"}) {
			set(a.settings, "gameMode", mode(m));
			set(ws.get(0), "flags", 1); set(ws.get(1), "flags", 0); set(ws.get(2), "flags", 3); set(ws.get(3), "flags", 1);
			set(ws.get(3), "kills", 4);
			r = ranked(a.game);
			TestSupport.check(Arrays.equals(r, new int[] {2, 3, 0, 1}), m + " still ranks by flags desc, kills desc (got " + Arrays.toString(r) + ")");
		}
		System.out.println("  ranking: points desc, kills desc, lives desc, index asc; Tag and CTF unchanged");
	}

	static BufferedImage composite(App a, int w, int h) throws Exception {
		a.game.getClass().getMethod("renderInGame").invoke(a.game);
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		a.app.getClass().getMethod("renderCompositeFrame", Graphics2D.class, int.class, int.class).invoke(a.app, g, w, h);
		g.dispose();
		return img;
	}

	@SuppressWarnings("unchecked")
	static List<int[]> rows(App a) throws Exception {
		return (List<int[]>) a.app.getClass().getMethod("scoreboardRowRects").invoke(a.app);
	}

	static int[] panel(App a, String m, int w, int h) throws Exception {
		return (int[]) a.app.getClass().getMethod(m, int.class, int.class).invoke(a.app, w, h);
	}

	static final int TEXT_RANK = 0xFFA8A8B8;
	static final int GOLD = 0xFFFFD040;

	static int countColour(BufferedImage img, int x0, int y0, int x1, int y1, int rgb) {
		int n = 0;
		for (int y = Math.max(0, y0); y < Math.min(img.getHeight(), y1); y++) {
			for (int x = Math.max(0, x0); x < Math.min(img.getWidth(), x1); x++) if (img.getRGB(x, y) == rgb) n++;
		}
		return n;
	}

	/** Rightmost x of pixels of colour {@code rgb} in the band, or -1. */
	static int rightmost(BufferedImage img, int x0, int y0, int x1, int y1, int rgb) {
		int best = -1;
		for (int y = Math.max(0, y0); y < Math.min(img.getHeight(), y1); y++) {
			for (int x = Math.max(0, x0); x < Math.min(img.getWidth(), x1); x++) if (img.getRGB(x, y) == rgb) best = Math.max(best, x);
		}
		return best;
	}

	static void verifyColumns(Path proj, int cols, int rowsN, int W, int H) throws Exception {
		String tag = cols + "x" + rowsN + " @" + W + "x" + H;
		App a = newApp(proj, cols, rowsN, mode("GM_KILL_EM_ALL"));
		List<Object> ws = worms(a.game);
		int n = ws.size();
		for (int i = 0; i < n; i++) setStats(ws.get(i), (i * 7) % 23, (i * 3) % 5, i % 6 == 0 ? 0 : 1 + i % 9);
		// Make worm 5 the clear leader with two-digit stats, and worm 6 negative.
		setStats(ws.get(Math.min(5, n - 1)), 21, 3, 4);
		if (n > 6) setStats(ws.get(6), 1, 4, 2);
		BufferedImage img = composite(a, W, H);
		int[] right = panel(a, "rightPanelRect", W, H);
		List<int[]> rr = rows(a);
		TestSupport.check(rr.size() == n, tag + " scoreboard lists all " + n + " worms");
		int ncols = (Integer) a.app.getClass().getMethod("scoreboardColumns").invoke(a.app);
		int rowsPerCol = (n + ncols - 1) / ncols;
		int firstRowTop = rr.get(0)[1];
		int lastRowBottom = 0;
		for (int[] r : rr) lastRowBottom = Math.max(lastRowBottom, r[1] + r[3]);
		TestSupport.check(lastRowBottom <= H, tag + " all rows fit vertically (bottom " + lastRowBottom + ")");

		// Column header row sits directly above the first ranked row and contains PTS / KILLS / LIVES text.
		int headerText = countColour(img, right[0] + 1, firstRowTop - 24, W, firstRowTop - 2, TEXT_RANK);
		TestSupport.check(headerText > 30, tag + " column header row with PTS / KILLS / LIVES drawn above the rows (" + headerText + " px)");

		// Every row shows its three right-aligned numbers; rows are evenly pitched and never overlap.
		for (int i = 1; i < rr.size(); i++) {
			if (i % rowsPerCol == 0) continue; // first row of the next column
			TestSupport.check(rr.get(i)[1] >= rr.get(i - 1)[1] + rr.get(i - 1)[3], tag + " rows " + (i - 1) + " and " + i + " do not overlap");
		}
		// Each scoreboard column has its own PTS / KILLS / LIVES header above its first row.
		for (int c = 0; c < ncols; c++) {
			int[] top = rr.get(c * rowsPerCol);
			int hp = countColour(img, top[0] - 4, top[1] - 24, top[0] + top[2], top[1] - 2, TEXT_RANK);
			TestSupport.check(hp > 30, tag + " column " + c + " has a PTS / KILLS / LIVES header (" + hp + " px)");
		}
		int[] rank0 = rr.get(0);
		// Leader row: gold PTS value and gold outline.
		TestSupport.check(countColour(img, rank0[0], rank0[1], rank0[0] + rank0[2], rank0[1] + rank0[3], GOLD) > 5,
				tag + " leader row shows gold points / outline");
		// Numeric columns end at the row's right edge: find the rightmost text pixel in the rows area.
		int rowRight = rank0[0] + rank0[2];
		for (int c = 0; c < ncols; c++) {
		int textRight = -1;
		rowRight = rr.get(c * rowsPerCol)[0] + rr.get(c * rowsPerCol)[2];
		for (int i = c * rowsPerCol; i < Math.min(n, (c + 1) * rowsPerCol); i++) {
			int[] r = rr.get(i);
			for (int y = r[1]; y < r[1] + r[3]; y++) {
				for (int x = r[0] + r[2] / 2; x < Math.min(W, r[0] + r[2]); x++) {
					int px = img.getRGB(x, y);
					if (isText(px)) textRight = Math.max(textRight, x);
				}
			}
		}
		TestSupport.check(textRight >= 0 && textRight < rowRight && rowRight - textRight <= 6,
				tag + " numeric columns are right-aligned to the row edge (textRight=" + textRight + " rowRight=" + rowRight + ")");
		TestSupport.check(rowRight <= right[0] + right[2], tag + " rows stay inside the right panel");
		}
		System.out.println("  " + tag + ": " + n + " rows in " + ncols + " column(s), rowH=" + rank0[3] + ", first row y=" + firstRowTop + ", header px=" + headerText
				+ " / row right " + rowRight + ", panel " + Arrays.toString(right));
		if (cols == 8 && W == 1920) ImageIO.write(img, "png", proj.getParent().getParent().resolve("preview-liero-points-scoreboard.png").toFile());
	}

	static boolean isText(int c) {
		if (c == GOLD || c == TEXT_RANK) return true;
		int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
		// Worm text colours are bright; panel background / lines are dark.
		return Math.max(r, Math.max(g, b)) > 0x90;
	}

	static void verifyLeftHeader(Path proj) throws Exception {
		App a = newApp(proj, 4, 4, mode("GM_KILL_EM_ALL"));
		List<Object> ws = worms(a.game);
		setStats(ws.get(2), 9, 2, 3);
		a.game.getClass().getMethod("setHoveredWormIndex", int.class).invoke(a.game, 2);
		String score = (String) a.game.getClass().getMethod("scoreboardScore", cls("LieroGame$Worm")).invoke(a.game, ws.get(2));
		TestSupport.check(score.equals("P:7 K:9 L:3"), "left zoom header stats show points, kills and lives (got " + score + ")");
		BufferedImage img = composite(a, 1920, 1080);
		int[] left = panel(a, "leftPanelRect", 1920, 1080);
		TestSupport.check(left[2] > 64, "left zoom panel visible");
	}

	static void verifyPointsRanking(Path workspaceRoot) throws Exception {
		Path proj = workspaceRoot.resolve("projects/liero-1-third");
		compileProject(proj);
		verifySuicidesAndKills(proj);
		verifyRanking(proj);
		verifyColumns(proj, 8, 8, 1920, 1080);
		verifyColumns(proj, 8, 8, 1366, 768);
		verifyColumns(proj, 8, 8, 2560, 1440);
		verifyColumns(proj, 4, 4, 1920, 1080);
		verifyColumns(proj, 2, 1, 1920, 1080);
		verifyLeftHeader(proj);
		System.out.println("[PASS] Liero 1\u2153 Kill'em All points ranking: suicides tracked, points = kills - suicides, PTS/KILLS/LIVES columns");
	}
}
