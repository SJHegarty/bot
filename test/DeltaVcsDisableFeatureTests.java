import deltavcs.dag.DagEngine;
import deltavcs.model.FeatureNode;
import deltavcs.model.NodeId;
import deltavcs.model.RepoState;
import deltavcs.store.RepoStore;
import studio.ProjectLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Persistent feature disabling ({@code .deltavcs/DISABLED}): disabling Liero 1⅓'s OKLCH colour wheel (n33)
 * transitively disables n34, materializes the original RGB cosine wheel without a revert commit, and
 * re-enabling restores the OKLCH wheel. Also checks the live project state.
 */
final class DeltaVcsDisableFeatureTests {

	private DeltaVcsDisableFeatureTests() {}

	static void verifyDisableFeature(Path workspaceRoot) throws Exception {
		Path live = workspaceRoot.resolve("projects").resolve("liero-1-third");
		Path tmp = Files.createTempDirectory("deltavcs-disable-test-");
		try {
			Path proj = tmp.resolve("liero-1-third");
			copyTree(live, proj);
			Files.deleteIfExists(proj.resolve(".deltavcs").resolve("DISABLED"));

			RepoState repo = RepoStore.load(proj);
			NodeId head = repo.headFeatureId();
			Map<String, String> tip = DagEngine.materialize(repo, head).files();
			TestSupport.check(tip.get("LieroSettings.java").contains("WHEEL_LIGHTNESS"),
					"temp copy starts at the full tip with the OKLCH wheel");
			DagEngine.materializeActive(proj);
			TestSupport.check(Files.readString(proj.resolve("src/LieroSettings.java")).equals(tip.get("LieroSettings.java")),
					"with nothing disabled, materializeActive reproduces the full tip");
			TestSupport.check(!Files.exists(proj.resolve(".deltavcs").resolve("DISABLED")),
					"no .deltavcs/DISABLED file while nothing is disabled");

			// Disable n33.
			DagEngine.disableFeature(proj, "n33");
			TestSupport.check(DagEngine.disabledNodeIds(proj).equals(Set.of("n33")),
					"DISABLED records exactly n33 (got " + DagEngine.disabledNodeIds(proj) + ")");
			TestSupport.check(Files.readAllLines(proj.resolve(".deltavcs").resolve("DISABLED")).equals(java.util.List.of("n33")),
					".deltavcs/DISABLED lists n33 on its own line");
			Set<NodeId> off = DagEngine.effectivelyDisabledNodeIds(proj);
			TestSupport.check(off.equals(Set.of(NodeId.of("n33"), NodeId.of("n34"))),
					"disabling n33 transitively disables n34 (got " + off + ")");
			TestSupport.check(DagEngine.isNodeDisabled(proj, "n34")
					&& DagEngine.isNodeDisabled(proj, "feat-liero13-peak-uniform-chroma-colour-wheel"),
					"n34 and its planned feature are effectively disabled");
			TestSupport.check(!DagEngine.isNodeDisabled(proj, "n32"), "n32 stays enabled");

			DagEngine.MaterializedState active = DagEngine.materializeActive(proj);
			TestSupport.check(active.conflicts().isEmpty(), "active replay has zero conflicts: " + active.conflicts());
			String disk = Files.readString(proj.resolve("src/LieroSettings.java"));
			TestSupport.check(disk.equals(active.files().get("LieroSettings.java")), "disk LieroSettings.java matches active replay");
			TestSupport.check(disk.contains("wheelComponent(Math.sin(theta))") && !disk.contains("WHEEL_LIGHTNESS")
					&& !disk.contains("OkLab"), "disabling n33 materializes the original RGB cosine wheel");
			Map<String, String> diskTree = ProjectLoader.readWorkingTree(proj);
			TestSupport.check(diskTree.equals(active.files()), "whole working tree matches the active n0..n32 replay");
			TestSupport.check(Files.isRegularFile(proj.resolve(".deltavcs/features/n33.dvcs"))
					&& Files.isRegularFile(proj.resolve(".deltavcs/features/n34.dvcs")),
					"n33.dvcs and n34.dvcs stay in the DAG while disabled");
			RepoState after = RepoStore.load(proj);
			TestSupport.check(after.features().containsKey(NodeId.of("n33")) && after.features().containsKey(NodeId.of("n34")),
					"disabled nodes remain loadable from the DAG");
			TestSupport.check(DagEngine.materialize(after, head).conflicts().isEmpty()
					&& DagEngine.materialize(after, head).files().equals(tip),
					"full DAG still replays to the tip without conflicts while n33 is disabled");

			// Re-enable n33.
			DagEngine.enableFeature(proj, "n33");
			TestSupport.check(DagEngine.disabledNodeIds(proj).isEmpty()
					&& !Files.exists(proj.resolve(".deltavcs").resolve("DISABLED")),
					"re-enabling n33 removes it from .deltavcs/DISABLED (file removed)");
			TestSupport.check(DagEngine.effectivelyDisabledNodeIds(proj).isEmpty(), "n33 and n34 are enabled again");
			DagEngine.MaterializedState restored = DagEngine.materializeActive(proj);
			TestSupport.check(restored.conflicts().isEmpty() && restored.files().equals(tip),
					"re-enabling restores the full tip replay");
			TestSupport.check(Files.readString(proj.resolve("src/LieroSettings.java")).equals(tip.get("LieroSettings.java")),
					"re-enabling re-materializes the OKLCH LieroSettings.java");

			// Explicitly disabling n34 as well keeps n34 disabled after n33 is re-enabled.
			DagEngine.disableNode(proj, "n33");
			DagEngine.disableNode(proj, "n34");
			DagEngine.enableNode(proj, "n33");
			TestSupport.check(DagEngine.effectivelyDisabledNodeIds(proj).equals(Set.of(NodeId.of("n34"))),
					"explicitly disabled n34 stays disabled after re-enabling n33");
			DagEngine.enableNode(proj, "n34");
			TestSupport.check(!Files.exists(proj.resolve(".deltavcs").resolve("DISABLED")), "DISABLED removed when empty");
		} finally {
			TestSupport.deleteRecursive(tmp);
		}

		// Live project: n33 disabled, n34 transitively disabled, DAG intact, disk == active replay.
		Path disabledFile = live.resolve(".deltavcs").resolve("DISABLED");
		TestSupport.check(Files.isRegularFile(disabledFile), "live projects/liero-1-third/.deltavcs/DISABLED exists");
		Set<String> explicit = RepoStore.loadDisabled(live);
		TestSupport.check(explicit.equals(Set.of("n33")), "live DISABLED lists n33 (got " + explicit + ")");
		TestSupport.check(Files.readString(disabledFile, StandardCharsets.UTF_8).equals("n33\n"), "live DISABLED content is 'n33'");
		Set<NodeId> liveOff = DagEngine.effectivelyDisabledNodeIds(live);
		TestSupport.check(liveOff.equals(Set.of(NodeId.of("n33"), NodeId.of("n34"))),
				"live n34 is transitively disabled (got " + liveOff + ")");
		TestSupport.check(Files.isRegularFile(live.resolve(".deltavcs/features/n33.dvcs"))
				&& Files.isRegularFile(live.resolve(".deltavcs/features/n34.dvcs")),
				"live n33.dvcs and n34.dvcs are preserved in the DAG");
		RepoState liveRepo = RepoStore.load(live);
		DagEngine.MaterializedState liveFull = DagEngine.materialize(liveRepo, liveRepo.headFeatureId());
		TestSupport.check(liveFull.conflicts().isEmpty() && liveFull.files().get("LieroSettings.java").contains("WHEEL_LIGHTNESS"),
				"live full DAG (n0..tip) still replays to the OKLCH tip without conflicts");
		DagEngine.MaterializedState liveActive = DagEngine.replayActive(live);
		TestSupport.check(liveActive.conflicts().isEmpty(), "live active replay has zero conflicts");
		Map<String, String> liveDisk = ProjectLoader.readWorkingTree(live);
		TestSupport.check(liveDisk.equals(liveActive.files()), "live on-disk working tree matches the active n0..n32 replay byte-for-byte");
		String liveSettings = Files.readString(live.resolve("src/LieroSettings.java"));
		TestSupport.check(liveSettings.contains("wheelComponent(Math.sin(theta))") && !liveSettings.contains("OkLab"),
				"live LieroSettings.java is the original RGB cosine wheel");
		System.out.println("[PASS] DeltaVCS persistent feature disabling (.deltavcs/DISABLED): n33 disabled, n34 transitive, original RGB wheel materialized");
	}

	private static void copyTree(Path from, Path to) throws Exception {
		try (Stream<Path> s = Files.walk(from)) {
			for (Path p : s.sorted().toList()) {
				Path target = to.resolve(from.relativize(p).toString());
				if (Files.isDirectory(p)) {
					Files.createDirectories(target);
				} else {
					Files.createDirectories(target.getParent());
					Files.copy(p, target, StandardCopyOption.REPLACE_EXISTING);
				}
			}
		}
	}
}
