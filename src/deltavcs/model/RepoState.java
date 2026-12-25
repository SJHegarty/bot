package deltavcs.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Set;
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
				if (plannedFeatureId.equals(c.featureId())
						|| (isAutoSurfacedFeature(plannedFeatureId)
							&& autoSurfacedFeatureId(fn.id()).equals(plannedFeatureId)
							&& isUnlinked(c))) {
					result.add(new LinkedCommit(fn.id(), fn.name(), i, c, fn.type(), fn.parentFeatureId()));
				}
			}
		}
		return List.copyOf(result);
	}

	/** Prefix of planned-feature IDs auto-derived from code-DAG nodes whose commits are not linked to any planned feature. */
	public static final String AUTO_SURFACED_PREFIX = "auto-commit-";

	/** Planned-feature ID used to surface the commits of code-DAG node {@code nodeId} on the Capabilities page. */
	public static String autoSurfacedFeatureId(NodeId nodeId) {
		return AUTO_SURFACED_PREFIX + nodeId.value();
	}

	public static boolean isAutoSurfacedFeature(String plannedFeatureId) {
		return plannedFeatureId != null && plannedFeatureId.startsWith(AUTO_SURFACED_PREFIX);
	}

	private boolean isUnlinked(DeltaCommit c) {
		return !c.hasFeatureLink() || !featureDag.find(c.featureId()).isPresent() || isAutoSurfacedFeature(c.featureId());
	}

	/**
	 * Returns a view of this repository whose Feature DAG also lists every code-DAG node (top-level feature or
	 * typed subfeature, including legacy bug fixes) that has commits not linked to any {@link PlannedFeature}.
	 * Each such node becomes one derived planned feature, in dependency order, depending on the planned features
	 * (explicit or derived) of its base/parent nodes, so repositories without a {@code FEATURE_DAG.dvcs} still show
	 * their commits, files, and diffs on the Capabilities page. Derived entries exist only in memory; commits keep
	 * their stored {@code FEATURE_ID}. Returns {@code this} when every commit is already linked.
	 */
	public RepoState withUnlinkedCommitsSurfaced() {
		List<FeatureNode> ordered = dependencyOrder();
		Map<NodeId, String> representative = new LinkedHashMap<>();
		Map<String, PlannedFeature> dag = new LinkedHashMap<>(featureDag.features());
		boolean added = false;
		for (FeatureNode fn : ordered) {
			boolean unlinked = false;
			for (DeltaCommit c : fn.commits()) {
				if (isUnlinked(c)) {
					unlinked = true;
					break;
				}
			}
			if (!unlinked) {
				for (DeltaCommit c : fn.commits()) {
					if (featureDag.find(c.featureId()).isPresent()) {
						representative.put(fn.id(), c.featureId());
						break;
					}
				}
				continue;
			}
			String id = autoSurfacedFeatureId(fn.id());
			representative.put(fn.id(), id);
			if (dag.containsKey(id)) {
				continue;
			}
			LinkedHashSet<String> deps = new LinkedHashSet<>();
			List<NodeId> parents = new ArrayList<>(fn.bases());
			if (fn.parentFeatureId() != null) {
				parents.add(fn.parentFeatureId());
			}
			for (NodeId parent : parents) {
				String dep = representative.get(parent);
				if (dep == null) {
					dep = representativeOf(parent);
				}
				if (dep != null && !dep.equals(id) && dag.containsKey(dep)) {
					deps.add(dep);
				}
			}
			String desc = fn.description().trim();
			if (desc.isEmpty() && !fn.commits().isEmpty()) {
				desc = fn.commits().get(0).message().trim();
			}
			String title = desc.isEmpty() ? fn.name() : desc;
			if (fn.isBugFix() && !fn.commits().isEmpty() && !fn.commits().get(0).message().isBlank()) {
				title = fn.commits().get(0).message().trim();
			}
			String kind = fn.isBugFix() ? "bug fix" : (fn.isSubfeature() ? "subfeature" : "commit");
			String reason = "Auto-surfaced from unlinked DeltaVCS " + kind + " " + fn.id().value()
					+ " (" + fn.name() + ")"
					+ (fn.isSubfeature() ? " on " + fn.parentFeatureId().value() : "")
					+ ", which is not linked to any planned feature in FEATURE_DAG.dvcs. "
					+ "Shown so its files and side-by-side diffs stay browsable on the Capabilities page.";
			long surfacedCreatedAt = Long.MAX_VALUE;
			for (DeltaCommit c : fn.commits()) {
				if (isUnlinked(c) && c.createdAtMs() > 0L && c.createdAtMs() < surfacedCreatedAt) {
					surfacedCreatedAt = c.createdAtMs();
				}
			}
			PlannedFeature surfaced = new PlannedFeature(id, title, fn.type(), desc, reason, new ArrayList<>(deps));
			if (surfacedCreatedAt != Long.MAX_VALUE) {
				surfaced = surfaced.withCreatedAtEpochMs(surfacedCreatedAt);
			}
			dag.put(id, surfaced);
			added = true;
		}
		if (!added) {
			return this;
		}
		return withFeatureDag(new FeatureDag(dag));
	}

	private String representativeOf(NodeId nodeId) {
		FeatureNode fn = features.get(nodeId);
		if (fn == null) {
			return null;
		}
		for (DeltaCommit c : fn.commits()) {
			if (!isUnlinked(c)) {
				return c.featureId();
			}
		}
		for (DeltaCommit c : fn.commits()) {
			if (isUnlinked(c)) {
				return autoSurfacedFeatureId(nodeId);
			}
		}
		return null;
	}

	/** Code-DAG nodes with every base/parent node before its dependents (stable for ties). */
	private List<FeatureNode> dependencyOrder() {
		List<FeatureNode> out = new ArrayList<>();
		Set<NodeId> done = new HashSet<>();
		for (FeatureNode fn : features.values()) {
			visitDependencies(fn, done, out, new HashSet<>());
		}
		return out;
	}

	private void visitDependencies(FeatureNode fn, Set<NodeId> done, List<FeatureNode> out, Set<NodeId> visiting) {
		if (done.contains(fn.id()) || !visiting.add(fn.id())) {
			return;
		}
		List<NodeId> parents = new ArrayList<>(fn.bases());
		if (fn.parentFeatureId() != null) {
			parents.add(fn.parentFeatureId());
		}
		for (NodeId p : parents) {
			FeatureNode parent = features.get(p);
			if (parent != null) {
				visitDependencies(parent, done, out, visiting);
			}
		}
		visiting.remove(fn.id());
		done.add(fn.id());
		out.add(fn);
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
