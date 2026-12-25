package project;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public final class Playlist {
	public record Track(String album, String title, String artist, int bpm, double durationSec) {
		public String display(int index) {
			return String.format("%02d. %s - %s (%d BPM)", index + 1, title, artist, bpm);
		}
		public String shortDisplay(int index) {
			return String.format("%02d. %s - %s", index + 1, title, artist);
		}
	}

	private final List<Track> tracks = List.of(
			new Track("SYNTHWAVE VOL. 1", "NEON PULSE", "CHIPWAVE", 128, 48.0),
			new Track("SYNTHWAVE VOL. 1", "PHOSPHOR DRIFT", "MODTRACK", 140, 54.0),
			new Track("SYNTHWAVE VOL. 1", "LASER ARCADE", "BITCRUSH", 132, 50.0),
			new Track("MODTRACK CLASSICS", "MIDNIGHT 8-BIT", "KEYGEN", 118, 62.0),
			new Track("MODTRACK CLASSICS", "AMIGA SUNRISE", "PROTRACK", 124, 58.0),
			new Track("MODTRACK CLASSICS", "CHROME VECTOR", "DEMO94", 136, 46.0)
	);
	private final Random rng = new Random(1337L);
	private int index = 0;
	private boolean shuffle = false;
	private boolean repeat = true;

	public Track current() { return tracks.get(index); }
	public int index() { return index; }
	public List<Track> all() { return tracks; }
	public boolean isShuffle() { return shuffle; }
	public void setShuffle(boolean on) { shuffle = on; }
	public boolean isRepeat() { return repeat; }
	public void setRepeat(boolean on) { repeat = on; }

	public Track select(int idx) {
		if (idx >= 0 && idx < tracks.size()) index = idx;
		return current();
	}

	public Track next() {
		if (shuffle && tracks.size() > 1) {
			int nextIdx = index;
			while (nextIdx == index) nextIdx = rng.nextInt(tracks.size());
			index = nextIdx;
		} else if (index + 1 < tracks.size()) {
			index++;
		} else if (repeat) {
			index = 0;
		}
		return current();
	}

	public Track prev() {
		index = (index - 1 + tracks.size()) % tracks.size();
		return current();
	}

	public Map<String, List<Integer>> byAlbum() {
		Map<String, List<Integer>> map = new LinkedHashMap<>();
		for (int i = 0; i < tracks.size(); i++) {
			map.computeIfAbsent(tracks.get(i).album(), k -> new ArrayList<>()).add(i);
		}
		return map;
	}
}
