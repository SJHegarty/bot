import java.lang.reflect.Constructor;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Regression: LieroAudio.renderFrames threw ArrayIndexOutOfBoundsException: Index -32768 during live gameplay.
 *
 * The SMIX channel position is 16.16 fixed point. It was stored in a 32-bit int, so once the source index
 * reached 32,768 (after 65,536 output frames, about 1.49 s) the position 32,768 << 16 == 2^31 overflowed to
 * Integer.MIN_VALUE and {@code posFixed >> 16} became -32768. The end-of-sample check only tested
 * {@code idx >= pcm.length}, so LIERO.SND samples longer than 32,768 bytes (EXP2, EXP5, ALIVE, BEGIN)
 * indexed pcm[-32768].
 */
final class LieroAudioTests {

	private LieroAudioTests() {}

	static URLClassLoader loader;

	static Class<?> cls(String name) throws Exception {
		return Class.forName("project." + name, true, loader);
	}

	static void compileProject(Path proj) throws Exception {
		Path outDir = Files.createTempDirectory("liero13-audio");
		List<String> args = new ArrayList<>(List.of("-Xlint:all", "-d", outDir.toString(), "-cp", System.getProperty("java.class.path")));
		try (Stream<Path> s = Files.walk(proj.resolve("src"))) {
			for (Path p : s.filter(p -> p.toString().endsWith(".java")).sorted().toList()) args.add(p.toString());
		}
		JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
		TestSupport.check(jc != null, "system Java compiler available for Liero 1\u2153 sources");
		java.io.ByteArrayOutputStream err = new java.io.ByteArrayOutputStream();
		int rc = jc.run(null, null, err, args.toArray(new String[0]));
		TestSupport.check(rc == 0, "Liero 1\u2153 sources compile for audio regression: " + err);
		String warnings = err.toString();
		TestSupport.check(!warnings.contains("warning"), "Liero 1\u2153 sources compile with 0 warnings for audio regression: " + warnings);
		loader = new URLClassLoader(new URL[] {outDir.toUri().toURL()}, LieroAudioTests.class.getClassLoader());
	}

	static boolean channelActive(Object audio, int c) throws Exception {
		java.lang.reflect.Field chans = cls("LieroAudio").getDeclaredField("channels");
		chans.setAccessible(true);
		Object ch = java.lang.reflect.Array.get(chans.get(audio), c);
		java.lang.reflect.Field act = ch.getClass().getDeclaredField("active");
		act.setAccessible(true);
		return act.getBoolean(ch);
	}

	/** Builds a LieroSoundBank holding the given raw sample byte arrays (values 0..255). */
	static Object bankOf(int[][] samples) throws Exception {
		Class<?> bankCls = cls("LieroSoundBank");
		Constructor<?> ctor = bankCls.getDeclaredConstructor(byte[].class);
		ctor.setAccessible(true);
		int total = 2 + 16 * samples.length;
		for (int[] s : samples) total += s.length;
		byte[] snd = new byte[total];
		snd[0] = (byte) samples.length;
		int off = 2 + 16 * samples.length;
		for (int i = 0; i < samples.length; i++) {
			int e = 2 + i * 16;
			snd[e] = (byte) ('S');
			putInt(snd, e + 8, off);
			putInt(snd, e + 12, samples[i].length);
			for (int j = 0; j < samples[i].length; j++) snd[off + j] = (byte) samples[i][j];
			off += samples[i].length;
		}
		return ctor.newInstance((Object) snd);
	}

	static void putInt(byte[] b, int o, int v) {
		b[o] = (byte) v;
		b[o + 1] = (byte) (v >> 8);
		b[o + 2] = (byte) (v >> 16);
		b[o + 3] = (byte) (v >> 24);
	}

	static Object newAudio(Object bank) throws Exception {
		return cls("LieroAudio").getConstructor(cls("LieroSoundBank")).newInstance(bank);
	}

	static void playOn(Object audio, int ch, int sound, int id, int loops) throws Exception {
		cls("LieroAudio").getMethod("playOn", int.class, int.class, int.class, int.class).invoke(audio, ch, sound, id, loops);
	}

	static int[] render(Object audio, int frames) throws Exception {
		byte[] buf = new byte[frames * 4];
		try {
			cls("LieroAudio").getMethod("renderFrames", byte[].class, int.class).invoke(audio, buf, frames);
		} catch (java.lang.reflect.InvocationTargetException ex) {
			throw new AssertionError("renderFrames threw " + ex.getCause(), ex.getCause());
		}
		int[] out = new int[frames];
		for (int f = 0; f < frames; f++) {
			int o = f * 4;
			int l = (short) ((buf[o] & 0xFF) | ((buf[o + 1] & 0xFF) << 8));
			int r = (short) ((buf[o + 2] & 0xFF) | ((buf[o + 3] & 0xFF) << 8));
			TestSupport.check(l == r, "stereo frame " + f + " has identical left/right samples");
			out[f] = l;
		}
		return out;
	}

	/** Reference mixer mirroring SMIX: signed 8-bit interpretation of the stored byte, *96, clipped to 16-bit. */
	static int expectedSample(int[][] chSamples, long[] pos, boolean[] active, int[] loops) {
		int mix = 0;
		for (int c = 0; c < chSamples.length; c++) {
			if (!active[c]) continue;
			int[] pcm = chSamples[c];
			long idxL = pos[c] >> 16;
			if (idxL >= pcm.length) {
				if (loops[c] == -1 || loops[c] > 0) {
					if (loops[c] > 0) loops[c]--;
					pos[c] = 0;
					idxL = 0;
				} else {
					active[c] = false;
					continue;
				}
			}
			int idx = (int) idxL;
			int s0 = (byte) pcm[idx];
			int s1 = idx + 1 < pcm.length ? (byte) pcm[idx + 1] : s0;
			int frac = (int) (pos[c] & 0xFFFF);
			mix += (s0 + (((s1 - s0) * frac) >> 16)) * 96;
			pos[c] += 32768;
		}
		if (mix > 32767) mix = 32767;
		else if (mix < -32768) mix = -32768;
		return mix;
	}

	static void verifyAgainstReference(String label, int[][] bankSamples, int[][] chan, int totalFrames) throws Exception {
		Object audio = newAudio(bankOf(bankSamples));
		int n = chan.length;
		int[][] chSamples = new int[n][];
		long[] pos = new long[n];
		boolean[] active = new boolean[n];
		int[] loops = new int[n];
		for (int c = 0; c < n; c++) {
			playOn(audio, c, chan[c][0], chan[c][1], chan[c][2]);
			chSamples[c] = bankSamples[chan[c][0]];
			loops[c] = chan[c][2];
			active[c] = true;
		}
		int done = 0;
		boolean sawClipHigh = false, sawClipLow = false;
		while (done < totalFrames) {
			int frames = Math.min(1000, totalFrames - done);
			int[] got = render(audio, frames);
			for (int f = 0; f < frames; f++) {
				int exp = expectedSample(chSamples, pos, active, loops);
				if (got[f] != exp) {
					throw new AssertionError(label + ": frame " + (done + f) + " expected " + exp + " but got " + got[f]);
				}
				if (exp == 32767) sawClipHigh = true;
				if (exp == -32768) sawClipLow = true;
			}
			done += frames;
		}
		System.out.println("  " + label + ": " + totalFrames + " frames match reference (clipHigh=" + sawClipHigh + ", clipLow=" + sawClipLow + ")");
	}

	static int[] constant(int len, int value) {
		int[] s = new int[len];
		java.util.Arrays.fill(s, value);
		return s;
	}

	static int[] wave(int len, int seed) {
		int[] s = new int[len];
		for (int i = 0; i < len; i++) s[i] = (i * 37 + seed * 11 + (i >> 3)) & 0xFF;
		return s;
	}

	static void verifyAudioMixerSurvivesExtremeLevels(Path workspaceRoot) throws Exception {
		Path proj = workspaceRoot.resolve("projects/liero-1-third");
		compileProject(proj);

		// 1. Every real LIERO.SND sample, played alone past the 32,768-sample boundary and to its end.
		Object realBank = cls("LieroSoundBank").getMethod("load", Path.class).invoke(null, proj.resolve("assets/LIERO.SND"));
		byte[][] real = (byte[][]) realBank.getClass().getField("samples").get(realBank);
		int longSamples = 0;
		for (int s = 0; s < real.length; s++) {
			Object audio = newAudio(realBank);
			playOn(audio, 0, s, s, 0);
			int frames = real[s].length * 2 + 64;
			int done = 0;
			boolean activePastBoundary = false;
			while (done < frames) {
				int n = Math.min(512, frames - done);
				int[] out;
				try {
					out = render(audio, n);
				} catch (AssertionError e) {
					throw new AssertionError("LIERO.SND sample " + s + " (length " + real[s].length + ") failed at output frame " + done + ": " + e.getMessage(), e);
				}
				// Output frame 65,538 sits just past source index 32,768; the channel must still be playing there
				// (BEGIN's tail is silent, so checking for non-zero output would not prove it).
				if (done <= 65538 && done + n > 65538 && real[s].length > 32769) activePastBoundary = channelActive(audio, 0);
				done += n;
			}
			if (real[s].length > 32768) {
				longSamples++;
				TestSupport.check(activePastBoundary, "LIERO.SND sample " + s + " (length " + real[s].length + ") keeps playing past source index 32,768");
			}
		}
		TestSupport.check(longSamples >= 4, "LIERO.SND has samples longer than 32,768 bytes that exercise the overflow (" + longSamples + ")");
		System.out.println("  all " + real.length + " LIERO.SND samples render to completion, including " + longSamples + " longer than 32,768 bytes");

		// 2. All 8 channels active at extreme PCM amplitudes (0x00, 0x7F, 0x80, 0xFF), long samples, mixed and clipped.
		int[][] extremes = {
			constant(40000, 0x7F), // max positive signed
			constant(41000, 0x80), // max negative signed
			constant(42000, 0xFF), // -1 signed
			constant(43000, 0x00), // 0
			wave(45000, 1),
			wave(46000, 2),
			wave(47000, 3),
			wave(48000, 4),
		};
		int[][] allMax = {
			constant(40000, 0x7F), constant(40000, 0x7F), constant(40000, 0x7F), constant(40000, 0x7F),
			constant(40000, 0x7F), constant(40000, 0x7F), constant(40000, 0x7F), constant(40000, 0x7F),
		};
		int[][] allMin = {
			constant(40000, 0x80), constant(40000, 0x80), constant(40000, 0x80), constant(40000, 0x80),
			constant(40000, 0x80), constant(40000, 0x80), constant(40000, 0x80), constant(40000, 0x80),
		};
		int[][] eight = {{0, 0, 0}, {1, 1, 0}, {2, 2, 0}, {3, 3, 0}, {4, 4, 0}, {5, 5, 0}, {6, 6, 0}, {7, 7, 0}};
		verifyAgainstReference("8 channels mixed extremes", extremes, eight, 48000 * 2 + 100);
		verifyAgainstReference("8 channels max positive (clips high)", allMax, eight, 40000 * 2 + 100);
		verifyAgainstReference("8 channels max negative (clips low)", allMin, eight, 40000 * 2 + 100);

		// 3. Looping: infinite loops and finite loop counts on long samples, crossing the boundary repeatedly.
		int[][] loopBank = {wave(33000, 5), constant(60000, 0x80), wave(2000, 6), constant(70000, 0x7F)};
		int[][] loopChans = {{0, 0, -1}, {1, 1, -1}, {2, 2, 3}, {3, 3, 1}, {0, 4, 2}, {1, 5, -1}, {3, 6, -1}, {2, 7, 0}};
		verifyAgainstReference("looping channels (-1 infinite, finite counts)", loopBank, loopChans, 33000 * 2 * 3 + 500);

		// 4. Boundary lengths around 32,768 and odd buffer sizes.
		int[][] edgeBank = {wave(32767, 7), wave(32768, 8), wave(32769, 9), wave(65536, 10)};
		Object edgeAudio = newAudio(bankOf(edgeBank));
		for (int c = 0; c < 4; c++) playOn(edgeAudio, c, c, c, c == 3 ? -1 : 0);
		int[] sizes = {1, 3, 511, 512, 4096, 65537};
		int rendered = 0;
		for (int rep = 0; rep < 3; rep++) {
			for (int n : sizes) {
				try {
					render(edgeAudio, n);
				} catch (AssertionError e) {
					throw new AssertionError("boundary-length samples failed after " + rendered + " frames: " + e.getMessage(), e);
				}
				rendered += n;
			}
		}
		TestSupport.check(rendered > 65536 * 2, "boundary-length samples rendered past the overflow point (" + rendered + " frames)");
		System.out.println("  boundary lengths 32,767/32,768/32,769/65,536 render " + rendered + " frames with odd buffer sizes");
	}
}
