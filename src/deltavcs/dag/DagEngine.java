package deltavcs.dag;

import deltavcs.model.BugFix;
import deltavcs.model.DeltaCommit;
import deltavcs.model.FeatureDag;
import deltavcs.model.FeatureNode;
import deltavcs.model.LinePatch;
import deltavcs.model.NodeId;
import deltavcs.model.PlannedFeature;
import deltavcs.model.RepoState;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Resolves the feature DAG in topological order and materializes working trees
 * in either RAW (classic) mode or FIX_AWARE mode (automatically applying bug fixes
 * attached to any ancestor feature in scope), as well as arbitrary subsets of
 * {@link PlannedFeature}s from a project's {@link FeatureDag}.
 */
public final class DagEngine {

	public enum Mode {
		RAW,
		FIX_AWARE
	}

	public record MaterializedState(
			Map<String, String> files,
			List<String> appliedSteps,
			List<String> appliedFixIds,
			List<String> conflicts
	) {
		public MaterializedState {
			files = Collections.unmodifiableMap(new LinkedHashMap<>(files));
			appliedSteps = List.copyOf(appliedSteps);
			appliedFixIds = List.copyOf(appliedFixIds);
			conflicts = List.copyOf(conflicts);
		}
	}

	public record HistoryPoint(
			NodeId featureId,
			String featureName,
			int commitIndex,
			DeltaCommit commit
	) {
		public String label() {
			return featureName + " [" + commit.id().shortId() + "] " + commit.message();
		}
	}

	/**
	 * Result of generating an arbitrary custom version from a selected subset of {@link PlannedFeature}s.
	 */
	public record SubsetVersionResult(
			List<String> requestedFeatureIds,
			List<PlannedFeature> resolvedFeatures,
			List<NodeId> includedNodeIds,
			List<String> appliedSteps,
			List<String> appliedFixIds,
			List<PatchEngine.PatchOverlap> overlaps,
			List<String> conflicts,
			Map<String, String> files
	) {
		public SubsetVersionResult {
			requestedFeatureIds = List.copyOf(requestedFeatureIds);
			resolvedFeatures = List.copyOf(resolvedFeatures);
			includedNodeIds = List.copyOf(includedNodeIds);
			appliedSteps = List.copyOf(appliedSteps);
			appliedFixIds = List.copyOf(appliedFixIds);
			overlaps = List.copyOf(overlaps);
			conflicts = List.copyOf(conflicts);
			files = Collections.unmodifiableMap(new LinkedHashMap<>(files));
		}

		public boolean isClean() {
			return overlaps.isEmpty() && conflicts.isEmpty();
		}
	}

	/**
	 * Before/after file snapshots and changed file list for inspecting a commit or planned feature.
	 */
	public record FeatureSourceChanges(
			Map<String, String> beforeFiles,
			Map<String, String> afterFiles,
			List<String> changedFiles
	) {
		public FeatureSourceChanges {
			beforeFiles = Collections.unmodifiableMap(new LinkedHashMap<>(beforeFiles));
			afterFiles = Collections.unmodifiableMap(new LinkedHashMap<>(afterFiles));
			changedFiles = List.copyOf(changedFiles);
		}
	}

	private DagEngine() {}

	/**
	 * Returns all ancestor features (including targetFeatureId) in deterministic topological order.
	 */
	public static List<FeatureNode> resolveAncestors(RepoState repo, NodeId targetFeatureId) {
		List<FeatureNode> ordered = new ArrayList<>();
		Set<NodeId> visited = new HashSet<>();
		Set<NodeId> visiting = new HashSet<>();
		dfs(repo, targetFeatureId, visiting, visited, ordered);
		return ordered;
	}

	private static void dfs(
			RepoState repo,
			NodeId id,
			Set<NodeId> visiting,
			Set<NodeId> visited,
			List<FeatureNode> ordered
	) {
		if (visited.contains(id)) {
			return;
		}
		if (!visiting.add(id)) {
			throw new IllegalStateException("Cycle detected in feature DAG at " + id);
		}
		FeatureNode node = repo.feature(id);
		for (NodeId baseId : node.bases()) {
			dfs(repo, baseId, visiting, visited, ordered);
		}
		visiting.remove(id);
		visited.add(id);
		ordered.add(node);
	}

	/**
	 * Materializes the full tip of targetFeatureId in the requested mode.
	 */
	public static MaterializedState materialize(RepoState repo, NodeId targetFeatureId, Mode mode) {
		FeatureNode target = repo.feature(targetFeatureId);
		int lastIdx = target.commits().size() - 1;
		return materializeAt(repo, targetFeatureId, lastIdx, mode);
	}

	/**
	 * Materializes up to a specific commitIndex (inclusive; -1 means base only) of targetFeatureId.
	 */
	public static MaterializedState materializeAt(
			RepoState repo,
			NodeId targetFeatureId,
			int commitIndex,
			Mode mode
	) {
		List<FeatureNode> ancestors = resolveAncestors(repo, targetFeatureId);
		Map<String, String> files = new LinkedHashMap<>();
		List<String> steps = new ArrayList<>();
		List<String> appliedFixes = new ArrayList<>();
		List<String> conflicts = new ArrayList<>();

		for (FeatureNode feature : ancestors) {
			boolean isTarget = feature.id().equals(targetFeatureId);
			int maxCommit = isTarget
					? Math.min(commitIndex, feature.commits().size() - 1)
					: feature.commits().size() - 1;

			for (int c = 0; c <= maxCommit; c++) {
				DeltaCommit commit = feature.commits().get(c);
				PatchEngine.TreePatchResult res = PatchEngine.applyPatches(files, commit.patches());
				files = res.files();
				conflicts.addAll(res.conflicts());
				steps.add(feature.name() + ":" + commit.id());
			}

			// In FIX_AWARE mode, any feature that has at least one commit applied
			// automatically folds in all bug fixes attached directly to it.
			if (mode == Mode.FIX_AWARE && maxCommit >= 0) {
				for (BugFix fix : repo.fixesFor(feature.id())) {
					PatchEngine.TreePatchResult res = PatchEngine.applyPatches(files, fix.commit().patches());
					files = res.files();
					conflicts.addAll(res.conflicts());
					steps.add("FIX(" + feature.name() + "):" + fix.id());
					appliedFixes.add(fix.id().value());
				}
			}
		}

		return new MaterializedState(files, steps, appliedFixes, conflicts);
	}

	/**
	 * Checks whether two planned features in a repo have overlapping line-level deltas.
	 */
	public static List<PatchEngine.PatchOverlap> checkIndependentFeatureOverlaps(
			RepoState repo,
			String featureIdA,
			String featureIdB
	) {
		List<LinePatch> patchesA = collectPatchesForPlannedFeature(repo, featureIdA);
		List<LinePatch> patchesB = collectPatchesForPlannedFeature(repo, featureIdB);
		return PatchEngine.detectOverlaps(featureIdA, patchesA, featureIdB, patchesB);
	}

	private static List<LinePatch> collectPatchesForPlannedFeature(RepoState repo, String plannedFeatureId) {
		List<LinePatch> out = new ArrayList<>();
		for (RepoState.LinkedCommit lc : repo.commitsForPlannedFeature(plannedFeatureId)) {
			out.addAll(lc.commit().patches());
		}
		return out;
	}

	/**
	 * Generates an arbitrary custom version from ANY selected subset of {@link PlannedFeature}s:
	 * computes the transitive dependency closure in topological order, detects overlapping deltas
	 * between independent features, and materializes the resulting working tree (with optional
	 * {@link Mode#FIX_AWARE} bug-fix folding).
	 */
	public static SubsetVersionResult materializeFeatureSubset(
			RepoState repo,
			Collection<String> selectedFeatureIds,
			Mode mode
	) {
		FeatureDag dag = repo.featureDag();
		List<String> requested = List.copyOf(selectedFeatureIds);
		List<PlannedFeature> closure = dag.transitiveClosure(requested);

		// 1. Detect overlaps across all independent feature pairs in the closure.
		List<PatchEngine.PatchOverlap> overlaps = new ArrayList<>();
		for (int i = 0; i < closure.size(); i++) {
			for (int j = i + 1; j < closure.size(); j++) {
				PlannedFeature a = closure.get(i);
				PlannedFeature b = closure.get(j);
				if (dag.areIndependent(a.id(), b.id())) {
					overlaps.addAll(checkIndependentFeatureOverlaps(repo, a.id(), b.id()));
				}
			}
		}

		// 2. Apply linked commits in topological Feature DAG order.
		Map<String, String> files = new LinkedHashMap<>();
		List<String> steps = new ArrayList<>();
		List<String> appliedFixes = new ArrayList<>();
		List<String> conflicts = new ArrayList<>();
		Set<NodeId> includedNodes = new LinkedHashSet<>();
		Set<NodeId> appliedCommitIds = new HashSet<>();
		Set<NodeId> appliedFixSet = new HashSet<>();

		for (PlannedFeature pf : closure) {
			List<RepoState.LinkedCommit> linked = repo.commitsForPlannedFeature(pf.id());
			for (RepoState.LinkedCommit lc : linked) {
				DeltaCommit c = lc.commit();
				if (!appliedCommitIds.add(c.id())) {
					continue;
				}
				PatchEngine.TreePatchResult res = PatchEngine.applyPatches(files, c.patches());
				files = res.files();
				conflicts.addAll(res.conflicts());
				steps.add(pf.id() + "/" + lc.nodeName() + ":" + c.id());
				includedNodes.add(lc.nodeId());
				if (lc.isBugFix()) {
					appliedFixSet.add(lc.nodeId());
					appliedFixes.add(lc.nodeId().value());
				}
			}

			// In FIX_AWARE mode, fold in bug fixes attached to any FeatureNode introduced by this feature.
			if (mode == Mode.FIX_AWARE) {
				for (RepoState.LinkedCommit lc : linked) {
					if (lc.isBugFix()) continue;
					for (BugFix fix : repo.fixesFor(lc.nodeId())) {
						if (!appliedFixSet.add(fix.id())) {
							continue;
						}
						appliedCommitIds.add(fix.commit().id());
						PatchEngine.TreePatchResult res = PatchEngine.applyPatches(files, fix.commit().patches());
						files = res.files();
						conflicts.addAll(res.conflicts());
						steps.add("FIX(" + lc.nodeName() + "):" + fix.id());
						appliedFixes.add(fix.id().value());
						includedNodes.add(fix.id());
					}
				}
			}
		}

		return new SubsetVersionResult(
				requested,
				closure,
				new ArrayList<>(includedNodes),
				steps,
				appliedFixes,
				overlaps,
				conflicts,
				files
		);
	}

	/**
	 * Computes the exact before/after file snapshots and changed file list for a single commit or bug fix.
	 */
	public static FeatureSourceChanges sourceChangesForCommit(RepoState repo, NodeId commitOrFixId) {
		DeltaCommit commit = repo.findCommit(commitOrFixId.value())
				.orElseThrow(() -> new IllegalArgumentException("Unknown commit or fix id: " + commitOrFixId));
		Map<String, String> before = baseFilesBeforeCommit(repo, commitOrFixId);
		Map<String, String> after = PatchEngine.applyPatches(before, commit.patches()).files();
		Set<String> changed = new TreeSet<>();
		for (LinePatch p : commit.patches()) {
			changed.add(p.file());
		}
		return new FeatureSourceChanges(before, after, new ArrayList<>(changed));
	}

	/**
	 * Computes the combined before/after file snapshots and changed file list across all commits
	 * linked to a {@link PlannedFeature}.
	 */
	public static FeatureSourceChanges sourceChangesForPlannedFeature(RepoState repo, String plannedFeatureId) {
		List<RepoState.LinkedCommit> linked = repo.commitsForPlannedFeature(plannedFeatureId);
		if (linked.isEmpty()) {
			return new FeatureSourceChanges(Map.of(), Map.of(), List.of());
		}
		RepoState.LinkedCommit first = linked.get(0);
		Map<String, String> before = baseFilesBeforeCommit(repo, first.isBugFix() ? first.nodeId() : first.commit().id());
		Map<String, String> after = new LinkedHashMap<>(before);
		Set<String> changed = new TreeSet<>();
		for (RepoState.LinkedCommit lc : linked) {
			after = PatchEngine.applyPatches(after, lc.commit().patches()).files();
			for (LinePatch p : lc.commit().patches()) {
				changed.add(p.file());
			}
		}
		return new FeatureSourceChanges(before, after, new ArrayList<>(changed));
	}

	/**
	 * Materializes the exact base state immediately before a specific commit (or bug fix) was authored,
	 * which serves as the starting buffer for keystroke replay.
	 */
	public static Map<String, String> baseFilesBeforeCommit(RepoState repo, NodeId commitOrFixId) {
		for (FeatureNode f : repo.features().values()) {
			for (int i = 0; i < f.commits().size(); i++) {
				if (f.commits().get(i).id().equals(commitOrFixId)) {
					return materializeAt(repo, f.id(), i - 1, Mode.RAW).files();
				}
			}
		}
		for (BugFix fix : repo.fixes().values()) {
			if (fix.id().equals(commitOrFixId) || fix.commit().id().equals(commitOrFixId)) {
				return materialize(repo, fix.targetFeatureId(), Mode.RAW).files();
			}
		}
		throw new IllegalArgumentException("Unknown commit or fix id: " + commitOrFixId);
	}

	/**
	 * Linearizes all commits along the topological ancestor chain leading to targetFeatureId.
	 */
	public static List<HistoryPoint> linearHistory(RepoState repo, NodeId targetFeatureId) {
		List<FeatureNode> ancestors = resolveAncestors(repo, targetFeatureId);
		List<HistoryPoint> history = new ArrayList<>();
		for (FeatureNode feature : ancestors) {
			for (int i = 0; i < feature.commits().size(); i++) {
				history.add(new HistoryPoint(feature.id(), feature.name(), i, feature.commits().get(i)));
			}
		}
		return history;
	}
}
