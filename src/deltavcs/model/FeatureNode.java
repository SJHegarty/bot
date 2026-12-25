package deltavcs.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A branch in DeltaVCS: defined as a named feature delta over one or more base features.
 */
public record FeatureNode(
		NodeId id,
		String name,
		List<NodeId> bases,
		String description,
		List<DeltaCommit> commits
) {
	public FeatureNode {
		Objects.requireNonNull(id, "id cannot be null");
		Objects.requireNonNull(name, "name cannot be null");
		Objects.requireNonNull(description, "description cannot be null");
		bases = List.copyOf(Objects.requireNonNull(bases, "bases cannot be null"));
		commits = List.copyOf(Objects.requireNonNull(commits, "commits cannot be null"));
	}

	public FeatureNode withAddedCommit(DeltaCommit commit) {
		List<DeltaCommit> next = new ArrayList<>(commits);
		next.add(Objects.requireNonNull(commit));
		return new FeatureNode(id, name, bases, description, next);
	}

	public boolean isRoot() {
		return bases.isEmpty();
	}
}
