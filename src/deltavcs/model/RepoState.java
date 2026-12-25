package deltavcs.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Immutable snapshot of a DeltaVCS repository: commit/branch DAG, attached bug fixes,
 * HEAD, and the project's planned {@link FeatureDag}.
 */
public final class RepoState {

	/**
	 * A commit (from a feature branch or an attached bug fix) linked to a {@link PlannedFeature}.
	 */
	public record LinkedCommit(
			NodeId nodeId,
			String nodeName,
			int commitIndex,
			DeltaCommit commit,
			boolean isBugFix
	) {}

	private final Map<NodeId, FeatureNode> features;
	private final Map<NodeId, BugFix> fixes;
	private final NodeId headFeatureId;
	private final FeatureDag featureDag;

	public RepoState(Map<NodeId, FeatureNode> features, Map<NodeId, BugFix> fixes, NodeId headFeatureId) {
		this(features, fixes, headFeatureId, FeatureDag.empty());
	}

	public RepoState(
			Map<NodeId, FeatureNode> features,
			Map<NodeId, BugFix> fixes,
			NodeId headFeatureId,
			FeatureDag featureDag
	) {
		this.features = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(features)));
		this.fixes = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(fixes)));
		this.headFeatureId = Objects.requireNonNull(headFeatureId);
		this.featureDag = Objects.requireNonNull(featureDag, "featureDag cannot be null");
		if (!this.features.containsKey(headFeatureId)) {
			throw new IllegalArgumentException("HEAD feature does not exist: " + headFeatureId);
		}
	}

	public Map<NodeId, FeatureNode> features() {
		return features;
	}

	public Map<NodeId, BugFix> fixes() {
		return fixes;
	}

	public NodeId headFeatureId() {
		return headFeatureId;
	}

	public FeatureDag featureDag() {
		return featureDag;
	}

	public FeatureNode feature(NodeId id) {
		FeatureNode node = features.get(id);
		if (node == null) {
			throw new IllegalArgumentException("Unknown feature: " + id);
		}
		return node;
	}

	public Optional<FeatureNode> findFeature(String nameOrId) {
		for (FeatureNode f : features.values()) {
			if (f.id().value().equals(nameOrId) || f.name().equals(nameOrId)) {
				return Optional.of(f);
			}
		}
		return Optional.empty();
	}

	public Optional<BugFix> findFix(String id) {
		for (BugFix fix : fixes.values()) {
			if (fix.id().value().equals(id) || fix.commit().id().value().equals(id)) {
				return Optional.of(fix);
			}
		}
		return Optional.empty();
	}

	public Optional<DeltaCommit> findCommit(String id) {
		for (FeatureNode f : features.values()) {
			for (DeltaCommit c : f.commits()) {
				if (c.id().value().equals(id)) {
					return Optional.of(c);
				}
			}
		}
		for (BugFix fix : fixes.values()) {
			if (fix.id().value().equals(id) || fix.commit().id().value().equals(id)) {
				return Optional.of(fix.commit());
			}
		}
		return Optional.empty();
	}

	public List<BugFix> fixesFor(NodeId featureId) {
		List<BugFix> result = new ArrayList<>();
		for (BugFix fix : fixes.values()) {
			if (fix.targetFeatureId().equals(featureId)) {
				result.add(fix);
			}
		}
		return result;
	}

	/**
	 * Returns all commits (across feature nodes and bug fixes) linked to the given {@link PlannedFeature} ID.
	 */
	public List<LinkedCommit> commitsForPlannedFeature(String plannedFeatureId) {
		if (plannedFeatureId == null || plannedFeatureId.isBlank()) {
			return List.of();
		}
		List<LinkedCommit> result = new ArrayList<>();
		for (FeatureNode fn : features.values()) {
			for (int i = 0; i < fn.commits().size(); i++) {
				DeltaCommit c = fn.commits().get(i);
				if (plannedFeatureId.equals(c.featureId())) {
					result.add(new LinkedCommit(fn.id(), fn.name(), i, c, false));
				}
			}
		}
		for (BugFix fix : fixes.values()) {
			if (plannedFeatureId.equals(fix.commit().featureId())) {
				result.add(new LinkedCommit(fix.id(), "FIX:" + fix.summary(), 0, fix.commit(), true));
			}
		}
		return List.copyOf(result);
	}

	public RepoState withFeature(FeatureNode feature, boolean moveHead) {
		Map<NodeId, FeatureNode> nextFeatures = new LinkedHashMap<>(features);
		nextFeatures.put(feature.id(), feature);
		return new RepoState(nextFeatures, fixes, moveHead ? feature.id() : headFeatureId, featureDag);
	}

	public RepoState withCommit(NodeId featureId, DeltaCommit commit) {
		FeatureNode existing = feature(featureId);
		return withFeature(existing.withAddedCommit(commit), false);
	}

	public RepoState withBugFix(BugFix fix) {
		if (!features.containsKey(fix.targetFeatureId())) {
			throw new IllegalArgumentException("Cannot attach fix to unknown feature: " + fix.targetFeatureId());
		}
		Map<NodeId, BugFix> nextFixes = new LinkedHashMap<>(fixes);
		nextFixes.put(fix.id(), fix);
		return new RepoState(features, nextFixes, headFeatureId, featureDag);
	}

	public RepoState withHead(NodeId newHead) {
		return new RepoState(features, fixes, newHead, featureDag);
	}

	public RepoState withFeatureDag(FeatureDag nextDag) {
		return new RepoState(features, fixes, headFeatureId, nextDag);
	}

	public RepoState withPlannedFeature(PlannedFeature plannedFeature) {
		return withFeatureDag(featureDag.withFeature(plannedFeature));
	}

	public RepoState withFeatureComment(String featureId, FeatureComment comment) {
		return withFeatureDag(featureDag.withFeatureComment(featureId, comment));
	}
}
