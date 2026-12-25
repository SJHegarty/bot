package project;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

/**
 * Loads Liero 1.33 sprite sheets from LIERO.CHR (35,028 bytes).
 * Sprites in LIERO.CHR are stored column-major (x outer, y inner), so this loader
 * transposes them into row-major buffers so worms, crosshairs, stones, and explosions
 * render completely upright.
 */
public final class LieroSprites {

	public final byte[][] large = new byte[110][16 * 16];
	public final byte[][] small = new byte[130][7 * 7];
	public final byte[][] text = new byte[30][4 * 4];
	// wormSprites[wormIdx 0..1][dir 0=left,1=right][frame 0..20] -> 16x16 upright pixels
	// wormSprites[wormIdx 0..15][dir 0=left,1=right][frame 0..20] -> 16x16 upright pixels
	public final byte[][][][] worm = new byte[LieroSettings.MAX_WORMS][2][21][16 * 16];
	// fireCone[dir 0=left,1=right][ang 0..6] -> 16x16
	public final byte[][][] fireCone = new byte[2][7][16 * 16];

	private LieroSprites(byte[] chr, long seed) {
		if (chr.length < 35028) {
			throw new IllegalArgumentException("LIERO.CHR truncated: " + chr.length);
		}
		int pos = 10; // 10-byte header ("Liero\0\2\x10\x10\x6e")
		pos = readSheetColumnMajor(chr, pos, large, 16, 16);
		pos += 4;
		pos = readSheetColumnMajor(chr, pos, small, 7, 7);
		pos += 4;
		readSheetColumnMajor(chr, pos, text, 4, 4);

		// Populate procedural dirt/background texture sprites (73, 74, 82, 83, 87, 88) as LIERO.EXE does
		Random rng = new Random(seed);
		for (int i = 0; i < 256; i++) {
			large[73][i] = (byte) (rng.nextInt(4) + 160);
			large[74][i] = (byte) (rng.nextInt(4) + 160);
			large[87][i] = (byte) (rng.nextInt(4) + 12);
			large[88][i] = (byte) (rng.nextInt(4) + 12);
			large[82][i] = (byte) (rng.nextInt(4) + 94);
			large[83][i] = (byte) (rng.nextInt(4) + 94);
		}

		// Build upright worm sprites for both directions and both worm color ranges (30..34 vs 39..43)
		for (int f = 0; f < 21; f++) {
			byte[] src = large[16 + f];
			for (int y = 0; y < 16; y++) {
				for (int x = 0; x < 16; x++) {
					int pix = src[y * 16 + x] & 0xFF;
					worm[0][1][f][y * 16 + x] = (byte) pix;
					if (x == 15) {
						worm[0][0][f][y * 16 + 15] = 0;
					} else {
						worm[0][0][f][y * 16 + (14 - x)] = (byte) pix;
					}
					int p2 = (pix >= 30 && pix <= 34) ? (pix + 9) : pix;
					worm[1][1][f][y * 16 + x] = (byte) p2;
					if (x == 15) {
						worm[1][0][f][y * 16 + 15] = 0;
					} else {
						worm[1][0][f][y * 16 + (14 - x)] = (byte) p2;
					}
				}
			}
		}

		// Build left/right fire cone muzzle flash sprites from large[9..15]
		for (int a = 0; a < 7; a++) {
			byte[] src = large[9 + a];
			for (int y = 0; y < 16; y++) {
				for (int x = 0; x < 16; x++) {
					byte pix = src[y * 16 + x];
					fireCone[1][a][y * 16 + x] = pix;
					if (x == 15) {
						fireCone[0][a][y * 16 + 15] = 0;
					} else {
						fireCone[0][a][y * 16 + (14 - x)] = pix;
					}
				}
			}
		}
	}

	/**
	 * Builds recoloured worm sprites for worms 3..16 from worm 1's frames.
	 * Source shades 30..34 are mapped onto the worm's 3-shade palette ramp
	 * (base-1 dark, base, base+1 light) allocated by {@link LieroSettings#wormColourBase}.
	 */
	public void buildExtraWormSprites() {
		for (int wi = 2; wi < LieroSettings.MAX_WORMS; wi++) {
			int base = LieroSettings.wormColourBase(wi);
			for (int d = 0; d < 2; d++) {
				for (int f = 0; f < 21; f++) {
					byte[] src = worm[0][d][f];
					byte[] dst = worm[wi][d][f];
					for (int i = 0; i < src.length; i++) {
						int pix = src[i] & 0xFF;
						if (pix >= 30 && pix <= 34) {
							int shade = pix <= 31 ? base - 1 : (pix == 32 ? base : base + 1);
							dst[i] = (byte) shade;
						} else {
							dst[i] = (byte) pix;
						}
					}
				}
			}
		}
	}

	private static int readSheetColumnMajor(byte[] chr, int pos, byte[][] out, int w, int h) {
		for (int i = 0; i < out.length; i++) {
			byte[] dst = out[i];
			for (int x = 0; x < w; x++) {
				for (int y = 0; y < h; y++) {
					dst[y * w + x] = chr[pos++];
				}
			}
		}
		return pos;
	}

	public static LieroSprites load(Path chrPath, long seed) throws IOException {
		LieroSprites sprites = new LieroSprites(Files.readAllBytes(chrPath), seed);
		sprites.buildExtraWormSprites();
		return sprites;
	}
}
