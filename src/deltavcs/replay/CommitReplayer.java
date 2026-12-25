package deltavcs.replay;

import deltavcs.model.KeystrokeEvent;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Reconstructs file states at any event index or millisecond timestamp
 * from a commit's base tree and recorded KeystrokeEvent stream.
 */
public final class CommitReplayer {

	public record ReplayFrame(
			int eventIndex,
			long timestampMs,
			String activeFile,
			int caretOffset,
			KeystrokeEvent lastEvent,
			Map<String, String> files
	) {
		public ReplayFrame {
			files = Collections.unmodifiableMap(new LinkedHashMap<>(files));
		}
	}

	private final Map<String, String> baseFiles;
	private final List<KeystrokeEvent> events;

	public CommitReplayer(Map<String, String> baseFiles, List<KeystrokeEvent> events) {
		this.baseFiles = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(baseFiles)));
		this.events = List.copyOf(Objects.requireNonNull(events));
	}

	public int totalEvents() {
		return events.size();
	}

	public long totalDurationMs() {
		return events.isEmpty() ? 0L : events.get(events.size() - 1).timestampMs();
	}

	public KeystrokeEvent eventAt(int oneBasedIndex) {
		if (oneBasedIndex <= 0 || oneBasedIndex > events.size()) {
			return null;
		}
		return events.get(oneBasedIndex - 1);
	}

	/**
	 * Returns how many events have occurred at or before timeMs.
	 */
	public int eventCountAtTimeMs(long timeMs) {
		int lo = 0;
		int hi = events.size();
		while (lo < hi) {
			int mid = (lo + hi) >>> 1;
			if (events.get(mid).timestampMs() <= timeMs) {
				lo = mid + 1;
			} else {
				hi = mid;
			}
		}
		return lo;
	}

	/**
	 * Reconstructs exact file contents after applying the first eventCount events (0..totalEvents()).
	 */
	public ReplayFrame frameAtEvent(int eventCount) {
		int clamped = Math.max(0, Math.min(eventCount, events.size()));
		Map<String, StringBuilder> buffers = new LinkedHashMap<>();
		for (Map.Entry<String, String> e : baseFiles.entrySet()) {
			buffers.put(e.getKey(), new StringBuilder(e.getValue()));
		}

		String activeFile = baseFiles.isEmpty() ? null : baseFiles.keySet().iterator().next();
		int caretOffset = 0;
		KeystrokeEvent last = null;
		long timeMs = 0L;

		for (int i = 0; i < clamped; i++) {
			KeystrokeEvent ev = events.get(i);
			StringBuilder buf = buffers.computeIfAbsent(ev.file(), k -> new StringBuilder());
			ev.applyTo(buf);
			activeFile = ev.file();
			caretOffset = ev.kind() == KeystrokeEvent.Kind.INSERT
					? Math.min(ev.offset() + ev.text().length(), buf.length())
					: Math.min(ev.offset(), buf.length());
			last = ev;
			timeMs = ev.timestampMs();
		}

		Map<String, String> snapshot = new LinkedHashMap<>();
		for (Map.Entry<String, StringBuilder> e : buffers.entrySet()) {
			if (e.getValue().length() > 0) {
				snapshot.put(e.getKey(), e.getValue().toString());
			}
		}
		return new ReplayFrame(clamped, timeMs, activeFile, caretOffset, last, snapshot);
	}

	public ReplayFrame frameAtTimeMs(long timeMs) {
		int count = eventCountAtTimeMs(timeMs);
		ReplayFrame frame = frameAtEvent(count);
		return new ReplayFrame(
				frame.eventIndex(),
				Math.max(0L, Math.min(timeMs, totalDurationMs())),
				frame.activeFile(),
				frame.caretOffset(),
				frame.lastEvent(),
				frame.files()
		);
	}

	public static String formatTime(long ms) {
		long clamped = Math.max(0L, ms);
		long minutes = clamped / 60_000;
		long seconds = (clamped % 60_000) / 1_000;
		long millis = clamped % 1_000;
		return String.format("%02d:%02d.%03d", minutes, seconds, millis);
	}
}
