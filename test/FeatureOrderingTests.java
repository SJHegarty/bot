import deltavcs.dag.PatchEngine;
import deltavcs.model.DeltaCommit;
import deltavcs.model.FeatureComment;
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

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Capabilities features-list ordering: priority descending, then creation time descending (newest first),
 * with legacy FEATURE_DAG.dvcs entries falling back to their earliest linked commit (or comment) timestamp,
 * and PRIORITY / CREATED_AT round-tripping through FEATURE_DAG.dvcs.
 */
final class FeatureOrderingTests {

	private FeatureOrderingTests() {}

	private static final long T0 = 1_798_000_000_000L;

	static void verifyFeatureOrdering(Path workspaceRoot) throws Exception {
		Path tmp = Files.createTempDirectory("feature-ordering-");
		Path proj = tmp.resolve("ordered-app");
		Files.createDirectories(proj.resolve("src"));
		Files.writeString(proj.resolve("project.properties"), "name=Ordered App\nentryClass=OrderedApp\n", StandardCharsets.UTF_8);
		Files.writeString(proj.resolve("src/OrderedApp.java"), "package project;\npublic final class OrderedApp {\n}\n", StandardCharsets.UTF_8);

		// Code DAG: n0 (oldest) <- n1 <- n2 (newest), each linked to its own planned feature.
		String v1 = "package project;\npublic final class OrderedApp {\n\tstatic int v = 1;\n}\n";
		String v2 = "package project;\npublic final class OrderedApp {\n\tstatic int v = 2;\n}\n";
		String v3 = "package project;\npublic final class OrderedApp {\n\tstatic int v = 3;\n}\n";
		Map<String, String> empty = new LinkedHashMap<>();
		Map<String, String> f1 = Map.of("OrderedApp.java", v1);
		Map<String, String> f2 = Map.of("OrderedApp.java", v2);
		Map<String, String> f3 = Map.of("OrderedApp.java", v3);
		Map<NodeId, FeatureNode> nodes = new LinkedHashMap<>();
		nodes.put(NodeId.of("n0"), new FeatureNode(NodeId.of("n0"), "root", List.of(), "Create ordered app",
				List.of(commit("c-n0", "Create ordered app", T0, empty, f1, "feat-old"))));
		nodes.put(NodeId.of("n1"), new FeatureNode(NodeId.of("n1"), "feature/middle", List.of(NodeId.of("n0")), "Middle change",
				List.of(commit("c-n1", "Middle change", T0 + 1_000_000L, f1, f2, "feat-mid"))));
		nodes.put(NodeId.of("n2"), new FeatureNode(NodeId.of("n2"), "feature/newest", List.of(NodeId.of("n1")), "Newest change",
				List.of(commit("c-n2", "Newest change", T0 + 2_000_000L, f2, f3, "feat-new"))));

		// Legacy FEATURE_DAG.dvcs: no PRIORITY / CREATED_AT lines.
		String legacy = "FORMAT 1\n"
				+ "PLANNED_BEGIN feat-old\nTITLE Old\nTYPE FEATURE\nDESC d\nREASON r\nPLANNED_END\n"
				+ "PLANNED_BEGIN feat-mid\nTITLE Mid\nTYPE FEATURE\nDESC d\nREASON r\nDEP feat-old\nPLANNED_END\n"
				+ "PLANNED_BEGIN feat-new\nTITLE New\nTYPE FEATURE\nDESC d\nREASON r\nDEP feat-mid\nPLANNED_END\n"
				+ "PLANNED_BEGIN feat-comment-only\nTITLE Comment only\nTYPE FEATURE\nDESC d\nREASON r\n"
				+ "COMMENT " + (T0 + 3_000_000L) + " tester Later%0020comment\n"
				+ "COMMENT " + (T0 + 500_000L) + " tester Earlier%0020comment\n"
				+ "PLANNED_END\n"
				+ "PLANNED_BEGIN feat-undated\nTITLE Undated\nTYPE FEATURE\nDESC d\nREASON r\nPLANNED_END\n";
		RepoStore.save(proj, new RepoState(nodes, NodeId.of("n2"), FeatureDag.empty()));
		Files.writeString(proj.resolve(".deltavcs/FEATURE_DAG.dvcs"), legacy, StandardCharsets.UTF_8);

		// 3. Legacy entries load cleanly and sort by earliest linked commit timestamp descending.
		RepoState loaded = RepoStore.load(proj);
		for (PlannedFeature pf : loaded.featureDag().features().values()) {
			TestSupport.check(pf.priority() == 0 && pf.createdAtEpochMs() == 0L,
					"Legacy entry " + pf.id() + " loads with default priority 0 and unset creation time");
		}
		List<String> legacyOrder = ids(loaded.featureDag().displayOrder(loaded));
		TestSupport.check(legacyOrder.equals(List.of("feat-new", "feat-mid", "feat-comment-only", "feat-old", "feat-undated")),
				"Legacy entries sort by earliest linked commit (or comment) timestamp, newest first: " + legacyOrder);
		TestSupport.check(FeatureDag.effectiveCreatedAt(loaded.featureDag().get("feat-mid"), loaded) == T0 + 1_000_000L,
				"Legacy feat-mid falls back to its linked commit timestamp");
		TestSupport.check(FeatureDag.effectiveCreatedAt(loaded.featureDag().get("feat-comment-only"), loaded) == T0 + 500_000L,
				"Feature without commits falls back to its earliest comment timestamp");
		TestSupport.check(ids(loaded.featureDag().topologicalOrder()).equals(List.of("feat-old", "feat-mid", "feat-new", "feat-comment-only", "feat-undated")),
				"topologicalOrder stays dependency-ordered for DAG closure");

		// Backwards-compatible constructors and with* helpers keep the new fields.
		PlannedFeature six = new PlannedFeature("a", "A", FeatureType.FEATURE, "", "", List.of());
		PlannedFeature seven = new PlannedFeature("b", "B", FeatureType.FEATURE, "", "", List.of(), List.of());
		TestSupport.check(six.priority() == 0 && six.createdAtEpochMs() == 0L && seven.priority() == 0 && seven.createdAtEpochMs() == 0L,
				"6-arg and 7-arg constructors default priority 0 and createdAt 0");
		PlannedFeature edited = seven.withPriority(3).withCreatedAtEpochMs(T0)
				.withAddedComment(new FeatureComment("t", T0, "hi")).withDependsOn(List.of("a"));
		TestSupport.check(edited.priority() == 3 && edited.createdAtEpochMs() == T0 && edited.comments().size() == 1,
				"withAddedComment/withDependsOn preserve priority and creation time");

		// 1 + 2. Priority beats creation time; equal priority sorts newest first; id breaks remaining ties.
		FeatureDag mixed = loaded.featureDag()
				.withFeature(loaded.featureDag().get("feat-old").withPriority(5))
				.withFeature(new PlannedFeature("feat-p2-older", "P2 older", FeatureType.FEATURE, "", "", List.of())
						.withPriority(2).withCreatedAtEpochMs(T0 + 10L))
				.withFeature(new PlannedFeature("feat-p2-newer", "P2 newer", FeatureType.FEATURE, "", "", List.of())
						.withPriority(2).withCreatedAtEpochMs(T0 + 9_000_000L))
				.withFeature(new PlannedFeature("feat-tie-b", "Tie b", FeatureType.FEATURE, "", "", List.of())
						.withPriority(-1).withCreatedAtEpochMs(T0 + 4_000_000L))
				.withFeature(new PlannedFeature("feat-tie-a", "Tie a", FeatureType.FEATURE, "", "", List.of())
						.withPriority(-1).withCreatedAtEpochMs(T0 + 4_000_000L));
		List<String> mixedOrder = ids(mixed.displayOrder(loaded));
		TestSupport.check(mixedOrder.get(0).equals("feat-old"),
				"Highest priority (feat-old, P5, oldest) sorts first regardless of creation time: " + mixedOrder);
		TestSupport.check(mixedOrder.indexOf("feat-p2-newer") < mixedOrder.indexOf("feat-p2-older")
				&& mixedOrder.indexOf("feat-p2-older") < mixedOrder.indexOf("feat-comment-only"),
				"Equal priority sorts by creation time descending, ahead of lower priority: " + mixedOrder);
		TestSupport.check(mixedOrder.subList(mixedOrder.size() - 2, mixedOrder.size()).equals(List.of("feat-tie-a", "feat-tie-b")),
				"Lowest priority sorts last, equal time ties broken by id ascending: " + mixedOrder);

		// 4. PRIORITY and CREATED_AT round-trip through FEATURE_DAG.dvcs save/load.
		RepoStore.save(proj, loaded.withFeatureDag(mixed));
		String saved = Files.readString(proj.resolve(".deltavcs/FEATURE_DAG.dvcs"), StandardCharsets.UTF_8);
		TestSupport.check(saved.contains("PRIORITY 5\n") && saved.contains("PRIORITY -1\n") && saved.contains("CREATED_AT " + (T0 + 10L) + "\n"),
				"FEATURE_DAG.dvcs writes PRIORITY and CREATED_AT lines");
		RepoState reloaded = RepoStore.load(proj);
		for (PlannedFeature pf : mixed.features().values()) {
			PlannedFeature back = reloaded.featureDag().get(pf.id());
			TestSupport.check(back.priority() == pf.priority() && back.createdAtEpochMs() == pf.createdAtEpochMs()
					&& back.comments().equals(pf.comments()) && back.dependsOn().equals(pf.dependsOn()),
					"PRIORITY/CREATED_AT round-trip for " + pf.id());
		}
		TestSupport.check(ids(reloaded.featureDag().displayOrder(reloaded)).equals(mixedOrder),
				"Display order is stable across save/load");

		// Auto-surfaced unlinked commits take their code commit's timestamp.
		Map<NodeId, FeatureNode> unlinked = new LinkedHashMap<>();
		for (FeatureNode fn : nodes.values()) {
			List<DeltaCommit> cs = fn.commits().stream().map(c -> c.withFeatureId("")).toList();
			unlinked.put(fn.id(), new FeatureNode(fn.id(), fn.name(), fn.bases(), fn.description(), cs, fn.type(), fn.parentFeatureId()));
		}
		RepoState surfaced = new RepoState(unlinked, NodeId.of("n2"), FeatureDag.empty()).withUnlinkedCommitsSurfaced();
		TestSupport.check(surfaced.featureDag().get("auto-commit-n1").createdAtEpochMs() == T0 + 1_000_000L,
				"Auto-surfaced entry takes its code commit's timestamp");
		TestSupport.check(ids(surfaced.featureDag().displayOrder(surfaced)).equals(List.of("auto-commit-n2", "auto-commit-n1", "auto-commit-n0")),
				"Auto-surfaced entries list newest first");

		// 5. FeaturesPanel displays features in priority-desc, createdAt-desc order.
		RepoStore.save(proj, loaded.withFeatureDag(mixed));
		CompactUiStudio studio = new CompactUiStudio(workspaceRoot, proj);
		javax.swing.SwingUtilities.invokeAndWait(() -> {
			studio.buildStudioUi();
			studio.switchTab("CAPABILITIES");
		});
		FeaturesPanel fp = studio.featuresPanel();
		javax.swing.SwingUtilities.invokeAndWait(fp::refresh);
		List<String> expected = ids(studio.repo().featureDag().displayOrder(studio.repo()));
		TestSupport.check(fp.displayedFeatureIds().equals(expected) && expected.get(0).equals("feat-old"),
				"FeaturesPanel lists features by priority desc, createdAt desc: " + fp.displayedFeatureIds() + " vs " + expected);
		javax.swing.SwingUtilities.invokeAndWait(() -> fp.selectFeature("feat-p2-newer"));
		TestSupport.check(fp.selectedFeature() != null && "feat-p2-newer".equals(fp.selectedFeature().id()),
				"FeaturesPanel selects feat-p2-newer");

		// New Feature form stamps creation time and accepts a priority.
		long before = System.currentTimeMillis();
		setText(fp, "idField", "feat-form-new");
		setText(fp, "titleField", "Form created");
		setText(fp, "priorityField", "7");
		javax.swing.SwingUtilities.invokeAndWait(() -> {
			try {
				Method m = FeaturesPanel.class.getDeclaredMethod("submitNewFeatureForm");
				m.setAccessible(true);
				m.invoke(fp);
			} catch (ReflectiveOperationException ex) {
				throw new RuntimeException(ex);
			}
		});
		PlannedFeature formNew = studio.repo().featureDag().find("feat-form-new").orElse(null);
		TestSupport.check(formNew != null && formNew.priority() == 7 && formNew.createdAtEpochMs() >= before,
				"New Feature form sets priority from the form and stamps createdAtEpochMs (got " + formNew + ")");
		TestSupport.check(fp.displayedFeatureIds().get(0).equals("feat-form-new"),
				"Newly added P7 feature appears at the top of the features list: " + fp.displayedFeatureIds());
		PlannedFeature persisted = RepoStore.load(proj).featureDag().find("feat-form-new").orElse(null);
		TestSupport.check(persisted != null && persisted.priority() == 7 && persisted.createdAtEpochMs() == formNew.createdAtEpochMs(),
				"Form-created feature persists PRIORITY and CREATED_AT");

		System.out.println("[PASS] Feature ordering: Capabilities list sorts by priority desc, then creation time desc "
				+ "(legacy entries fall back to linked commit/comment timestamps); PRIORITY/CREATED_AT round-trip through FEATURE_DAG.dvcs");
		TestSupport.deleteRecursive(tmp);
	}

	private static List<String> ids(List<PlannedFeature> list) {
		return list.stream().map(PlannedFeature::id).toList();
	}

	private static void setText(FeaturesPanel fp, String fieldName, String value) throws Exception {
		Field f = FeaturesPanel.class.getDeclaredField(fieldName);
		f.setAccessible(true);
		Object field = f.get(fp);
		Method text = field.getClass().getMethod("text", String.class);
		text.invoke(field, value);
	}

	private static DeltaCommit commit(String id, String message, long ts, Map<String, String> before, Map<String, String> after, String featureId) {
		List<LinePatch> patches = PatchEngine.diffTrees(before, after);
		return new DeltaCommit(NodeId.of(id), "test", ts, message, patches, List.of(), featureId);
	}
}
