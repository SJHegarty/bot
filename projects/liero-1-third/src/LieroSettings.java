package project;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 1:1 translation of Liero 1.33's Settings and WormSettings (settings.cpp),
 * including exact binary LIERO.OPT load/save and NAMES.DAT random name generation.
 */
public final class LieroSettings {

	public static final int GM_KILL_EM_ALL = 0;
	public static final int GM_GAME_OF_TAG = 1;
	public static final int GM_CTF = 2;
	public static final int GM_SIMPLE_CTF = 3;

	public static final int SELECTABLE_WEAPONS = 5;
	/** Maximum worms / splitscreen cells (8x8 grid). */
	public static final int MAX_WORMS = 64;
	public static final int MAX_SPLIT = 8;
	public static final int MAX_SPLIT_COLS = MAX_SPLIT;
	public static final int MAX_SPLIT_ROWS = MAX_SPLIT;
	/** Optional LIERO.OPT extension (after the legacy 155 bytes): "L13S" cols rows. */
	private static final byte[] SPLIT_EXT_MAGIC = {'L', '1', '3', 'S'};
	public static final int[] WORM_ANIM_TAB = {0, 7, 0, 14};

	public static final int CTRL_UP = 0;
	public static final int CTRL_DOWN = 1;
	public static final int CTRL_LEFT = 2;
	public static final int CTRL_RIGHT = 3;
	public static final int CTRL_FIRE = 4;
	public static final int CTRL_CHANGE = 5;
	public static final int CTRL_JUMP = 6;

	public static final class WormSettings {
		public int health = 100;
		public int controller = 0; // 0 = Human, 1 = CPU
		public final int[] controls = new int[7];
		public final int[] weapons = new int[SELECTABLE_WEAPONS];
		public String name = "";
		public final int[] rgb = new int[3];
		public boolean randomName = true;
		public int colour;
		public int selWeapX;
	}

	public final int[] weapTable = new int[40]; // 0 = Available, 1 = Bonus, 2 = Banned
	public int maxBonuses = 4;
	public int blood = 100;
	public int timeToLose = 600;
	public int flagsToWin = 20;
	public int gameMode = GM_KILL_EM_ALL;
	public boolean shadow = true;
	public boolean loadChange = true;
	public boolean namesOnBonuses = true;
	public boolean regenerateLevel = false;
	public int lives = 15;
	public int loadingTime = 100;
	public boolean randomLevel = true;
	public String levelFile = "";
	public boolean map = true;
	public boolean screenSync = true;

	public final WormSettings[] wormSettings = new WormSettings[MAX_WORMS];

	/** Splitscreen grid columns (1..8, default 2). */
	public int splitCols = 2;
	/** Splitscreen grid rows (1..8, default 1). splitCols * splitRows is kept >= 2. */
	public int splitRows = 1;

	/** Number of worms in a match: one per splitscreen cell. */
	public int wormCount() {
		return Math.max(2, Math.min(MAX_WORMS, splitCols * splitRows));
	}

	public void setSplitGrid(int cols, int rows) {
		cols = Math.max(1, Math.min(MAX_SPLIT, cols));
		rows = Math.max(1, Math.min(MAX_SPLIT, rows));
		if (cols * rows < 2) {
			// A single cell cannot host a match: fall back to the classic 2x1.
			cols = 2;
		}
		splitCols = cols;
		splitRows = rows;
	}

	/**
	 * Perceived lightness (OKLab L) of the worm colour wheel: the lightness at which the largest uniform
	 * chroma fits around the whole wheel without any 8-bit channel reaching 255
	 * ({@link compactui.OkLab#peakUniformWheel}, peak near L = 0.749).
	 */
	public static final double WHEEL_LIGHTNESS = 0.749038019101693;

	/**
	 * Uniform OKLCH chroma of the worm colour wheel: the largest single chroma that keeps every hue at
	 * {@link #WHEEL_LIGHTNESS} inside sRGB with all channels &le; 254 (about 0.1273), so the wheel is as
	 * vibrant as possible while every hue keeps the same chroma and perceived lightness.
	 */
	public static final double WHEEL_CHROMA = 0.12733858180579063;

	/**
	 * Perceptually consistent colour wheel for {@code 0 <= theta < 2*pi}: the angle {@code theta} is the
	 * OKLCH hue, and every hue is produced at the same OKLab perceived lightness {@link #WHEEL_LIGHTNESS}
	 * and the same chroma {@link #WHEEL_CHROMA} through {@link compactui.OkLab#okLchToSrgbGamutSafe}, so yellow,
	 * cyan, green and blue worms look equally bright (unlike the earlier three-sine-wave wheel, whose
	 * OKLab lightness swung between about 0.51 and 0.88). The (L, C) pair is the peak uniform-chroma wheel:
	 * the most vibrant constant-lightness, constant-chroma wheel whose channels never max out at 255.
	 *
	 * <p>The method keeps its historical {@code sineWheel*} name so existing callers stay source-compatible.
	 */
	public static int[] sineWheelRgb255(double theta) {
		int rgb = compactui.OkLab.okLchToSrgbGamutSafe(WHEEL_LIGHTNESS, WHEEL_CHROMA, theta);
		return new int[] {(rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF};
	}

	/** {@link #sineWheelRgb255} scaled to Liero's 6-bit VGA components (0..63). */
	public static int[] sineWheelVga6(double theta) {
		int[] c = sineWheelRgb255(theta);
		return new int[] {
			(int) Math.round(c[0] * 63.0 / 255.0),
			(int) Math.round(c[1] * 63.0 / 255.0),
			(int) Math.round(c[2] * 63.0 / 255.0)
		};
	}


	/** Golden angle (radians): successive multiples spread hues so consecutive worm indices contrast strongly. */
	private static final double GOLDEN_ANGLE = Math.PI * (3.0 - Math.sqrt(5.0));

	/** Colour-wheel angle for extra worm {@code index} (2..63): golden-angle steps around [0, 2*pi). */
	public static double wormWheelTheta(int index) {
		double t = ((index - 2) * GOLDEN_ANGLE) % (2.0 * Math.PI);
		return t < 0 ? t + 2.0 * Math.PI : t;
	}

	/**
	 * Classic palette base of a worm's 5-shade ramp: worms 1 and 2 use 32 / 41, and worms 3..64 reuse worm 1's
	 * art (shades 30..34). Only meaningful for palette bookkeeping; displayed worm colours come from the
	 * worm's own 32-bit RGB ramp ({@link #wormRampRgb}).
	 */
	public static int wormColourBase(int index) {
		return index == 1 ? 41 : 32;
	}

	/** Classic palette index used for a worm's name / label text (the lighter shade base+1). */
	public static int wormTextColour(int index) {
		return wormColourBase(index) + 1;
	}

	/**
	 * Unfaded 5-shade 32-bit RGB ramp ({@code 0xFFRRGGBB}, shade 0 = base-2 .. shade 4 = base+2) of worm
	 * {@code index}. Worms 1 and 2 use their player-settings 6-bit colours with Liero 1.33's exact
	 * {@code setWormColours} arithmetic; worms 3..64 use their exact 8-bit perceptually uniform OKLCH colour-wheel colour.
	 */
	public int[] wormRampRgb(int index) {
		if (index < 2) {
			return LieroVga.wormRampFromVga6(wormSettings[index].rgb);
		}
		return LieroVga.wormRampFromRgb255(sineWheelRgb255(wormWheelTheta(index)));
	}

	/** Unfaded 32-bit RGB base colour of worm {@code index}. */
	public int wormBaseRgb(int index) {
		return wormRampRgb(index)[2];
	}

	public LieroSettings() {
		Arrays.fill(weapTable, 0);
		for (int i = 0; i < MAX_WORMS; i++) {
			wormSettings[i] = new WormSettings();
		}
		wormSettings[0].colour = 32;
		wormSettings[1].colour = 41;
		wormSettings[0].selWeapX = 50;
		wormSettings[1].selWeapX = 210;

		// Authentic DOS default controls from LIERO.EXE (P1: R/F/D/G + L-Ctrl/L-Shift/L-Alt, P2: Arrows + R-Ctrl/R-Alt/R-Shift)
		int[][] defControls = {
			{LieroInput.DOS_W, LieroInput.DOS_S, LieroInput.DOS_A, LieroInput.DOS_D, LieroInput.DOS_SPACE, LieroInput.DOS_LSHIFT, LieroInput.DOS_E},
			{LieroInput.DOS_UP, LieroInput.DOS_DOWN, LieroInput.DOS_LEFT, LieroInput.DOS_RIGHT, LieroInput.DOS_ENTER, LieroInput.DOS_RSHIFT, LieroInput.DOS_RCTRL}
		};
		int[][] defRgb = {
			{26, 26, 63},
			{15, 43, 15}
		};
		for (int i = 0; i < 2; i++) {
			System.arraycopy(defControls[i], 0, wormSettings[i].controls, 0, 7);
			System.arraycopy(defRgb[i], 0, wormSettings[i].rgb, 0, 3);
			for (int j = 0; j < SELECTABLE_WEAPONS; j++) {
				wormSettings[i].weapons[j] = (i * 5 + j) % 40;
			}
		}
		wormSettings[0].name = "PLAYER 1";
		wormSettings[1].name = "PLAYER 2";

		// Worms 3..64: CPU by default, OKLCH colour-wheel colours, P1-style controls if switched to Human.
		for (int i = 2; i < MAX_WORMS; i++) {
			WormSettings ws = wormSettings[i];
			ws.controller = 1;
			ws.colour = 32;
			ws.selWeapX = 50;
			System.arraycopy(defControls[0], 0, ws.controls, 0, 7);
			System.arraycopy(sineWheelVga6(wormWheelTheta(i)), 0, ws.rgb, 0, 3);
			for (int j = 0; j < SELECTABLE_WEAPONS; j++) {
				ws.weapons[j] = (i * 5 + j) % 40;
			}
			ws.name = "PLAYER " + (i + 1);
		}
	}

	public boolean load(Path path, Path namesDat, LieroRand rand) {
		if (path == null || !Files.isRegularFile(path)) return false;
		try {
			byte[] data = Files.readAllBytes(path);
			if (data.length < 155) return false;
			int p = 0;
			maxBonuses = u8(data, p++);
			loadingTime = u16(data, p); p += 2;
			lives = u16(data, p); p += 2;
			timeToLose = u16(data, p); p += 2;
			flagsToWin = u16(data, p); p += 2;

			screenSync = u8(data, p++) != 0;
			map = u8(data, p++) != 0;
			wormSettings[0].controller = u8(data, p++) & 1;
			wormSettings[1].controller = u8(data, p++) & 1;
			randomLevel = u8(data, p++) != 0;
			blood = u16(data, p); p += 2;
			gameMode = limit(u8(data, p++), 0, 4);
			namesOnBonuses = u8(data, p++) != 0;
			regenerateLevel = u8(data, p++) != 0;
			shadow = u8(data, p++) != 0;

			for (int i = 0; i < 40; i++) {
				weapTable[i] = limit(u8(data, p++), 0, 3);
			}
			for (int i = 0; i < 2; i++) {
				for (int j = 0; j < 3; j++) {
					wormSettings[i].rgb[j] = u8(data, p++) & 63;
				}
			}
			for (int i = 0; i < 2; i++) {
				for (int j = 0; j < 5; j++) {
					wormSettings[i].weapons[j] = limit(u8(data, p++), 0, 40);
				}
			}
			wormSettings[0].health = Math.max(1, u16(data, p)); p += 2;
			wormSettings[1].health = Math.max(1, u16(data, p)); p += 2;

			for (int i = 0; i < 2; i++) {
				wormSettings[i].name = readPascalString(data, p, 21);
				p += 21;
			}
			loadChange = u8(data, p++) != 0;

			// 0x84: 2x7 DOS scancodes
			p = 0x84;
			for (int i = 0; i < 2; i++) {
				for (int j = 0; j < 7; j++) {
					wormSettings[i].controls[j] = limit(u8(data, p++), 0, 177);
				}
			}
			if (p + 9 <= data.length) {
				levelFile = readPascalString(data, p, 9);
			} else {
				levelFile = "";
			}

			// Optional Liero 1⅓ extension: splitscreen grid. Legacy 155-byte files reset to classic 2x1.
			if (data.length >= 161 && data[155] == SPLIT_EXT_MAGIC[0] && data[156] == SPLIT_EXT_MAGIC[1]
					&& data[157] == SPLIT_EXT_MAGIC[2] && data[158] == SPLIT_EXT_MAGIC[3]) {
				setSplitGrid(u8(data, 159), u8(data, 160));
			} else if (data.length <= 155) {
				setSplitGrid(2, 1);
			}

			for (int i = 0; i < 2; i++) {
				if (wormSettings[i].name.isEmpty()) {
					generateName(wormSettings[i], namesDat, rand);
				} else {
					wormSettings[i].randomName = false;
				}
			}
			return true;
		} catch (IOException ex) {
			return false;
		}
	}

	public void save(Path path) throws IOException {
		byte[] out = new byte[161];
		int p = 0;
		out[p++] = (byte) maxBonuses;
		p = writeU16(out, p, loadingTime);
		p = writeU16(out, p, lives);
		p = writeU16(out, p, timeToLose);
		p = writeU16(out, p, flagsToWin);

		out[p++] = (byte) (screenSync ? 1 : 0);
		out[p++] = (byte) (map ? 1 : 0);
		out[p++] = (byte) wormSettings[0].controller;
		out[p++] = (byte) wormSettings[1].controller;
		out[p++] = (byte) (randomLevel ? 1 : 0);
		p = writeU16(out, p, blood);
		out[p++] = (byte) gameMode;
		out[p++] = (byte) (namesOnBonuses ? 1 : 0);
		out[p++] = (byte) (regenerateLevel ? 1 : 0);
		out[p++] = (byte) (shadow ? 1 : 0);

		for (int i = 0; i < 40; i++) {
			out[p++] = (byte) weapTable[i];
		}
		for (int i = 0; i < 2; i++) {
			for (int j = 0; j < 3; j++) {
				out[p++] = (byte) (wormSettings[i].rgb[j] & 63);
			}
		}
		for (int i = 0; i < 2; i++) {
			for (int j = 0; j < 5; j++) {
				out[p++] = (byte) wormSettings[i].weapons[j];
			}
		}
		p = writeU16(out, p, wormSettings[0].health);
		p = writeU16(out, p, wormSettings[1].health);

		for (int i = 0; i < 2; i++) {
			writePascalString(out, p, wormSettings[i].randomName ? "" : wormSettings[i].name, 21);
			p += 21;
		}
		out[p++] = (byte) (loadChange ? 1 : 0);

		// 0x7B..0x83: "LIERO   "
		byte[] sig = new byte[]{5, 'L', 'I', 'E', 'R', 'O', 0, 0, 0};
		System.arraycopy(sig, 0, out, p, sig.length);
		p = 0x84;

		for (int i = 0; i < 2; i++) {
			for (int j = 0; j < 7; j++) {
				out[p++] = (byte) wormSettings[i].controls[j];
			}
		}
		writePascalString(out, p, levelFile, 9);
		// Bytes 0..154 stay byte-compatible with legacy LIERO.OPT; append the splitscreen grid.
		System.arraycopy(SPLIT_EXT_MAGIC, 0, out, 155, 4);
		out[159] = (byte) splitCols;
		out[160] = (byte) splitRows;
		Files.write(path, out);
	}

	public static void generateName(WormSettings ws, Path namesDat, LieroRand rand) {
		if (namesDat == null || !Files.isRegularFile(namesDat)) {
			ws.name = "WORM";
			ws.randomName = true;
			return;
		}
		try {
			byte[] raw = Files.readAllBytes(namesDat);
			List<String> names = new ArrayList<>();
			int begin = 0;
			for (int i = 0; i < raw.length; i++) {
				if (raw[i] == '\r' || raw[i] == '\n') {
					if (i > begin) {
						names.add(new String(raw, begin, i - begin, StandardCharsets.ISO_8859_1));
					}
					begin = i + 1;
				}
			}
			if (raw.length > begin) {
				names.add(new String(raw, begin, raw.length - begin, StandardCharsets.ISO_8859_1));
			}
			if (!names.isEmpty()) {
				ws.name = names.get(rand.nextInt(names.size()));
				ws.randomName = true;
			}
		} catch (IOException ex) {
			ws.name = "WORM";
			ws.randomName = true;
		}
	}

	private static int limit(int v, int lo, int hi) {
		if (v >= hi) return hi - 1;
		return Math.max(lo, v);
	}

	private static int u8(byte[] b, int off) {
		return b[off] & 0xFF;
	}

	private static int u16(byte[] b, int off) {
		return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8);
	}

	private static int writeU16(byte[] b, int off, int val) {
		b[off] = (byte) (val & 0xFF);
		b[off + 1] = (byte) ((val >> 8) & 0xFF);
		return off + 2;
	}

	private static String readPascalString(byte[] b, int off, int fieldSize) {
		int len = Math.min(b[off] & 0xFF, fieldSize - 1);
		return new String(b, off + 1, len, StandardCharsets.ISO_8859_1);
	}

	private static void writePascalString(byte[] b, int off, String str, int fieldSize) {
		String s = str == null ? "" : str;
		int len = Math.min(s.length(), fieldSize - 1);
		b[off] = (byte) len;
		for (int i = 0; i < len; i++) {
			b[off + 1 + i] = (byte) (s.charAt(i) & 0xFF);
		}
		for (int i = len + 1; i < fieldSize; i++) {
			b[off + i] = 0;
		}
	}
}
