import compactui.OkLab;
import java.awt.Color;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;

/** Verifies compactui.OkLab: sRGB round trips, equal-lightness OKLCH palettes, gamut-safe chroma and OKLab interpolation. */
final class OkLabTests {
	private OkLabTests() {}

	static void verifyOkLab() {
		verifyRoundTrip();
		verifyPerceptualPalette();
		verifyGamutSafe();
		verifyInterpolation();
		verifyUniformWheelPeak();
		System.out.println("  OkLab: sRGB round trips, equal-lightness OKLCH palette, gamut-safe chroma and OKLab lerp OK");
	}

	static int maxChannelDiff(int a, int b) {
		int d = 0;
		for (int s = 0; s <= 16; s += 8) d = Math.max(d, Math.abs(((a >> s) & 0xFF) - ((b >> s) & 0xFF)));
		return d;
	}

	static void checkRoundTrip(int rgb, String tag) {
		OkLab.Lab lab = OkLab.srgbToOkLab(rgb);
		int back = OkLab.okLabToSrgb(lab.L(), lab.a(), lab.b());
		TestSupport.check(maxChannelDiff(rgb, back) <= 1, tag + " sRGB -> OKLab -> sRGB within 1 per channel: "
				+ Integer.toHexString(rgb) + " -> " + Integer.toHexString(back) + " lab=" + lab);
		OkLab.Lab lab2 = OkLab.srgbToOkLab(new Color(rgb));
		TestSupport.check(lab.equals(lab2), tag + " Color overload matches int overload");
		TestSupport.check(OkLab.okLabToColor(lab.L(), lab.a(), lab.b()).getRGB() == (0xFF000000 | back), tag + " okLabToColor matches okLabToSrgb");
	}

	static void verifyRoundTrip() {
		int[][] known = {
			{0xFF0000, 0}, {0x00FF00, 0}, {0x0000FF, 0}, {0xFFFF00, 0}, {0x00FFFF, 0}, {0xFF00FF, 0},
			{0x000000, 0}, {0xFFFFFF, 0}, {0x808080, 0}
		};
		String[] names = {"red", "green", "blue", "yellow", "cyan", "magenta", "black", "white", "mid-gray"};
		for (int i = 0; i < known.length; i++) checkRoundTrip(known[i][0], names[i]);
		// Reference values from Bjorn Ottosson's article.
		OkLab.Lab white = OkLab.srgbToOkLab(0xFFFFFF);
		TestSupport.check(Math.abs(white.L() - 1.0) < 1e-3 && Math.abs(white.a()) < 1e-3 && Math.abs(white.b()) < 1e-3, "white is L=1, a=b=0 (got " + white + ")");
		OkLab.Lab red = OkLab.srgbToOkLab(0xFF0000);
		TestSupport.check(Math.abs(red.L() - 0.627955) < 1e-4 && Math.abs(red.a() - 0.224863) < 1e-4 && Math.abs(red.b() - 0.125846) < 1e-4,
				"red matches Ottosson reference (0.627955, 0.224863, 0.125846), got " + red);
		Random rnd = new Random(20261226L);
		for (int i = 0; i < 50; i++) checkRoundTrip(rnd.nextInt(0x1000000), "deterministic colour " + i);
		// Every 8-bit gray and a dense lattice.
		for (int v = 0; v < 256; v++) checkRoundTrip((v << 16) | (v << 8) | v, "gray " + v);
		for (int r = 0; r < 256; r += 17) for (int g = 0; g < 256; g += 17) for (int b = 0; b < 256; b += 17) {
			checkRoundTrip((r << 16) | (g << 8) | b, "lattice");
		}
		// OKLab <-> OKLCH round trip.
		OkLab.Lch lch = OkLab.okLabToOkLch(red);
		OkLab.Lab back = OkLab.okLchToOkLab(lch.L(), lch.C(), lch.hRadians());
		TestSupport.check(Math.abs(back.a() - red.a()) < 1e-12 && Math.abs(back.b() - red.b()) < 1e-12 && back.L() == red.L(), "OKLab <-> OKLCH round trip");
		TestSupport.check(OkLab.inSrgbGamut(red.L(), red.a(), red.b()), "pure red is in the sRGB gamut");
		TestSupport.check(!OkLab.inSrgbGamut(0.7, 0.0, 0.4), "L=0.7 C=0.4 yellow is outside the sRGB gamut");
	}

	static double hueOf(Color c) {
		OkLab.Lch lch = OkLab.okLabToOkLch(OkLab.srgbToOkLab(c));
		double h = lch.hRadians();
		return h < 0 ? h + 2 * Math.PI : h;
	}

	static void verifyPerceptualPalette() {
		Color[] pal = OkLab.perceptualPalette(16, 0.72, 0.14, 0.0);
		TestSupport.check(pal.length == 16, "perceptualPalette returns 16 colours");
		Set<Integer> distinct = new HashSet<>();
		double minL = 1, maxL = 0;
		double prevHue = Double.NEGATIVE_INFINITY;
		double firstHue = 0;
		for (int i = 0; i < pal.length; i++) {
			distinct.add(pal[i].getRGB());
			double L = OkLab.srgbToOkLab(pal[i]).L();
			minL = Math.min(minL, L);
			maxL = Math.max(maxL, L);
			TestSupport.check(Math.abs(L - 0.72) <= 0.015, "palette colour " + i + " has OKLab L within 0.015 of 0.72 (got " + L + ", " + Integer.toHexString(pal[i].getRGB() & 0xFFFFFF) + ")");
			double h = hueOf(pal[i]);
			// Unwrap onto a continuous wheel starting at the first colour (hue 0 sits at the atan2 branch cut).
			if (i == 0) firstHue = h;
			while (h < firstHue - 0.03) h += 2 * Math.PI;
			double expect = 2 * Math.PI * i / 16;
			double dh = Math.abs(h - expect);
			dh = Math.min(dh, 2 * Math.PI - dh);
			TestSupport.check(dh < 0.03, "palette colour " + i + " keeps its requested hue " + Math.toDegrees(expect) + " deg (got " + Math.toDegrees(h) + ")");
			if (i > 0) TestSupport.check(h > prevHue, "palette hues are monotonically ordered around the wheel at " + i);
			prevHue = h;
		}
		TestSupport.check(distinct.size() == 16, "palette has 16 distinct colours (got " + distinct.size() + ")");
		System.out.println("  OkLab palette L range " + minL + " .. " + maxL);

		// Compare against an HSB wheel at the same nominal brightness: HSB varies a lot in perceived lightness.
		double hsbMin = 1, hsbMax = 0;
		for (int i = 0; i < 16; i++) {
			double L = OkLab.srgbToOkLab(Color.getHSBColor(i / 16f, 0.8f, 0.9f)).L();
			hsbMin = Math.min(hsbMin, L);
			hsbMax = Math.max(hsbMax, L);
		}
		TestSupport.check(maxL - minL < 0.03, "OKLCH palette lightness spread is small (" + (maxL - minL) + ")");
		TestSupport.check(hsbMax - hsbMin > 0.15, "HSB wheel lightness spread is large for comparison (" + (hsbMax - hsbMin) + ")");
	}

	static void verifyGamutSafe() {
		for (int k = 0; k < 360; k += 3) {
			double h = Math.toRadians(k);
			int rgb = OkLab.okLchToSrgbGamutSafe(0.70, 0.40, h);
			OkLab.Lab lab = OkLab.srgbToOkLab(rgb);
			TestSupport.check(Math.abs(lab.L() - 0.70) <= 0.015, "gamut-safe L preserved at hue " + k + " (got " + lab.L() + ")");
			TestSupport.check((rgb & 0xFF000000) == 0, "gamut-safe result is a 24-bit RGB at hue " + k);
			// The produced colour is a valid in-gamut sRGB colour by construction; check it round-trips and keeps hue.
			TestSupport.check(maxChannelDiff(rgb, OkLab.okLabToSrgb(lab.L(), lab.a(), lab.b())) <= 1, "gamut-safe colour is a stable sRGB colour at hue " + k);
			double hh = OkLab.okLabToOkLch(lab).hRadians();
			double dh = Math.abs(hh - h);
			dh = Math.min(dh, 2 * Math.PI - dh);
			TestSupport.check(dh < 0.05, "gamut-safe colour keeps hue " + k + " (got " + Math.toDegrees(hh) + ")");
			OkLab.Lch got = OkLab.okLabToOkLch(lab);
			TestSupport.check(got.C() <= 0.40 + 0.01, "gamut-safe chroma never exceeds requested chroma at hue " + k);
		}
		// In-gamut requests are unchanged by the chroma search.
		double c = OkLab.maxChromaInGamut(0.72, 0.05, 1.0);
		TestSupport.check(c == 0.05, "in-gamut chroma is kept exactly (got " + c + ")");
		// Out-of-gamut request is reduced to the gamut boundary.
		double c2 = OkLab.maxChromaInGamut(0.70, 0.40, Math.PI / 2);
		TestSupport.check(c2 < 0.40 && OkLab.inSrgbGamutLch(0.70, c2, Math.PI / 2) && !OkLab.inSrgbGamutLch(0.70, c2 + 1e-3, Math.PI / 2),
				"out-of-gamut chroma is reduced to the gamut boundary (got " + c2 + ")");
	}

	static void verifyInterpolation() {
		TestSupport.check(OkLab.lerp(Color.RED, Color.CYAN, 0.0).equals(Color.RED), "lerp t=0 is the start colour");
		TestSupport.check(OkLab.lerp(Color.RED, Color.CYAN, 1.0).equals(Color.CYAN), "lerp t=1 is the end colour");
		Color mid = OkLab.lerp(Color.RED, Color.CYAN, 0.5);
		OkLab.Lab a = OkLab.srgbToOkLab(Color.RED), b = OkLab.srgbToOkLab(Color.CYAN), m = OkLab.srgbToOkLab(mid);
		double eL = 0.5 * (a.L() + b.L()), ea = 0.5 * (a.a() + b.a()), eb = 0.5 * (a.b() + b.b());
		TestSupport.check(Math.abs(m.L() - eL) < 0.01 && Math.abs(m.a() - ea) < 0.01 && Math.abs(m.b() - eb) < 0.01,
				"lerp(RED, CYAN, 0.5) is the OKLab midpoint " + eL + "," + ea + "," + eb + " (got " + m + ", " + Integer.toHexString(mid.getRGB() & 0xFFFFFF) + ")");
		// Monotone lightness along a black -> white ramp, with even perceptual steps.
		double prev = -1;
		for (int i = 0; i <= 10; i++) {
			double L = OkLab.srgbToOkLab(OkLab.lerpSrgb(0x000000, 0xFFFFFF, i / 10.0)).L();
			TestSupport.check(L > prev, "black -> white OKLab ramp lightness increases at step " + i);
			TestSupport.check(Math.abs(L - i / 10.0) < 0.01, "black -> white OKLab ramp step " + i + " has L ~= " + (i / 10.0) + " (got " + L + ")");
			prev = L;
		}
		TestSupport.check(OkLab.lerpSrgb(0x123456, 0xABCDEF, -1) == 0x123456 && OkLab.lerpSrgb(0x123456, 0xABCDEF, 2) == 0xABCDEF, "lerpSrgb clamps t to [0, 1]");
		Color alpha = OkLab.lerp(new Color(255, 0, 0, 0), new Color(0, 255, 255, 200), 0.5);
		TestSupport.check(alpha.getAlpha() == 100, "lerp interpolates alpha linearly (got " + alpha.getAlpha() + ")");
	}

	/** Largest uniform chroma wheel: peak (L, C) over L in [0.50, 0.85], channels <= 254, flat lightness, uniform chroma. */
	static void verifyUniformWheelPeak() {
		OkLab.WheelPeak peak = OkLab.peakUniformWheel();
		TestSupport.check(peak.L() > 0.745 && peak.L() < 0.753, "uniform-chroma peak lightness is near 0.749 (got " + peak.L() + ")");
		TestSupport.check(peak.C() > 0.1265 && peak.C() < 0.1275, "uniform-chroma peak chroma is near 0.1273 (got " + peak.C() + ")");
		for (double L = 0.50; L <= 0.85001; L += 0.005) {
			if (Math.abs(L - peak.L()) < 0.006) continue;
			TestSupport.check(OkLab.maxUniformChroma(L) <= peak.C() + 1e-9,
					"no lightness beats the peak uniform chroma (L=" + L + " C=" + OkLab.maxUniformChroma(L) + " vs " + peak.C() + ")");
		}
		double minL = 9, maxL = -9, minC = 9, maxC = -9;
		int maxCh = 0;
		for (int k = 0; k < 3600; k++) {
			double h = 2 * Math.PI * k / 3600;
			int rgb = OkLab.okLchToSrgbGamutSafe(peak.L(), peak.C(), h);
			int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
			int mx = Math.max(r, Math.max(g, b));
			maxCh = Math.max(maxCh, mx);
			TestSupport.check(mx <= 254, "peak uniform wheel hue " + (k / 10.0) + " deg has no channel at 255 (max " + mx + ")");
			OkLab.Lab lab = OkLab.srgbToOkLab(rgb);
			double c = OkLab.okLabToOkLch(lab).C();
			minL = Math.min(minL, lab.L());
			maxL = Math.max(maxL, lab.L());
			minC = Math.min(minC, c);
			maxC = Math.max(maxC, c);
			TestSupport.check(Math.abs(lab.L() - peak.L()) <= 0.01, "peak uniform wheel hue " + (k / 10.0) + " deg keeps L within 0.01 (got " + lab.L() + ")");
			TestSupport.check(Math.abs(c - peak.C()) <= 0.005, "peak uniform wheel hue " + (k / 10.0) + " deg keeps uniform chroma " + peak.C() + " (got " + c + ")");
		}
		TestSupport.check(maxC - minC <= 0.005, "peak uniform wheel chroma spread is small (" + (maxC - minC) + ")");
		TestSupport.check(OkLab.okLchToSrgbGamutSafe(peak.L(), peak.C(), 1.0) == (0xFFFFFF & OkLab.okLchToSrgbGamutSafe(peak.L(), peak.C(), 1.0)), "24-bit result");
		System.out.println("  OkLab uniform wheel peak L=" + peak.L() + " C=" + peak.C() + ": measured L " + minL + " .. " + maxL
				+ ", chroma " + minC + " .. " + maxC + ", max channel " + maxCh);
	}
}
