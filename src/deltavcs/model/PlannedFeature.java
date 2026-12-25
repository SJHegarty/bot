package deltavcs.model;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

/**
 * A planned architectural or product feature in a project's Feature DAG.
 * Features depend on other features (reflecting the code dependency DAG),
 * can be implemented across one or more commits, and can carry discussion comments.
 */
public record PlannedFeature(
		String id,
		String title,
		FeatureType type,
		String description,
		String reason,
		List<String> dependsOn,
		List<FeatureComment> comments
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
	}

	public PlannedFeature(
			String id,
			String title,
			FeatureType type,
			String description,
			String reason,
			List<String> dependsOn
	) {
		this(id, title, type, description, reason, dependsOn, List.of());
	}

	public PlannedFeature withDependsOn(List<String> nextDeps) {
		return new PlannedFeature(id, title, type, description, reason, nextDeps, comments);
	}

	public PlannedFeature withAddedComment(FeatureComment comment) {
		Objects.requireNonNull(comment, "comment cannot be null");
		List<FeatureComment> next = new ArrayList<>(comments);
		next.add(comment);
		return new PlannedFeature(id, title, type, description, reason, dependsOn, next);
	}
}
