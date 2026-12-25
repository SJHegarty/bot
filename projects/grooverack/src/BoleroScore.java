package project;

import java.util.ArrayList;
import java.util.List;

import static project.SongArrangement.*;

/**
 * "Bolero of Fire" (The Legend of Zelda: Ocarina of Time) arranged for CompactRack.
 *
 * D minor, 3/4 bolero meter, 112 BPM. Twelve bars in five sections:
 * <ol>
 *   <li>INTRO (bars 1-2): bolero snare and the harp stating F4 D4 F4 D4 A4 F4 A4 F4.</li>
 *   <li>ANSWER (bars 3-4): the ocarina answers the phrase an octave higher.</li>
 *   <li>THEME (bars 5-6): G4 E4 G4 E4 Bb4 G4 Bb4 G4, harp and ocarina together, strings enter.</li>
 *   <li>ASCENT (bars 7-10): the rising sequence A F A F / D5 A4 D5 A4 / F5 D5 ... up to A5,
 *       answered by strings and harp.</li>
 *   <li>CADENCE (bars 11-12): descent to D4 and the rising D major arpeggio over a held D major chord.</li>
 * </ol>
 * The accompaniment follows the bolero: pizzicato-like harp/bass chords on beat 1 and beat 3 of each bar,
 * timpani on the downbeats, and the snare ostinato (quarter, quarter + two triplets, quarter | quarter,
 * quarter + two triplets, quarter, quarter).
 */
final class BoleroScore {
	private BoleroScore() {}

	static final double BPM = 112.0;
	static final int BARS = 12;
	static final double LENGTH = BARS * 3.0;

	// Melody: {beat, midi, duration in beats}. Transcribed from the in-game arrangement.
	private static final double[][] MELODY_A = {
			{0.0, 65, 0.5}, {0.5, 62, 0.5}, {1.0, 65, 0.5}, {1.5, 62, 0.5},
			{2.0, 69, 0.5}, {2.5, 65, 0.5}, {3.0, 69, 0.5}, {3.5, 65, 2.5}};
	private static final double[][] MELODY_A_ANSWER = {
			{6.0, 77, 0.5}, {6.5, 74, 0.5}, {7.0, 77, 0.5}, {7.5, 74, 0.5},
			{8.0, 81, 0.5}, {8.5, 77, 0.5}, {9.0, 81, 0.5}, {9.5, 77, 2.0}};
	private static final double[][] MELODY_B = {
			{12.0, 67, 0.5}, {12.5, 64, 0.5}, {13.0, 67, 0.5}, {13.5, 64, 0.5},
			{14.0, 70, 0.5}, {14.5, 67, 0.5}, {15.0, 70, 0.5}, {15.5, 67, 2.5}};
	private static final double[][] MELODY_C = {
			{18.0, 69, 0.5}, {18.5, 65, 0.5}, {19.0, 69, 0.5}, {19.5, 65, 0.5},
			{20.0, 74, 0.5}, {20.5, 69, 0.5}, {21.0, 74, 0.5}, {21.5, 69, 0.5},
			{22.0, 77, 0.5}, {22.5, 74, 0.5}, {23.0, 77, 0.5}, {23.5, 74, 0.5},
			{24.0, 81, 0.5}, {24.5, 76, 0.5}, {25.0, 81, 0.5}, {25.5, 76, 0.5},
			{26.0, 79, 0.5}, {26.5, 73, 0.5}, {27.0, 79, 0.5}, {27.5, 73, 0.5},
			{28.0, 77, 0.5}, {28.5, 69, 0.5}, {29.0, 65, 0.5}, {29.5, 64, 0.5},
			{30.0, 62, 1.0}};
	private static final double[][] ARPEGGIO = {
			{30.25, 57, 0.25}, {30.5, 62, 0.25}, {30.75, 66, 0.25}, {31.0, 69, 0.25},
			{31.25, 74, 0.25}, {31.5, 81, 0.25}, {31.75, 86, 0.25}, {32.0, 90, 0.25},
			{32.25, 93, 0.25}, {32.5, 98, 1.5}};

	// Harmony per two-beat span: {bass midi, chord tones...} starting at beats 0, 2, 4 ...
	private static final int[][] HARMONY = {
			{38, 50, 57, 62}, // Dm
			{45, 57, 62, 69}, // Dm
			{45, 57, 60, 65}, // F
			{38, 50, 57, 62},
			{45, 57, 62, 69},
			{45, 57, 60, 65},
			{40, 55, 58, 63}, // Eb? -> G minor colour: Eb2 G3 Bb3 Eb4 (written as MIDI)
			{51, 58, 63, 67},
			{46, 58, 63, 67},
			{38, 50, 57, 62},
			{45, 57, 62, 69},
			{45, 57, 60, 65},
			{40, 55, 58, 63},
			{51, 58, 63, 67},
			{46, 57, 61, 64}, // A7 colour before the cadence
			{38, 50, 57, 62}, // D (major third arrives with the arpeggio)
			{38, 50, 57, 66},
			{38, 50, 57, 66}};

	private static final String[] BAR_CHORDS = {
			"Dm", "Dm", "Dm", "Dm", "Gm", "Gm", "Dm", "Dm", "A7", "A7", "D", "D"};

	static SongArrangement.Song build() {
		Writer w = new Writer();
		melody(w);
		accompaniment(w);
		percussion(w);
		Section[] sections = {
				new Section("INTRO", 0.0),
				new Section("ANSWER", 6.0),
				new Section("THEME", 12.0),
				new Section("ASCENT", 18.0),
				new Section("CADENCE", 30.0)};
		return new Song("Bolero of Fire", BPM, 3, LENGTH, sections, w.events, BAR_CHORDS);
	}

	private static void melody(Writer w) {
		// Intro: harp states the motif.
		for (double[] n : MELODY_A) w.add(n[0], n[2], V_HARP, (int) n[1], 0.82, 1.6, -0.25);
		// Answer: ocarina, an octave up.
		for (double[] n : MELODY_A_ANSWER) w.add(n[0], n[2], V_LEAD, (int) n[1], 0.78, 0.92, 0.12);
		// Theme: ocarina lead with harp doubling an octave below.
		for (double[] n : MELODY_B) {
			w.add(n[0], n[2], V_LEAD, (int) n[1] + 12, 0.80, 0.92, 0.12);
			w.add(n[0], n[2], V_HARP, (int) n[1], 0.62, 1.6, -0.25);
		}
		// Ascent and cadence: ocarina lead, harp doubling an octave below, strings an octave below that.
		for (double[] n : MELODY_C) {
			w.add(n[0], n[2], V_LEAD, (int) n[1], 0.84, 0.92, 0.12);
			w.add(n[0], n[2], V_HARP, (int) n[1] - 12, 0.55, 1.5, -0.3);
			if (n[0] >= 22.0) w.add(n[0], n[2], V_STRINGS, (int) n[1] - 12, 0.55, 0.95, 0.3);
		}
		// Rising D major arpeggio on the harp, with the ocarina holding the final D.
		for (int i = 0; i < ARPEGGIO.length; i++) {
			double[] n = ARPEGGIO[i];
			w.add(n[0], n[2], V_HARP, (int) n[1], 0.55 + 0.03 * i, i == ARPEGGIO.length - 1 ? 3.0 : 2.2, -0.4 + 0.08 * i);
		}
		w.add(31.0, 4.0, V_LEAD, 74, 0.62, 0.9, 0.12);
	}

	private static void accompaniment(Writer w) {
		for (int k = 0; k < HARMONY.length; k++) {
			double beat = k * 2.0;
			int[] h = HARMONY[k];
			boolean intro = beat < 6.0;
			// Bass pulse (soft, deep) on the chord changes.
			w.add(beat, 1.8, V_BASS, h[0], intro ? 0.55 : 0.62, 0.9, 0.0);
			// Harp chord tones: a gentle rolled ostinato, kept out of the way of the melody in the intro.
			double hv = intro ? 0.30 : 0.40;
			for (int i = 1; i < h.length; i++) {
				w.add(beat + (i - 1) * 0.5, 0.5, V_HARP, h[i] - 12, hv, 2.4, 0.35);
			}
		}
		// String pad swells: one chord per two bars, slow attack.
		double[][] pads = {
				{0.0, 6.0, 50, 57, 62},
				{6.0, 6.0, 50, 57, 62},
				{12.0, 6.0, 55, 58, 62},
				{18.0, 6.0, 50, 57, 62},
				{24.0, 6.0, 49, 57, 64},
				{30.0, 6.0, 50, 57, 66}};
		for (double[] p : pads) {
			for (int i = 2; i < p.length; i++) {
				w.add(p[0], p[1], V_STRINGS, (int) p[i], p[0] < 6 ? 0.30 : 0.42, 0.96, -0.35 + 0.35 * (i - 2));
			}
		}
	}

	private static void percussion(Writer w) {
		// Bolero snare ostinato over two bars (6 beats).
		double[][] pattern = {
				{0.0, 0.95}, {1.0, 0.72}, {1.0 + 1.0 / 3.0, 0.50}, {1.0 + 2.0 / 3.0, 0.56},
				{2.0, 0.86}, {3.0, 0.74}, {3.0 + 1.0 / 3.0, 0.50}, {3.0 + 2.0 / 3.0, 0.56},
				{4.0, 0.84}, {5.0, 0.70}};
		for (double base = 0; base < LENGTH - 0.5; base += 6.0) {
			for (double[] p : pattern) {
				double beat = base + p[0];
				if (beat >= LENGTH - 3.0 && p[1] < 0.7) continue; // thin out the rolls in the final bar
				double grow = 0.85 + 0.15 * Math.min(1.0, beat / 18.0);
				w.add(beat, 0.25, V_SNARE, 38, p[1] * grow, 1.0, 0.05);
			}
		}
		// Timpani: deep downbeat of every bar, plus the cadence.
		for (int bar = 0; bar < BARS; bar++) {
			int bass = HARMONY[Math.min(HARMONY.length - 1, bar * 3 / 2)][0];
			int timp = bass <= 40 ? 38 : 45;
			if (bar >= 10) timp = 38;
			w.add(bar * 3.0, 1.0, V_TIMPANI, timp, bar % 2 == 0 ? 0.72 : 0.58, 1.0, 0.0);
		}
		w.add(30.0, 2.0, V_TIMPANI, 38, 0.85, 1.0, 0.0);
	}

	static List<String> sectionNames() {
		List<String> names = new ArrayList<>();
		for (Section s : build().sections) names.add(s.name());
		return names;
	}
}
