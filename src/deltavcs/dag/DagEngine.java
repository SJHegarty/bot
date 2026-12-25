package deltavcs.dag;

import deltavcs.model.DeltaCommit;
import deltavcs.model.FeatureDag;
import deltavcs.model.FeatureNode;
import deltavcs.model.FeatureType;
import deltavcs.model.LinePatch;
import deltavcs.model.NodeId;
import deltavcs.model.PlannedFeature;
import deltavcs.model.RepoState;
import deltavcs.store.RepoStore;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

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
 * feature the selected node depends on, together with every subfeature owned by any of those
 * included features (recursively). A bug fix is simply a {@link FeatureNode} with
 * {@link FeatureType#BUG_FIX} and {@code parentFeatureId} pointing to the feature that introduced
 * the bug, so every node is applied in one uniform loop with zero special-casing.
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

	// ------------------------------------------------------------------------------------------
	// Persistent feature disabling (.deltavcs/DISABLED)
	// ------------------------------------------------------------------------------------------

	/** Explicitly disabled node / planned-feature IDs recorded in {@code <projectDir>/.deltavcs/DISABLED}. */
	public static Set<String> disabledNodeIds(Path projectDir) throws IOException {
		return RepoStore.loadDisabled(projectDir);
	}

	/**
	 * Resolves an ID to the DAG nodes it names: a node ID, a node name, or a planned-feature ID
	 * (every node owning a commit linked to that planned feature).
	 */
	public static Set<NodeId> resolveDisabledId(RepoState repo, String id) {
		Set<NodeId> out = new LinkedHashSet<>();
		if (id == null) {
			return out;
		}
		String key = id.trim();
		for (FeatureNode fn : repo.features().values()) {
			if (fn.id().value().equals(key) || fn.name().equals(key)) {
				out.add(fn.id());
			}
		}
		if (repo.featureDag().find(key).isPresent()) {
			for (RepoState.LinkedCommit lc : repo.commitsForPlannedFeature(key)) {
				out.add(lc.nodeId());
			}
		}
		return out;
	}

	/** Planned-feature IDs that the commits of {@code node} are linked to. */
	private static Set<String> plannedIdsOf(FeatureNode node) {
		Set<String> out = new LinkedHashSet<>();
		for (DeltaCommit c : node.commits()) {
			if (c.hasFeatureLink()) {
				out.add(c.featureId());
			}
		}
		return out;
	}

	/**
	 * Nodes that are disabled explicitly or transitively. A node is effectively disabled when it is named
	 * by an explicit entry, when its parent feature (owner of a subfeature) or any base is effectively
	 * disabled, or when a planned feature it is linked to depends (directly or transitively) on a planned
	 * feature whose linked nodes are all effectively disabled / which is itself explicitly disabled.
	 */
	public static Set<NodeId> effectivelyDisabledNodeIds(RepoState repo, Collection<String> explicitIds) {
		Set<NodeId> disabled = new LinkedHashSet<>();
		Set<String> explicitPlanned = new HashSet<>();
		for (String id : explicitIds) {
			disabled.addAll(resolveDisabledId(repo, id));
			if (id != null && repo.featureDag().find(id.trim()).isPresent()) {
				explicitPlanned.add(id.trim());
			}
		}
		FeatureDag dag = repo.featureDag();
		boolean changed = true;
		while (changed) {
			changed = false;
			// Planned features that are disabled: explicit, or every linked node disabled, or depending on a disabled one.
			Set<String> disabledPlanned = new HashSet<>(explicitPlanned);
			for (PlannedFeature pf : dag.features().values()) {
				List<RepoState.LinkedCommit> linked = repo.commitsForPlannedFeature(pf.id());
				if (!linked.isEmpty()) {
					boolean all = true;
					for (RepoState.LinkedCommit lc : linked) {
						if (!disabled.contains(lc.nodeId())) {
							all = false;
							break;
						}
					}
					if (all) {
						disabledPlanned.add(pf.id());
					}
				}
			}
			boolean grew = true;
			while (grew) {
				grew = false;
				for (PlannedFeature pf : dag.features().values()) {
					if (disabledPlanned.contains(pf.id())) {
						continue;
					}
					for (String dep : pf.dependsOn()) {
						if (disabledPlanned.contains(dep)) {
							disabledPlanned.add(pf.id());
							grew = true;
							break;
						}
					}
				}
			}
			for (FeatureNode fn : repo.features().values()) {
				if (disabled.contains(fn.id())) {
					continue;
				}
				boolean off = fn.parentFeatureId() != null && disabled.contains(fn.parentFeatureId());
				for (NodeId base : fn.bases()) {
					off |= disabled.contains(base);
				}
				for (String pf : plannedIdsOf(fn)) {
					off |= disabledPlanned.contains(pf);
				}
				if (off) {
					disabled.add(fn.id());
					changed = true;
				}
			}
		}
		return disabled;
	}

	/** Effectively disabled nodes (explicit + transitive) of the project stored at {@code projectDir}. */
	public static Set<NodeId> effectivelyDisabledNodeIds(Path projectDir) throws IOException {
		return effectivelyDisabledNodeIds(RepoStore.load(projectDir), RepoStore.loadDisabled(projectDir));
	}

	/** True when {@code id} (node ID, node name or planned-feature ID) names only effectively disabled nodes. */
	public static boolean isNodeDisabled(RepoState repo, Collection<String> explicitIds, String id) {
		Set<NodeId> nodes = resolveDisabledId(repo, id);
		if (nodes.isEmpty()) {
			return false;
		}
		Set<NodeId> off = effectivelyDisabledNodeIds(repo, explicitIds);
		return off.containsAll(nodes);
	}

	public static boolean isNodeDisabled(Path projectDir, String id) throws IOException {
		return isNodeDisabled(RepoStore.load(projectDir), RepoStore.loadDisabled(projectDir), id);
	}

	/** Records {@code id} as explicitly disabled in {@code .deltavcs/DISABLED} (without re-materializing). */
	public static void disableNode(Path projectDir, String id) throws IOException {
		RepoState repo = RepoStore.load(projectDir);
		if (resolveDisabledId(repo, id).isEmpty()) {
			throw new IllegalArgumentException("Unknown node or feature: " + id);
		}
		Set<String> ids = new TreeSet<>(RepoStore.loadDisabled(projectDir));
		ids.add(id.trim());
		RepoStore.saveDisabled(projectDir, ids);
	}

	/** Removes {@code id} from {@code .deltavcs/DISABLED} (without re-materializing). */
	public static void enableNode(Path projectDir, String id) throws IOException {
		Set<String> ids = new TreeSet<>(RepoStore.loadDisabled(projectDir));
		String key = id == null ? "" : id.trim();
		ids.remove(key);
		// Also drop entries that name the same nodes (e.g. the planned-feature ID of node n33).
		RepoState repo = RepoStore.load(projectDir);
		Set<NodeId> target = resolveDisabledId(repo, key);
		if (!target.isEmpty()) {
			ids.removeIf(other -> resolveDisabledId(repo, other).equals(target));
		}
		RepoStore.saveDisabled(projectDir, ids);
	}

	public static void disableFeature(Path projectDir, String id) throws IOException {
		disableNode(projectDir, id);
	}

	public static void enableFeature(Path projectDir, String id) throws IOException {
		enableNode(projectDir, id);
	}

	/**
	 * Active replay of the DAG select of {@code targetFeatureId}: the same topological order as
	 * {@link #materialize(RepoState, NodeId)}, skipping every effectively disabled node. Disabled
	 * {@code .dvcs} nodes stay intact in the repository; only the produced working tree changes.
	 */
	public static MaterializedState materializeActive(
			RepoState repo,
			NodeId targetFeatureId,
			Collection<String> explicitDisabledIds
	) {
		Set<NodeId> off = effectivelyDisabledNodeIds(repo, explicitDisabledIds);
		List<FeatureNode> selected = new ArrayList<>();
		for (FeatureNode fn : resolveSelection(repo, targetFeatureId, true)) {
			if (!off.contains(fn.id())) {
				selected.add(fn);
			}
		}
		FeatureNode target = repo.feature(targetFeatureId);
		return applyNodes(selected, targetFeatureId, target.commits().size() - 1);
	}

	/** Active replay of the project's HEAD select, honouring {@code .deltavcs/DISABLED}. */
	public static MaterializedState replayActive(Path projectDir) throws IOException {
		RepoState repo = RepoStore.load(projectDir);
		return materializeActive(repo, repo.headFeatureId(), RepoStore.loadDisabled(projectDir));
	}

	/**
	 * Replays the active (non-disabled) subset and writes the resulting working tree to disk:
		 * {@code resources/...} keys under {@code <projectDir>/resources/}, other keys under {@code <projectDir>/src/}.
	 * Tracked files that exist in the full HEAD select but not in the active subset are deleted; untracked
	 * files and {@code .deltavcs/} are never touched. Returns the active materialized state.
	 */
	public static MaterializedState materializeActive(Path projectDir) throws IOException {
		RepoState repo = RepoStore.load(projectDir);
		Set<String> explicit = RepoStore.loadDisabled(projectDir);
		MaterializedState active = materializeActive(repo, repo.headFeatureId(), explicit);
		if (!active.conflicts().isEmpty()) {
			throw new IOException("Active replay of " + projectDir + " has conflicts: " + active.conflicts());
		}
		MaterializedState full = materialize(repo, repo.headFeatureId());
		for (Map.Entry<String, String> e : active.files().entrySet()) {
			Path target = workingTreePath(projectDir, e.getKey());
			if (target == null) {
				continue;
			}
			Files.createDirectories(target.getParent());
			if (!Files.isRegularFile(target)
					|| !Files.readString(target, StandardCharsets.UTF_8).equals(e.getValue())) {
				Files.writeString(target, e.getValue(), StandardCharsets.UTF_8);
			}
		}
		for (String key : full.files().keySet()) {
			if (!active.files().containsKey(key)) {
				Path target = workingTreePath(projectDir, key);
				if (target != null) {
					Files.deleteIfExists(target);
				}
			}
		}
		return active;
	}

	/** Same key-to-path mapping as {@code studio.ProjectLoader.workingTreePath}. */
	private static Path workingTreePath(Path projectDir, String key) {
		boolean resource = key.startsWith("resources/") && key.length() > "resources/".length();
		Path base = projectDir.resolve(resource ? "resources" : "src").toAbsolutePath().normalize();
		String rel = resource ? key.substring("resources/".length()) : key;
		Path target = base.resolve(rel).normalize();
		return target.startsWith(base) && !target.equals(base) ? target : null;
	}

	/**
	 * Returns all direct base-ancestor features (including targetFeatureId) in deterministic
	 * topological order, without expanding owned subfeatures.
	 */
	public static List<FeatureNode> resolveAncestors(RepoState repo, NodeId targetFeatureId) {
		List<FeatureNode> ordered = new ArrayList<>();
		Set<NodeId> visited = new HashSet<>();
		Set<NodeId> visiting = new HashSet<>();
		collectAncestors(repo, targetFeatureId, visiting, visited, ordered);
		return ordered;
	}

	private static void collectAncestors(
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
			collectAncestors(repo, baseId, visiting, visited, ordered);
		}
		visiting.remove(id);
		visited.add(id);
		ordered.add(node);
	}

	/**
	 * Resolves the full DAG select for targetFeatureId: every transitive base dependency plus
	 * every subfeature owned by any included feature (recursively), in deterministic topological order.
	 */
	public static List<FeatureNode> resolveSelection(
			RepoState repo,
			NodeId targetFeatureId,
			boolean includeTargetSubfeatures
	) {
		List<FeatureNode> ordered = new ArrayList<>();
		Set<NodeId> visited = new HashSet<>();
		Set<NodeId> visiting = new HashSet<>();
		collectSelection(repo, targetFeatureId, targetFeatureId, includeTargetSubfeatures, visiting, visited, ordered);
		return ordered;
	}

	private static void collectSelection(
			RepoState repo,
			NodeId id,
			NodeId targetFeatureId,
			boolean includeTargetSubfeatures,
			Set<NodeId> visiting,
			Set<NodeId> visited,
			List<FeatureNode> ordered
	) {
		if (visited.contains(id)) {
			return;
		}
		FeatureNode node = repo.feature(id);
		// If selecting a subfeature directly before its owner has been visited, visit the owner first
		// so the owner, its dependencies, and its subfeatures are ordered topologically.
		if (node.parentFeatureId() != null && !visited.contains(node.parentFeatureId())) {
			collectSelection(repo, node.parentFeatureId(), targetFeatureId, true, visiting, visited, ordered);
			if (visited.contains(id)) {
				return;
			}
		}
		if (!visiting.add(id)) {
			throw new IllegalStateException("Cycle detected in feature DAG at " + id);
		}
		for (NodeId baseId : node.bases()) {
			collectSelection(repo, baseId, targetFeatureId, includeTargetSubfeatures, visiting, visited, ordered);
		}
		visiting.remove(id);
		visited.add(id);
		ordered.add(node);

		boolean expandSubs = !id.equals(targetFeatureId) || includeTargetSubfeatures;
		if (expandSubs) {
			for (FeatureNode sub : repo.subfeaturesOf(id)) {
				collectSelection(repo, sub.id(), targetFeatureId, includeTargetSubfeatures, visiting, visited, ordered);
			}
		}
	}

	/**
	 * Selects targetFeatureId on the DAG: materializes the full tip of targetFeatureId together with
	 * every feature it depends on and every subfeature owned by any of those included features.
	 */
	public static MaterializedState materialize(RepoState repo, NodeId targetFeatureId) {
		FeatureNode target = repo.feature(targetFeatureId);
		int lastIdx = target.commits().size() - 1;
		return materializeAt(repo, targetFeatureId, lastIdx);
	}

	/**
	 * Selects targetFeatureId up to a specific commitIndex (inclusive; -1 means base only).
	 * Every dependency of targetFeatureId is included, and every subfeature owned by an included
	 * feature is applied in the same uniform loop (the target's own subfeatures once at least one
	 * of its commits is included).
	 */
	public static MaterializedState materializeAt(
			RepoState repo,
			NodeId targetFeatureId,
			int commitIndex
	) {
		List<FeatureNode> selected = resolveSelection(repo, targetFeatureId, commitIndex >= 0);
		return applyNodes(selected, targetFeatureId, commitIndex);
	}

	private static MaterializedState applyNodes(
			List<FeatureNode> nodes,
			NodeId targetFeatureId,
			int commitIndex
	) {
		Map<String, String> files = new LinkedHashMap<>();
		List<String> steps = new ArrayList<>();
		List<String> appliedFixes = new ArrayList<>();
		List<String> conflicts = new ArrayList<>();

		for (FeatureNode node : nodes) {
			boolean isTarget = node.id().equals(targetFeatureId);
			int maxCommit = isTarget
					? Math.min(commitIndex, node.commits().size() - 1)
					: node.commits().size() - 1;

			for (int c = 0; c <= maxCommit; c++) {
				DeltaCommit commit = node.commits().get(c);
				PatchEngine.TreePatchResult res = PatchEngine.applyPatches(files, commit.patches());
				files = res.files();
				conflicts.addAll(res.conflicts());
				steps.add(stepLabel(node, commit));
			}

			if (node.isBugFix() && maxCommit >= 0) {
				appliedFixes.add(node.id().value());
			}
		}

		return new MaterializedState(files, steps, appliedFixes, conflicts);
	}

	private static String stepLabel(FeatureNode node, DeltaCommit commit) {
		if (node.isSubfeature()) {
			return node.type().name() + "(" + node.parentFeatureId().value() + "):" + node.id().value();
		}
		return node.name() + ":" + commit.id();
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
	 * between independent features, and materializes the resulting working tree. Every subfeature
	 * owned by any included feature node is incorporated recursively.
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

		// 2. Apply linked commits and recursively owned subfeatures in topological Feature DAG order.
		Map<String, String> files = new LinkedHashMap<>();
		List<String> steps = new ArrayList<>();
		List<String> appliedFixes = new ArrayList<>();
		List<String> conflicts = new ArrayList<>();
		Set<NodeId> includedNodes = new LinkedHashSet<>();
		Set<NodeId> appliedCommitIds = new HashSet<>();
		Set<NodeId> recordedFixes = new HashSet<>();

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
				if (lc.isBugFix() && recordedFixes.add(lc.nodeId())) {
					appliedFixes.add(lc.nodeId().value());
				}
			}

			// Include all subfeatures owned by any FeatureNode introduced by this planned feature.
			for (RepoState.LinkedCommit lc : linked) {
				for (FeatureNode sub : collectSubfeaturesRecursive(repo, lc.nodeId())) {
					for (DeltaCommit sc : sub.commits()) {
						if (!appliedCommitIds.add(sc.id())) {
							continue;
						}
						PatchEngine.TreePatchResult res = PatchEngine.applyPatches(files, sc.patches());
						files = res.files();
						conflicts.addAll(res.conflicts());
						steps.add(stepLabel(sub, sc));
						includedNodes.add(sub.id());
					}
					if (sub.isBugFix() && recordedFixes.add(sub.id())) {
						appliedFixes.add(sub.id().value());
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

	private static List<FeatureNode> collectSubfeaturesRecursive(RepoState repo, NodeId parentId) {
		List<FeatureNode> out = new ArrayList<>();
		Set<NodeId> seen = new HashSet<>();
		collectSubfeaturesDfs(repo, parentId, seen, out);
		return out;
	}

	private static void collectSubfeaturesDfs(
			RepoState repo,
			NodeId parentId,
			Set<NodeId> seen,
			List<FeatureNode> out
	) {
		for (FeatureNode sub : repo.subfeaturesOf(parentId)) {
			if (seen.add(sub.id())) {
				out.add(sub);
				collectSubfeaturesDfs(repo, sub.id(), seen, out);
			}
		}
	}

	/**
	 * Computes the exact before/after file snapshots and changed file list for a single commit or node.
	 */
	public static FeatureSourceChanges sourceChangesForCommit(RepoState repo, NodeId commitOrNodeId) {
		DeltaCommit commit = repo.findCommit(commitOrNodeId.value())
				.orElseThrow(() -> new IllegalArgumentException("Unknown commit or node id: " + commitOrNodeId));
		Map<String, String> before = baseFilesBeforeCommit(repo, commitOrNodeId);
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
		Map<String, String> before = baseFilesBeforeCommit(repo, first.commit().id());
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
	 * Returns the base state immediately before a specific commit (or subfeature) was authored,
	 * which serves as the starting buffer for keystroke replay and for the commit's own diff.
	 */
	public static Map<String, String> baseFilesBeforeCommit(RepoState repo, NodeId commitOrNodeId) {
		for (FeatureNode f : repo.features().values()) {
			for (int i = 0; i < f.commits().size(); i++) {
				if (f.commits().get(i).id().equals(commitOrNodeId)) {
					return baseFilesBeforeNodeCommit(repo, f, i);
				}
			}
		}
		for (FeatureNode f : repo.features().values()) {
			if (f.id().equals(commitOrNodeId) && !f.commits().isEmpty()) {
				return baseFilesBeforeNodeCommit(repo, f, f.commits().size() - 1);
			}
		}
		throw new IllegalArgumentException("Unknown commit or node id: " + commitOrNodeId);
	}

	private static Map<String, String> baseFilesBeforeNodeCommit(RepoState repo, FeatureNode node, int commitIndex) {
		if (!node.isSubfeature()) {
			return authoredStateAt(repo, node.id(), commitIndex - 1);
		}
		RepoState prior = withoutSubfeatureAndLaterSiblings(repo, node);
		Map<String, String> files = materialize(prior, node.parentFeatureId()).files();
		for (int c = 0; c < commitIndex; c++) {
			files = PatchEngine.applyPatches(files, node.commits().get(c).patches()).files();
		}
		return files;
	}

	/**
	 * Authored history state up to commitIndex (inclusive; -1 means base only) of a top-level
	 * feature node along its direct base chain. Used as the base for replaying recorded keystrokes
	 * and showing the change a commit itself made.
	 */
	public static Map<String, String> authoredStateAt(RepoState repo, NodeId targetFeatureId, int commitIndex) {
		return applyNodes(resolveAncestors(repo, targetFeatureId), targetFeatureId, commitIndex).files();
	}

	/**
	 * Authored history state at the full tip of targetFeatureId along its direct base chain.
	 */
	public static Map<String, String> authoredState(RepoState repo, NodeId targetFeatureId) {
		FeatureNode target = repo.feature(targetFeatureId);
		return authoredStateAt(repo, targetFeatureId, target.commits().size() - 1);
	}

	/**
	 * Starting buffer for replaying the keystrokes of the last commit of a feature or subfeature node.
	 */
	public static Map<String, String> replayBaseForFeature(RepoState repo, NodeId featureId) {
		FeatureNode f = repo.feature(featureId);
		if (f.commits().isEmpty()) {
			return f.isSubfeature()
					? materialize(withoutSubfeatureAndLaterSiblings(repo, f), f.parentFeatureId()).files()
					: authoredStateAt(repo, featureId, -1);
		}
		return baseFilesBeforeCommit(repo, f.commits().get(f.commits().size() - 1).id());
	}

	/**
	 * Expected resulting buffer after replaying the last commit of a feature or subfeature node.
	 */
	public static Map<String, String> replayExpectedForFeature(RepoState repo, NodeId featureId) {
		FeatureNode f = repo.feature(featureId);
		if (!f.isSubfeature()) {
			return authoredState(repo, featureId);
		}
		Map<String, String> base = replayBaseForFeature(repo, featureId);
		if (f.commits().isEmpty()) {
			return base;
		}
		DeltaCommit last = f.commits().get(f.commits().size() - 1);
		return PatchEngine.applyPatches(base, last.patches()).files();
	}

	/**
	 * Rebases an edit made on the built (DAG-selected) tree of baseFeatureId onto that node's
	 * authored history, so the stored commit stays a delta against the authored lineage that
	 * replay and later DAG selects expect. Files untouched by subfeatures are copied as-is.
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

	private static RepoState withoutSubfeatureAndLaterSiblings(RepoState repo, FeatureNode target) {
		Set<NodeId> toRemove = new HashSet<>();
		boolean found = false;
		for (FeatureNode sibling : repo.subfeaturesOf(target.parentFeatureId())) {
			if (sibling.id().equals(target.id())) {
				found = true;
			}
			if (found) {
				toRemove.add(sibling.id());
				for (FeatureNode nested : collectSubfeaturesRecursive(repo, sibling.id())) {
					toRemove.add(nested.id());
				}
			}
		}
		Map<NodeId, FeatureNode> remaining = new LinkedHashMap<>();
		for (Map.Entry<NodeId, FeatureNode> e : repo.features().entrySet()) {
			if (!toRemove.contains(e.getKey())) {
				remaining.put(e.getKey(), e.getValue());
			}
		}
		NodeId head = remaining.containsKey(repo.headFeatureId())
				? repo.headFeatureId()
				: target.parentFeatureId();
		return new RepoState(remaining, head, repo.featureDag());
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
