package project;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 1:1 translation of Liero 1.33's Level (level.cpp) and map-modifying blitters (blit.cpp):
 * 504x350 8-bit paletted cavern with generateDirtPattern, generateRandom, makeShadow,
 * correctShadow, drawDirtEffect, blitStone, blitImageOnMap, and .LEV / POWERLEVEL loader.
 */
public final class LieroLevel {

	public static final int WIDTH = 504;
	public static final int HEIGHT = 350;

	private static final int[][] STONE_TAB = {
		{98, 99, 100, 101},
		{102, 103, 104, 105},
		{106, 107, 108, 109}
	};

	public final int width = WIDTH;
	public final int height = HEIGHT;
	public final byte[] data = new byte[WIDTH * HEIGHT];

	public int pixel(int x, int y) {
		return data[x + y * WIDTH] & 0xFF;
	}

	public void setPixel(int x, int y, int colour) {
		data[x + y * WIDTH] = (byte) colour;
	}

	public int checkedPixelWrap(int x, int y) {
		int idx = x + y * WIDTH;
		if (idx >= 0 && idx < data.length) {
			return data[idx] & 0xFF;
		}
		return 0;
	}

	public boolean inside(int x, int y) {
		return x >= 0 && x < WIDTH && y >= 0 && y < HEIGHT;
	}

	public void generateDirtPattern(LieroExeData exe, LieroSprites sprites, LieroRand rand) {
		setPixel(0, 0, rand.nextInt(7) + 12);
		for (int y = 1; y < HEIGHT; y++) {
			setPixel(0, y, ((rand.nextInt(7) + 12) + pixel(0, y - 1)) >> 1);
		}
		for (int x = 1; x < WIDTH; x++) {
			setPixel(x, 0, ((rand.nextInt(7) + 12) + pixel(x - 1, 0)) >> 1);
		}
		for (int y = 1; y < HEIGHT; y++) {
			for (int x = 1; x < WIDTH; x++) {
				setPixel(x, y, (pixel(x - 1, y) + pixel(x, y - 1) + rand.nextInt(8) + 12) / 3);
			}
		}

		int count = rand.nextInt(100);
		for (int i = 0; i < count; i++) {
			int x = rand.nextInt(WIDTH) - 8;
			int y = rand.nextInt(HEIGHT) - 8;
			byte[] image = sprites.large[rand.nextInt(4) + 69];
			for (int cy = 0; cy < 16; cy++) {
				int my = cy + y;
				if (my >= HEIGHT) break;
				if (my < 0) continue;
				for (int cx = 0; cx < 16; cx++) {
					int mx = cx + x;
					if (mx >= WIDTH) break;
					if (mx < 0) continue;
					int srcPix = image[(cy << 4) + cx] & 0xFF;
					if (srcPix > 0) {
						int cur = pixel(mx, my);
						if (cur > 176 && cur < 180) {
							setPixel(mx, my, (srcPix + cur) / 2);
						} else {
							setPixel(mx, my, srcPix);
						}
					}
				}
			}
		}

		count = rand.nextInt(15);
		for (int i = 0; i < count; i++) {
			int x = rand.nextInt(WIDTH) - 8;
			int y = rand.nextInt(HEIGHT) - 8;
			int which = rand.nextInt(4) + 56;
			blitStone(false, sprites.large[which], x, y, exe);
		}
	}

	public boolean isNoRock(int size, int x, int y, LieroExeData exe) {
		int x1 = Math.max(0, x);
		int y1 = Math.max(0, y);
		int x2 = Math.min(WIDTH, x + size + 1);
		int y2 = Math.min(HEIGHT, y + size + 1);
		for (int cy = y1; cy < y2; cy++) {
			for (int cx = x1; cx < x2; cx++) {
				if (exe.isRock(pixel(cx, cy))) {
					return false;
				}
			}
		}
		return true;
	}

	public void generateRandom(LieroExeData exe, LieroSprites sprites, LieroRand rand, LieroVga vga, LieroSettings settings) {
		if (settings != null) {
			settings.levelFile = "";
			settings.randomLevel = true;
		}
		if (vga != null) {
			vga.resetPalette(vga.exepal);
		}

		generateDirtPattern(exe, sprites, rand);

		int count = rand.nextInt(50) + 5;
		for (int i = 0; i < count; i++) {
			int cx = rand.nextInt(WIDTH) - 8;
			int cy = rand.nextInt(HEIGHT) - 8;
			int dx = rand.nextInt(11) - 5;
			int dy = rand.nextInt(5) - 2;
			int count2 = rand.nextInt(12);
			for (int j = 0; j < count2; j++) {
				int count3 = rand.nextInt(5);
				for (int k = 0; k < count3; k++) {
					cx += dx;
					cy += dy;
					drawDirtEffect(1, cx, cy, exe, sprites, rand);
				}
				cx -= (count3 + 1) * dx;
				cy -= (count3 + 1) * dy;
				cx += rand.nextInt(7) - 3;
				cy += rand.nextInt(15) - 7;
			}
		}

		count = rand.nextInt(15) + 5;
		for (int i = 0; i < count; i++) {
			int cx;
			int cy;
			int tries = 0;
			do {
				cx = rand.nextInt(WIDTH) - 16;
				if (rand.nextInt(4) == 0) {
					cy = HEIGHT - 1 - rand.nextInt(20);
				} else {
					cy = rand.nextInt(HEIGHT) - 16;
				}
			} while (!isNoRock(32, cx, cy, exe) && ++tries < 2000);

			int rock = rand.nextInt(3);
			blitStone(false, sprites.large[STONE_TAB[rock][0]], cx, cy, exe);
			blitStone(false, sprites.large[STONE_TAB[rock][1]], cx + 16, cy, exe);
			blitStone(false, sprites.large[STONE_TAB[rock][2]], cx, cy + 16, exe);
			blitStone(false, sprites.large[STONE_TAB[rock][3]], cx + 16, cy + 16, exe);
		}

		count = rand.nextInt(25) + 5;
		for (int i = 0; i < count; i++) {
			int cx;
			int cy;
			int tries = 0;
			do {
				cx = rand.nextInt(WIDTH) - 8;
				if (rand.nextInt(5) == 0) {
					cy = HEIGHT - 1 - rand.nextInt(13);
				} else {
					cy = rand.nextInt(HEIGHT) - 8;
				}
			} while (!isNoRock(15, cx, cy, exe) && ++tries < 2000);
			blitStone(false, sprites.large[rand.nextInt(6) + 3], cx, cy, exe);
		}
	}

	public void makeShadow(LieroExeData exe) {
		for (int x = 0; x < WIDTH - 3; x++) {
			for (int y = 3; y < HEIGHT; y++) {
				int p = pixel(x, y);
				int above = pixel(x + 3, y - 3);
				if (exe.isSeeShadow(p) && exe.isDirtRock(above)) {
					setPixel(x, y, p + 4);
				}
				p = pixel(x, y);
				if (p >= 12 && p <= 18 && exe.isRock(above)) {
					p -= 2;
					if (p < 12) p = 12;
					setPixel(x, y, p);
				}
			}
		}
		for (int x = 0; x < WIDTH; x++) {
			if (exe.isBackground(pixel(x, HEIGHT - 1))) {
				setPixel(x, HEIGHT - 1, 13);
			}
		}
	}

	public void correctShadow(int x1, int y1, int x2, int y2, LieroExeData exe, boolean shadowEnabled) {
		if (!shadowEnabled) return;
		int rx1 = Math.max(0, x1);
		int ry1 = Math.max(3, y1);
		int rx2 = Math.min(WIDTH - 3, x2);
		int ry2 = Math.min(HEIGHT, y2);
		for (int y = ry1; y < ry2; y++) {
			for (int x = rx1; x < rx2; x++) {
				int pix = pixel(x, y);
				int above = pixel(x + 3, y - 3);
				if (exe.isSeeShadow(pix) && exe.isDirtRock(above)) {
					setPixel(x, y, pix + 4);
				} else if (pix >= 164 && pix <= 167 && !exe.isDirtRock(above)) {
					setPixel(x, y, pix - 4);
				}
			}
		}
	}

	public void blitStone(boolean p1, byte[] mem, int x, int y, LieroExeData exe) {
		int w = 16;
		int h = 16;
		int srcOff = 0;
		if (x < 0) {
			srcOff += -x;
			w += x;
			x = 0;
		}
		if (y < 0) {
			srcOff += (-y) * 16;
			h += y;
			y = 0;
		}
		if (x + w > WIDTH) w = WIDTH - x;
		if (y + h > HEIGHT) h = HEIGHT - y;
		if (w <= 0 || h <= 0) return;

		for (int cy = 0; cy < h; cy++) {
			int dRow = (y + cy) * WIDTH + x;
			int sRow = srcOff + cy * 16;
			for (int cx = 0; cx < w; cx++) {
				int c = mem[sRow + cx] & 0xFF;
				if (p1) {
					if (c != 0 && exe.isDirtBack(data[dRow + cx] & 0xFF)) {
						data[dRow + cx] = (byte) c;
					} else {
						data[dRow + cx] = (byte) (c + 3);
					}
				} else if (c != 0) {
					data[dRow + cx] = (byte) c;
				}
			}
		}
	}

	public void blitImageOnMap(byte[] mem, int x, int y, int w, int h, LieroExeData exe) {
		int pitch = w;
		int srcOff = 0;
		if (x < 0) {
			srcOff += -x;
			w += x;
			x = 0;
		}
		if (y < 0) {
			srcOff += (-y) * pitch;
			h += y;
			y = 0;
		}
		if (x + w > WIDTH) w = WIDTH - x;
		if (y + h > HEIGHT) h = HEIGHT - y;
		if (w <= 0 || h <= 0) return;

		for (int cy = 0; cy < h; cy++) {
			int dRow = (y + cy) * WIDTH + x;
			int sRow = srcOff + cy * pitch;
			for (int cx = 0; cx < w; cx++) {
				int c = mem[sRow + cx] & 0xFF;
				if (c != 0 && exe.isDirtBack(data[dRow + cx] & 0xFF)) {
					data[dRow + cx] = (byte) c;
				}
			}
		}
	}

	public void drawDirtEffect(int dirtEffect, int x, int y, LieroExeData exe, LieroSprites sprites, LieroRand rand) {
		if (dirtEffect < 0 || dirtEffect >= exe.textures.length) return;
		LieroExeData.Texture tex = exe.textures[dirtEffect];
		byte[] tFrame = sprites.large[tex.sFrame + rand.nextInt(Math.max(1, tex.rFrame))];
		byte[] mFrame = sprites.large[tex.mFrame];

		if (tex.nDrawBack) {
			for (int cy = 0; cy < 16; cy++) {
				int my = cy + y;
				if (my >= HEIGHT - 1) break;
				if (my < 0) continue;
				for (int cx = 0; cx < 16; cx++) {
					int mx = cx + x;
					if (mx >= WIDTH) break;
					if (mx < 0) continue;
					int mv = mFrame[(cy << 4) + cx] & 0xFF;
					if (mv == 6) {
						if (exe.isDirt(pixel(mx, my))) {
							setPixel(mx, my, tFrame[((my & 15) << 4) + (mx & 15)] & 0xFF);
						}
					} else if (mv == 1) {
						int pix = pixel(mx, my);
						if (exe.isDirt1(pix)) setPixel(mx, my, 1);
						if (exe.isDirt2(pix)) setPixel(mx, my, 2);
					}
				}
			}
		} else {
			for (int cy = 0; cy < 16; cy++) {
				int my = cy + y;
				if (my >= HEIGHT - 1) break;
				if (my < 0) continue;
				for (int cx = 0; cx < 16; cx++) {
					int mx = cx + x;
					if (mx >= WIDTH) break;
					if (mx < 0) continue;
					int mv = mFrame[(cy << 4) + cx] & 0xFF;
					if (mv == 10 || mv == 6) {
						if (exe.isBackground(pixel(mx, my))) {
							setPixel(mx, my, tFrame[((my & 15) << 4) + (mx & 15)] & 0xFF);
						}
					} else if (mv == 2) {
						if (exe.isBackground(pixel(mx, my))) setPixel(mx, my, 2);
					} else if (mv == 1) {
						if (exe.isBackground(pixel(mx, my))) setPixel(mx, my, 1);
					}
				}
			}
		}
	}

	public boolean load(Path path, LieroVga vga) {
		if (path == null || !Files.isRegularFile(path)) return false;
		try {
			byte[] raw = Files.readAllBytes(path);
			if (raw.length < WIDTH * HEIGHT) return false;
			System.arraycopy(raw, 0, data, 0, WIDTH * HEIGHT);
			if (raw.length >= WIDTH * HEIGHT + 10 + 768) {
				String sig = new String(raw, WIDTH * HEIGHT, 10, StandardCharsets.US_ASCII);
				if ("POWERLEVEL".equals(sig) && vga != null) {
					LieroVga.Palette pal = new LieroVga.Palette();
					pal.readFromBytes(raw, WIDTH * HEIGHT + 10);
					vga.resetPalette(pal);
					return true;
				}
			}
			if (vga != null) {
				vga.resetPalette(vga.exepal);
			}
			return true;
		} catch (IOException ex) {
			return false;
		}
	}
}
