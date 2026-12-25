package deltavcs.model;

import java.util.Objects;

/**
 * A bug fix attached directly to the originating feature node that introduced the bug.
 * Because materializing is a DAG select, any build or history point that includes targetFeatureId
 * automatically folds in this fix.
 */
public record BugFix(
		NodeId id,
		NodeId targetFeatureId,
		String summary,
		long createdAtMs,
		DeltaCommit commit
) {
	public BugFix {
		Objects.requireNonNull(id, "id cannot be null");
		Objects.requireNonNull(targetFeatureId, "targetFeatureId cannot be null");
		Objects.requireNonNull(summary, "summary cannot be null");
		Objects.requireNonNull(commit, "commit cannot be null");
	}
}
