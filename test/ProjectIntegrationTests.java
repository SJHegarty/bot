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
 * Project discovery, per-project DAG builds, keystroke replay, hot reload and blank-project scaffold checks.
 * Extracted from src/Main.java so production sources ship no test code.
 */
final class ProjectIntegrationTests {

	private ProjectIntegrationTests() {}

	static void runGenericTests(Path workspaceRoot) throws Exception {
		System.out.println("=== CompactUi Studio (Java 21) Generic Automated Verification ===");

		List<Path> projects = ProjectLoader.discoverProjects(workspaceRoot);
		TestSupport.check(projects.size() >= 3, "Expected at least 3 discovered projects (2 projects/* + self-hosted root), found " + projects.size());
		System.out.println("[PASS] Discovered " + projects.size() + " projects generically (zero hardcoded names)");

		BufferedImage scratch = new BufferedImage(360, 200, BufferedImage.TYPE_INT_RGB);
		Graphics2D sg = scratch.createGraphics();

		for (Path projDir : projects) {
			ProjectLoader.LoadedProject proj = ProjectLoader.load(projDir);
			boolean isSelfHosted = projDir.equals(workspaceRoot);
			RepoState repo = proj.repo();

			// 1. Verify HEAD compiles in memory and runs 30+ ticks
			DagEngine.MaterializedState headMat = DagEngine.materialize(repo, repo.headFeatureId());
			for (Map.Entry<String, String> en : headMat.files().entrySet()) {
				// Tab indentation is a Java source convention; resources/... data files keep their own layout.
				if (ProjectLoader.isResourceKey(en.getKey())) continue;
				TestSupport.check(en.getValue().contains("\t") && !en.getValue().contains("\n    "),
						"Tab-indentation verified for " + proj.name() + " :: " + en.getKey());
			}

			int builds = 0;
			if (isSelfHosted) {
				// Self-hosted IDE: verify full DAG materialization + in-memory compile of full source tree
				InMemoryJavaCompiler.CompileResult cr = InMemoryJavaCompiler.compile(headMat.files());
				TestSupport.check(cr.success(), "Self-hosted IDE compiled in memory: " + cr.firstErrorSummary());
				StudioApp app = cr.instantiateApp(proj.entryClass());
				StudioContext ctx = new StudioContext(proj.dir(), 1337L);
				app.init(ctx);
				for (int t = 0; t < 35; t++) app.step(1.0 / 60.0);
				app.render(sg, 360, 200);
				app.onControl("ping", Boolean.TRUE);
				TestSupport.check(app.metric("ticks") >= 35.0, "Self-hosted app stepped 35 ticks");
				app.dispose();
				builds = 1;
			} else {
				// Standalone project: compile & step the DAG select of EVERY node (dependencies + attached fixes)
				for (FeatureNode fn : repo.topLevelFeatures()) {
					DagEngine.MaterializedState mat = DagEngine.materialize(repo, fn.id());
					InMemoryJavaCompiler.CompileResult cr = InMemoryJavaCompiler.compile(mat.files());
					TestSupport.check(cr.success(), proj.name() + " " + fn.id().value() + ": " + cr.firstErrorSummary());
					StudioApp app = cr.instantiateApp(proj.entryClass());
					StudioContext ctx = new StudioContext(proj.dir(), 1337L);
					app.init(ctx);
					for (int t = 0; t < 35; t++) app.step(1.0 / 60.0);
					app.render(sg, 360, 200);
					double ticks = app.metric("ticks");
					TestSupport.check(Double.isNaN(ticks) || ticks >= 35.0, "Stepped 35 ticks: " + proj.name() + " " + fn.id().value());
					app.dispose();
					builds++;
				}
			}

			// 2. Verify keystroke replay reproduces every feature & subfeature commit byte-for-byte
			int replayedCommits = 0;
			int totalEvents = 0;
			for (FeatureNode fn : repo.features().values()) {
				Map<String, String> base = DagEngine.replayBaseForFeature(repo, fn.id());
				Map<String, String> expected = DagEngine.replayExpectedForFeature(repo, fn.id());
				DeltaCommit commit = fn.commits().get(fn.commits().size() - 1);
				CommitReplayer replayer = new CommitReplayer(base, commit.keystrokes());
				CommitReplayer.ReplayFrame end = replayer.frameAtEvent(replayer.totalEvents());
				TestSupport.check(expected.equals(end.files()), "Keystroke replay mismatch in " + proj.name() + " @ " + fn.id().value());
				replayedCommits++;
				totalEvents += replayer.totalEvents();
			}

			// 2b. Persistent feature disabling: the full DAG (n0..tip) must still replay without conflicts,
			// and the working tree on disk must match the active (non-disabled) subset.
			java.util.Set<String> disabledIds = deltavcs.store.RepoStore.loadDisabled(projDir);
			if (!disabledIds.isEmpty()) {
				DagEngine.MaterializedState fullTip = DagEngine.materialize(repo, repo.headFeatureId());
				TestSupport.check(fullTip.conflicts().isEmpty(),
						proj.name() + " full DAG replays without conflicts while features are disabled: " + fullTip.conflicts());
				for (FeatureNode fn : repo.features().values()) {
					DagEngine.MaterializedState m = DagEngine.materialize(repo, fn.id());
					TestSupport.check(m.conflicts().isEmpty(),
							proj.name() + " select " + fn.id().value() + " replays without conflicts while features are disabled");
				}
				DagEngine.MaterializedState active = DagEngine.materializeActive(repo, repo.headFeatureId(), disabledIds);
				TestSupport.check(active.conflicts().isEmpty(),
						proj.name() + " active subset replays without conflicts: " + active.conflicts());
				Map<String, String> disk = ProjectLoader.readWorkingTree(projDir);
				TestSupport.check(disk.equals(active.files()),
						proj.name() + " working tree on disk matches the active (non-disabled) replay for DISABLED=" + disabledIds);
				System.out.println("[PASS] Project '" + proj.name() + "' disabled " + disabledIds + " -> effectively disabled "
						+ DagEngine.effectivelyDisabledNodeIds(repo, disabledIds) + "; disk matches active replay, full DAG clean");
			}

			// 3. Verify generic control dispatch + live Java hot-reload + bisect on standalone projects
			String extra = "";
			if (!isSelfHosted) {
				CompactUiStudio studio = new CompactUiStudio(workspaceRoot, projDir);
				String bisect = studio.runBisect();

				// Exercise every declared button/toggle/slider control generically from UiLayout
				int controlsFired = 0;
				for (UiBuilderModel.WidgetDef w : studio.uiBuilderModel().widgets()) {
					String act = w.action.isEmpty() ? w.id : w.action;
					if (w.type == UiBuilderModel.WidgetType.BUTTON) {
						studio.activeApp().onControl(act, Boolean.TRUE);
						controlsFired++;
					} else if (w.type == UiBuilderModel.WidgetType.TOGGLE) {
						studio.activeApp().onControl(act, Boolean.FALSE);
						controlsFired++;
					} else if (w.type == UiBuilderModel.WidgetType.SLIDER) {
						studio.activeApp().onControl(act, (w.min + w.max) * 0.5);
						controlsFired++;
					}
				}
				studio.activeApp().step(1.0 / 60.0);

				// Live Java edit hot-reload test: append a public constant to UiLayout.java & recompile
				Map<String, String> edited = new LinkedHashMap<>(headMat.files());
				String uiSrc = edited.get("UiLayout.java");
				TestSupport.check(uiSrc != null, "UiLayout.java present in " + proj.name());
				edited.put("UiLayout.java", uiSrc.replace("WIDGET_COUNT =", "HOT_RELOAD_TAG = 777;\n\tpublic static final int WIDGET_COUNT ="));
				InMemoryJavaCompiler.CompileResult editCr = InMemoryJavaCompiler.compile(edited);
				TestSupport.check(editCr.success(), "Live edit hot-reload failed for " + proj.name() + ": " + editCr.firstErrorSummary());
				Class<?> uiCls = editCr.classLoader().loadClass("project.UiLayout");
				TestSupport.check(uiCls.getField("HOT_RELOAD_TAG").getInt(null) == 777, "Hot-reloaded field verified for " + proj.name());

				extra = " | controls=" + controlsFired + " | hotReload=" + editCr.elapsedMs() + "ms | " + bisect;
			}

			System.out.println("[PASS] Project '" + proj.name() + "' (" + projDir.getFileName() + "): "
					+ builds + " builds, " + replayedCommits + " commits replayed (" + totalEvents + " evts)" + extra);
		}

		// 4. Scaffold & verify a fresh blank project via ProjectLoader.createBlankProject + UiBuilderModel codegen
		Path tmpDir = Files.createTempDirectory("compactui-blank-test-");
		try {
			ProjectLoader.LoadedProject blank = ProjectLoader.createBlankProject(tmpDir, "Fresh Blank App");
			InMemoryJavaCompiler.CompileResult cr = InMemoryJavaCompiler.compile(blank.sourceFiles());
			TestSupport.check(cr.success(), "Blank project compiled: " + cr.firstErrorSummary());
			StudioApp app = cr.instantiateApp(blank.entryClass());
			StudioContext ctx = new StudioContext(blank.dir(), 42L);
			app.init(ctx);
			app.onControl("ping", Boolean.TRUE);
			for (int t = 0; t < 30; t++) app.step(1.0 / 60.0);
			app.render(sg, 360, 200);
			TestSupport.check(app.metric("pings") == 1.0 && app.metric("ticks") == 30.0, "Blank project stepped & handled control");
			app.dispose();

			UiBuilderModel ui = new UiBuilderModel();
			KeystrokeRecorder rec = new KeystrokeRecorder();
			rec.start();
			ui.attachRecorder(rec);
			UiBuilderModel.WidgetDef w = ui.addWidget(UiBuilderModel.WidgetType.BUTTON);
			ui.moveWidget(w.id, 32, 48);
			ui.resizeWidget(w.id, 96, 24);
			ui.renameWidget(w.id, "btn_go", "GO");
			String gen = ui.generateJavaSource();
			TestSupport.check(gen.contains("\tpublic static final String WINDOW_TITLE") && !gen.contains("\n    "), "UiBuilderModel emits tab indentation");
			TestSupport.check(InMemoryJavaCompiler.compile(Map.of("UiLayout.java", gen)).success(), "UiBuilderModel generated UiLayout.java compiled");
			System.out.println("[PASS] Blank project scaffold & UiBuilderModel tab-indented codegen verified (" + rec.count() + " deltas)");
		} finally {
			TestSupport.deleteRecursive(tmpDir);
		}

		sg.dispose();
	}
}
