package project;

import java.awt.image.BufferedImage;
import java.util.Arrays;

/**
 * Genuine 2D Radiance Cascades (Sannikov) global illumination / visibility solver on a low-resolution
 * world grid.
 *
 * <p>Each cascade {@code c} stores, per probe, the radiance + transmittance of rays over the distance
 * interval {@code [tStart(c), tEnd(c)]}. Probe spacing doubles every cascade while the angular bin
 * count quadruples, so near-field probes are dense with coarse angular resolution and far-field probes
 * are sparse with fine angular resolution (the penumbra hypothesis). Cascades are merged far-to-near:
 * every angular bin of cascade {@code c} is extended by the bilinearly interpolated average of the four
 * corresponding finer bins of cascade {@code c+1}, compositing
 * {@code near.rgb + near.transmittance * far.rgb}. Cascade 0, averaged over its angular bins, yields the
 * irradiance field that lights the arena and that actors perceive locally.
 *
 * <p>Grid coordinates are in cells; world coordinates are mapped through {@link #cellSize}.
 */
public final class RadianceCascades {

	public static final int CASCADES = 4;
	/** Probe spacing of cascade 0, in grid cells. */
	public static final int BASE_SPACING = 4;
	/** Angular bins of cascade 0 (quadruples per cascade: 4, 16, 64, 256). */
	public static final int BASE_ANGLES = 4;
	/** Length of cascade 0's interval, in grid cells; cascade c is 4^c times longer. */
	public static final double BASE_INTERVAL = 4.0;
	private static final double STEP = 0.5;
	/** Display exposure for the tone-mapped irradiance image. */
	public static final double EXPOSURE = 0.42;

	public final double worldWidth;
	public final double worldHeight;
	public final int gridW;
	public final int gridH;
	public final double cellSize;

	private final boolean[] opaque;
	private final float[] emitR;
	private final float[] emitG;
	private final float[] emitB;

	private final Cascade[] cascades = new Cascade[CASCADES];

	/** Per-cell irradiance (cascade 0 averaged over angles), bilinearly sampled by queries. */
	private final float[] irrR;
	private final float[] irrG;
	private final float[] irrB;
	/** Per-cell radiance-weighted incoming light direction. */
	private final float[] dirX;
	private final float[] dirY;
	private final float[] near0;
	private BufferedImage image;
	private double lastSolveMillis;
	private long solves;

	static final class Cascade {
		final int level;
		final int spacing;
		final int probesX;
		final int probesY;
		final int angles;
		final double tStart;
		final double tEnd;
		/** [probe][angle][r, g, b, transmittance] flattened. */
		final float[] data;
		/** Precomputed ray directions and per-step offsets. */
		final double[] cos;
		final double[] sin;

		Cascade(int level, int gridW, int gridH) {
			this.level = level;
			this.spacing = probeSpacing(level);
			this.probesX = (gridW + spacing - 1) / spacing;
			this.probesY = (gridH + spacing - 1) / spacing;
			this.angles = angleCount(level);
			this.tStart = intervalStart(level);
			this.tEnd = intervalEnd(level);
			this.data = new float[probesX * probesY * angles * 4];
			this.cos = new double[angles];
			this.sin = new double[angles];
			for (int a = 0; a < angles; a++) {
				double ang = (a + 0.5) * 2 * Math.PI / angles;
				cos[a] = Math.cos(ang);
				sin[a] = Math.sin(ang);
			}
		}

		int index(int px, int py, int a) {
			return ((py * probesX + px) * angles + a) * 4;
		}

		double probeX(int px) {
			return (px + 0.5) * spacing;
		}

		double probeY(int py) {
			return (py + 0.5) * spacing;
		}
	}

	public RadianceCascades(double worldWidth, double worldHeight, int gridW, int gridH) {
		this.worldWidth = worldWidth;
		this.worldHeight = worldHeight;
		this.gridW = gridW;
		this.gridH = gridH;
		this.cellSize = worldWidth / gridW;
		opaque = new boolean[gridW * gridH];
		emitR = new float[gridW * gridH];
		emitG = new float[gridW * gridH];
		emitB = new float[gridW * gridH];
		irrR = new float[gridW * gridH];
		irrG = new float[gridW * gridH];
		irrB = new float[gridW * gridH];
		dirX = new float[gridW * gridH];
		dirY = new float[gridW * gridH];
		for (int c = 0; c < CASCADES; c++) cascades[c] = new Cascade(c, gridW, gridH);
		near0 = new float[cascades[0].data.length];
	}

	// ---- Cascade invariants -----------------------------------------------------------------------

	public static int probeSpacing(int c) {
		return BASE_SPACING << c;
	}

	public static int angleCount(int c) {
		return BASE_ANGLES << (2 * c);
	}

	public static double intervalStart(int c) {
		return BASE_INTERVAL * (Math.pow(4, c) - 1) / 3.0;
	}

	public static double intervalEnd(int c) {
		return intervalStart(c + 1);
	}

	public int probesX(int c) {
		return cascades[c].probesX;
	}

	public int probesY(int c) {
		return cascades[c].probesY;
	}

	// ---- Scene construction -----------------------------------------------------------------------

	public void clearScene() {
		Arrays.fill(opaque, false);
		Arrays.fill(emitR, 0f);
		Arrays.fill(emitG, 0f);
		Arrays.fill(emitB, 0f);
	}

	int cellX(double worldX) {
		return (int) Math.floor(worldX / cellSize);
	}

	int cellY(double worldY) {
		return (int) Math.floor(worldY / cellSize);
	}

	/** Marks every grid cell overlapped by the world-space rectangle as opaque. */
	public void addObstacle(double x, double y, double w, double h) {
		int x0 = Math.max(0, cellX(x));
		int y0 = Math.max(0, cellY(y));
		int x1 = Math.min(gridW - 1, (int) Math.ceil((x + w) / cellSize) - 1);
		int y1 = Math.min(gridH - 1, (int) Math.ceil((y + h) / cellSize) - 1);
		for (int cy = y0; cy <= y1; cy++) {
			for (int cx = x0; cx <= x1; cx++) opaque[cy * gridW + cx] = true;
		}
	}

	public boolean isOpaqueWorld(double x, double y) {
		int cx = cellX(x), cy = cellY(y);
		if (cx < 0 || cy < 0 || cx >= gridW || cy >= gridH) return false;
		return opaque[cy * gridW + cx];
	}

	/**
	 * Adds a soft radial emitter (linear falloff to {@code radiusWorld}) in linear RGB. Emitters are
	 * transparent to rays, so light passes through other lights and mixes.
	 */
	public void addEmitter(double worldX, double worldY, double radiusWorld, double r, double g, double b, double intensity) {
		double rad = Math.max(radiusWorld, cellSize) / cellSize;
		double cx = worldX / cellSize, cy = worldY / cellSize;
		int x0 = Math.max(0, (int) Math.floor(cx - rad)), x1 = Math.min(gridW - 1, (int) Math.ceil(cx + rad));
		int y0 = Math.max(0, (int) Math.floor(cy - rad)), y1 = Math.min(gridH - 1, (int) Math.ceil(cy + rad));
		for (int y = y0; y <= y1; y++) {
			for (int x = x0; x <= x1; x++) {
				double d = Math.hypot(x + 0.5 - cx, y + 0.5 - cy);
				if (d > rad) continue;
				double f = intensity * (1.0 - d / rad * 0.85);
				int i = y * gridW + x;
				emitR[i] += (float) (r * f);
				emitG[i] += (float) (g * f);
				emitB[i] += (float) (b * f);
			}
		}
	}

	/** Adds an emissive line segment (shot tracers, strikes), sampled every half cell. */
	public void addEmitterSegment(double x0, double y0, double x1, double y1, double radiusWorld,
			double r, double g, double b, double intensity) {
		double len = Math.hypot(x1 - x0, y1 - y0);
		int n = Math.max(1, (int) Math.ceil(len / (cellSize * 0.5)));
		for (int k = 0; k <= n; k++) {
			double t = (double) k / n;
			addEmitter(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, radiusWorld, r, g, b, intensity / Math.sqrt(n + 1));
		}
	}

	// ---- Solve ------------------------------------------------------------------------------------

	/** Raymarches every cascade interval, merges far-to-near and rebuilds the irradiance field. */
	public void solve() {
		long t0 = System.nanoTime();
		for (int c = 0; c < CASCADES; c++) traceCascade(cascades[c]);
		// Keep cascade 0's near-interval radiance: its 4 coarse bins are fine for irradiance but too
		// coarse for a direction estimate, so the direction field uses cascade 1 (16 bins) for the far field.
		System.arraycopy(cascades[0].data, 0, near0, 0, near0.length);
		for (int c = CASCADES - 2; c >= 0; c--) mergeCascade(cascades[c], cascades[c + 1]);
		buildIrradiance();
		lastSolveMillis = (System.nanoTime() - t0) / 1e6;
		solves++;
	}

	/** Stratified rays per angular bin, per cascade. */
	public static int angularSamples(int c) {
		return c == 0 ? 4 : c == 1 ? 2 : 1;
	}

	private void traceCascade(Cascade cs) {
		float[] data = cs.data;
		for (int py = 0; py < cs.probesY; py++) {
			double oy = cs.probeY(py);
			for (int px = 0; px < cs.probesX; px++) {
				double ox = cs.probeX(px);
				for (int a = 0; a < cs.angles; a++) {
					// Integrate radiance over the angular bin with stratified rays (one ray per bin aliases
					// small emitters and causes ringing); coarse near cascades need more samples.
					int samples = angularSamples(cs.level);
					float r = 0, g = 0, b = 0, tr = 0f;
					for (int s = 0; s < samples; s++) {
						double ang = (a + (s + 0.5) / samples) * 2 * Math.PI / cs.angles;
						double dx = Math.cos(ang), dy = Math.sin(ang);
						float sr = 0, sg = 0, sb = 0, st = 1f;
						// Integrate emission over [tStart, tEnd]; opaque cells inside the interval stop the ray.
						for (double t = cs.tStart + STEP * 0.5; t < cs.tEnd; t += STEP) {
							int cx = (int) Math.floor(ox + dx * t);
							int cy = (int) Math.floor(oy + dy * t);
							if (cx < 0 || cy < 0 || cx >= gridW || cy >= gridH) continue; // outside: empty space
							int i = cy * gridW + cx;
							if (opaque[i]) {
								st = 0f;
								break;
							}
							sr += (float) (emitR[i] * STEP);
							sg += (float) (emitG[i] * STEP);
							sb += (float) (emitB[i] * STEP);
						}
						r += sr;
						g += sg;
						b += sb;
						tr += st;
					}
					r /= samples;
					g /= samples;
					b /= samples;
					tr /= samples;
					int k = cs.index(px, py, a);
					data[k] = r;
					data[k + 1] = g;
					data[k + 2] = b;
					data[k + 3] = tr;
				}
			}
		}
	}


	/** Merges cascade {@code near} with the already-merged cascade {@code far} (one level above). */
	private void mergeCascade(Cascade near, Cascade far) {
		int ratio = far.angles / near.angles;
		float[] nd = near.data;
		for (int py = 0; py < near.probesY; py++) {
			double y = near.probeY(py);
			// Bilinear footprint in the far cascade's probe lattice.
			double fy = y / far.spacing - 0.5;
			int y0 = (int) Math.floor(fy);
			double wy = fy - y0;
			int y0c = clamp(y0, 0, far.probesY - 1), y1c = clamp(y0 + 1, 0, far.probesY - 1);
			for (int px = 0; px < near.probesX; px++) {
				double x = near.probeX(px);
				double fx = x / far.spacing - 0.5;
				int x0 = (int) Math.floor(fx);
				double wx = fx - x0;
				int x0c = clamp(x0, 0, far.probesX - 1), x1c = clamp(x0 + 1, 0, far.probesX - 1);
				double w00 = (1 - wx) * (1 - wy), w10 = wx * (1 - wy), w01 = (1 - wx) * wy, w11 = wx * wy;
				for (int a = 0; a < near.angles; a++) {
					float fr = 0, fg = 0, fb = 0, ft = 0;
					for (int s = 0; s < ratio; s++) {
						int fa = a * ratio + s;
						int i00 = far.index(x0c, y0c, fa), i10 = far.index(x1c, y0c, fa);
						int i01 = far.index(x0c, y1c, fa), i11 = far.index(x1c, y1c, fa);
						float[] fd = far.data;
						fr += (float) (w00 * fd[i00] + w10 * fd[i10] + w01 * fd[i01] + w11 * fd[i11]);
						fg += (float) (w00 * fd[i00 + 1] + w10 * fd[i10 + 1] + w01 * fd[i01 + 1] + w11 * fd[i11 + 1]);
						fb += (float) (w00 * fd[i00 + 2] + w10 * fd[i10 + 2] + w01 * fd[i01 + 2] + w11 * fd[i11 + 2]);
						ft += (float) (w00 * fd[i00 + 3] + w10 * fd[i10 + 3] + w01 * fd[i01 + 3] + w11 * fd[i11 + 3]);
					}
					fr /= ratio;
					fg /= ratio;
					fb /= ratio;
					ft /= ratio;
					int k = near.index(px, py, a);
					float nt = nd[k + 3];
					nd[k] += nt * fr;
					nd[k + 1] += nt * fg;
					nd[k + 2] += nt * fb;
					nd[k + 3] = nt * ft;
				}
			}
		}
	}

	private static int clamp(int v, int lo, int hi) {
		return v < lo ? lo : Math.min(v, hi);
	}

	/** Interpolates merged cascade-0 radiance at a grid position for one angular bin. */
	private void sampleCascade0(double gx, double gy, int a, float[] out) {
		Cascade c0 = cascades[0];
		double fx = gx / c0.spacing - 0.5, fy = gy / c0.spacing - 0.5;
		int x0 = (int) Math.floor(fx), y0 = (int) Math.floor(fy);
		double wx = fx - x0, wy = fy - y0;
		int x0c = clamp(x0, 0, c0.probesX - 1), x1c = clamp(x0 + 1, 0, c0.probesX - 1);
		int y0c = clamp(y0, 0, c0.probesY - 1), y1c = clamp(y0 + 1, 0, c0.probesY - 1);
		double w00 = (1 - wx) * (1 - wy), w10 = wx * (1 - wy), w01 = (1 - wx) * wy, w11 = wx * wy;
		int i00 = c0.index(x0c, y0c, a), i10 = c0.index(x1c, y0c, a), i01 = c0.index(x0c, y1c, a), i11 = c0.index(x1c, y1c, a);
		float[] d = c0.data;
		for (int ch = 0; ch < 4; ch++) {
			out[ch] = (float) (w00 * d[i00 + ch] + w10 * d[i10 + ch] + w01 * d[i01 + ch] + w11 * d[i11 + ch]);
		}
	}

	private final float[] tmp = new float[4];
	private final float[] farTmp = new float[4];

	/** Bilinear interpolation of one angular bin of a cascade lattice (probe-centred). */
	private void sampleLattice(Cascade cs, float[] data, double gx, double gy, int a, float[] out) {
		double fx = gx / cs.spacing - 0.5, fy = gy / cs.spacing - 0.5;
		int x0 = (int) Math.floor(fx), y0 = (int) Math.floor(fy);
		double wx = fx - x0, wy = fy - y0;
		int x0c = clamp(x0, 0, cs.probesX - 1), x1c = clamp(x0 + 1, 0, cs.probesX - 1);
		int y0c = clamp(y0, 0, cs.probesY - 1), y1c = clamp(y0 + 1, 0, cs.probesY - 1);
		double w00 = (1 - wx) * (1 - wy), w10 = wx * (1 - wy), w01 = (1 - wx) * wy, w11 = wx * wy;
		int i00 = cs.index(x0c, y0c, a), i10 = cs.index(x1c, y0c, a), i01 = cs.index(x0c, y1c, a), i11 = cs.index(x1c, y1c, a);
		for (int ch = 0; ch < 4; ch++) {
			out[ch] = (float) (w00 * data[i00 + ch] + w10 * data[i10 + ch] + w01 * data[i01 + ch] + w11 * data[i11 + ch]);
		}
	}

	private void buildIrradiance() {
		Cascade c0 = cascades[0];
		for (int y = 0; y < gridH; y++) {
			for (int x = 0; x < gridW; x++) {
				int i = y * gridW + x;
				if (opaque[i]) {
					// Walls are lit by their surroundings when drawn; keep their interior dark.
					irrR[i] = irrG[i] = irrB[i] = 0;
					dirX[i] = dirY[i] = 0;
					continue;
				}
				float r = 0, g = 0, b = 0, dxs = 0, dys = 0;
				for (int a = 0; a < c0.angles; a++) {
					sampleCascade0(x + 0.5, y + 0.5, a, tmp);
					r += tmp[0];
					g += tmp[1];
					b += tmp[2];
				}
				irrR[i] = r / c0.angles;
				irrG[i] = g / c0.angles;
				irrB[i] = b / c0.angles;
				// Direction: near-interval cascade 0 bins + near transmittance * merged cascade 1 (16 bins).
				for (int a = 0; a < c0.angles; a++) {
					sampleLattice(c0, near0, x + 0.5, y + 0.5, a, tmp);
					float lum = 0.2126f * tmp[0] + 0.7152f * tmp[1] + 0.0722f * tmp[2];
					dxs += lum * (float) c0.cos[a];
					dys += lum * (float) c0.sin[a];
					float tr = tmp[3];
					if (tr <= 0f) continue;
					Cascade c1 = cascades[1];
					int ratio = c1.angles / c0.angles;
					for (int sIdx = 0; sIdx < ratio; sIdx++) {
						int fa = a * ratio + sIdx;
						sampleLattice(c1, c1.data, x + 0.5, y + 0.5, fa, farTmp);
						float fl = (0.2126f * farTmp[0] + 0.7152f * farTmp[1] + 0.0722f * farTmp[2]) * tr / ratio;
						dxs += fl * (float) c1.cos[fa];
						dys += fl * (float) c1.sin[fa];
					}
				}
				dirX[i] = dxs;
				dirY[i] = dys;
			}
		}
		image = null;
	}

	// ---- Queries ----------------------------------------------------------------------------------

	private double bilinear(float[] f, double worldX, double worldY) {
		double gx = worldX / cellSize - 0.5, gy = worldY / cellSize - 0.5;
		int x0 = (int) Math.floor(gx), y0 = (int) Math.floor(gy);
		double wx = gx - x0, wy = gy - y0;
		int x0c = clamp(x0, 0, gridW - 1), x1c = clamp(x0 + 1, 0, gridW - 1);
		int y0c = clamp(y0, 0, gridH - 1), y1c = clamp(y0 + 1, 0, gridH - 1);
		double a = f[y0c * gridW + x0c], b = f[y0c * gridW + x1c], c = f[y1c * gridW + x0c], d = f[y1c * gridW + x1c];
		return (a + (b - a) * wx) * (1 - wy) + (c + (d - c) * wx) * wy;
	}

	/** Cascaded irradiance (linear RGB, not tone-mapped) at a world position. */
	public double[] sampleIrradiance(double worldX, double worldY) {
		return new double[] {bilinear(irrR, worldX, worldY), bilinear(irrG, worldX, worldY), bilinear(irrB, worldX, worldY)};
	}

	public double sampleLuminance(double worldX, double worldY) {
		double[] c = sampleIrradiance(worldX, worldY);
		return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2];
	}

	/** World-space angle (radians) pointing toward the dominant incoming cascaded light. */
	public double sampleLightDirection(double worldX, double worldY) {
		return Math.atan2(bilinear(dirY, worldX, worldY), bilinear(dirX, worldX, worldY));
	}

	/** Strength of the directional bias in [0, 1]: 0 = light arrives evenly from all sides. */
	public double sampleDirectionality(double worldX, double worldY) {
		double dx = bilinear(dirX, worldX, worldY), dy = bilinear(dirY, worldX, worldY);
		double lum = sampleLuminance(worldX, worldY) * cascades[0].angles;
		return lum <= 1e-9 ? 0 : Math.min(1, Math.hypot(dx, dy) / lum);
	}

	public double lastSolveMillis() {
		return lastSolveMillis;
	}

	public long solves() {
		return solves;
	}

	/** Average merged radiance of one cascade-0 angular bin at a world position (diagnostics/tests). */
	public double[] cascade0Radiance(double worldX, double worldY) {
		double[] sum = new double[4];
		Cascade c0 = cascades[0];
		for (int a = 0; a < c0.angles; a++) {
			sampleCascade0(worldX / cellSize, worldY / cellSize, a, tmp);
			for (int ch = 0; ch < 4; ch++) sum[ch] += tmp[ch];
		}
		for (int ch = 0; ch < 4; ch++) sum[ch] /= c0.angles;
		return sum;
	}

	// ---- Rendering --------------------------------------------------------------------------------

	static double toneMap(double v) {
		return 1.0 - Math.exp(-v);
	}

	/** Tone-mapped irradiance image at grid resolution (transparent inside obstacles). */
	public BufferedImage irradianceImage() {
		if (image != null) return image;
		BufferedImage img = new BufferedImage(gridW, gridH, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < gridH; y++) {
			for (int x = 0; x < gridW; x++) {
				int i = y * gridW + x;
				if (opaque[i]) {
					img.setRGB(x, y, 0);
					continue;
				}
				double r = toneMap(irrR[i] * EXPOSURE), g = toneMap(irrG[i] * EXPOSURE), b = toneMap(irrB[i] * EXPOSURE);
				double lum = Math.max(r, Math.max(g, b));
				// Alpha follows brightness so unlit floor stays dark and lit pools glow; colours stay saturated.
				int alpha = (int) Math.round(255 * Math.min(1.0, Math.pow(lum, 0.8) * 1.05));
				img.setRGB(x, y, (alpha << 24) | ((int) (r * 255) << 16) | ((int) (g * 255) << 8) | (int) (b * 255));
			}
		}
		image = img;
		return img;
	}

	/** Probe centre in world coordinates. */
	public double probeWorldX(int c, int px) {
		return cascades[c].probeX(px) * cellSize;
	}

	public double probeWorldY(int c, int py) {
		return cascades[c].probeY(py) * cellSize;
	}

	/** Average merged radiance (RGB) of a probe over its angular bins, tone-mapped to [0, 1]. */
	public double[] probeColor(int c, int px, int py) {
		Cascade cs = cascades[c];
		double r = 0, g = 0, b = 0;
		for (int a = 0; a < cs.angles; a++) {
			int k = cs.index(px, py, a);
			r += cs.data[k];
			g += cs.data[k + 1];
			b += cs.data[k + 2];
		}
		return new double[] {toneMap(r / cs.angles * 1.6), toneMap(g / cs.angles * 1.6), toneMap(b / cs.angles * 1.6)};
	}

	/** Dominant merged-light direction of a probe (radians). */
	public double probeDirection(int c, int px, int py) {
		Cascade cs = cascades[c];
		double dx = 0, dy = 0;
		for (int a = 0; a < cs.angles; a++) {
			int k = cs.index(px, py, a);
			double lum = 0.2126 * cs.data[k] + 0.7152 * cs.data[k + 1] + 0.0722 * cs.data[k + 2];
			dx += lum * cs.cos[a];
			dy += lum * cs.sin[a];
		}
		return Math.atan2(dy, dx);
	}
}
