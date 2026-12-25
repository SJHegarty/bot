package deltavcs.model;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

/**
 * A planned architectural or product feature in a project's Feature DAG.
 * Features depend on other features (reflecting the code dependency DAG),
 * can be implemented across one or more commits, and can carry discussion comments.
 * Each feature also has a display {@code priority} (higher first, default 0) and a creation time
 * {@code createdAtEpochMs} (Unix epoch milliseconds, 0 when unknown) used to order the Capabilities list.
 */
public record PlannedFeature(
		String id,
		String title,
		FeatureType type,
		String description,
		String reason,
		List<String> dependsOn,
		List<FeatureComment> comments,
		int priority,
		long createdAtEpochMs
) {
	public PlannedFeature {
		Objects.requireNonNull(id, "id cannot be null");
		id = id.trim();
		if (id.isEmpty()) {
			throw new IllegalArgumentException("Feature id cannot be blank");
		}
		Objects.requireNonNull(title, "title cannot be null");
		title = title.trim();
		if (title.isEmpty()) {
			throw new IllegalArgumentException("Feature title cannot be blank");
		}
		Objects.requireNonNull(type, "type cannot be null");
		description = description == null ? "" : description;
		reason = reason == null ? "" : reason;
		Objects.requireNonNull(dependsOn, "dependsOn cannot be null");
		LinkedHashSet<String> cleaned = new LinkedHashSet<>();
		for (String dep : dependsOn) {
			if (dep == null) continue;
			String trimmed = dep.trim();
			if (trimmed.isEmpty()) continue;
			if (trimmed.equals(id)) {
				throw new IllegalArgumentException("Feature cannot depend on itself: " + id);
			}
			cleaned.add(trimmed);
		}
		dependsOn = List.copyOf(new ArrayList<>(cleaned));
		comments = comments == null ? List.of() : List.copyOf(comments);
		if (createdAtEpochMs < 0L) {
			createdAtEpochMs = 0L;
		}
	}

	public PlannedFeature(
			String id,
			String title,
			FeatureType type,
			String description,
			String reason,
			List<String> dependsOn
	) {
		this(id, title, type, description, reason, dependsOn, List.of(), 0, 0L);
	}

	/** Backwards-compatible constructor: priority {@code 0}, creation time unset ({@code 0L}). */
	public PlannedFeature(
			String id,
			String title,
			FeatureType type,
			String description,
			String reason,
			List<String> dependsOn,
			List<FeatureComment> comments
	) {
		this(id, title, type, description, reason, dependsOn, comments, 0, 0L);
	}

	public PlannedFeature withDependsOn(List<String> nextDeps) {
		return new PlannedFeature(id, title, type, description, reason, nextDeps, comments, priority, createdAtEpochMs);
	}

	public PlannedFeature withAddedComment(FeatureComment comment) {
		Objects.requireNonNull(comment, "comment cannot be null");
		List<FeatureComment> next = new ArrayList<>(comments);
		next.add(comment);
		return new PlannedFeature(id, title, type, description, reason, dependsOn, next, priority, createdAtEpochMs);
	}

	/** Copy of this feature with the given display priority (higher integer = higher priority). */
	public PlannedFeature withPriority(int nextPriority) {
		return new PlannedFeature(id, title, type, description, reason, dependsOn, comments, nextPriority, createdAtEpochMs);
	}

	/** Copy of this feature with the given creation time (Unix epoch milliseconds; {@code 0} = unset). */
	public PlannedFeature withCreatedAtEpochMs(long nextCreatedAtEpochMs) {
		return new PlannedFeature(id, title, type, description, reason, dependsOn, comments, priority, nextCreatedAtEpochMs);
	}
}
