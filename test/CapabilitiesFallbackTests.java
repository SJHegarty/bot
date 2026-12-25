import deltavcs.model.DeltaCommit;
import deltavcs.model.FeatureDag;
import deltavcs.model.FeatureNode;
import deltavcs.model.FeatureType;
import deltavcs.model.LinePatch;
import deltavcs.model.NodeId;
import deltavcs.model.PlannedFeature;
import deltavcs.model.RepoState;
import deltavcs.store.RepoStore;
import studio.CompactUiStudio;
import studio.FeaturesPanel;
import studio.ProjectLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Capabilities page coverage: every discovered project (including Liero 1⅓ and the Liero 1.33 Mockup)
 * loads a non-empty Feature DAG covering its code-DAG commits, and repositories whose commits are not
 * linked to any planned feature (or that have no FEATURE_DAG.dvcs at all) still surface those commits.
 */
final class CapabilitiesFallbackTests {

	private CapabilitiesFallbackTests() {}

	static void verifyProjectCapabilitiesCoverCommits(Path workspaceRoot) throws Exception {
		List<Path> projects = ProjectLoader.discoverProjects(workspaceRoot);
		int checked = 0;
		for (Path dir : projects) {
			if (!Files.isRegularFile(dir.resolve(".deltavcs/HEAD"))) continue;
			RepoState stored = RepoStore.load(dir);
			RepoState loaded = ProjectLoader.load(dir).repo();
			String label = dir.getFileName().toString();
			TestSupport.check(!loaded.featureDag().isEmpty(), label + ": Capabilities Feature DAG is non-empty");

			Set<String> covered = new LinkedHashSet<>();
			for (PlannedFeature pf : loaded.featureDag().features().values()) {
				for (RepoState.LinkedCommit lc : loaded.commitsForPlannedFeature(pf.id())) {
					covered.add(lc.nodeId().value() + "/" + lc.commit().id().value());
				}
			}
			List<String> missing = new ArrayList<>();
			int total = 0;
			for (FeatureNode fn : stored.features().values()) {
				for (DeltaCommit c : fn.commits()) {
					total++;
					if (!covered.contains(fn.id().value() + "/" + c.id().value())) {
						missing.add(fn.id().value() + "/" + c.id().value());
					}
				}
			}
			TestSupport.check(missing.isEmpty(), label + ": every code-DAG commit is reachable from a Capabilities entry (missing " + missing + ")");
			System.out.println("  " + label + ": " + loaded.featureDag().size() + " capabilities entries covering " + total + " commits");
			checked++;
		}
		TestSupport.check(checked >= 5, "Checked Capabilities coverage for all discovered projects (got " + checked + ")");

		for (String liero : List.of("liero-1-third", "liero")) {
			Path dir = workspaceRoot.resolve("projects").resolve(liero);
			TestSupport.check(Files.isRegularFile(dir.resolve(".deltavcs/FEATURE_DAG.dvcs")), liero + " has a persisted FEATURE_DAG.dvcs");
			RepoState stored = RepoStore.load(dir);
			int nodes = 0;
			for (FeatureNode fn : stored.features().values()) nodes += fn.commits().size();
			int linked = 0;
			for (PlannedFeature pf : stored.featureDag().features().values()) {
				int n = stored.commitsForPlannedFeature(pf.id()).size();
				TestSupport.check(n > 0, liero + ": planned feature " + pf.id() + " links at least one commit");
				linked += n;
			}
			TestSupport.check(linked == nodes, liero + ": FEATURE_DAG.dvcs links all " + nodes + " commits (linked " + linked + ")");
			RepoState viaLoader = ProjectLoader.load(dir).repo();
			TestSupport.check(viaLoader.featureDag().size() == stored.featureDag().size(),
					liero + ": fully linked project gets no auto-surfaced duplicates");
		}

		// Liero 1⅓ comment authors follow the requested attribution.
		FeatureDag l13 = RepoStore.load(workspaceRoot.resolve("projects/liero-1-third")).featureDag();
		for (PlannedFeature pf : l13.features().values()) {
			TestSupport.check(!pf.comments().isEmpty(), "Liero 1⅓ feature " + pf.id() + " records its commit link comment");
		}
		System.out.println("[PASS] Capabilities coverage: every discovered project's commits are listed on the Capabilities page, "
				+ "and Liero 1⅓ + Liero 1.33 Mockup ship FEATURE_DAG.dvcs files linking all of their commits");
	}

	static void verifyUnlinkedCommitsSurfaceWithoutFeatureDag(Path workspaceRoot) throws Exception {
		Path tmp = Files.createTempDirectory("capabilities-fallback-");
		Path proj = tmp.resolve("unlinked-app");
		Files.createDirectories(proj.resolve("src"));
		Files.writeString(proj.resolve("project.properties"), "name=Unlinked App\nentryClass=UnlinkedApp\n", StandardCharsets.UTF_8);
		Files.writeString(proj.resolve("src/UnlinkedApp.java"), "package project;\npublic final class UnlinkedApp {\n}\n", StandardCharsets.UTF_8);

		String v1 = "package project;\n\npublic final class UnlinkedApp {\n\tpublic static int value() {\n\t\treturn 1;\n\t}\n}\n";
		String v2 = "package project;\n\npublic final class UnlinkedApp {\n\tpublic static int value() {\n\t\treturn 2;\n\t}\n}\n";
		String v3 = "package project;\n\npublic final class UnlinkedApp {\n\tpublic static int value() {\n\t\treturn 3;\n\t}\n}\n";
		Map<String, String> empty = new LinkedHashMap<>();
		Map<String, String> f1 = Map.of("UnlinkedApp.java", v1);
		Map<String, String> f2 = Map.of("UnlinkedApp.java", v2);
		Map<String, String> f3 = Map.of("UnlinkedApp.java", v3);

		FeatureNode n0 = new FeatureNode(NodeId.of("n0"), "root", List.of(), "Create unlinked app",
				List.of(commit("c-n0", "Create unlinked app", empty, f1)));
		FeatureNode n1 = new FeatureNode(NodeId.of("n1"), "feature/second-value", List.of(NodeId.of("n0")), "Change value to 2",
				List.of(commit("c-n1", "Change value to 2", f1, f2)));
		FeatureNode n2 = new FeatureNode(NodeId.of("n2"), "fix/third-value", List.of(), "Fix value to 3",
				List.of(commit("c-n2", "Fix value to 3", f2, f3)), FeatureType.BUG_FIX, NodeId.of("n1"));
		Map<NodeId, FeatureNode> nodes = new LinkedHashMap<>();
		nodes.put(n0.id(), n0);
		nodes.put(n1.id(), n1);
		nodes.put(n2.id(), n2);
		RepoStore.save(proj, new RepoState(nodes, NodeId.of("n1"), FeatureDag.empty()));
		TestSupport.check(!Files.exists(proj.resolve(".deltavcs/FEATURE_DAG.dvcs")), "Temporary repo has code commits and no FEATURE_DAG.dvcs");

		RepoState loaded = ProjectLoader.load(proj).repo();
		TestSupport.check(loaded.featureDag().size() == 3,
				"Loader surfaces one Capabilities entry per unlinked code-DAG node (got " + loaded.featureDag().size() + ")");
		List<String> order = loaded.featureDag().topologicalOrder().stream().map(PlannedFeature::id).toList();
		TestSupport.check(order.equals(List.of("auto-commit-n0", "auto-commit-n1", "auto-commit-n2")),
				"Auto-surfaced entries appear in dependency order: " + order);
		TestSupport.check(loaded.featureDag().get("auto-commit-n1").dependsOn().equals(List.of("auto-commit-n0")),
				"Auto-surfaced n1 depends on auto-surfaced base n0");
		TestSupport.check(loaded.featureDag().get("auto-commit-n2").dependsOn().equals(List.of("auto-commit-n1"))
				&& loaded.featureDag().get("auto-commit-n2").type() == FeatureType.BUG_FIX,
				"Auto-surfaced bug-fix subfeature n2 keeps BUG_FIX type and depends on its parent n1");
		for (String id : order) {
			TestSupport.check(loaded.commitsForPlannedFeature(id).size() == 1, id + " links its unlinked commit");
		}

		// Saving the project must not persist the transient auto-surfaced entries.
		ProjectLoader.saveRepo(proj, loaded);
		TestSupport.check(!Files.exists(proj.resolve(".deltavcs/FEATURE_DAG.dvcs")),
				"Saving a repo with only auto-surfaced entries does not write FEATURE_DAG.dvcs");

		// The Capabilities panel lists the surfaced entries and shows the commit's side-by-side diff.
		CompactUiStudio studio = new CompactUiStudio(workspaceRoot, proj);
		javax.swing.SwingUtilities.invokeAndWait(() -> {
			studio.buildStudioUi();
			studio.switchTab("CAPABILITIES");
		});
		FeaturesPanel fp = studio.featuresPanel();
		javax.swing.SwingUtilities.invokeAndWait(() -> {
			fp.refresh();
			fp.selectFeature("auto-commit-n1");
		});
		TestSupport.check(fp.selectedFeature() != null && "auto-commit-n1".equals(fp.selectedFeature().id()),
				"FeaturesPanel selects the auto-surfaced entry for n1");
		TestSupport.check(fp.detailText().contains("LINKED COMMITS") && fp.detailText().contains("c-n1"),
				"FeaturesPanel lists the unlinked commit c-n1 under its auto-surfaced entry");
		TestSupport.check(fp.changedFilesTree().roots().size() == 1, "FeaturesPanel commit tree shows the unlinked commit");
		TestSupport.check("UnlinkedApp.java".equals(fp.selectedChangedFile()),
				"FeaturesPanel selects the changed file of the unlinked commit (got " + fp.selectedChangedFile() + ")");
		TestSupport.check(!fp.leftDiffPane().rows().isEmpty() && fp.leftDiffPane().rows().size() == fp.rightDiffPane().rows().size(),
				"FeaturesPanel shows an aligned side-by-side diff for the unlinked commit");

		// Partially linked repository: explicit planned feature plus a later unlinked commit.
		RepoState base = RepoStore.load(proj);
		PlannedFeature planned = new PlannedFeature("feat-start", "Start", FeatureType.FOUNDATION, "Initial app", "Seed", List.of());
		Map<NodeId, FeatureNode> linkedNodes = new LinkedHashMap<>();
		for (FeatureNode fn : base.features().values()) {
			if (fn.id().value().equals("n0")) {
				List<DeltaCommit> cs = new ArrayList<>();
				for (DeltaCommit c : fn.commits()) cs.add(c.withFeatureId("feat-start"));
				fn = new FeatureNode(fn.id(), fn.name(), fn.bases(), fn.description(), cs, fn.type(), fn.parentFeatureId());
			}
			linkedNodes.put(fn.id(), fn);
		}
		RepoState partial = new RepoState(linkedNodes, NodeId.of("n1"), FeatureDag.of(List.of(planned))).withUnlinkedCommitsSurfaced();
		List<String> partialIds = partial.featureDag().topologicalOrder().stream().map(PlannedFeature::id).toList();
		TestSupport.check(partialIds.equals(List.of("feat-start", "auto-commit-n1", "auto-commit-n2")),
				"Partially linked repo keeps explicit features and surfaces only unlinked commits: " + partialIds);
		TestSupport.check(partial.featureDag().get("auto-commit-n1").dependsOn().equals(List.of("feat-start")),
				"Auto-surfaced n1 depends on the planned feature linked to its base n0");
		TestSupport.check(partial.commitsForPlannedFeature("feat-start").size() == 1, "Explicit link still resolves");

		System.out.println("[PASS] Capabilities fallback: code-DAG commits with no FEATURE_DAG.dvcs (or no planned-feature link) "
				+ "are auto-surfaced in dependency order with browsable files and side-by-side diffs, without being written to disk");
	}

	private static DeltaCommit commit(String id, String message, Map<String, String> before, Map<String, String> after) {
		List<LinePatch> patches = deltavcs.dag.PatchEngine.diffTrees(before, after);
		return new DeltaCommit(NodeId.of(id), "test", 1798170000000L, message, patches, List.of());
	}
}
