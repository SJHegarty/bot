package compactui;

import java.awt.Color;

/**
 * Bj&ouml;rn Ottosson's OKLab / OKLCH perceptual colour space (https://bottosson.github.io/posts/oklab/).
 *
 * <p>OKLab is designed so that its {@code L} axis matches perceived lightness far better than HSL/HSV
 * "lightness": a hue wheel built at constant OKLCH {@code L} keeps yellow, cyan, green, red and blue at
 * the same perceived brightness, whereas HSB wheels make yellow and cyan look much brighter than blue.
 *
 * <p>Conversions: sRGB (gamma encoded) &harr; linear sRGB &harr; LMS &harr; LMS cube roots &harr; OKLab
 * {@code (L, a, b)} &harr; OKLCH {@code (L, C, h)}. Hue is in radians.
 */
public final class OkLab {

	private OkLab() {}

	/** OKLab coordinates: {@code L} perceived lightness (~0..1), {@code a} green&ndash;red, {@code b} blue&ndash;yellow. */
	public record Lab(double L, double a, double b) {}

	/** OKLCH cylindrical coordinates: {@code L} lightness, {@code C} chroma, {@code hRadians} hue angle. */
	public record Lch(double L, double C, double hRadians) {}

	private static final double GAMUT_EPS = 1e-6;

	// ---------------------------------------------------------------- sRGB transfer

	/** sRGB gamma-encoded channel (0..1) to linear light. */
	public static double srgbToLinear(double c) {
		return c >= 0.04045 ? Math.pow((c + 0.055) / 1.055, 2.4) : c / 12.92;
	}

	/** Linear light channel to sRGB gamma-encoded (0..1). */
	public static double linearToSrgb(double c) {
		return c >= 0.0031308 ? 1.055 * Math.pow(c, 1.0 / 2.4) - 0.055 : 12.92 * c;
	}

	// ---------------------------------------------------------------- OKLab

	/** Linear sRGB to OKLab. */
	public static Lab linearSrgbToOkLab(double r, double g, double b) {
		double l = 0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b;
		double m = 0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b;
		double s = 0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b;
		double l_ = Math.cbrt(l), m_ = Math.cbrt(m), s_ = Math.cbrt(s);
		return new Lab(
				0.2104542553 * l_ + 0.7936177850 * m_ - 0.0040720468 * s_,
				1.9779984951 * l_ - 2.4285922050 * m_ + 0.4505937099 * s_,
				0.0259040371 * l_ + 0.7827717662 * m_ - 0.8086757660 * s_);
	}

	/** OKLab to linear sRGB {@code {r, g, b}} (may fall outside [0, 1] when out of gamut). */
	public static double[] okLabToLinearSrgb(double L, double a, double b) {
		double l_ = L + 0.3963377774 * a + 0.2158037573 * b;
		double m_ = L - 0.1055613458 * a - 0.0638541728 * b;
		double s_ = L - 0.0894841775 * a - 1.2914855480 * b;
		double l = l_ * l_ * l_, m = m_ * m_ * m_, s = s_ * s_ * s_;
		return new double[] {
			+4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
			-1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
			-0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s
		};
	}

	/** 24-bit {@code 0xRRGGBB} sRGB colour to OKLab. */
	public static Lab srgbToOkLab(int rgb) {
		double r = srgbToLinear(((rgb >> 16) & 0xFF) / 255.0);
		double g = srgbToLinear(((rgb >> 8) & 0xFF) / 255.0);
		double b = srgbToLinear((rgb & 0xFF) / 255.0);
		return linearSrgbToOkLab(r, g, b);
	}

	/** AWT colour (alpha ignored) to OKLab. */
	public static Lab srgbToOkLab(Color c) {
		return srgbToOkLab(c.getRGB() & 0xFFFFFF);
	}

	private static int encodeChannel(double linear) {
		double v = linearToSrgb(Math.max(0.0, Math.min(1.0, linear)));
		return (int) Math.round(Math.max(0.0, Math.min(1.0, v)) * 255.0);
	}

	/** OKLab to 24-bit {@code 0xRRGGBB}, clamping out-of-gamut linear channels to [0, 1]. */
	public static int okLabToSrgb(double L, double a, double b) {
		double[] lin = okLabToLinearSrgb(L, a, b);
		return (encodeChannel(lin[0]) << 16) | (encodeChannel(lin[1]) << 8) | encodeChannel(lin[2]);
	}

	/** OKLab to an opaque AWT {@link Color}, gamut-clamped. */
	public static Color okLabToColor(double L, double a, double b) {
		return new Color(okLabToSrgb(L, a, b));
	}

	// ---------------------------------------------------------------- OKLCH

	public static Lch okLabToOkLch(Lab lab) {
		double c = Math.hypot(lab.a(), lab.b());
		double h = Math.atan2(lab.b(), lab.a());
		return new Lch(lab.L(), c, h);
	}

	public static Lab okLchToOkLab(double L, double C, double hRadians) {
		return new Lab(L, C * Math.cos(hRadians), C * Math.sin(hRadians));
	}

	/** True when the OKLab colour's linear sRGB components all lie within [0, 1] (small tolerance). */
	public static boolean inSrgbGamut(double L, double a, double b) {
		double[] lin = okLabToLinearSrgb(L, a, b);
		for (double v : lin) {
			if (v < -GAMUT_EPS || v > 1.0 + GAMUT_EPS) return false;
		}
		return true;
	}

	/** True when the OKLCH colour lies inside the sRGB gamut. */
	public static boolean inSrgbGamutLch(double L, double C, double hRadians) {
		Lab lab = okLchToOkLab(L, C, hRadians);
		return inSrgbGamut(lab.L(), lab.a(), lab.b());
	}

	/**
	 * Largest chroma &le; {@code C} such that OKLCH {@code (L, chroma, h)} is inside the sRGB gamut,
	 * found by binary search while holding {@code L} and {@code h} constant.
	 */
	public static double maxChromaInGamut(double L, double C, double hRadians) {
		if (L <= 0.0 || L >= 1.0) return 0.0;
		double want = Math.max(0.0, C);
		if (inSrgbGamutLch(L, want, hRadians)) return want;
		double lo = 0.0, hi = want;
		for (int i = 0; i < 40; i++) {
			double mid = 0.5 * (lo + hi);
			if (inSrgbGamutLch(L, mid, hRadians)) lo = mid; else hi = mid;
		}
		return lo;
	}

	/**
	 * OKLCH to 24-bit {@code 0xRRGGBB}, gamut-safe: if the requested chroma is outside sRGB, chroma is
	 * binary-searched down into the gamut while perceived lightness {@code L} and hue {@code h} stay
	 * constant, so yellow, cyan and blue at the same {@code L} keep equal perceived brightness.
	 */
	public static int okLchToSrgbGamutSafe(double L, double C, double hRadians) {
		double l = Math.max(0.0, Math.min(1.0, L));
		double c = maxChromaInGamut(l, C, hRadians);
		Lab lab = okLchToOkLab(l, c, hRadians);
		return okLabToSrgb(lab.L(), lab.a(), lab.b());
	}

	/** Highest encoded 8-bit sRGB channel allowed on a uniform-chroma wheel (255 would be a maxed-out channel). */
	public static final int MAX_CHANNEL_BELOW_MAX = 254;

	/** Default number of hues sampled around the wheel by {@link #maxUniformChroma(double)}. */
	public static final int UNIFORM_WHEEL_SAMPLES = 3600;

	/** True when OKLCH (L, C, h) is inside linear sRGB [0, 1] and all encoded 8-bit channels are within [0, 254]. */
	private static boolean uniformCandidateOk(double L, double C, double hRadians) {
		Lab lab = okLchToOkLab(L, C, hRadians);
		double[] lin = okLabToLinearSrgb(lab.L(), lab.a(), lab.b());
		for (double v : lin) {
			if (v < 0.0 || v > 1.0) return false;
			int e = encodeChannel(v);
			if (e < 0 || e > MAX_CHANNEL_BELOW_MAX) return false;
		}
		return true;
	}

	/** {@link #maxUniformChroma(double, int)} with {@link #UNIFORM_WHEEL_SAMPLES} hues. */
	public static double maxUniformChroma(double L) {
		return maxUniformChroma(L, UNIFORM_WHEEL_SAMPLES);
	}

	/**
	 * Largest single chroma {@code C} such that every hue of the OKLCH wheel at perceived lightness
	 * {@code L} stays inside sRGB with encoded 8-bit channels in [0, 254] (no channel maxes out at 255).
	 * Found by binary search (40 iterations) over {@code samples} evenly spaced hues.
	 */
	public static double maxUniformChroma(double L, int samples) {
		if (samples <= 0) throw new IllegalArgumentException("samples must be > 0: " + samples);
		if (L <= 0.0 || L >= 1.0) return 0.0;
		double lo = 0.0, hi = 0.40;
		for (int i = 0; i < 40; i++) {
			double mid = 0.5 * (lo + hi);
			boolean ok = true;
			for (int k = 0; k < samples && ok; k++) {
				ok = uniformCandidateOk(L, mid, 2.0 * Math.PI * k / samples);
			}
			if (ok) lo = mid; else hi = mid;
		}
		// The samples can miss the hue where a channel is closest to the 254.5 rounding boundary, so verify on a
		// grid 16x denser (and never sparser than 5760 hues) and step chroma down until every checked hue is safe.
		int dense = Math.max(5760, samples * 16);
		for (int guard = 0; guard < 1000 && lo > 0.0; guard++) {
			boolean ok = true;
			for (int k = 0; k < dense && ok; k++) {
				ok = uniformCandidateOk(L, lo, 2.0 * Math.PI * (k + 0.5) / dense);
			}
			if (ok) break;
			lo = Math.max(0.0, lo - 1e-6);
		}
		return lo;
	}

	/** Lightness and uniform chroma of the most vibrant constant-lightness OKLCH wheel. */
	public record WheelPeak(double L, double C) {}

	/**
	 * Sweeps {@code L} over [0.50, 0.85] and returns the lightness whose {@link #maxUniformChroma(double)}
	 * is largest, together with that uniform chroma (golden-section refinement after a coarse sweep).
	 */
	public static WheelPeak peakUniformWheel() {
		double bestL = 0.5, bestC = -1.0;
		for (int i = 0; i <= 350; i++) {
			double L = 0.50 + i * 0.001;
			double c = maxUniformChroma(L);
			if (c > bestC) { bestC = c; bestL = L; }
		}
		double a = bestL - 0.001, b = bestL + 0.001;
		double g = (Math.sqrt(5.0) - 1.0) / 2.0;
		double x1 = b - g * (b - a), x2 = a + g * (b - a);
		double f1 = maxUniformChroma(x1), f2 = maxUniformChroma(x2);
		for (int i = 0; i < 40; i++) {
			if (f1 < f2) {
				a = x1; x1 = x2; f1 = f2; x2 = a + g * (b - a); f2 = maxUniformChroma(x2);
			} else {
				b = x2; x2 = x1; f2 = f1; x1 = b - g * (b - a); f1 = maxUniformChroma(x1);
			}
		}
		double L = 0.5 * (a + b);
		return new WheelPeak(L, maxUniformChroma(L));
	}

	/** Gamut-safe OKLCH to an opaque AWT {@link Color}. */
	public static Color okLchToColorGamutSafe(double L, double C, double hRadians) {
		return new Color(okLchToSrgbGamutSafe(L, C, hRadians));
	}

	/**
	 * {@code count} colours evenly spaced around the OKLCH hue wheel, all at the same perceived
	 * lightness {@code lightness} and chroma {@code chroma} (reduced per hue only where sRGB cannot
	 * show it). {@code startHueDegrees} is the hue of the first colour.
	 */
	public static Color[] perceptualPalette(int count, double lightness, double chroma, double startHueDegrees) {
		if (count < 0) throw new IllegalArgumentException("count must be >= 0: " + count);
		Color[] out = new Color[count];
		for (int i = 0; i < count; i++) {
			double hDeg = startHueDegrees + 360.0 * i / count;
			out[i] = okLchToColorGamutSafe(lightness, chroma, Math.toRadians(hDeg));
		}
		return out;
	}

	// ---------------------------------------------------------------- interpolation

	private static double clamp01(double t) {
		return Math.max(0.0, Math.min(1.0, t));
	}

	/**
	 * Perceptually smooth interpolation between two 24-bit sRGB colours in OKLab: {@code t = 0} gives
	 * {@code rgbA}, {@code t = 1} gives {@code rgbB}. The result is gamut-clamped.
	 */
	public static int lerpSrgb(int rgbA, int rgbB, double t) {
		t = clamp01(t);
		if (t == 0.0) return rgbA & 0xFFFFFF;
		if (t == 1.0) return rgbB & 0xFFFFFF;
		Lab a = srgbToOkLab(rgbA), b = srgbToOkLab(rgbB);
		return okLabToSrgb(a.L() + (b.L() - a.L()) * t, a.a() + (b.a() - a.a()) * t, a.b() + (b.b() - a.b()) * t);
	}

	/** Perceptually smooth OKLab interpolation between two AWT colours; alpha is interpolated linearly. */
	public static Color lerp(Color a, Color b, double t) {
		t = clamp01(t);
		int rgb = lerpSrgb(a.getRGB(), b.getRGB(), t);
		int alpha = (int) Math.round(a.getAlpha() + (b.getAlpha() - a.getAlpha()) * t);
		return new Color((alpha << 24) | rgb, true);
	}
}
