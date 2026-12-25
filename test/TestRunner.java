import java.nio.file.Path;

/**
 * Entry point for the CompactUi Studio automated verification suites (sources under test/).
 *
 * Compile & run (from the project root):
 *   javac -Xlint:all -d out $(find src -name '*.java')
 *   javac -Xlint:all -cp out -d out-test $(find test -name '*.java')
 *   java -Djava.awt.headless=true -cp out:out-test TestRunner
 */
public final class TestRunner {

	private TestRunner() {}

	public static void main(String[] args) {
		Path workspaceRoot = Path.of(args.length > 0 ? args[0] : ".").toAbsolutePath().normalize();
		// Swing timers (studio app loop, DAG replay) keep non-daemon threads alive, so exit explicitly.
		int code = 0;
		try {
			runAll(workspaceRoot);
		} catch (Throwable t) {
			t.printStackTrace();
			code = 1;
		}
		System.exit(code);
	}

	static void runAll(Path workspaceRoot) throws Exception {
		System.out.println("=== CompactUi Studio (Java 21) Generic Automated Verification ===");

		ProjectIntegrationTests.runGenericTests(workspaceRoot);

		// Core CompactUi regression tests: TreeView selection/scroll/keys & DockDesktop magnetic docking
		CompactUiWidgetTests.verifyTreeViewInteractions();
		CompactUiWidgetTests.verifyPlatformLayerScrollAndSplit();
		CompactUiDockingTests.verifyMagneticDocking();
		CompactUiAudioTests.verifyAudioMixerScoring(workspaceRoot);
		CompactUiWidgetTests.verifyFourSpaceTabs();
		DeltaVcsDagTests.verifyDagCommitDiffView(workspaceRoot);
		StudioShellTests.verifyHistoryViewLayout(workspaceRoot);
		DeltaVcsDagTests.verifySideBySideMergeDiff(workspaceRoot);
		DeltaVcsDagTests.verifyDiffSyntaxHighlighting(workspaceRoot);
		CompactUiDockingTests.verifyDockPanelResize();
		StudioShellTests.verifyStudioOnCompactUi(workspaceRoot);

		CompactUiWidgetTests.verifyDropdown();
		FeatureDagTests.verifyFeatureDagAndVersionGenerator();
		FeatureDagTests.verifyStudioFeaturesPage(workspaceRoot);
		CapabilitiesFallbackTests.verifyProjectCapabilitiesCoverCommits(workspaceRoot);
		CapabilitiesFallbackTests.verifyUnlinkedCommitsSurfaceWithoutFeatureDag(workspaceRoot);
		FeatureOrderingTests.verifyFeatureOrdering(workspaceRoot);
		DiffNavigationTests.verifyDiffNavigation(workspaceRoot);
		CompactUiWidgetTests.verifyTabBar();
		StudioShellTests.verifyStudioTopTabs(workspaceRoot);
		StudioShellTests.verifyRuntimeKeyboardFocus(workspaceRoot);
		CodeTreeDagFilesTests.verifyDeltaVcsFilesInCodeTree(workspaceRoot);
		LieroCpuAimTests.verifyCpuAimTracksTargets(workspaceRoot);
		LieroAiTargetTests.verifyAiTargeting(workspaceRoot);
		LieroHoldFireTests.verifyHoldFire(workspaceRoot);
		LieroResourceFormatTests.verifyLieroResources(workspaceRoot);
		LieroAudioTests.verifyAudioMixerSurvivesExtremeLevels(workspaceRoot);
		LieroSplitscreenTests.verifySplitscreen(workspaceRoot);
		LieroWraparoundTests.verifyWraparound(workspaceRoot);
		LieroScoreboardTests.verifyScoreboard(workspaceRoot);
		LieroHoverZoomTests.verifyHoverZoom(workspaceRoot);
		LieroRgbRendererTests.verifyRgbRenderer(workspaceRoot);
		LieroLocalFlashTests.verifyLocalFlash(workspaceRoot);
		LieroViewportExpansionTests.verifyViewportExpansion(workspaceRoot);
		LieroFullLevelZoomTests.verifyFullLevelZoom(workspaceRoot);
		LieroPointsRankingTests.verifyPointsRanking(workspaceRoot);
		LieroCompactUiMigrationTests.verifyMigration(workspaceRoot);
		DeltaVcsResourcesTests.verifyResourcesTrackedInDag(workspaceRoot);
		DeltaVcsResourcesTests.verifyLieroTipSnapshot(workspaceRoot);
		DeltaVcsResourcesTests.verifyRootHistoryStillReplays(workspaceRoot);
		DagRenderLayoutTests.verifyDagRenderLayout(workspaceRoot);
		ExecutionDagAndIndentTreeTests.verifyExecutionDagAndIndentTree(workspaceRoot);
		ActorCompositorTests.verifyActorCompositor(workspaceRoot);
		RadianceCascadesTests.verifyRadianceCascades(workspaceRoot);
		HunterLaserTests.verifyHunterLasers(workspaceRoot);
		RadianceAiTests.verifyRadianceAi(workspaceRoot);
		OkLabTests.verifyOkLab();
		DeltaVcsDisableFeatureTests.verifyDisableFeature(workspaceRoot);
		ExecutionDagExperimentTests.verifyExecutionDagExperiments(workspaceRoot);
		GameExecutionDagTests.verifyGameExecutionDag(workspaceRoot);
		System.out.println("=== ALL GENERIC VERIFICATION SUITES PASSED 100% ===");
		CompactUiDockingTests.verifyDockedEdgeCoupledResize();
		CompactUiDockingTests.verifySingleTargetDispatch();
	}
}
