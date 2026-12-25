package project;

import java.util.Random;

/**
 * Expressive acoustic-inspired voices for song arrangements.
 *
 * <ul>
 *   <li>{@link Harp}: Karplus-Strong plucked string with a softened pluck, fractional-delay tuning,
 *       gentle loop damping and a pick-position comb that removes the metallic edge.</li>
 *   <li>{@link Ocarina}: breathy woodwind, fundamental plus soft 2nd/3rd harmonics, quiet filtered
 *       breath noise, delayed vibrato with slow onset, smooth raised-cosine attack and release.</li>
 *   <li>{@link Strings}: bowed ensemble of mildly detuned, low-passed sawtooths with slow swell.</li>
 *   <li>{@link BoleroSnare}: warm orchestral snare, band-limited noise plus short shell resonance.</li>
 *   <li>{@link Timpani}: deep membrane drum with a soft pitch drop.</li>
 *   <li>{@link RoomReverb}: Freeverb-style 8 damped combs + 4 all-passes per channel.</li>
 * </ul>
 * Every voice starts and ends at zero amplitude, so nothing clicks.
 */
final class AcousticVoices {
	static final int SR = SynthAudio.SAMPLE_RATE;

	private AcousticVoices() {}

	static double panL(double p) { return Math.cos((Math.max(-1, Math.min(1, p)) + 1) * Math.PI / 4); }
	static double panR(double p) { return Math.sin((Math.max(-1, Math.min(1, p)) + 1) * Math.PI / 4); }

	// ------------------------------------------------------------------ harp
	static final class Harp {
		private final double[] buf = new double[2048];
		private int len = 100;
		private int idx = 0;
		private double fracDelay = 0.5;
		private double prevRead = 0;
		private double prevDelayed = 0;
		private double dampMix = 0.5;
		private double feedback = 0.996;
		private double outLp = 0;
		private double outCoef = 0.5;
		boolean active = false;
		private double gain = 0;
		private double level = 0;
		private double pl = 0.7, pr = 0.7;
		private double age = 0;
		private double muteMul = 1.0;
		private boolean muting = false;
		double l = 0, r = 0;

		void pluck(double freq, double vel, double pan, Random rng) {
			double period = SR / freq;
			// The loop filter and the linear interpolation each add about half a sample of delay.
			double dampMixLocal = Math.max(0.5, Math.min(0.85, 0.5 + freq / 4000.0));
			double total = period - (1.0 - dampMixLocal);
			len = (int) Math.floor(total - 0.1);
			fracDelay = total - len;
			if (fracDelay < 0.1) { len--; fracDelay += 1.0; }
			len = Math.max(4, Math.min(buf.length - 2, len));
			// Soft excitation: white noise through a one-pole low-pass, then remove the mean.
			double bright = Math.min(0.55, 0.18 + freq / 6000.0);
			double lp = 0;
			double mean = 0;
			for (int i = 0; i < len; i++) {
				double w = rng.nextDouble() * 2 - 1;
				lp += bright * (w - lp);
				buf[i] = lp;
				mean += lp;
			}
			mean /= len;
			for (int i = 0; i < len; i++) buf[i] -= mean;
			// Pick-position comb: subtract a delayed copy (about 1/5 of the period) to soften the attack.
			int comb = Math.max(1, len / 5);
			for (int i = len - 1; i >= comb; i--) buf[i] -= 0.6 * buf[i - comb];
			double peak = 1e-9;
			for (int i = 0; i < len; i++) peak = Math.max(peak, Math.abs(buf[i]));
			for (int i = 0; i < len; i++) buf[i] /= peak;
			idx = 0;
			prevRead = 0;
			prevDelayed = 0;
			outLp = 0;
			// Two-point damping average: its delay is exactly (1 - dampMix) samples, which the
			// delay-length computation below compensates, so the string stays in tune.
			// Higher strings lose their highs faster, as on a real harp.
			dampMix = Math.max(0.5, Math.min(0.85, 0.5 + freq / 4000.0));
			double t60 = Math.max(1.1, Math.min(3.2, 3.4 - freq / 500.0));
			feedback = Math.pow(10.0, -3.0 * period / (t60 * SR));
			double outHz = Math.min(9000.0, Math.max(3500.0, freq * 9.0));
			outCoef = 1.0 - Math.exp(-2.0 * Math.PI * outHz / SR);
			gain = vel;
			level = 0;
			age = 0;
			muting = false;
			muteMul = 1.0;
			pl = panL(pan);
			pr = panR(pan);
			active = true;
		}

		void mute(double tau) {
			muting = true;
			muteMul = Math.exp(-1.0 / (tau * SR));
		}

		void tick() {
			if (!active) { l = r = 0; return; }
			double cur = buf[idx];
			// Fractional delay via linear interpolation between this sample and the previous one.
			double delayed = cur * (1.0 - fracDelay) + prevRead * fracDelay;
			prevRead = cur;
			double avg = dampMix * delayed + (1.0 - dampMix) * prevDelayed;
			prevDelayed = delayed;
			buf[idx] = avg * feedback;
			idx = (idx + 1) % len;
			outLp += outCoef * (cur - outLp);
			age += 1.0 / SR;
			// 3 ms raised-cosine fade-in keeps the pluck onset smooth.
			if (level < 1.0) level = Math.min(1.0, level + 1.0 / (0.003 * SR));
			if (muting) {
				gain *= muteMul;
				if (gain < 0.0005) { active = false; l = r = 0; return; }
			}
			if (age > 6.0) { active = false; l = r = 0; return; }
			double y = outLp * gain * SynthAudio.attackCurve(level) * 1.55;
			l = y * pl;
			r = y * pr;
		}
	}

	// ------------------------------------------------------------------ ocarina / flute
	static final class Ocarina {
		boolean active = false;
		private double ph = 0;
		private double freq = 440, targetFreq = 440;
		private double vel = 0;
		private double t = 0;
		private double env = 0;
		private boolean releasing = false;
		private double relMul = 1.0;
		private double vibPhase = 0;
		private double breathLp1 = 0, breathLp2 = 0, breathHp = 0, breathPrev = 0;
		private double pl = 0.7, pr = 0.7;
		private double attack = 0.060;
		private double startEnv = 0;
		double l = 0, r = 0;

		/** Starts a note. If the voice is still sounding, it glides legato from the previous pitch. */
		void note(double f, double v, double pan, boolean legato) {
			if (legato && active && env > 0.05 && !releasing) {
				targetFreq = f;
				vel = v;
				t = 0.25; // keep vibrato going through legato phrases
			} else {
				if (!active) freq = f;
				targetFreq = f;
				vel = v;
				t = 0;
				releasing = false;
				startEnv = env;
				attack = startEnv > 0.05 ? 0.030 : 0.060;
			}
			releasing = false;
			active = true;
			pl = panL(pan);
			pr = panR(pan);
		}

		void release(double tau) {
			if (!active) return;
			releasing = true;
			relMul = Math.exp(-1.0 / (tau * SR));
		}

		void tick(Random rng) {
			if (!active) { l = r = 0; return; }
			t += 1.0 / SR;
			freq += (targetFreq - freq) * (1.0 - Math.exp(-1.0 / (0.018 * SR)));
			if (releasing) {
				env *= relMul;
				if (env < 0.0004) {
					active = false;
					env = 0;
					l = r = 0;
					return;
				}
			} else {
				double a = SynthAudio.attackCurve(Math.min(1.0, t / attack));
				env = startEnv + (1.0 - startEnv) * a;
			}
			// Delayed vibrato: fades in between 0.22 s and 0.55 s, ~5.2 Hz, up to ~22 cents.
			double vibDepth = SynthAudio.attackCurve((t - 0.22) / 0.33);
			vibPhase += 5.2 / SR;
			if (vibPhase >= 1) vibPhase -= 1;
			double vib = Math.sin(2 * Math.PI * vibPhase) * 0.0127 * vibDepth;
			double drift = Math.sin(2 * Math.PI * 0.7 * t) * 0.0015;
			ph += freq * (1.0 + vib + drift) / SR;
			if (ph >= 1) ph -= 1;
			double w = 2 * Math.PI * ph;
			double tone = Math.sin(w) + 0.16 * Math.sin(2 * w + 0.4) + 0.045 * Math.sin(3 * w);
			// Breath: white noise band-limited to roughly 1-3.5 kHz.
			double white = rng.nextDouble() * 2 - 1;
			double aLp = 1.0 - Math.exp(-2.0 * Math.PI * 3200.0 / SR);
			breathLp1 += aLp * (white - breathLp1);
			breathLp2 += aLp * (breathLp1 - breathLp2);
			double rc = 1.0 / (2.0 * Math.PI * 1000.0);
			double dt = 1.0 / SR;
			double alpha = rc / (rc + dt);
			breathHp = alpha * (breathHp + breathLp2 - breathPrev);
			breathPrev = breathLp2;
			double breath = breathHp * 0.05 * (0.8 + 0.2 * vibDepth);
			double chiff = 1.0 + 1.5 * Math.exp(-t / 0.05) * (startEnv > 0.05 ? 0.2 : 1.0);
			double y = (tone + breath * chiff) * env * vel * 0.26;
			l = y * pl;
			r = y * pr;
		}
	}

	// ------------------------------------------------------------------ bowed strings
	static final class Strings {
		boolean active = false;
		private final double[] ph = new double[3];
		private final double[] ratio = {0.9962, 1.0, 1.0041};
		private double freq = 220;
		private double vel = 0;
		private double t = 0;
		private double env = 0;
		private boolean releasing = false;
		private double relMul = 1.0;
		private double attack = 0.55;
		private double startEnv = 0;
		private double lpL1 = 0, lpL2 = 0, lpR1 = 0, lpR2 = 0;
		private double bowPhase = 0;
		double l = 0, r = 0;

		void note(double f, double v, double attackSec) {
			freq = f;
			vel = v;
			t = 0;
			releasing = false;
			startEnv = env;
			attack = Math.max(0.05, attackSec);
			active = true;
		}

		void release(double tau) {
			if (!active) return;
			releasing = true;
			relMul = Math.exp(-1.0 / (tau * SR));
		}

		private static double saw(double p) {
			// Band-limited-ish soft saw: first 6 harmonics with 1/n rolloff, gentle on the ear.
			double s = 0;
			for (int n = 1; n <= 6; n++) s += Math.sin(2 * Math.PI * n * p) / n;
			return s * 0.55;
		}

		void tick() {
			if (!active) { l = r = 0; return; }
			t += 1.0 / SR;
			if (releasing) {
				env *= relMul;
				if (env < 0.0004) {
					active = false;
					env = 0;
					l = r = 0;
					return;
				}
			} else {
				double a = SynthAudio.attackCurve(Math.min(1.0, t / attack));
				env = startEnv + (1.0 - startEnv) * a;
			}
			bowPhase += 4.3 / SR;
			if (bowPhase >= 1) bowPhase -= 1;
			double bow = 1.0 + 0.05 * Math.sin(2 * Math.PI * bowPhase);
			double sl = 0, sr = 0;
			for (int i = 0; i < 3; i++) {
				ph[i] += freq * ratio[i] / SR;
				if (ph[i] >= 1) ph[i] -= 1;
				double v = saw(ph[i]);
				if (i == 0) { sl += v; sr += v * 0.35; }
				else if (i == 1) { sl += v * 0.7; sr += v * 0.7; }
				else { sl += v * 0.35; sr += v; }
			}
			double fc = 900.0 + 900.0 * env;
			double a = 1.0 - Math.exp(-2.0 * Math.PI * fc / SR);
			lpL1 += a * (sl - lpL1);
			lpL2 += a * (lpL1 - lpL2);
			lpR1 += a * (sr - lpR1);
			lpR2 += a * (lpR1 - lpR2);
			double g = env * vel * bow * 0.16;
			l = lpL2 * g;
			r = lpR2 * g;
		}
	}

	// ------------------------------------------------------------------ bolero snare
	static final class BoleroSnare {
		private boolean active = false;
		private double t = 0;
		private double vel = 0;
		private double lp1 = 0, lp2 = 0, hp = 0, hpPrev = 0;
		private double ph1 = 0, ph2 = 0;
		private double pink0 = 0, pink1 = 0, pink2 = 0;

		void hit(double v) {
			active = true;
			t = 0;
			vel = v;
		}

		double tick(Random rng) {
			if (!active) return 0;
			t += 1.0 / SR;
			if (t > 0.45) { active = false; return 0; }
			double white = rng.nextDouble() * 2 - 1;
			pink0 = 0.99765 * pink0 + white * 0.0990460;
			pink1 = 0.96300 * pink1 + white * 0.2965164;
			pink2 = 0.57000 * pink2 + white * 1.0526913;
			double pink = (pink0 + pink1 + pink2 + white * 0.1848) * 0.25;
			// Band-limit the snares: high-pass ~650 Hz, low-pass ~3.8 kHz (warm, not hissy).
			double rc = 1.0 / (2.0 * Math.PI * 650.0);
			double dt = 1.0 / SR;
			double alpha = rc / (rc + dt);
			hp = alpha * (hp + pink - hpPrev);
			hpPrev = pink;
			double aLp = 1.0 - Math.exp(-2.0 * Math.PI * 3800.0 / SR);
			lp1 += aLp * (hp - lp1);
			lp2 += aLp * (lp1 - lp2);
			double snares = lp2 * Math.exp(-t / 0.075) * 2.2;
			// Shell resonance
			ph1 += 186.0 / SR;
			if (ph1 >= 1) ph1 -= 1;
			ph2 += 331.0 / SR;
			if (ph2 >= 1) ph2 -= 1;
			double body = (Math.sin(2 * Math.PI * ph1) * 0.55 + Math.sin(2 * Math.PI * ph2) * 0.25) * Math.exp(-t / 0.045);
			double atk = SynthAudio.attackCurve(t / 0.0025);
			return (snares + body) * atk * vel * 0.50;
		}
	}

	// ------------------------------------------------------------------ timpani
	static final class Timpani {
		private boolean active = false;
		private double t = 0;
		private double vel = 0;
		private double freq = 73;
		private double ph = 0, ph2 = 0;
		private double noiseLp = 0;

		void hit(double f, double v) {
			active = true;
			t = 0;
			vel = v;
			freq = f;
		}

		double tick(Random rng) {
			if (!active) return 0;
			t += 1.0 / SR;
			if (t > 2.2) { active = false; return 0; }
			double f = freq * (1.0 + 0.06 * Math.exp(-t / 0.05));
			ph += f / SR;
			if (ph >= 1) ph -= 1;
			ph2 += f * 1.5 / SR;
			if (ph2 >= 1) ph2 -= 1;
			double w = 2 * Math.PI * ph;
			double tone = Math.sin(w) + 0.28 * Math.sin(2 * w) * Math.exp(-t / 0.25) + 0.12 * Math.sin(2 * Math.PI * ph2) * Math.exp(-t / 0.15);
			double white = rng.nextDouble() * 2 - 1;
			noiseLp += 0.08 * (white - noiseLp);
			double mallet = noiseLp * Math.exp(-t / 0.012) * 0.8;
			double atk = SynthAudio.attackCurve(t / 0.006);
			double amp = Math.exp(-t / 0.55);
			return (tone + mallet) * atk * amp * vel * 0.40;
		}
	}

	// ------------------------------------------------------------------ room reverb (Freeverb style)
	static final class Comb {
		private final double[] buf;
		private int idx = 0;
		private double store = 0;
		private final double damp;
		private final double feedback;
		Comb(int size, double damp, double feedback) {
			buf = new double[size];
			this.damp = damp;
			this.feedback = feedback;
		}
		double process(double in) {
			double out = buf[idx];
			store = out * (1.0 - damp) + store * damp;
			buf[idx] = in + store * feedback;
			idx = (idx + 1) % buf.length;
			return out;
		}
	}

	static final class Allpass {
		private final double[] buf;
		private int idx = 0;
		Allpass(int size) { buf = new double[size]; }
		double process(double in) {
			double bufout = buf[idx];
			double out = -in + bufout;
			buf[idx] = in + bufout * 0.5;
			idx = (idx + 1) % buf.length;
			return out;
		}
	}

	static final class RoomReverb {
		private static final int[] COMBS = {1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617};
		private static final int[] ALLPASS = {556, 441, 341, 225};
		private static final int SPREAD = 23;
		private final Comb[] cl = new Comb[8];
		private final Comb[] cr = new Comb[8];
		private final Allpass[] al = new Allpass[4];
		private final Allpass[] ar = new Allpass[4];
		double wetL = 0, wetR = 0;

		RoomReverb(double roomSize, double damp) {
			double fb = 0.70 + 0.28 * roomSize;
			for (int i = 0; i < 8; i++) {
				cl[i] = new Comb(COMBS[i], damp, fb);
				cr[i] = new Comb(COMBS[i] + SPREAD, damp, fb);
			}
			for (int i = 0; i < 4; i++) {
				al[i] = new Allpass(ALLPASS[i]);
				ar[i] = new Allpass(ALLPASS[i] + SPREAD);
			}
		}

		void process(double inL, double inR) {
			double input = (inL + inR) * 0.5 * 0.35;
			double l = 0, r = 0;
			for (int i = 0; i < 8; i++) {
				l += cl[i].process(input);
				r += cr[i].process(input);
			}
			for (int i = 0; i < 4; i++) {
				l = al[i].process(l);
				r = ar[i].process(r);
			}
			wetL = l * 0.5;
			wetR = r * 0.5;
		}
	}
}
