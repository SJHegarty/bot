package deltavcs.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Immutable snapshot of a DeltaVCS repository: unified feature/subfeature DAG,
 * HEAD, and the project's planned {@link FeatureDag}.
 */
public final class RepoState {

	/**
	 * A commit from a {@link FeatureNode} (top-level feature or typed subfeature, including
	 * {@link FeatureType#BUG_FIX}) linked to a {@link PlannedFeature}.
	 */
	public record LinkedCommit(
			NodeId nodeId,
			String nodeName,
			int commitIndex,
			DeltaCommit commit,
			FeatureType featureType,
			NodeId parentFeatureId
	) {
		public boolean isBugFix() {
			return featureType == FeatureType.BUG_FIX;
		}

		public boolean isSubfeature() {
			return parentFeatureId != null;
		}
	}

	private final Map<NodeId, FeatureNode> features;
	private final NodeId headFeatureId;
	private final FeatureDag featureDag;

	public RepoState(Map<NodeId, FeatureNode> features, NodeId headFeatureId) {
		this(features, headFeatureId, FeatureDag.empty());
	}

	public RepoState(
			Map<NodeId, FeatureNode> features,
			NodeId headFeatureId,
			FeatureDag featureDag
	) {
		this.features = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(features)));
		this.headFeatureId = Objects.requireNonNull(headFeatureId);
		this.featureDag = Objects.requireNonNull(featureDag, "featureDag cannot be null");
		if (!this.features.containsKey(headFeatureId)) {
			throw new IllegalArgumentException("HEAD feature does not exist: " + headFeatureId);
		}
		for (FeatureNode fn : this.features.values()) {
			if (fn.parentFeatureId() != null && !this.features.containsKey(fn.parentFeatureId())) {
				throw new IllegalArgumentException(
						"Subfeature " + fn.id() + " references unknown parent feature: " + fn.parentFeatureId());
			}
		}
	}

	public Map<NodeId, FeatureNode> features() {
		return features;
	}

	public List<FeatureNode> topLevelFeatures() {
		List<FeatureNode> out = new ArrayList<>();
		for (FeatureNode fn : features.values()) {
			if (!fn.isSubfeature()) {
				out.add(fn);
			}
		}
		return List.copyOf(out);
	}

	public List<FeatureNode> subfeatures() {
		List<FeatureNode> out = new ArrayList<>();
		for (FeatureNode fn : features.values()) {
			if (fn.isSubfeature()) {
				out.add(fn);
			}
		}
		return List.copyOf(out);
	}

	public List<FeatureNode> subfeaturesOf(NodeId parentFeatureId) {
		List<FeatureNode> out = new ArrayList<>();
		for (FeatureNode fn : features.values()) {
			if (parentFeatureId.equals(fn.parentFeatureId())) {
				out.add(fn);
			}
		}
		return List.copyOf(out);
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

	public Optional<DeltaCommit> findCommit(String id) {
		for (FeatureNode f : features.values()) {
			for (DeltaCommit c : f.commits()) {
				if (c.id().value().equals(id)) {
					return Optional.of(c);
				}
			}
		}
		for (FeatureNode f : features.values()) {
			if (f.id().value().equals(id) && !f.commits().isEmpty()) {
				return Optional.of(f.commits().get(f.commits().size() - 1));
			}
		}
		return Optional.empty();
	}

	/**
	 * Returns all commits (across top-level features and subfeatures) linked to the given {@link PlannedFeature} ID.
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
					result.add(new LinkedCommit(fn.id(), fn.name(), i, c, fn.type(), fn.parentFeatureId()));
				}
			}
		}
		return List.copyOf(result);
	}

	public RepoState withFeature(FeatureNode feature, boolean moveHead) {
		Map<NodeId, FeatureNode> nextFeatures = new LinkedHashMap<>(features);
		nextFeatures.put(feature.id(), feature);
		return new RepoState(nextFeatures, moveHead ? feature.id() : headFeatureId, featureDag);
	}

	public RepoState withSubfeature(FeatureNode subfeature) {
		if (!subfeature.isSubfeature()) {
			throw new IllegalArgumentException("Subfeature must specify a parentFeatureId: " + subfeature.id());
		}
		if (!features.containsKey(subfeature.parentFeatureId())) {
			throw new IllegalArgumentException("Cannot attach subfeature to unknown feature: " + subfeature.parentFeatureId());
		}
		return withFeature(subfeature, false);
	}

	public RepoState withCommit(NodeId featureId, DeltaCommit commit) {
		FeatureNode existing = feature(featureId);
		return withFeature(existing.withAddedCommit(commit), false);
	}

	public RepoState withHead(NodeId newHead) {
		return new RepoState(features, newHead, featureDag);
	}

	public RepoState withFeatureDag(FeatureDag nextDag) {
		return new RepoState(features, headFeatureId, nextDag);
	}

	public RepoState withPlannedFeature(PlannedFeature plannedFeature) {
		return withFeatureDag(featureDag.withFeature(plannedFeature));
	}

	public RepoState withFeatureComment(String featureId, FeatureComment comment) {
		return withFeatureDag(featureDag.withFeatureComment(featureId, comment));
	}
}
