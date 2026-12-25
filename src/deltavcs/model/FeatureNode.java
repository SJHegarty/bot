package deltavcs.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A node in the DeltaVCS DAG: a typed feature delta over zero or more base features, optionally
 * owned as a subfeature of a parent {@link FeatureNode} (including {@link FeatureType#BUG_FIX}
 * subfeatures attached directly to the feature that introduced a bug).
 *
 * <p>Because subfeatures belong to their parent feature, any DAG select that includes a feature
 * automatically incorporates all of its subfeatures recursively.
 */
public record FeatureNode(
		NodeId id,
		String name,
		List<NodeId> bases,
		String description,
		List<DeltaCommit> commits,
		FeatureType type,
		NodeId parentFeatureId
) {
	public FeatureNode {
		Objects.requireNonNull(id, "id cannot be null");
		Objects.requireNonNull(name, "name cannot be null");
		Objects.requireNonNull(description, "description cannot be null");
		bases = List.copyOf(Objects.requireNonNull(bases, "bases cannot be null"));
		commits = List.copyOf(Objects.requireNonNull(commits, "commits cannot be null"));
		type = Objects.requireNonNull(type, "type cannot be null");
	}

	public FeatureNode(
			NodeId id,
			String name,
			List<NodeId> bases,
			String description,
			List<DeltaCommit> commits
	) {
		this(id, name, bases, description, commits, FeatureType.FEATURE, null);
	}

	public FeatureNode(
			NodeId id,
			String name,
			List<NodeId> bases,
			String description,
			List<DeltaCommit> commits,
			FeatureType type
	) {
		this(id, name, bases, description, commits, type, null);
	}

	public FeatureNode withAddedCommit(DeltaCommit commit) {
		List<DeltaCommit> next = new ArrayList<>(commits);
		next.add(Objects.requireNonNull(commit));
		return new FeatureNode(id, name, bases, description, next, type, parentFeatureId);
	}

	public boolean isRoot() {
		return bases.isEmpty() && parentFeatureId == null;
	}

	public boolean isSubfeature() {
		return parentFeatureId != null;
	}

	public boolean isBugFix() {
		return type == FeatureType.BUG_FIX;
	}
}
