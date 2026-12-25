package project;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Multi-bar / multi-section song arrangements for CompactRack.
 *
 * Unlike the 16-step groove grid (one looping bar of on/off cells), a {@link Song} is a timeline of
 * note events placed on a beat axis. Positions and durations are measured in quarter-note beats and may
 * be fractional, so triplet subdivisions (1/3 beat), eighths (1/2) and sixteenths (1/4) all sit on the
 * same timeline; a 3/4 bolero bar is simply three beats. Every event carries its own velocity and
 * gate (sounding length as a fraction of the written duration), and names the voice that plays it.
 */
public final class SongArrangement {
	private SongArrangement() {}

	// Voices an arrangement can address.
	public static final int V_HARP = 0;
	public static final int V_LEAD = 1;
	public static final int V_STRINGS = 2;
	public static final int V_SNARE = 3;
	public static final int V_TIMPANI = 4;
	public static final int V_BASS = 5;
	public static final int VOICES = 6;
	public static final String[] VOICE_NAMES = {"HARP", "OCARINA", "STRINGS", "SNARE", "TIMPANI", "BASS"};

	/** One note (or drum hit) on the song timeline. */
	public static final class Event {
		public final double beat;
		public final double dur;
		public final int voice;
		public final int midi;
		public final double vel;
		public final double gate;
		public final double pan;

		public Event(double beat, double dur, int voice, int midi, double vel, double gate, double pan) {
			this.beat = beat;
			this.dur = dur;
			this.voice = voice;
			this.midi = midi;
			this.vel = vel;
			this.gate = gate;
			this.pan = pan;
		}

		/** Sounding length in beats (written duration times gate). */
		public double soundingBeats() { return dur * gate; }
	}

	/** A named span of the arrangement, e.g. "INTRO" or "THEME". */
	public record Section(String name, double startBeat) {}

	/** A complete arrangement: tempo, meter, length, sections and a time-sorted event list. */
	public static final class Song {
		public final String name;
		public final double bpm;
		public final int beatsPerBar;
		public final double lengthBeats;
		public final Section[] sections;
		public final Event[] events;
		public final String[] barChords;

		public Song(String name, double bpm, int beatsPerBar, double lengthBeats, Section[] sections,
				List<Event> events, String[] barChords) {
			this.name = name;
			this.bpm = bpm;
			this.beatsPerBar = beatsPerBar;
			this.lengthBeats = lengthBeats;
			this.sections = sections;
			List<Event> sorted = new ArrayList<>(events);
			sorted.sort(Comparator.comparingDouble((Event e) -> e.beat).thenComparingInt(e -> e.voice));
			this.events = sorted.toArray(new Event[0]);
			this.barChords = barChords;
		}

		public int bars() { return (int) Math.round(lengthBeats / beatsPerBar); }

		public int barAt(double beat) {
			double b = beat % lengthBeats;
			if (b < 0) b += lengthBeats;
			return (int) Math.floor(b / beatsPerBar);
		}

		public int sectionAt(double beat) {
			double b = beat % lengthBeats;
			if (b < 0) b += lengthBeats;
			int s = 0;
			for (int i = 0; i < sections.length; i++) if (sections[i].startBeat() <= b + 1e-9) s = i;
			return s;
		}
	}

	/** Collects events while an arrangement is written bar by bar. */
	public static final class Writer {
		public final List<Event> events = new ArrayList<>();

		public Writer add(double beat, double dur, int voice, int midi, double vel, double gate, double pan) {
			events.add(new Event(beat, dur, voice, midi, vel, gate, pan));
			return this;
		}

		/** Adds a run of equal-length notes; {@code midis} may contain rests encoded as -1. */
		public Writer run(double start, double step, double dur, int voice, int[] midis, double vel, double gate, double pan) {
			for (int i = 0; i < midis.length; i++) {
				if (midis[i] >= 0) add(start + i * step, dur, voice, midis[i], vel, gate, pan);
			}
			return this;
		}
	}
}
