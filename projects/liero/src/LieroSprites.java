package project;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Decodes authentic WTFPL Liero 1.33 graphics from project-owned assets/LIERO.CHR and assets/palette.dat.
 */
public final class LieroSprites {
	public static final int[] WORM_ANIM_TAB = {0, 7, 0, 14};

	private final BufferedImage[][][] worms;
	private final BufferedImage[] explosions;
	private final BufferedImage ropeHook;
	private final BufferedImage[] rockets;
	private final BufferedImage crosshairRed, crosshairGreen, clusterBomb, clusterSub, bullet;

	private LieroSprites(BufferedImage[][][] worms, BufferedImage[] explosions, BufferedImage ropeHook,
			BufferedImage[] rockets, BufferedImage cr, BufferedImage cg, BufferedImage cb, BufferedImage cs, BufferedImage b) {
		this.worms = worms; this.explosions = explosions; this.ropeHook = ropeHook;
		this.rockets = rockets; this.crosshairRed = cr; this.crosshairGreen = cg;
		this.clusterBomb = cb; this.clusterSub = cs; this.bullet = b;
	}

	public static LieroSprites load(Path chrPath, Path palPath) throws IOException {
		byte[] chr = Files.readAllBytes(chrPath);
		byte[] palRaw = Files.readAllBytes(palPath);
		byte[] palette = new byte[768];
		for (int i = 0; i < 768; i++) {
			palette[i] = (byte) Math.min(255, Math.round(((palRaw[i] & 0xFF) * 255.0f) / 63.0f));
		}
		BufferedImage[][][] worms = new BufferedImage[2][2][21];
		for (int p = 0; p < 2; p++) {
			int shift = p == 0 ? 0 : 9;
			for (int f = 0; f < 21; f++) {
				int start = 10 + (16 + f) * 256;
				worms[p][0][f] = bake(chr, start, 16, palette, true, shift);
				worms[p][1][f] = bake(chr, start, 16, palette, false, shift);
			}
		}
		int[] expIdx = {40, 42, 44, 46, 48, 50, 52, 54};
		BufferedImage[] exps = new BufferedImage[expIdx.length];
		for (int i = 0; i < expIdx.length; i++) exps[i] = bake(chr, 10 + expIdx[i] * 256, 16, palette, false, 0);
		BufferedImage hook = bake(chr, 10 + 84 * 256, 16, palette, false, 0);
		int smallBase = 10 + 110 * 256 + 4;
		BufferedImage[] rockets = new BufferedImage[8];
		for (int i = 0; i < 8; i++) rockets[i] = bake(chr, smallBase + (75 + i) * 49, 7, palette, false, 0);
		return new LieroSprites(worms, exps, hook, rockets,
				bake(chr, smallBase + 43 * 49, 7, palette, false, 0),
				bake(chr, smallBase + 44 * 49, 7, palette, false, 0),
				bake(chr, smallBase + 92 * 49, 7, palette, false, 0),
				bake(chr, smallBase + 56 * 49, 7, palette, false, 0),
				bake(chr, smallBase + 45 * 49, 7, palette, false, 0));
	}

	private static BufferedImage bake(byte[] raw, int off, int size, byte[] pal, boolean flipX, int shift) {
		BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < size; y++) {
			for (int x = 0; x < size; x++) {
				// LIERO.CHR stores each sprite column-major (top-to-bottom within a column), so transpose on read.
				int idx = raw[off + x * size + y] & 0xFF;
				if (idx == 0) continue;
				if (shift != 0 && idx >= 30 && idx <= 34) idx += shift;
				int dx = flipX ? (size == 16 ? (x == 15 ? 15 : 14 - x) : size - 1 - x) : x;
				int rgb = (0xFF << 24) | ((pal[idx * 3] & 0xFF) << 16) | ((pal[idx * 3 + 1] & 0xFF) << 8) | (pal[idx * 3 + 2] & 0xFF);
				img.setRGB(dx, y, rgb);
			}
		}
		return img;
	}

	public BufferedImage wormFrame(int p, int d, int f) { return worms[p & 1][d <= 0 ? 0 : 1][Math.max(0, Math.min(20, f))]; }
	public BufferedImage explosionFrame(int f) { return explosions[Math.max(0, Math.min(explosions.length - 1, f))]; }
	public BufferedImage ropeHook() { return ropeHook; }
	public BufferedImage rocketFrame(int d) { return rockets[Math.floorMod(d, rockets.length)]; }
	public BufferedImage crosshair(int p) { return p == 0 ? crosshairRed : crosshairGreen; }
	public BufferedImage clusterBomb() { return clusterBomb; }
	public BufferedImage clusterSub() { return clusterSub; }
	public BufferedImage bullet() { return bullet; }
}
