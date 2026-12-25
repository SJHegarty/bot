package project;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.Random;

public final class Arena {
	public static final int W = 320, H = 168;
	public static final byte EMPTY = 0, DIRT = 1, ROCK = 2;

	private final byte[] cells = new byte[W * H];
	private final BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
	private final int[] dirtShades = {0x6C3810, 0x5C2C0C, 0x7C4418, 0x4C2408};
	private final int[] rockShades = {0x5A5E66, 0x484C54, 0x6A6F78};
	private int dirtPixels;

	public Arena(long seed) { generate(seed); }

	public void generate(long seed) {
		Random rng = new Random(seed);
		dirtPixels = 0;
		for (int y = 0; y < H; y++) {
			for (int x = 0; x < W; x++) {
				byte mat = (x < 4 || x >= W - 4 || y < 4 || y >= H - 4) ? ROCK : DIRT;
				cells[y * W + x] = mat;
				if (mat == DIRT) dirtPixels++;
			}
		}
		carve(64, 72, 34); carve(256, 72, 34); carve(160, 88, 38);
		carve(112, 80, 22); carve(208, 80, 22); carve(160, 44, 20); carve(160, 126, 22);
		for (int i = 0; i < 14; i++) placeRock(24 + rng.nextInt(W - 48), 20 + rng.nextInt(H - 40), 5 + rng.nextInt(5));
		rebuild();
	}

	private void placeRock(int cx, int cy, int r) {
		for (int y = Math.max(4, cy - r); y < Math.min(H - 4, cy + r); y++)
			for (int x = Math.max(4, cx - r); x < Math.min(W - 4, cx + r); x++)
				if ((x - cx) * (x - cx) + (y - cy) * (y - cy) <= r * r && cells[y * W + x] == DIRT) {
					cells[y * W + x] = ROCK; dirtPixels--;
				}
	}

	public void carve(int cx, int cy, int r) {
		for (int y = Math.max(4, cy - r); y < Math.min(H - 4, cy + r); y++)
			for (int x = Math.max(4, cx - r); x < Math.min(W - 4, cx + r); x++)
				if ((x - cx) * (x - cx) + (y - cy) * (y - cy) <= r * r && cells[y * W + x] == DIRT) {
					cells[y * W + x] = EMPTY; dirtPixels--;
					img.setRGB(x, y, bgColor(x, y));
				}
	}

	public boolean isSolid(int x, int y) { return x < 0 || x >= W || y < 0 || y >= H || cells[y * W + x] != EMPTY; }
	public int dirtCount() { return dirtPixels; }
	private int bgColor(int x, int y) { return (((x ^ y) & 3) == 0) ? 0x2E1A0E : 0x24140A; }

	private void rebuild() {
		for (int y = 0; y < H; y++) {
			for (int x = 0; x < W; x++) {
				int h = ((x * 73856093) ^ (y * 19349663)) & 0xFF;
				int rgb = switch (cells[y * W + x]) {
					case DIRT -> dirtShades[h % dirtShades.length];
					case ROCK -> rockShades[h % rockShades.length];
					default -> bgColor(x, y);
				};
				img.setRGB(x, y, rgb);
			}
		}
	}

	public void render(Graphics2D g, int dstW, int dstH) { g.drawImage(img, 0, 0, dstW, dstH, null); }
}
