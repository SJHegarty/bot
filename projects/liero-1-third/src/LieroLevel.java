package project;

import java.util.Random;

/**
 * Authentic 504x350 destructible Liero 1.33 terrain cavern generator and dirt-effect engine.
 * Translated from LIERO.EXE level generation and drawDirtEffect routines.
 */
public final class LieroLevel {

	public static final int WIDTH = 504;
	public static final int HEIGHT = 350;

	private static final int[][] STONE_TAB = {
			{98, 60, 61, 62},
			{63, 75, 85, 86},
			{89, 90, 97, 96}
	};

	public final byte[] pixels = new byte[WIDTH * HEIGHT];
	private final LieroExeData exe;
	private final LieroSprites sprites;

	public LieroLevel(LieroExeData exe, LieroSprites sprites) {
		this.exe = exe;
		this.sprites = sprites;
	}

	public int pixel(int x, int y) {
		if (x < 0 || x >= WIDTH || y < 0 || y >= HEIGHT) {
			return 0;
		}
		return pixels[y * WIDTH + x] & 0xFF;
	}

	public void setPixel(int x, int y, int palIdx) {
		if (x >= 0 && x < WIDTH && y >= 0 && y < HEIGHT) {
			pixels[y * WIDTH + x] = (byte) palIdx;
		}
	}

	public boolean isDirtRock(int x, int y) {
		if (x < 0 || x >= WIDTH || y < 0 || y >= HEIGHT) {
			return true;
		}
		return exe.isDirtRock(pixels[y * WIDTH + x] & 0xFF);
	}

	public boolean isRock(int x, int y) {
		if (x < 0 || x >= WIDTH || y < 0 || y >= HEIGHT) {
			return true;
		}
		return exe.isRock(pixels[y * WIDTH + x] & 0xFF);
	}

	public void generateRandom(Random rng) {
		generateDirtPattern(rng);

		// Carve organic Liero caverns using dirt effect 1
		int count = rng.nextInt(50) + 18;
		for (int i = 0; i < count; i++) {
			int cx = rng.nextInt(WIDTH) - 8;
			int cy = rng.nextInt(HEIGHT) - 8;
			int dx = rng.nextInt(11) - 5;
			int dy = rng.nextInt(5) - 2;
			int count2 = rng.nextInt(12) + 2;
			for (int j = 0; j < count2; j++) {
				int count3 = rng.nextInt(5) + 1;
				for (int k = 0; k < count3; k++) {
					cx += dx;
					cy += dy;
					drawDirtEffect(1, cx, cy, rng);
				}
				cx -= (count3 + 1) * dx;
				cy -= (count3 + 1) * dy;
				cx += rng.nextInt(7) - 3;
				cy += rng.nextInt(15) - 7;
			}
		}

		// Ensure a connected central battle chamber so worms can engage quickly
		for (int x = 110; x < 394; x += 14) {
			int y = 175 + (int) (Math.sin(x * 0.03) * 34);
			drawDirtEffect(1, x, y, rng);
			drawDirtEffect(1, x, y + 12, rng);
		}

		// Place 32x32 indestructible rock formations from STONE_TAB
		count = rng.nextInt(12) + 5;
		for (int i = 0; i < count; i++) {
			int cx = 0;
			int cy = 0;
			boolean ok = false;
			for (int tries = 0; tries < 40; tries++) {
				cx = rng.nextInt(WIDTH) - 16;
				if (rng.nextInt(4) == 0) {
					cy = HEIGHT - 1 - rng.nextInt(20);
				} else {
					cy = rng.nextInt(HEIGHT) - 16;
				}
				if (isNoRock(32, cx, cy)) {
					ok = true;
					break;
				}
			}
			if (!ok) continue;
			int rock = rng.nextInt(3);
			blitStone(false, sprites.large[STONE_TAB[rock][0]], cx, cy);
			blitStone(false, sprites.large[STONE_TAB[rock][1]], cx + 16, cy);
			blitStone(false, sprites.large[STONE_TAB[rock][2]], cx, cy + 16);
			blitStone(false, sprites.large[STONE_TAB[rock][3]], cx + 16, cy + 16);
		}

		// Place 16x16 rocks
		count = rng.nextInt(22) + 5;
		for (int i = 0; i < count; i++) {
			int cx = 0;
			int cy = 0;
			boolean ok = false;
			for (int tries = 0; tries < 30; tries++) {
				cx = rng.nextInt(WIDTH) - 8;
				if (rng.nextInt(5) == 0) {
					cy = HEIGHT - 1 - rng.nextInt(13);
				} else {
					cy = rng.nextInt(HEIGHT) - 8;
				}
				if (isNoRock(15, cx, cy)) {
					ok = true;
					break;
				}
			}
			if (!ok) continue;
			blitStone(false, sprites.large[rng.nextInt(6) + 3], cx, cy);
		}

		makeShadow();
	}

	private void generateDirtPattern(Random rng) {
		pixels[0] = (byte) (rng.nextInt(7) + 12);
		for (int y = 1; y < HEIGHT; y++) {
			pixels[y * WIDTH] = (byte) (((rng.nextInt(7) + 12) + (pixels[(y - 1) * WIDTH] & 0xFF)) >> 1);
		}
		for (int x = 1; x < WIDTH; x++) {
			pixels[x] = (byte) (((rng.nextInt(7) + 12) + (pixels[x - 1] & 0xFF)) >> 1);
		}
		for (int y = 1; y < HEIGHT; y++) {
			int row = y * WIDTH;
			int prevRow = (y - 1) * WIDTH;
			for (int x = 1; x < WIDTH; x++) {
				int v = ((pixels[row + x - 1] & 0xFF) + (pixels[prevRow + x] & 0xFF) + rng.nextInt(8) + 12) / 3;
				pixels[row + x] = (byte) v;
			}
		}

		int count = rng.nextInt(100);
		for (int i = 0; i < count; i++) {
			int x = rng.nextInt(WIDTH) - 8;
			int y = rng.nextInt(HEIGHT) - 8;
			byte[] img = sprites.large[rng.nextInt(4) + 69];
			for (int cy = 0; cy < 16; cy++) {
				int my = cy + y;
				if (my < 0 || my >= HEIGHT) continue;
				for (int cx = 0; cx < 16; cx++) {
					int mx = cx + x;
					if (mx < 0 || mx >= WIDTH) continue;
					int src = img[cy * 16 + cx] & 0xFF;
					if (src > 0) {
						int cur = pixels[my * WIDTH + mx] & 0xFF;
						pixels[my * WIDTH + mx] = (byte) ((cur > 176 && cur < 180) ? ((src + cur) / 2) : src);
					}
				}
			}
		}

		count = rng.nextInt(15);
		for (int i = 0; i < count; i++) {
			int x = rng.nextInt(WIDTH) - 8;
			int y = rng.nextInt(HEIGHT) - 8;
			blitStone(false, sprites.large[rng.nextInt(4) + 56], x, y);
		}
	}

	private boolean isNoRock(int size, int x, int y) {
		int x1 = Math.max(0, x);
		int y1 = Math.max(0, y);
		int x2 = Math.min(WIDTH, x + size + 1);
		int y2 = Math.min(HEIGHT, y + size + 1);
		for (int cy = y1; cy < y2; cy++) {
			int row = cy * WIDTH;
			for (int cx = x1; cx < x2; cx++) {
				if (exe.isRock(pixels[row + cx] & 0xFF)) {
					return false;
				}
			}
		}
		return true;
	}

	private void blitStone(boolean backgroundOnly, byte[] img, int x, int y) {
		for (int cy = 0; cy < 16; cy++) {
			int my = y + cy;
			if (my < 0 || my >= HEIGHT) continue;
			for (int cx = 0; cx < 16; cx++) {
				int mx = x + cx;
				if (mx < 0 || mx >= WIDTH) continue;
				int pix = img[cy * 16 + cx] & 0xFF;
				if (pix > 0) {
					if (!backgroundOnly || exe.isBackground(pixels[my * WIDTH + mx] & 0xFF)) {
						pixels[my * WIDTH + mx] = (byte) pix;
					}
				}
			}
		}
	}

	public void drawDirtEffect(int dirtEffectId, int x, int y, Random rng) {
		if (dirtEffectId < 0 || dirtEffectId >= exe.textures.length) {
			return;
		}
		LieroExeData.Texture tex = exe.textures[dirtEffectId];
		int mIdx = Math.max(0, Math.min(sprites.large.length - 1, tex.mFrame));
		int sIdx = Math.max(0, Math.min(sprites.large.length - 1, tex.sFrame + rng.nextInt(Math.max(1, tex.rFrame))));
		byte[] mask = sprites.large[mIdx];
		byte[] src = sprites.large[sIdx];

		int ox = x - 7;
		int oy = y - 7;
		for (int cy = 0; cy < 16; cy++) {
			int my = oy + cy;
			if (my < 0 || my >= HEIGHT) continue;
			int row = my * WIDTH;
			for (int cx = 0; cx < 16; cx++) {
				int mx = ox + cx;
				if (mx < 0 || mx >= WIDTH) continue;
				int m = mask[cy * 16 + cx] & 0xFF;
				if (m == 0) continue;
				int cur = pixels[row + mx] & 0xFF;
				if (exe.isRock(cur)) continue;
				if (!tex.nDrawBack && exe.isBackground(cur)) continue;
				pixels[row + mx] = src[cy * 16 + cx];
			}
		}
	}

	public void carveCircle(int cx, int cy, int radius, Random rng) {
		int r2 = radius * radius;
		for (int dy = -radius; dy <= radius; dy++) {
			int my = cy + dy;
			if (my < 1 || my >= HEIGHT - 1) continue;
			for (int dx = -radius; dx <= radius; dx++) {
				int mx = cx + dx;
				if (mx < 1 || mx >= WIDTH - 1) continue;
				if (dx * dx + dy * dy <= r2) {
					int cur = pixels[my * WIDTH + mx] & 0xFF;
					if (!exe.isRock(cur)) {
						pixels[my * WIDTH + mx] = (byte) (160 + rng.nextInt(4));
					}
				}
			}
		}
	}

	public void makeShadow() {
		for (int y = 0; y < HEIGHT; y++) {
			for (int x = 0; x < WIDTH; x++) {
				int c = pixels[y * WIDTH + x] & 0xFF;
				int sx = x + 3;
				int sy = y - 3;
				if (sx < WIDTH && sy >= 0) {
					int above = pixels[sy * WIDTH + sx] & 0xFF;
					if (exe.isSeeShadow(c) && exe.isDirtRock(above)) {
						pixels[y * WIDTH + x] = (byte) ((c + 4) & 0xFF);
					} else if (c >= 12 && c <= 18 && exe.isRock(above)) {
						pixels[y * WIDTH + x] = (byte) (c - 2);
					}
				}
			}
		}
	}
}
