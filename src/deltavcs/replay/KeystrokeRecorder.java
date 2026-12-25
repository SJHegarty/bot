package deltavcs.replay;

import deltavcs.model.KeystrokeEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Captures live typing/deletion events with relative millisecond timestamps
 * for inclusion in a DeltaCommit or BugFix.
 */
public final class KeystrokeRecorder {

	private final List<KeystrokeEvent> events = new ArrayList<>();
	private long sessionStartNanos = -1L;
	private boolean recording = false;

	public void start() {
		events.clear();
		sessionStartNanos = System.nanoTime();
		recording = true;
	}

	public void stop() {
		recording = false;
	}

	public boolean isRecording() {
		return recording;
	}

	public void clear() {
		events.clear();
		sessionStartNanos = System.nanoTime();
	}

	public void recordInsert(String file, int offset, String text) {
		if (!recording || text == null || text.isEmpty()) {
			return;
		}
		events.add(new KeystrokeEvent(elapsedMs(), file, KeystrokeEvent.Kind.INSERT, offset, text));
	}

	public void recordDelete(String file, int offset, String deletedText) {
		if (!recording || deletedText == null || deletedText.isEmpty()) {
			return;
		}
		events.add(new KeystrokeEvent(elapsedMs(), file, KeystrokeEvent.Kind.DELETE, offset, deletedText));
	}

	/**
	 * Deterministic event recording for tests and seeded demo histories.
	 */
	public void recordAt(long timestampMs, String file, KeystrokeEvent.Kind kind, int offset, String text) {
		Objects.requireNonNull(file);
		Objects.requireNonNull(kind);
		Objects.requireNonNull(text);
		if (!text.isEmpty()) {
			events.add(new KeystrokeEvent(timestampMs, file, kind, offset, text));
		}
	}

	public long elapsedMs() {
		if (sessionStartNanos < 0) {
			return 0L;
		}
		return Math.max(0L, (System.nanoTime() - sessionStartNanos) / 1_000_000L);
	}

	public int count() {
		return events.size();
	}

	public List<KeystrokeEvent> snapshot() {
		return List.copyOf(events);
	}
}
