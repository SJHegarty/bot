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
 * Resolves the feature DAG in topological order and materializes working trees.
 *
 * <p>Materializing (building) a node is a <em>select</em> on the DAG: the result contains every
 * feature the selected node depends on, plus every bug fix attached to any of those included
 * features. There is no separate mode; a fix belongs to the feature that introduced the bug, so
 * any build that includes that feature automatically incorporates the fix. The same rule applies
 * to arbitrary subsets of {@link PlannedFeature}s from a project's {@link FeatureDag}.
 */
public final class DagEngine {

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
	 * Selects targetFeatureId on the DAG: materializes the full tip of targetFeatureId together with
	 * every feature it depends on and every bug fix attached to any of those included features.
	 */
	public static MaterializedState materialize(RepoState repo, NodeId targetFeatureId) {
		FeatureNode target = repo.feature(targetFeatureId);
		int lastIdx = target.commits().size() - 1;
		return materializeAt(repo, targetFeatureId, lastIdx);
	}

	/**
	 * Selects targetFeatureId up to a specific commitIndex (inclusive; -1 means base only).
	 * Every dependency of targetFeatureId is included, and every bug fix attached to an included
	 * feature is folded in automatically (the target's own fixes once at least one of its commits
	 * is included).
	 */
	public static MaterializedState materializeAt(
			RepoState repo,
			NodeId targetFeatureId,
			int commitIndex
	) {
		return walk(repo, targetFeatureId, commitIndex, true);
	}

	/**
	 * Walks the dependency chain exactly as {@link #materializeAt} does, optionally folding in the
	 * bug fixes attached to the included features.
	 *
	 * <p>Recorded commits and their keystroke tapes are deltas against the history as it was
	 * authored, before attached fixes are folded in. Replaying a tape, or showing the change a
	 * commit itself made, therefore starts from that authored base ({@code foldFixes == false}).
	 * This is an internal reconstruction detail, not a user-selectable build mode: every build,
	 * checkout and bisect step uses the DAG select with fixes folded in.
	 */
	private static MaterializedState walk(
			RepoState repo,
			NodeId targetFeatureId,
			int commitIndex,
			boolean foldFixes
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

			// Any feature that has at least one commit applied automatically folds in
			// all bug fixes attached directly to it.
			if (foldFixes && maxCommit >= 0) {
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
	 * between independent features, and materializes the resulting working tree. As with any DAG
	 * select, every bug fix attached to a feature node introduced by an included feature is folded in.
	 */
	public static SubsetVersionResult materializeFeatureSubset(
			RepoState repo,
			Collection<String> selectedFeatureIds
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

			// Fold in bug fixes attached to any FeatureNode introduced by this feature.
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
	 * Returns the base state immediately before a specific commit (or bug fix) was authored,
	 * which serves as the starting buffer for keystroke replay and for the commit's own diff.
	 *
	 * <p>A feature commit's tape was recorded against the authored history (attached fixes not yet
	 * folded in), so its base is the authored state just before it. A bug fix is authored on top of
	 * the built (DAG-selected) state of the feature it fixes, so its base is that feature's select
	 * with every other attached fix folded in but not the fix itself.
	 */
	public static Map<String, String> baseFilesBeforeCommit(RepoState repo, NodeId commitOrFixId) {
		for (FeatureNode f : repo.features().values()) {
			for (int i = 0; i < f.commits().size(); i++) {
				if (f.commits().get(i).id().equals(commitOrFixId)) {
					return authoredStateAt(repo, f.id(), i - 1);
				}
			}
		}
		for (BugFix fix : repo.fixes().values()) {
			if (fix.id().equals(commitOrFixId) || fix.commit().id().equals(commitOrFixId)) {
				return materialize(withoutFix(repo, fix.id()), fix.targetFeatureId()).files();
			}
		}
		throw new IllegalArgumentException("Unknown commit or fix id: " + commitOrFixId);
	}

	/**
	 * Authored history state up to commitIndex (inclusive; -1 means base only) of targetFeatureId:
	 * the dependency chain with attached bug fixes not folded in. Used only as the base for
	 * replaying recorded keystrokes and for showing the change a commit itself made.
	 */
	public static Map<String, String> authoredStateAt(RepoState repo, NodeId targetFeatureId, int commitIndex) {
		return walk(repo, targetFeatureId, commitIndex, false).files();
	}

	/**
	 * Authored history state at the full tip of targetFeatureId (attached bug fixes not folded in).
	 */
	public static Map<String, String> authoredState(RepoState repo, NodeId targetFeatureId) {
		FeatureNode target = repo.feature(targetFeatureId);
		return authoredStateAt(repo, targetFeatureId, target.commits().size() - 1);
	}

	/**
	 * Starting buffer for replaying the keystrokes of the last commit of a feature node.
	 */
	public static Map<String, String> replayBaseForFeature(RepoState repo, NodeId featureId) {
		FeatureNode f = repo.feature(featureId);
		if (f.commits().isEmpty()) {
			return authoredStateAt(repo, featureId, -1);
		}
		return baseFilesBeforeCommit(repo, f.commits().get(f.commits().size() - 1).id());
	}

	/**
	 * Rebases an edit made on the built (DAG-selected) tree of baseFeatureId onto that node's
	 * authored history, so the stored commit stays a delta against the authored lineage that
	 * replay and later DAG selects expect. Files untouched by attached fixes are copied as-is.
	 */
	public static Map<String, String> rebaseOntoAuthoredHistory(
			RepoState repo,
			NodeId baseFeatureId,
			Map<String, String> editedFiles
	) {
		Map<String, String> built = materialize(repo, baseFeatureId).files();
		Map<String, String> authored = new LinkedHashMap<>(authoredState(repo, baseFeatureId));
		Set<String> paths = new TreeSet<>(editedFiles.keySet());
		paths.addAll(built.keySet());
		for (String path : paths) {
			String edited = editedFiles.get(path);
			String builtText = built.get(path);
			if (edited == null) {
				if (builtText != null) {
					authored.remove(path);
				}
				continue;
			}
			if (edited.equals(builtText)) {
				continue;
			}
			String authoredText = authored.get(path);
			if (builtText == null || authoredText == null || authoredText.equals(builtText)) {
				authored.put(path, edited);
				continue;
			}
			LinePatch delta = PatchEngine.diff(path, builtText, edited);
			authored.put(path, PatchEngine.apply(authoredText, delta).text());
		}
		return authored;
	}

	private static RepoState withoutFix(RepoState repo, NodeId fixId) {
		Map<NodeId, BugFix> fixes = new LinkedHashMap<>(repo.fixes());
		fixes.remove(fixId);
		return new RepoState(repo.features(), fixes, repo.headFeatureId(), repo.featureDag());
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
