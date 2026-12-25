package project;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Arrays;
import java.util.function.IntUnaryOperator;

/**
 * Hardware Shim #1: display framebuffer + 1:1 blitting primitives.
 * Replaces LIERO.EXE's direct 0xA000:0000 VGA memory writes and 6-bit DAC port I/O.
 *
 * The displayed framebuffer ({@link #rgbScreen}) is 32-bit RGB ({@code 0xFFRRGGBB}). Palette-indexed
 * drawing calls still take 8-bit palette indices (terrain, sprites, fonts, HUD) and resolve them through
 * the current {@link Palette} (fade, screen flash and colour cycling included) into RGB when the pixel is
 * written. A parallel 8-bit index plane ({@link #screen}) records the palette index of every pixel so the
 * shadow blitters can still test material flags ({@code isSeeShadow}) and darken by palette index + 4.
 * Worms are drawn with their own 5-shade 32-bit RGB ramp ({@link #wormRampRgb}), so all 64 worms have
 * distinct true-colour shading without borrowing palette slots.
 */
public final class LieroVga {

	public static final int WIDTH = 320;
	public static final int HEIGHT = 200;

	public static final int[][][] FIRE_CONE_OFFSET = {
		{{-3, 1}, {-4, 0}, {-4, -2}, {-4, -4}, {-3, -5}, {-2, -6}, {0, -6}},
		{{3, 1}, {4, 0}, {4, -2}, {4, -4}, {3, -5}, {2, -6}, {0, -6}},
	};

	public static final class Palette {
		public final int[] r = new int[256];
		public final int[] g = new int[256];
		public final int[] b = new int[256];

		public void copyFrom(Palette src) {
			System.arraycopy(src.r, 0, r, 0, 256);
			System.arraycopy(src.g, 0, g, 0, 256);
			System.arraycopy(src.b, 0, b, 0, 256);
		}

		public void loadFromExe(int[][] pal6) {
			for (int i = 0; i < 256; i++) {
				r[i] = pal6[i][0] & 63;
				g[i] = pal6[i][1] & 63;
				b[i] = pal6[i][2] & 63;
			}
		}

		public void readFromBytes(byte[] data, int off) {
			for (int i = 0; i < 256; i++) {
				r[i] = data[off + i * 3] & 63;
				g[i] = data[off + i * 3 + 1] & 63;
				b[i] = data[off + i * 3 + 2] & 63;
			}
		}

		public void clear() {
			Arrays.fill(r, 0);
			Arrays.fill(g, 0);
			Arrays.fill(b, 0);
		}

		public void fade(int amount) {
			for (int i = 0; i < 256; i++) {
				r[i] = fadeValue(r[i], amount);
				g[i] = fadeValue(g[i], amount);
				b[i] = fadeValue(b[i], amount);
			}
		}

		public void lightUp(int amount) {
			for (int i = 0; i < 256; i++) {
				r[i] = lightUpValue(r[i], amount);
				g[i] = lightUpValue(g[i], amount);
				b[i] = lightUpValue(b[i], amount);
			}
		}

		public void rotate(int from, int to) {
			int tr = r[to];
			int tg = g[to];
			int tb = b[to];
			for (int i = to; i > from; i--) {
				r[i] = r[i - 1];
				g[i] = g[i - 1];
				b[i] = b[i - 1];
			}
			r[from] = tr;
			g[from] = tg;
			b[from] = tb;
		}

		public void scaleAdd(int dest, int[] c, int scale, int add) {
			r[dest] = Math.min(63, Math.max(0, (add + c[0] * scale) / 64));
			g[dest] = Math.min(63, Math.max(0, (add + c[1] * scale) / 64));
			b[dest] = Math.min(63, Math.max(0, (add + c[2] * scale) / 64));
		}

		public void setWormColours(int base, int[] c) {
			scaleAdd(base - 2, c, 38, 0);
			scaleAdd(base - 1, c, 50, 0);
			scaleAdd(base, c, 64, 0);
			scaleAdd(base + 1, c, 47, 1008);
			scaleAdd(base + 2, c, 28, 2205);
		}

		private static int fadeValue(int v, int amount) {
			int res = (v * amount) >> 5;
			return res < 0 ? 0 : Math.min(63, res);
		}

		private static int lightUpValue(int v, int amount) {
			int res = (v * (32 - amount) + amount * 63) >> 5;
			return res > 63 ? 63 : Math.max(0, res);
		}
	}

	/** Current framebuffer size: 320x200 for menus, weapon select and 2x1; cols*160 x rows*200 in larger splitscreen grids. */
	public int width = WIDTH;
	public int height = HEIGHT;

	/** 8-bit palette-index plane (material / shadow bookkeeping and legacy index readback). */
	public byte[] screen = new byte[WIDTH * HEIGHT];
	public byte[] frozenScreen = new byte[WIDTH * HEIGHT];
	/** 32-bit RGB framebuffer ({@code 0xFFRRGGBB}) that is presented to the screen. */
	public int[] rgbScreen = new int[WIDTH * HEIGHT];
	public int[] frozenRgbScreen = new int[WIDTH * HEIGHT];

	/** Per-worm 5-shade 32-bit RGB ramps (shade 0 = base-2 .. shade 4 = base+2), unfaded. */
	private int[][] wormRamps = new int[0][];
	/** Palette transform currently applied on top of {@link #origpal}: 0 none, 1 fade, 2 light up. */
	private int palTransform = 0;
	private int palTransformAmount = 32;
	public final Palette exepal = new Palette();
	public final Palette origpal = new Palette();
	public final Palette pal = new Palette();
	public final int[][] colourAnim = new int[4][2];
	public int screenFlash = 0;

	private int clipX = 0;
	private int clipY = 0;
	private int clipW = WIDTH;
	private int clipH = HEIGHT;

	private final int[] rgbLut = new int[256];
	private BufferedImage fb = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
	private int[] fbPixels = ((DataBufferInt) fb.getRaster().getDataBuffer()).getData();

	public LieroVga(LieroExeData exe) {
		exepal.loadFromExe(exe.palette6);
		origpal.copyFrom(exepal);
		pal.copyFrom(origpal);
		for (int i = 0; i < 4; i++) {
			colourAnim[i][0] = exe.colourAnim[i][0];
			colourAnim[i][1] = exe.colourAnim[i][1];
		}
		activatePalette();
	}

	/**
	 * Resizes the paletted framebuffer (e.g. 320x200 for menus / classic 2x1 splitscreen,
	 * up to 640x800 for a 4x4 splitscreen). Contents are cleared; the palette is kept.
	 */
	public void resize(int newWidth, int newHeight) {
		newWidth = Math.max(1, newWidth);
		newHeight = Math.max(1, newHeight);
		if (newWidth == width && newHeight == height) return;
		width = newWidth;
		height = newHeight;
		screen = new byte[width * height];
		frozenScreen = new byte[width * height];
		rgbScreen = new int[width * height];
		frozenRgbScreen = new int[width * height];
		fb = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		fbPixels = ((DataBufferInt) fb.getRaster().getDataBuffer()).getData();
		resetClip();
	}

	/** Copies the palette (incl. fade / flash) and worm colour ramps of another framebuffer, e.g. for the world zoom. */
	public void copyDisplayFrom(LieroVga src) {
		origpal.copyFrom(src.origpal);
		pal.copyFrom(src.pal);
		wormRamps = src.wormRamps;
		screenFlash = src.screenFlash;
		activatePalette();
	}

	public void resetPalette(Palette newPal) {
		origpal.copyFrom(newPal);
	}

	public void activatePalette() {
		for (int i = 0; i < 256; i++) {
			int r = (pal.r[i] & 63) << 2;
			int g = (pal.g[i] & 63) << 2;
			int b = (pal.b[i] & 63) << 2;
			rgbLut[i] = 0xFF000000 | (r << 16) | (g << 8) | b;
		}
		detectPaletteTransform();
	}

	/**
	 * Works out whether {@link #pal} is {@link #origpal} faded or lit up (and by how much), so direct
	 * 32-bit RGB colours (worm ramps, swatches) follow fades and the global screen flash like palette colours.
	 */
	private void detectPaletteTransform() {
		palTransform = 0;
		palTransformAmount = 32;
		boolean same = true;
		for (int i = 0; i < 256 && same; i++) {
			same = pal.r[i] == origpal.r[i] && pal.g[i] == origpal.g[i] && pal.b[i] == origpal.b[i];
		}
		if (same) return;
		for (int mode = 1; mode <= 2; mode++) {
			for (int amount = 0; amount <= 32; amount++) {
				boolean match = true;
				for (int i = 0; i < 256 && match; i++) {
					match = transform6(origpal.r[i], mode, amount) == pal.r[i]
							&& transform6(origpal.g[i], mode, amount) == pal.g[i]
							&& transform6(origpal.b[i], mode, amount) == pal.b[i];
				}
				if (match) {
					palTransform = mode;
					palTransformAmount = amount;
					return;
				}
			}
		}
	}

	private static int transform6(int v, int mode, int amount) {
		if (mode == 1) {
			int res = (v * amount) >> 5;
			return res < 0 ? 0 : Math.min(63, res);
		}
		if (mode == 2) {
			int res = (v * (32 - amount) + amount * 63) >> 5;
			return res > 63 ? 63 : Math.max(0, res);
		}
		return v;
	}

	/** Applies the current palette fade / screen flash to an 8-bit channel. */
	private int transform8(int v) {
		if (palTransform == 1) {
			return Math.max(0, Math.min(255, (v * palTransformAmount) >> 5));
		}
		if (palTransform == 2) {
			int res = (v * (32 - palTransformAmount) + palTransformAmount * 255) >> 5;
			return Math.max(0, Math.min(255, res));
		}
		return v;
	}

	/** Applies the current palette fade / screen flash to a 32-bit RGB colour. */
	public int applyPaletteTransform(int argb) {
		if (palTransform == 0) return 0xFF000000 | (argb & 0xFFFFFF);
		int r = transform8((argb >> 16) & 0xFF);
		int g = transform8((argb >> 8) & 0xFF);
		int b = transform8(argb & 0xFF);
		return 0xFF000000 | (r << 16) | (g << 8) | b;
	}

	/** Current 32-bit RGB ({@code 0xFFRRGGBB}) of palette index {@code idx}, including fade / flash. */
	public int paletteRgb(int idx) {
		return rgbLut[idx & 0xFF];
	}

	// ---- Worm colour ramps -------------------------------------------------------------------

	/**
	 * Sets the unfaded 5-shade 32-bit RGB ramp of each worm (index = shade 0..4, base-2 .. base+2).
	 */
	public void setWormRamps(int[][] ramps) {
		wormRamps = ramps == null ? new int[0][] : ramps;
	}

	public int wormCount() {
		return wormRamps.length;
	}

	/** Unfaded 5-shade ramp of a worm, or {@code null} if none is registered. */
	public int[] wormRampRgb(int worm) {
		return worm >= 0 && worm < wormRamps.length ? wormRamps[worm].clone() : null;
	}

	/** Displayed (fade / flash applied) RGB of worm {@code worm}'s shade {@code shade} (0..4). */
	public int wormShadeRgb(int worm, int shade) {
		if (worm < 0 || worm >= wormRamps.length) return paletteRgb(0);
		int[] ramp = wormRamps[worm];
		return applyPaletteTransform(ramp[Math.max(0, Math.min(ramp.length - 1, shade))]);
	}

	/** Displayed base (middle shade) RGB of a worm. */
	public int wormBaseRgb(int worm) {
		return wormShadeRgb(worm, 2);
	}

	/** Displayed text / highlight (base+1) RGB of a worm. */
	public int wormTextRgb(int worm) {
		return wormShadeRgb(worm, 3);
	}

	/**
	 * Liero 1.33 {@code setWormColours} ramp in 6-bit VGA precision, expanded to 8-bit exactly as palette
	 * entries are displayed ({@code << 2}). {@code c6} holds 6-bit base components.
	 */
	public static int[] wormRampFromVga6(int[] c6) {
		int[] scale = {38, 50, 64, 47, 28};
		int[] add = {0, 0, 0, 1008, 2205};
		int[] ramp = new int[5];
		for (int s = 0; s < 5; s++) {
			int rgb = 0xFF000000;
			for (int ch = 0; ch < 3; ch++) {
				int v = Math.min(63, Math.max(0, (add[s] + (c6[ch] & 63) * scale[s]) / 64));
				rgb |= (v << 2) << (16 - 8 * ch);
			}
			ramp[s] = rgb;
		}
		return ramp;
	}

	/**
	 * Liero 1.33 {@code setWormColours} ramp computed directly from 8-bit base components {@code c255},
	 * with the additive highlight terms scaled from 6-bit to 8-bit ({@code add * 255 / 63}).
	 */
	public static int[] wormRampFromRgb255(int[] c255) {
		int[] scale = {38, 50, 64, 47, 28};
		int[] add = {0, 0, 0, 1008, 2205};
		int[] ramp = new int[5];
		for (int s = 0; s < 5; s++) {
			int rgb = 0xFF000000;
			for (int ch = 0; ch < 3; ch++) {
				int v = (add[s] * 255 / 63 + (c255[ch] & 0xFF) * scale[s]) / 64;
				v = Math.min(255, Math.max(0, v));
				rgb |= v << (16 - 8 * ch);
			}
			ramp[s] = rgb;
		}
		return ramp;
	}

	/** Writes a palette index into the index plane and its current RGB into the 32-bit framebuffer. */
	private void putIndexed(int pos, int idx) {
		screen[pos] = (byte) idx;
		rgbScreen[pos] = rgbLut[idx & 0xFF];
	}

	/** Writes a direct 32-bit RGB colour; the index plane records {@code idx} for shadow / material tests. */
	private void putRgbAt(int pos, int argb, int idx) {
		screen[pos] = (byte) idx;
		rgbScreen[pos] = 0xFF000000 | (argb & 0xFFFFFF);
	}

	public void setClip(int x, int y, int w, int h) {
		this.clipX = Math.max(0, x);
		this.clipY = Math.max(0, y);
		this.clipW = Math.max(0, Math.min(width - this.clipX, w));
		this.clipH = Math.max(0, Math.min(height - this.clipY, h));
	}

	public void resetClip() {
		this.clipX = 0;
		this.clipY = 0;
		this.clipW = width;
		this.clipH = height;
	}

	public boolean isInsideClip(int x, int y) {
		return x >= clipX && x < clipX + clipW && y >= clipY && y < clipY + clipH;
	}

	public void clear() {
		Arrays.fill(screen, (byte) 0);
		Arrays.fill(rgbScreen, rgbLut[0]);
	}

	public void freezeScreen() {
		System.arraycopy(screen, 0, frozenScreen, 0, screen.length);
		System.arraycopy(rgbScreen, 0, frozenRgbScreen, 0, rgbScreen.length);
	}

	public void restoreFrozenScreen() {
		System.arraycopy(frozenScreen, 0, screen, 0, screen.length);
		System.arraycopy(frozenRgbScreen, 0, rgbScreen, 0, rgbScreen.length);
	}

	/**
	 * Copies palette-indexed pixels (e.g. {@code LieroLevel.data} terrain rows) into the framebuffer,
	 * resolving each index through the current palette into the 32-bit RGB framebuffer.
	 */
	public void blitIndexed(byte[] src, int srcPos, int dstPos, int len) {
		if (dstPos < 0) {
			srcPos -= dstPos;
			len += dstPos;
			dstPos = 0;
		}
		len = Math.min(len, Math.min(src.length - srcPos, screen.length - dstPos));
		for (int i = 0; i < len; i++) {
			putIndexed(dstPos + i, src[srcPos + i] & 0xFF);
		}
	}

	public void putPixel(int x, int y, int colour) {
		if (isInsideClip(x, y)) {
			putIndexed(y * width + x, colour);
		}
	}

	public int getPixel(int x, int y) {
		if (x >= 0 && x < width && y >= 0 && y < height) {
			return screen[y * width + x] & 0xFF;
		}
		return 0;
	}

	public void fillRect(int x, int y, int w, int h, int colour) {
		int x0 = Math.max(clipX, x);
		int y0 = Math.max(clipY, y);
		int x1 = Math.min(clipX + clipW, x + w);
		int y1 = Math.min(clipY + clipH, y + h);
		byte c = (byte) colour;
		for (int cy = y0; cy < y1; cy++) {
			int row = cy * width;
			for (int cx = x0; cx < x1; cx++) {
				putIndexed(row + cx, colour);
			}
		}
	}

	public void drawBar(int x, int y, int w, int h, int colour) {
		fillRect(x, y, w, h, colour);
	}

	public void blitImage(byte[] mem, int x, int y, int w, int h) {
		int pitch = w;
		int srcOff = 0;
		if (x < clipX) {
			int diff = clipX - x;
			srcOff += diff;
			w -= diff;
			x = clipX;
		}
		if (y < clipY) {
			int diff = clipY - y;
			srcOff += diff * pitch;
			h -= diff;
			y = clipY;
		}
		if (x + w > clipX + clipW) {
			w = clipX + clipW - x;
		}
		if (y + h > clipY + clipH) {
			h = clipY + clipH - y;
		}
		if (w <= 0 || h <= 0) return;

		int dstRow = y * width + x;
		for (int cy = 0; cy < h; cy++) {
			int s = srcOff + cy * pitch;
			int d = dstRow + cy * width;
			for (int cx = 0; cx < w; cx++) {
				byte c = mem[s + cx];
				if (c != 0) {
					putIndexed(d + cx, c & 0xFF);
				}
			}
		}
	}

	public void blitImageNoKeyColour(byte[] mem, int x, int y, int w, int h) {
		int pitch = w;
		int srcOff = 0;
		if (x < clipX) {
			int diff = clipX - x;
			srcOff += diff;
			w -= diff;
			x = clipX;
		}
		if (y < clipY) {
			int diff = clipY - y;
			srcOff += diff * pitch;
			h -= diff;
			y = clipY;
		}
		if (x + w > clipX + clipW) {
			w = clipX + clipW - x;
		}
		if (y + h > clipY + clipH) {
			h = clipY + clipH - y;
		}
		if (w <= 0 || h <= 0) return;

		int dstRow = y * width + x;
		for (int cy = 0; cy < h; cy++) {
			int s = srcOff + cy * pitch;
			int d = dstRow + cy * width;
			for (int cx = 0; cx < w; cx++) {
				putIndexed(d + cx, mem[s + cx] & 0xFF);
			}
		}
	}

	public void blitShadowImage(byte[] mem, int x, int y, int w, int h, LieroExeData exe) {
		int pitch = w;
		int srcOff = 0;
		if (x < clipX) {
			int diff = clipX - x;
			srcOff += diff;
			w -= diff;
			x = clipX;
		}
		if (y < clipY) {
			int diff = clipY - y;
			srcOff += diff * pitch;
			h -= diff;
			y = clipY;
		}
		if (x + w > clipX + clipW) {
			w = clipX + clipW - x;
		}
		if (y + h > clipY + clipH) {
			h = clipY + clipH - y;
		}
		if (w <= 0 || h <= 0) return;

		int dstRow = y * width + x;
		for (int cy = 0; cy < h; cy++) {
			int s = srcOff + cy * pitch;
			int d = dstRow + cy * width;
			for (int cx = 0; cx < w; cx++) {
				if (mem[s + cx] != 0) {
					int cur = screen[d + cx] & 0xFF;
					if (exe.isSeeShadow(cur)) {
						putIndexed(d + cx, (cur + 4) & 0xFF);
					}
				}
			}
		}
	}

	public void blitFireCone(byte[] mem, int x, int y, int w, int h) {
		blitImage(mem, x, y, w, h);
	}

	public void drawRoundedBox(int x, int y, int colour, int height, int width) {
		if (width < 1) width = 1;
		fillRect(x + 1, y, width + 1, 1, colour);
		fillRect(x, y + 1, width + 3, height, colour);
		fillRect(x + 1, y + height + 1, width + 1, 1, colour);
	}

	public void drawLine(int fromX, int fromY, int toX, int toY, int colour) {
		int cx = fromX;
		int cy = fromY;
		int dx = toX - fromX;
		int dy = toY - fromY;
		int sx = Integer.signum(dx);
		int sy = Integer.signum(dy);
		dx = Math.abs(dx);
		dy = Math.abs(dy);
		if (dx > dy) {
			int c = -(dx >> 1);
			while (cx != toX) {
				c += dy;
				cx += sx;
				if (c > 0) {
					cy += sy;
					c -= dx;
				}
				if (isInsideClip(cx, cy)) {
					putIndexed(cy * width + cx, colour);
				}
			}
		} else {
			int c = -(dy >> 1);
			while (cy != toY) {
				c += dx;
				cy += sy;
				if (c > 0) {
					cx += sx;
					c -= dy;
				}
				if (isInsideClip(cx, cy)) {
					putIndexed(cy * width + cx, colour);
				}
			}
		}
	}

	public void drawShadowLine(int fromX, int fromY, int toX, int toY, LieroExeData exe) {
		int cx = fromX;
		int cy = fromY;
		int dx = toX - fromX;
		int dy = toY - fromY;
		int sx = Integer.signum(dx);
		int sy = Integer.signum(dy);
		dx = Math.abs(dx);
		dy = Math.abs(dy);
		if (dx > dy) {
			int c = -(dx >> 1);
			while (cx != toX) {
				c += dy;
				cx += sx;
				if (c > 0) {
					cy += sy;
					c -= dx;
				}
				if (isInsideClip(cx, cy)) {
					int pix = screen[cy * width + cx] & 0xFF;
					if (exe.isSeeShadow(pix)) {
						putIndexed(cy * width + cx, (pix + 4) & 0xFF);
					}
				}
			}
		} else {
			int c = -(dy >> 1);
			while (cy != toY) {
				c += dx;
				cy += sy;
				if (c > 0) {
					cx += sx;
					c -= dy;
				}
				if (isInsideClip(cx, cy)) {
					int pix = screen[cy * width + cx] & 0xFF;
					if (exe.isSeeShadow(pix)) {
						putIndexed(cy * width + cx, (pix + 4) & 0xFF);
					}
				}
			}
		}
	}

	public void drawNinjarope(int fromX, int fromY, int toX, int toY, LieroExeData exe) {
		int colour = exe.nrColourBegin;
		int cx = fromX;
		int cy = fromY;
		int dx = toX - fromX;
		int dy = toY - fromY;
		int sx = Integer.signum(dx);
		int sy = Integer.signum(dy);
		dx = Math.abs(dx);
		dy = Math.abs(dy);
		if (dx > dy) {
			int c = -(dx >> 1);
			while (cx != toX) {
				c += dy;
				cx += sx;
				if (c > 0) {
					cy += sy;
					c -= dx;
				}
				if (++colour == exe.nrColourEnd) colour = exe.nrColourBegin;
				if (isInsideClip(cx, cy)) {
					putIndexed(cy * width + cx, colour);
				}
			}
		} else {
			int c = -(dy >> 1);
			while (cy != toY) {
				c += dx;
				cy += sy;
				if (c > 0) {
					cx += sx;
					c -= dy;
				}
				if (++colour == exe.nrColourEnd) colour = exe.nrColourBegin;
				if (isInsideClip(cx, cy)) {
					putIndexed(cy * width + cx, colour);
				}
			}
		}
	}

	public void drawLaserSight(int fromX, int fromY, int toX, int toY, IntUnaryOperator randFn) {
		int cx = fromX;
		int cy = fromY;
		int dx = toX - fromX;
		int dy = toY - fromY;
		int sx = Integer.signum(dx);
		int sy = Integer.signum(dy);
		dx = Math.abs(dx);
		dy = Math.abs(dy);
		if (dx > dy) {
			int c = -(dx >> 1);
			while (cx != toX) {
				c += dy;
				cx += sx;
				if (c > 0) {
					cy += sy;
					c -= dx;
				}
				if (randFn.applyAsInt(5) == 0 && isInsideClip(cx, cy)) {
					putIndexed(cy * width + cx, randFn.applyAsInt(2) + 83);
				}
			}
		} else {
			int c = -(dy >> 1);
			while (cy != toY) {
				c += dx;
				cy += sy;
				if (c > 0) {
					cx += sx;
					c -= dy;
				}
				if (randFn.applyAsInt(5) == 0 && isInsideClip(cx, cy)) {
					putIndexed(cy * width + cx, randFn.applyAsInt(2) + 83);
				}
			}
		}
	}

	public void drawChar(LieroExeData exe, int c, int x, int y, int colour) {
		if (c >= 0 && c < 250 && x >= 0 && x < width - 7 && y >= 0 && y < height - 8) {
			byte[] fnt = exe.font[c].pixels;
			byte col = (byte) colour;
			for (int cy = 0; cy < 8; cy++) {
				int dstRow = (y + cy) * width + x;
				int srcRow = cy * 7;
				for (int cx = 0; cx < 7; cx++) {
					if (fnt[srcRow + cx] != 0) {
						putIndexed(dstRow + cx, colour);
					}
				}
			}
		}
	}

	public void drawText(LieroExeData exe, String str, int x, int y, int colour) {
		drawTextColoured(exe, str, x, y, colour, false);
	}

	/**
	 * Shared text renderer: {@code colour} is a palette index unless {@code rgb} is true, in which case it is a
	 * direct 32-bit RGB colour.
	 */
	private void drawTextColoured(LieroExeData exe, String str, int x, int y, int colour, boolean rgb) {
		if (str == null) return;
		if (y < 0 || y >= height - 8) return;
		int orgX = x;
		for (int i = 0; i < str.length(); i++) {
			int c = str.charAt(i) & 0xFF;
			if (c == 0 || c == '\n') {
				x = orgX;
				y += 8;
				if (y >= height - 8) break;
			} else if (c >= 2 && c < 252) {
				LieroExeData.FontGlyph glyph = exe.font[c - 2];
				if (x >= 0 && x < width - 7) {
					byte[] fnt = glyph.pixels;
					for (int cy = 0; cy < 8; cy++) {
						int dstRow = (y + cy) * width + x;
						int srcRow = cy * 7;
						for (int cx = 0; cx < 7; cx++) {
							if (fnt[srcRow + cx] != 0 && isInsideClip(x + cx, y + cy)) {
								if (rgb) {
									putRgbAt(dstRow + cx, colour, screen[dstRow + cx] & 0xFF);
								} else {
									putIndexed(dstRow + cx, colour);
								}
							}
						}
					}
				}
				x += glyph.width;
			}
		}
	}

	public int getTextWidth(LieroExeData exe, String str) {
		if (str == null) return 0;
		int width = 0;
		for (int i = 0; i < str.length(); i++) {
			int c = str.charAt(i) & 0xFF;
			if (c >= 2 && c < 252) {
				width += exe.font[c - 2].width;
			}
		}
		return width;
	}

	public void drawTextSmall(LieroSprites sprites, String str, int x, int y) {
		if (str == null) return;
		for (int i = 0; i < str.length(); i++) {
			char ch = Character.toUpperCase(str.charAt(i));
			int frame = -1;
			if (ch >= 'A' && ch <= 'Z') {
				frame = ch - 'A';
			} else if (ch == ' ') {
				frame = -1;
			}
			if (frame >= 0 && frame < sprites.text.length) {
				blitImage(sprites.text[frame], x, y, 4, 4);
			}
			x += 4;
		}
	}


	// ---- 32-bit RGB drawing primitives ---------------------------------------------------------

	/** Palette-indexed alias of {@link #putPixel(int, int, int)}. */
	public void setPixel(int x, int y, int colour) {
		putPixel(x, y, colour);
	}

	/** Writes a 32-bit RGB colour ({@code 0xRRGGBB} or {@code 0xFFRRGGBB}) directly. */
	public void setPixelRgb(int x, int y, int argb) {
		if (isInsideClip(x, y)) {
			putRgbAt(y * width + x, argb, screen[y * width + x] & 0xFF);
		}
	}

	/** Reads the 32-bit RGB colour ({@code 0xFFRRGGBB}) of a framebuffer pixel. */
	public int getPixelRgb(int x, int y) {
		if (x >= 0 && x < width && y >= 0 && y < height) {
			return rgbScreen[y * width + x];
		}
		return 0xFF000000;
	}

	/** Fills a rectangle with a direct 32-bit RGB colour, clipped. */
	public void fillRectRgb(int x, int y, int w, int h, int argb) {
		int x0 = Math.max(clipX, x);
		int y0 = Math.max(clipY, y);
		int x1 = Math.min(clipX + clipW, x + w);
		int y1 = Math.min(clipY + clipH, y + h);
		for (int cy = y0; cy < y1; cy++) {
			int row = cy * width;
			for (int cx = x0; cx < x1; cx++) {
				putRgbAt(row + cx, argb, screen[row + cx] & 0xFF);
			}
		}
	}

	/** Draws a 1px rectangle outline with a direct 32-bit RGB colour, clipped. */
	public void drawRectRgb(int x, int y, int w, int h, int argb) {
		if (w <= 0 || h <= 0) return;
		for (int cx = x; cx < x + w; cx++) {
			setPixelRgb(cx, y, argb);
			setPixelRgb(cx, y + h - 1, argb);
		}
		for (int cy = y + 1; cy < y + h - 1; cy++) {
			setPixelRgb(x, cy, argb);
			setPixelRgb(x + w - 1, cy, argb);
		}
	}

	/**
	 * Alpha-blends a 32-bit RGB colour over a pixel: {@code alpha} 0 leaves it unchanged, 255 replaces it.
	 * Useful for translucent overlays and localized light.
	 */
	public void blendPixelRgb(int x, int y, int argb, int alpha) {
		if (!isInsideClip(x, y)) return;
		alpha = Math.max(0, Math.min(255, alpha));
		int pos = y * width + x;
		int dst = rgbScreen[pos];
		int inv = 255 - alpha;
		int r = ((((dst >> 16) & 0xFF) * inv) + (((argb >> 16) & 0xFF) * alpha) + 127) / 255;
		int g = ((((dst >> 8) & 0xFF) * inv) + (((argb >> 8) & 0xFF) * alpha) + 127) / 255;
		int b = (((dst & 0xFF) * inv) + ((argb & 0xFF) * alpha) + 127) / 255;
		rgbScreen[pos] = 0xFF000000 | (r << 16) | (g << 8) | b;
	}

	/** Alpha-blends a 32-bit RGB colour over a clipped rectangle. */
	public void blendRectRgb(int x, int y, int w, int h, int argb, int alpha) {
		int x0 = Math.max(clipX, x);
		int y0 = Math.max(clipY, y);
		int x1 = Math.min(clipX + clipW, x + w);
		int y1 = Math.min(clipY + clipH, y + h);
		for (int cy = y0; cy < y1; cy++) {
			for (int cx = x0; cx < x1; cx++) {
				blendPixelRgb(cx, cy, argb, alpha);
			}
		}
	}

	/**
	 * Adds light to a pixel: each channel moves towards 255 by {@code amount}/255 of its remaining headroom
	 * (0 = unchanged, 255 = white). Used for explosion flashes and glows.
	 */
	public void addLightRgb(int x, int y, int amount) {
		addLightRgb(x, y, 0xFFFFFF, amount);
	}

	/** Adds tinted light ({@code lightRgb}) to a pixel with strength {@code amount} (0..255). */
	public void addLightRgb(int x, int y, int lightRgb, int amount) {
		if (!isInsideClip(x, y)) return;
		amount = Math.max(0, Math.min(255, amount));
		int pos = y * width + x;
		int dst = rgbScreen[pos];
		int rgb = 0xFF000000;
		for (int ch = 0; ch < 3; ch++) {
			int shift = 16 - 8 * ch;
			int d = (dst >> shift) & 0xFF;
			int l = (lightRgb >> shift) & 0xFF;
			int target = Math.max(d, l);
			int v = d + ((target - d) * amount + 127) / 255;
			rgb |= Math.min(255, v) << shift;
		}
		rgbScreen[pos] = rgb;
	}

	/** Palette index recorded for a direct worm colour in the index plane (classic worm 1 / worm 2 base). */
	private static int wormIndexPlaneValue(int worm, int shade) {
		return (worm == 1 ? 41 : 32) + shade - 2;
	}

	/** Writes a worm's displayed shade (0..4) at a clipped pixel. */
	public void setPixelWorm(int x, int y, int worm, int shade) {
		if (isInsideClip(x, y) && worm >= 0 && worm < wormRamps.length) {
			putRgbAt(y * width + x, wormShadeRgb(worm, shade), wormIndexPlaneValue(worm, shade));
		}
	}

	/** Fills a rectangle with a worm's displayed shade (0..4), clipped. */
	public void fillRectWorm(int x, int y, int w, int h, int worm, int shade) {
		if (worm < 0 || worm >= wormRamps.length) return;
		int x0 = Math.max(clipX, x);
		int y0 = Math.max(clipY, y);
		int x1 = Math.min(clipX + clipW, x + w);
		int y1 = Math.min(clipY + clipH, y + h);
		int rgb = wormShadeRgb(worm, shade);
		int idx = wormIndexPlaneValue(worm, shade);
		for (int cy = y0; cy < y1; cy++) {
			int row = cy * width;
			for (int cx = x0; cx < x1; cx++) {
				putRgbAt(row + cx, rgb, idx);
			}
		}
	}

	/**
	 * Draws a worm sprite with the worm's own 5-shade RGB ramp. Body shades 30..34 (worm 1 art) and 39..43
	 * (worm 2 art) map to ramp shades 0..4; any other non-zero pixel keeps its palette colour. Transparent
	 * (0) pixels are skipped.
	 */
	public void blitWormSprite(byte[] mem, int x, int y, int w, int h, int worm) {
		if (worm < 0 || worm >= wormRamps.length) {
			blitImage(mem, x, y, w, h);
			return;
		}
		int pitch = w;
		int srcOff = 0;
		if (x < clipX) {
			int diff = clipX - x;
			srcOff += diff;
			w -= diff;
			x = clipX;
		}
		if (y < clipY) {
			int diff = clipY - y;
			srcOff += diff * pitch;
			h -= diff;
			y = clipY;
		}
		if (x + w > clipX + clipW) {
			w = clipX + clipW - x;
		}
		if (y + h > clipY + clipH) {
			h = clipY + clipH - y;
		}
		if (w <= 0 || h <= 0) return;

		int dstRow = y * width + x;
		for (int cy = 0; cy < h; cy++) {
			int s = srcOff + cy * pitch;
			int d = dstRow + cy * width;
			for (int cx = 0; cx < w; cx++) {
				int c = mem[s + cx] & 0xFF;
				if (c == 0) continue;
				int shade = wormSpriteShade(c);
				if (shade >= 0) {
					putRgbAt(d + cx, wormShadeRgb(worm, shade), wormIndexPlaneValue(worm, shade));
				} else {
					putIndexed(d + cx, c);
				}
			}
		}
	}

	/** Ramp shade (0..4) for a worm sprite palette index, or -1 if the pixel is not a body shade. */
	public static int wormSpriteShade(int palIdx) {
		if (palIdx >= 30 && palIdx <= 34) return palIdx - 30;
		if (palIdx >= 39 && palIdx <= 43) return palIdx - 39;
		return -1;
	}

	/** Draws a text glyph in palette colour {@code colour} - see {@link #drawText}. */
	public void drawTextRgb(LieroExeData exe, String str, int x, int y, int argb) {
		drawTextColoured(exe, str, x, y, 0xFF000000 | (argb & 0xFFFFFF), true);
	}

	/** Draws text in a worm's displayed shade (0..4). */
	public void drawTextWorm(LieroExeData exe, String str, int x, int y, int worm, int shade) {
		if (worm < 0 || worm >= wormRamps.length) {
			drawText(exe, str, x, y, wormIndexPlaneValue(Math.max(0, worm), shade));
			return;
		}
		drawTextColoured(exe, str, x, y, wormShadeRgb(worm, shade), true);
	}

	/** The current 32-bit RGB framebuffer as an image (fbWidth x fbHeight), for host-side panels such as the hover zoom. */
	public BufferedImage getImage() {
		System.arraycopy(rgbScreen, 0, fbPixels, 0, Math.min(fbPixels.length, rgbScreen.length));
		return fb;
	}

	public void present(Graphics2D g, int width, int height) {
		System.arraycopy(rgbScreen, 0, fbPixels, 0, Math.min(fbPixels.length, rgbScreen.length));
		g.setColor(Color.BLACK);
		g.fillRect(0, 0, width, height);
		double scale = Math.min(width / (double) this.width, height / (double) this.height);
		int dw = Math.max(1, (int) Math.round(this.width * scale));
		int dh = Math.max(1, (int) Math.round(this.height * scale));
		int dx = (width - dw) / 2;
		int dy = (height - dh) / 2;
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
		g.drawImage(fb, dx, dy, dw, dh, null);
	}
}
