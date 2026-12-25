package project;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Arrays;
import java.util.function.IntUnaryOperator;

/**
 * Hardware Shim #1: VGA Mode 13h (320x200 8-bit paletted framebuffer) + 1:1 blitting primitives.
 * Replaces LIERO.EXE's direct 0xA000:0000 VGA memory writes and 6-bit DAC port I/O.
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

	public byte[] screen = new byte[WIDTH * HEIGHT];
	public byte[] frozenScreen = new byte[WIDTH * HEIGHT];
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
		fb = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		fbPixels = ((DataBufferInt) fb.getRaster().getDataBuffer()).getData();
		resetClip();
	}

	public void resetPalette(Palette newPal) {
		origpal.copyFrom(newPal);
	}

	public void activatePalette() {
		for (int i = 0; i < 256; i++) {
			int r = (pal.r[i] & 63) << 2;
			int g = (pal.g[i] & 63) << 2;
			int b = (pal.b[i] & 63) << 2;
			rgbLut[i] = (r << 16) | (g << 8) | b;
		}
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
	}

	public void freezeScreen() {
		System.arraycopy(screen, 0, frozenScreen, 0, screen.length);
	}

	public void restoreFrozenScreen() {
		System.arraycopy(frozenScreen, 0, screen, 0, screen.length);
	}

	public void putPixel(int x, int y, int colour) {
		if (isInsideClip(x, y)) {
			screen[y * width + x] = (byte) colour;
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
				screen[row + cx] = c;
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
					screen[d + cx] = c;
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
			System.arraycopy(mem, srcOff + cy * pitch, screen, dstRow + cy * width, w);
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
						screen[d + cx] = (byte) ((cur + 4) & 0xFF);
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
					screen[cy * width + cx] = (byte) colour;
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
					screen[cy * width + cx] = (byte) colour;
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
						screen[cy * width + cx] = (byte) ((pix + 4) & 0xFF);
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
						screen[cy * width + cx] = (byte) ((pix + 4) & 0xFF);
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
					screen[cy * width + cx] = (byte) colour;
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
					screen[cy * width + cx] = (byte) colour;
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
					screen[cy * width + cx] = (byte) (randFn.applyAsInt(2) + 83);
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
					screen[cy * width + cx] = (byte) (randFn.applyAsInt(2) + 83);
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
						screen[dstRow + cx] = col;
					}
				}
			}
		}
	}

	public void drawText(LieroExeData exe, String str, int x, int y, int colour) {
		if (str == null) return;
		if (y < 0 || y >= height - 8) return;
		int orgX = x;
		byte col = (byte) colour;
		for (int i = 0; i < str.length(); i++) {
			int c = str.charAt(i) & 0xFF;
			if (c == 0 || c == '\n') {
				x = orgX;
				y += 8;
				if (y >= height - 8) break;
			} else if (c >= 2 && c < 252) {
				int idx = c - 2;
				LieroExeData.FontGlyph glyph = exe.font[idx];
				if (x >= 0 && x < width - 7) {
					byte[] fnt = glyph.pixels;
					for (int cy = 0; cy < 8; cy++) {
						int dstRow = (y + cy) * width + x;
						int srcRow = cy * 7;
						for (int cx = 0; cx < 7; cx++) {
							if (fnt[srcRow + cx] != 0 && isInsideClip(x + cx, y + cy)) {
								screen[dstRow + cx] = col;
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

	public void present(Graphics2D g, int width, int height) {
		for (int i = 0; i < this.width * this.height; i++) {
			fbPixels[i] = rgbLut[screen[i] & 0xFF];
		}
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
