import deltavcs.dag.DagEngine;
import deltavcs.dag.PatchEngine;
import deltavcs.model.FeatureComment;
import deltavcs.model.FeatureDag;
import deltavcs.model.FeatureType;
import deltavcs.model.LinePatch;
import deltavcs.model.PlannedFeature;
import deltavcs.store.RepoStore;
import deltavcs.model.DeltaCommit;
import deltavcs.model.FeatureNode;
import deltavcs.model.NodeId;
import deltavcs.model.RepoState;
import deltavcs.replay.CommitReplayer;
import deltavcs.replay.KeystrokeRecorder;
import studio.CompactUiStudio;
import studio.DagPanel;
import studio.InMemoryJavaCompiler;
import studio.ProjectLoader;
import studio.StudioApp;
import studio.StudioContext;
import studio.UiBuilderModel;
import compactui.CompactUi;
import javax.swing.JComponent;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Feature DAG engine and Studio Features page checks.
 * Extracted from src/Main.java so production sources ship no test code.
 */
final class FeatureDagTests {

	private FeatureDagTests() {}

	static void verifyFeatureDagAndVersionGenerator() throws Exception {
		// 1. Cycle detection & missing dependency validation
		boolean selfDepThrew = false;
		try {
			new PlannedFeature("feat-a", "A", FeatureType.FEATURE, "d", "r", List.of("feat-a"));
		} catch (IllegalArgumentException expected) {
			selfDepThrew = true;
		}
		TestSupport.check(selfDepThrew, "PlannedFeature rejects self-dependency");

		boolean missingDepThrew = false;
		try {
			FeatureDag.of(List.of(
					new PlannedFeature("feat-a", "A", FeatureType.FEATURE, "d", "r", List.of("feat-missing"))
			));
		} catch (IllegalArgumentException expected) {
			missingDepThrew = true;
		}
		TestSupport.check(missingDepThrew, "FeatureDag rejects unknown dependency");

		boolean cycleThrew = false;
		try {
			FeatureDag.of(List.of(
					new PlannedFeature("feat-a", "A", FeatureType.FEATURE, "d", "r", List.of("feat-c")),
					new PlannedFeature("feat-b", "B", FeatureType.FEATURE, "d", "r", List.of("feat-a")),
					new PlannedFeature("feat-c", "C", FeatureType.FEATURE, "d", "r", List.of("feat-b"))
			));
		} catch (IllegalStateException expected) {
			cycleThrew = true;
		}
		TestSupport.check(cycleThrew, "FeatureDag rejects multi-node dependency cycles");

		// 2. Build a realistic Feature DAG with shared foundation + two independent features (multi-commit)
		PlannedFeature pfCore = new PlannedFeature(
				"feat-core", "Core App Kernel", FeatureType.FOUNDATION,
				"Base application entry class and shared configuration",
				"Every optional module depends on the kernel contract",
				List.of()
		);
		PlannedFeature pfAudio = new PlannedFeature(
				"feat-audio", "Audio Synth Module", FeatureType.ENGINE,
				"Adds standalone audio voice helper across two commits",
				"Isolates audio DSP so non-audio builds can omit it cleanly",
				List.of("feat-core")
		);
		PlannedFeature pfTheme = new PlannedFeature(
				"feat-theme", "Theme Palette Module", FeatureType.UI,
				"Adds unified theme palette constants",
				"Enables consistent styling without coupling to audio",
				List.of("feat-core")
		);
		PlannedFeature pfOverlap = new PlannedFeature(
				"feat-overlap", "Conflicting Audio Variant", FeatureType.ENGINE,
				"Modifies the exact same lines in AudioModule.java as feat-audio",
				"Tests explicit overlap detection between independent features",
				List.of("feat-core")
		);
		FeatureDag dag = FeatureDag.of(List.of(pfCore, pfAudio, pfTheme, pfOverlap));
		TestSupport.check(dag.areIndependent("feat-audio", "feat-theme"), "feat-audio and feat-theme are independent");
		TestSupport.check(!dag.areIndependent("feat-audio", "feat-core"), "feat-audio depends on feat-core");

		// Build commits: core (n0), core bugfix (fix0), audio commit 1 (n1) + audio commit 2 (n2), theme (n3), overlap (n4)
		String coreV0 = "public class AppKernel {\n"
				+ "\tpublic static String name() { return \"BUGGY\"; }\n"
				+ "\tpublic static int version() { return 1; }\n"
				+ "}\n";
		String coreFixed = "public class AppKernel {\n"
				+ "\tpublic static String name() { return \"CLEAN\"; }\n"
				+ "\tpublic static int version() { return 1; }\n"
				+ "}\n";
		String audioV1 = "public class AudioModule {\n"
				+ "\tpublic static int sampleRate() { return 44100; }\n"
				+ "}\n";
		String audioV2 = "public class AudioModule {\n"
				+ "\tpublic static int sampleRate() { return 48000; }\n"
				+ "\tpublic static String engine() { return \"PCM\" + AppKernel.version(); }\n"
				+ "}\n";
		String themeV1 = "public class ThemeModule {\n"
				+ "\tpublic static int accentHex() { return 0x38D996; }\n"
				+ "\tpublic static String title() { return AppKernel.name(); }\n"
				+ "}\n";
		String overlapAudio = "public class AudioModule {\n"
				+ "\tpublic static int sampleRate() { return 22050; }\n"
				+ "}\n";

		DeltaCommit cCore = new DeltaCommit(
				NodeId.of("c0"), "test", 1000L, "Init kernel",
				PatchEngine.diffTrees(Map.of(), Map.of("AppKernel.java", coreV0)),
				List.of(), "feat-core"
		);
		FeatureNode nCore = new FeatureNode(NodeId.of("n0"), "core", List.of(), "Core", List.of(cCore));

		DeltaCommit cFix = new DeltaCommit(
				NodeId.of("cfix0"), "test", 1100L, "Fix kernel name",
				PatchEngine.diffTrees(Map.of("AppKernel.java", coreV0), Map.of("AppKernel.java", coreFixed)),
				List.of(), "feat-core"
		);
		FeatureNode fixCore = new FeatureNode(
				NodeId.of("fix0"), "Fix kernel name", List.of(), "Fix kernel name",
				List.of(cFix), FeatureType.BUG_FIX, NodeId.of("n0"));

		String audioMeters = "public final class AudioMeters {\n"
				+ "\tpublic static int bands() { return 16; }\n"
				+ "}\n";
		String audioMetersPeak = "public final class AudioMeters {\n"
				+ "\tpublic static int bands() { return 16; }\n"
				+ "\tpublic static boolean peakHold() { return true; }\n"
				+ "}\n";
		DeltaCommit cAudioSub = new DeltaCommit(
				NodeId.of("csub1"), "test", 2600L, "Add AudioMeters UI subfeature",
				PatchEngine.diffTrees(
						Map.of("AppKernel.java", coreFixed, "AudioModule.java", audioV2),
						Map.of("AppKernel.java", coreFixed, "AudioModule.java", audioV2, "AudioMeters.java", audioMeters)),
				List.of()
		);
		FeatureNode subAudioMeters = new FeatureNode(
				NodeId.of("sub1"), "audio-meters", List.of(), "AudioMeters UI subfeature",
				List.of(cAudioSub), FeatureType.UI, NodeId.of("n1"));
		DeltaCommit cAudioSubNested = new DeltaCommit(
				NodeId.of("csub1a"), "test", 2700L, "Add peakHold nested subfeature",
				PatchEngine.diffTrees(
						Map.of("AppKernel.java", coreFixed, "AudioModule.java", audioV2, "AudioMeters.java", audioMeters),
						Map.of("AppKernel.java", coreFixed, "AudioModule.java", audioV2, "AudioMeters.java", audioMetersPeak)),
				List.of()
		);
		FeatureNode subAudioPeak = new FeatureNode(
				NodeId.of("sub1a"), "audio-meters-peak", List.of(), "Peak hold nested subfeature",
				List.of(cAudioSubNested), FeatureType.FEATURE, NodeId.of("sub1"));

		DeltaCommit cAudio1 = new DeltaCommit(
				NodeId.of("c1"), "test", 2000L, "Add AudioModule v1",
				PatchEngine.diffTrees(Map.of("AppKernel.java", coreV0), Map.of("AppKernel.java", coreV0, "AudioModule.java", audioV1)),
				List.of(), "feat-audio"
		);
		DeltaCommit cAudio2 = new DeltaCommit(
				NodeId.of("c2"), "test", 2500L, "Upgrade AudioModule to 48kHz",
				PatchEngine.diffTrees(Map.of("AppKernel.java", coreV0, "AudioModule.java", audioV1), Map.of("AppKernel.java", coreV0, "AudioModule.java", audioV2)),
				List.of(), "feat-audio"
		);
		FeatureNode nAudio = new FeatureNode(NodeId.of("n1"), "audio", List.of(NodeId.of("n0")), "Audio", List.of(cAudio1, cAudio2));

		DeltaCommit cTheme = new DeltaCommit(
				NodeId.of("c3"), "test", 3000L, "Add ThemeModule",
				PatchEngine.diffTrees(Map.of("AppKernel.java", coreV0), Map.of("AppKernel.java", coreV0, "ThemeModule.java", themeV1)),
				List.of(), "feat-theme"
		);
		FeatureNode nTheme = new FeatureNode(NodeId.of("n2"), "theme", List.of(NodeId.of("n0")), "Theme", List.of(cTheme));

		DeltaCommit cOverlap = new DeltaCommit(
				NodeId.of("c4"), "test", 3500L, "Conflicting AudioModule",
				PatchEngine.diffTrees(Map.of("AppKernel.java", coreV0), Map.of("AppKernel.java", coreV0, "AudioModule.java", overlapAudio)),
				List.of(), "feat-overlap"
		);
		FeatureNode nOverlap = new FeatureNode(NodeId.of("n3"), "overlap", List.of(NodeId.of("n0")), "Overlap", List.of(cOverlap));

		Map<NodeId, FeatureNode> nodes = new LinkedHashMap<>();
		nodes.put(nCore.id(), nCore);
		nodes.put(fixCore.id(), fixCore);
		nodes.put(nAudio.id(), nAudio);
		nodes.put(subAudioMeters.id(), subAudioMeters);
		nodes.put(subAudioPeak.id(), subAudioPeak);
		nodes.put(nTheme.id(), nTheme);
		nodes.put(nOverlap.id(), nOverlap);
		dag = dag.withFeatureComment("feat-audio", new FeatureComment("the-moon", 4000L, "Ensure 48kHz fallback works on PipeWire"));
		RepoState repo = new RepoState(nodes, nTheme.id(), dag);

		// 3. Persistence round-trip via RepoStore
		Path tmpRepo = Files.createTempDirectory("feature-dag-test-");
		try {
			RepoStore.save(tmpRepo, repo);
			RepoState reloaded = RepoStore.load(tmpRepo);
			TestSupport.check(reloaded.featureDag().size() == 4, "Reloaded FeatureDag preserves all 4 planned features");
			TestSupport.check(reloaded.featureDag().get("feat-audio").reason().equals(pfAudio.reason()),
					"Reloaded PlannedFeature preserves reason field");
			TestSupport.check(reloaded.featureDag().get("feat-audio").comments().size() == 1
					&& reloaded.featureDag().get("feat-audio").comments().get(0).text().contains("PipeWire"),
					"Reloaded PlannedFeature preserves FeatureComment list");
			TestSupport.check(reloaded.commitsForPlannedFeature("feat-audio").size() == 2,
					"Multi-commit linkage preserved across save/load (2 commits for feat-audio)");

			// 4. Non-overlapping vs overlapping independent feature detection
			TestSupport.check(DagEngine.checkIndependentFeatureOverlaps(reloaded, "feat-audio", "feat-theme").isEmpty(),
					"Independent non-overlapping features report 0 overlaps");
			TestSupport.check(!DagEngine.checkIndependentFeatureOverlaps(reloaded, "feat-audio", "feat-overlap").isEmpty(),
					"Independent overlapping features report explicit PatchOverlap");

			// 5. Arbitrary subset version generation + transitive closure + in-memory compilation
			DagEngine.SubsetVersionResult audioOnly = DagEngine.materializeFeatureSubset(
					reloaded, List.of("feat-audio"));
			TestSupport.check(audioOnly.isClean(), "audio-only subset is clean");
			TestSupport.check(audioOnly.resolvedFeatures().stream().map(PlannedFeature::id).toList().equals(List.of("feat-core", "feat-audio")),
					"audio-only transitive closure pulls feat-core then feat-audio");
			TestSupport.check(audioOnly.files().containsKey("AppKernel.java") && audioOnly.files().containsKey("AudioModule.java")
					&& !audioOnly.files().containsKey("ThemeModule.java"),
					"audio-only subset includes kernel + audio and omits theme");
			TestSupport.check(audioOnly.files().get("AppKernel.java").contains("\"CLEAN\""),
					"subset generation automatically folds in the kernel bug fix attached to an included feature");
			TestSupport.check(InMemoryJavaCompiler.compile(audioOnly.files()).success(),
					"audio-only custom subset compiles cleanly in memory");

			DagEngine.SubsetVersionResult audioAndTheme = DagEngine.materializeFeatureSubset(
					reloaded, List.of("feat-audio", "feat-theme"));
			TestSupport.check(audioAndTheme.isClean(), "audio+theme independent subset is clean");
			TestSupport.check(audioAndTheme.files().containsKey("AppKernel.java")
					&& audioAndTheme.files().containsKey("AudioModule.java")
					&& audioAndTheme.files().containsKey("ThemeModule.java"),
					"audio+theme custom subset materializes all 3 modules");
			TestSupport.check(InMemoryJavaCompiler.compile(audioAndTheme.files()).success(),
					"audio+theme custom subset compiles cleanly in memory");

			DagEngine.SubsetVersionResult conflicting = DagEngine.materializeFeatureSubset(
					reloaded, List.of("feat-audio", "feat-overlap"));
			TestSupport.check(!conflicting.overlaps().isEmpty(), "Conflicting subset reports overlap cleanly");

			// 5b. Verify unified subfeatures (both BUG_FIX and non-fix UI subfeatures) persist and auto-fold on DAG select
			TestSupport.check(!Files.exists(tmpRepo.resolve(".deltavcs/fixes")),
					"RepoStore persists subfeatures uniformly under .deltavcs/features/ without fixes/");
			FeatureNode reloadedFix = reloaded.feature(NodeId.of("fix0"));
			TestSupport.check(reloadedFix.isBugFix() && reloadedFix.isSubfeature() && NodeId.of("n0").equals(reloadedFix.parentFeatureId()),
					"Reloaded fix0 preserves BUG_FIX type and parentFeatureId=n0");
			FeatureNode reloadedSub = reloaded.feature(NodeId.of("sub1"));
			TestSupport.check(reloadedSub.type() == FeatureType.UI && reloadedSub.isSubfeature() && NodeId.of("n1").equals(reloadedSub.parentFeatureId()),
					"Reloaded sub1 preserves UI type and parentFeatureId=n1");
			DagEngine.MaterializedState audioSelect = DagEngine.materialize(reloaded, NodeId.of("n1"));
			TestSupport.check(audioSelect.files().get("AppKernel.java").contains("CLEAN"),
					"DAG select of n1 automatically folds in BUG_FIX subfeature fix0 from ancestor n0");
			TestSupport.check(audioSelect.files().containsKey("AudioMeters.java")
					&& audioSelect.files().get("AudioMeters.java").contains("bands()")
					&& audioSelect.files().get("AudioMeters.java").contains("peakHold()"),
					"DAG select of n1 automatically folds in non-fix UI subfeature sub1 and nested subfeature sub1a");
			DagEngine.MaterializedState themeSelect = DagEngine.materialize(reloaded, NodeId.of("n2"));
			TestSupport.check(themeSelect.files().get("AppKernel.java").contains("CLEAN")
					&& !themeSelect.files().containsKey("AudioMeters.java"),
					"DAG select of n2 folds in n0's BUG_FIX subfeature without leaking n1's subfeature");

			// 6. Feature source-changes inspection
			DagEngine.FeatureSourceChanges changes = DagEngine.sourceChangesForPlannedFeature(reloaded, "feat-audio");
			TestSupport.check(changes.changedFiles().equals(List.of("AudioModule.java")),
					"sourceChangesForPlannedFeature reports changed files for feat-audio");
			TestSupport.check(changes.afterFiles().get("AudioModule.java").contains("48000"),
					"sourceChangesForPlannedFeature reflects combined multi-commit result");
		} finally {
			TestSupport.deleteRecursive(tmpRepo);
		}

		System.out.println("[PASS] Feature DAG engine: cycle/missing-dep validation, .deltavcs persistence, multi-commit linkage, "
				+ "overlap detection, and arbitrary feature-subset version generation + in-memory compile verified");
	}

	static void verifyStudioFeaturesPage(Path workspaceRoot) throws Exception {
		CompactUiStudio studio = new CompactUiStudio(workspaceRoot, workspaceRoot);
		javax.swing.SwingUtilities.invokeAndWait(() -> {
			studio.buildStudioUi();
			studio.switchTab("FEATURES");
		});
		studio.FeaturesPanel fp = studio.featuresPanel();
		TestSupport.check(fp != null, "Studio creates a dedicated FeaturesPanel");
		TestSupport.check("CAPABILITIES".equals(studio.activeTab()), "Studio switched to CAPABILITIES tab via the FEATURES alias");

		// Verify seeded architectural features exist with rich descriptions & reasons
		FeatureDag dag = studio.repo().featureDag();
		TestSupport.check(dag.size() >= 9, "Studio Feature DAG seeded with implemented + 8 planned architectural/DeltaVCS features (got " + dag.size() + ")");
		for (String id : List.of(
				"feat-core-audio",
				"feat-flow-layout",
				"feat-std-controls",
				"feat-piano-roll",
				"feat-structured-tree-dag",
				"feat-feature-dag",
				"feat-dvcs-path-staging",
				"feat-dvcs-atomic-save",
				"feat-dvcs-raw-fix-divergence"
		)) {
			PlannedFeature pf = dag.get(id);
			TestSupport.check(!pf.description().isBlank(), "Feature " + id + " has non-empty description");
			TestSupport.check(!pf.reason().isBlank(), "Feature " + id + " has non-empty architectural reason");
		}

		// Selecting an implemented feature shows metadata, reason, linked commits, and side-by-side source diff
		javax.swing.SwingUtilities.invokeAndWait(() -> {
			fp.selectFeature("feat-feature-dag");
		});
		TestSupport.check(fp.selectedFeature() != null && "feat-feature-dag".equals(fp.selectedFeature().id()),
				"FeaturesPanel selects feat-feature-dag");
		TestSupport.check(fp.detailText().contains("REASON / ARCHITECTURAL RATIONALE"),
				"FeaturesPanel displays architectural reason section");
		TestSupport.check(fp.detailText().contains("COMMENTS ("),
				"FeaturesPanel displays feature comments section");
		TestSupport.check(!fp.leftDiffPane().rows().isEmpty() && fp.leftDiffPane().rows().size() == fp.rightDiffPane().rows().size(),
				"FeaturesPanel displays aligned side-by-side source diff for linked commits");

		// Selecting a planned architectural feature shows its reason and dependencies cleanly
		javax.swing.SwingUtilities.invokeAndWait(() -> {
			fp.selectFeature("feat-piano-roll");
		});
		TestSupport.check(fp.detailText().contains("Bolero of Fire") && fp.detailText().contains("feat-std-controls"),
				"FeaturesPanel shows Bolero of Fire rationale and dependency on feat-std-controls");

		// Selecting subset and invoking version generator computes transitive closure cleanly
		javax.swing.SwingUtilities.invokeAndWait(() -> {
			fp.clearSelection();
			fp.toggleFeatureSelection("feat-piano-roll");
			studio.FeaturesPanel.GeneratedVersionReport rep = fp.generateSelectedVersion();
			TestSupport.check(rep != null, "FeaturesPanel version generator returned report");
			List<String> closureIds = rep.subset().resolvedFeatures().stream().map(PlannedFeature::id).toList();
			TestSupport.check(closureIds.contains("feat-flow-layout") && closureIds.contains("feat-std-controls") && closureIds.contains("feat-piano-roll"),
					"Transitive closure for feat-piano-roll includes flow-layout and std-controls: " + closureIds);
		});

		// Verify DagPanel commit feature-link dropdown lists planned features
		TestSupport.check(studio.dagPanel().commitFeatureDropdown().itemCount() == dag.size() + 1,
				"DagPanel commit feature-link dropdown lists '(no feature link)' + all planned features");

		// Returning to CODE tab restores runtime viewport
		javax.swing.SwingUtilities.invokeAndWait(() -> studio.switchTab("CODE"));
		TestSupport.check("CODE".equals(studio.activeTab()), "Studio returned to CODE tab from CAPABILITIES");

		System.out.println("[PASS] Studio FEATURES page: seeded Feature DAG (" + dag.size()
				+ " features), metadata/reason inspection, side-by-side syntax diff of associated source changes, "
				+ "custom subset version generator, and DagPanel commit feature-link dropdown verified");
	}
}
