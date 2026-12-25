package deltavcs.model;

import java.util.List;
import java.util.Objects;

/**
 * A commit carrying structured line patches, full timestamped keystroke history,
 * and an optional link to the {@link PlannedFeature} it implements functionality for.
 */
public record DeltaCommit(
		NodeId id,
		String author,
		long createdAtMs,
		String message,
		List<LinePatch> patches,
		List<KeystrokeEvent> keystrokes,
		String featureId
) {
	public DeltaCommit {
		Objects.requireNonNull(id, "id cannot be null");
		Objects.requireNonNull(author, "author cannot be null");
		Objects.requireNonNull(message, "message cannot be null");
		patches = List.copyOf(Objects.requireNonNull(patches, "patches cannot be null"));
		keystrokes = List.copyOf(Objects.requireNonNull(keystrokes, "keystrokes cannot be null"));
		featureId = featureId == null ? "" : featureId.trim();
	}

	public DeltaCommit(
			NodeId id,
			String author,
			long createdAtMs,
			String message,
			List<LinePatch> patches,
			List<KeystrokeEvent> keystrokes
	) {
		this(id, author, createdAtMs, message, patches, keystrokes, "");
	}

	public boolean hasFeatureLink() {
		return !featureId.isEmpty();
	}

	public DeltaCommit withFeatureId(String nextFeatureId) {
		return new DeltaCommit(id, author, createdAtMs, message, patches, keystrokes, nextFeatureId);
	}

	public long replayDurationMs() {
		if (keystrokes.isEmpty()) {
			return 0L;
		}
		return keystrokes.get(keystrokes.size() - 1).timestampMs();
	}
}
