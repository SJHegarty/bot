package deltavcs.model;

import java.util.Objects;

/**
 * A timestamped discussion comment attached to a {@link PlannedFeature}.
 */
public record FeatureComment(
		String author,
		long createdAtMs,
		String text
) {
	public FeatureComment {
		author = (author == null || author.isBlank()) ? "anonymous" : author.trim();
		Objects.requireNonNull(text, "text cannot be null");
		text = text.trim();
		if (text.isEmpty()) {
			throw new IllegalArgumentException("Comment text cannot be blank");
		}
	}
}
