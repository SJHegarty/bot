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
 * Studio shell checks: history view layout, CompactUi-based shell and the two-tab top bar.
 * Extracted from src/Main.java so production sources ship no test code.
 */
final class StudioShellTests {

	private StudioShellTests() {}

	@FunctionalInterface
	private interface EdtAction {
		void run() throws Exception;
	}

	/**
	 * Runs Swing construction, layout, event dispatch and assertions on the Event Dispatch Thread, so the test
	 * thread never mutates or lays out Swing text views while AWT-EventQueue-0 (timers, caret repaints,
	 * FlowView layout) touches the same components. Runs inline when already on the EDT, so it never
	 * fails on a nested invokeAndWait. Failures are rethrown as the original exception, keeping the
	 * assertion's own type, message and stack trace.
	 */
	static void onEdt(EdtAction action) throws Exception {
		if (javax.swing.SwingUtilities.isEventDispatchThread()) {
			action.run();
			return;
		}
		final Throwable[] failure = new Throwable[1];
		try {
			javax.swing.SwingUtilities.invokeAndWait(() -> {
				try {
					action.run();
				} catch (Throwable t) {
					failure[0] = t;
				}
			});
		} catch (java.lang.reflect.InvocationTargetException ex) {
			Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
			rethrow(cause);
		}
		if (failure[0] != null) rethrow(failure[0]);
	}

	private static void rethrow(Throwable t) throws Exception {
		if (t instanceof Exception e) throw e;
		if (t instanceof Error e) throw e;
		throw new RuntimeException(t);
	}


	static void verifyHistoryViewLayout(Path workspaceRoot) throws Exception {
		CompactUiStudio[] studioRef = new CompactUiStudio[1];
		onEdt(() -> studioRef[0] = new CompactUiStudio(workspaceRoot, workspaceRoot));
		CompactUiStudio studio = studioRef[0];
		onEdt(studio::buildStudioUi);
		JPanel[] rootRef = new JPanel[1];
		onEdt(() -> rootRef[0] = studio.buildStudioUi());
		JPanel root = rootRef[0];
		onEdt(() -> root.setSize(1300, 800));
		onEdt(() -> CompactUi.layoutTree(root));
		onEdt(() -> TestSupport.check("APP".equals(studio.activeTab()), "Studio starts on the APP screen, got " + studio.activeTab()));
		onEdt(() -> TestSupport.check(studio.isAppViewInCentre(), "APP screen shows the live application in the centre pane"));
		onEdt(() -> TestSupport.check(studio.isAppLoopRunning(), "Live app loop runs on the APP screen"));
		StudioApp[] appRef = new StudioApp[1];
		onEdt(() -> appRef[0] = studio.activeApp());
		StudioApp app = appRef[0];
		onEdt(() -> TestSupport.check(app != null, "Self-hosted project compiled into a live app"));
		onEdt(() -> studio.switchTab("CODE"));
		onEdt(() -> root.setSize(1300, 800));
		onEdt(() -> CompactUi.layoutTree(root));
		onEdt(() -> TestSupport.check(studio.isRuntimeViewportVisible(), "Live runtime viewport is visible beside the CODE IDE screen"));
		onEdt(() -> TestSupport.check(!studio.isAppLoopRunning(), "CODE IDE pauses the live app loop"));
		// Width of the main editor / history pane while the runtime pane is shown beside it.
		int[] widthWithRuntimeRef = new int[1];
		onEdt(() -> widthWithRuntimeRef[0] = studio.studioDockPanel("editor").panelW());
		int widthWithRuntime = widthWithRuntimeRef[0];

		onEdt(() -> studio.switchTab("DAG"));
		onEdt(() -> root.setSize(1300, 800));
		onEdt(() -> CompactUi.layoutTree(root));
		onEdt(() -> TestSupport.check("DAG".equals(studio.activeTab()), "switchTab(DAG) selects the history screen"));
		onEdt(() -> TestSupport.check(!studio.isRuntimeViewportVisible(), "DELTA-DAG hides the live runtime viewport"));
		onEdt(() -> TestSupport.check(studio.isHistoryPaused(), "DELTA-DAG pauses the live project"));
		onEdt(() -> TestSupport.check(!studio.isAppLoopRunning(), "DELTA-DAG stops the live app loop timer"));
		// The main editor / history pane should now extend into the space the hidden viewport occupied.
		CompactUi.DockPanel[] centerRef = new CompactUi.DockPanel[1];
		onEdt(() -> centerRef[0] = studio.studioDockPanel("editor"));
		CompactUi.DockPanel center = centerRef[0];
		onEdt(() -> TestSupport.check(center != null && center.isVisible(), "Centre editor / history pane present"));
		onEdt(() -> {
			TestSupport.check(center.panelW() > widthWithRuntime, "History screen centre pane expands into the hidden viewport's width: "
					+ center.panelW() + " vs previous centre width " + widthWithRuntime);
		});
		onEdt(() -> {
			TestSupport.check(center.panelX() + center.panelW() >= studio.dockDesktop().getWidth() - CompactUi.DockDesktop.SNAP_DIST,
					"History screen centre pane reaches the right edge of the dock desktop");
		});

		onEdt(() -> studio.switchTab("UI"));
		onEdt(() -> TestSupport.check("UI".equals(studio.activeTab()), "switchTab(UI) selects the UI builder"));
		onEdt(() -> TestSupport.check(studio.isRuntimeViewportVisible(), "UI BUILDER shows the live runtime viewport again"));
		onEdt(() -> TestSupport.check(studio.isAppLoopRunning(), "UI BUILDER restarts the live app loop"));
		onEdt(() -> TestSupport.check(!studio.isHistoryPaused(), "Leaving DELTA-DAG clears the history pause"));

		onEdt(() -> studio.switchTab("CODE"));
		onEdt(() -> TestSupport.check(studio.isRuntimeViewportVisible() && !studio.isAppLoopRunning(), "CODE IDE restores the side viewport after history but keeps the loop paused"));
		onEdt(() -> studio.switchTab("APP"));
		onEdt(() -> TestSupport.check(studio.isAppViewInCentre() && studio.isAppLoopRunning(), "APP restores the centre application view and loop after history"));

		// Playback: for every project whose app actually honours the generic pause/play controls,
		// the history screen must pause it, and leaving must restore exactly the prior play/pause state.
		int[] pausable = { 0 };
		onEdt(() -> {
			for (Path dir : ProjectLoader.discoverProjects(workspaceRoot)) {
				CompactUiStudio st = new CompactUiStudio(workspaceRoot, dir);
				onEdt(st::buildStudioUi);
				StudioApp a = st.activeApp();
				if (a == null) continue;
				a.onControl("play", Boolean.TRUE);
				if (!a.playbackActive()) continue;
				a.onControl("pause", Boolean.TRUE);
				if (a.playbackActive()) continue;   // app does not model playback
				pausable[0]++;
				a.onControl("play", Boolean.TRUE);
				st.switchTab("DAG");
				TestSupport.check(!a.playbackActive(), "DELTA-DAG pauses playback of " + st.project().name());
				st.switchTab("APP");
				TestSupport.check(a.playbackActive(), "Leaving DELTA-DAG resumes playback that was playing before (" + st.project().name() + ")");
				a.onControl("pause", Boolean.TRUE);
				st.switchTab("DAG");
				st.switchTab("UI");
				TestSupport.check(!a.playbackActive(), "A project paused by the user stays paused after leaving DELTA-DAG (" + st.project().name() + ")");
			}
		});
		onEdt(() -> TestSupport.check(pausable[0] >= 1, "At least one project models playback so history pausing can be verified"));
		onEdt(() -> System.out.println("[PASS] DELTA-DAG history screen hides the live runtime viewport, expands to full width, pauses the app loop and playback, and restores them on return"));
	}

	static void verifyStudioOnCompactUi(Path workspaceRoot) throws Exception {
		CompactUiStudio[] studioRef = new CompactUiStudio[1];
		onEdt(() -> studioRef[0] = new CompactUiStudio(workspaceRoot, workspaceRoot));
		CompactUiStudio studio = studioRef[0];
		onEdt(studio::buildStudioUi);
		JPanel[] rootRef = new JPanel[1];
		onEdt(() -> rootRef[0] = studio.buildStudioUi());
		JPanel root = rootRef[0];
		// Lay out on the EDT and drain pending resize events so the arrangement is settled deterministically.
		onEdt(() -> {
			root.setSize(1300, 800);
			CompactUi.layoutTree(root);
		});
		onEdt(() -> { });

		// 1. The shell is a CompactUi.DockDesktop hosting the studio panes as DockPanels.
		CompactUi.DockDesktop[] desktopRef = new CompactUi.DockDesktop[1];
		onEdt(() -> desktopRef[0] = studio.dockDesktop());
		CompactUi.DockDesktop desktop = desktopRef[0];
		onEdt(() -> TestSupport.check(desktop != null, "Studio shell creates a CompactUi.DockDesktop"));
		onEdt(() -> TestSupport.check(javax.swing.SwingUtilities.isDescendingFrom(desktop, root), "DockDesktop is mounted in the studio root"));
		onEdt(() -> {
			TestSupport.check(desktop.getWidth() == root.getWidth() && desktop.getHeight() == root.getHeight() - studio.topBar().getHeight(),
					"Workbench DockDesktop fills the studio root below the slim top bar: " + desktop.getWidth() + "x" + desktop.getHeight());
		});
		String[][] idsRef = new String[1][];
		onEdt(() -> idsRef[0] = new String[] {"toolbar", "explorer", "editor", "runtime", "console"});
		String[] ids = idsRef[0];
		onEdt(() -> {
			for (String id : ids) {
				CompactUi.DockPanel p = studio.studioDockPanel(id);
				TestSupport.check(p != null && p.getParent() == desktop, "Studio pane '" + id + "' is a DockPanel on the DockDesktop");
				TestSupport.check(p.getWidth() > 0 && p.getHeight() > 0, "Studio pane '" + id + "' is laid out: " + p.getBounds());
			}
		});
		CompactUi.DockPanel[] toolbarRef = new CompactUi.DockPanel[1];
		onEdt(() -> toolbarRef[0] = studio.studioDockPanel("toolbar"));
		CompactUi.DockPanel toolbar = toolbarRef[0];
		CompactUi.DockPanel[] explorerRef = new CompactUi.DockPanel[1];
		onEdt(() -> explorerRef[0] = studio.studioDockPanel("explorer"));
		CompactUi.DockPanel explorer = explorerRef[0];
		CompactUi.DockPanel[] editorRef = new CompactUi.DockPanel[1];
		onEdt(() -> editorRef[0] = studio.studioDockPanel("editor"));
		CompactUi.DockPanel editor = editorRef[0];
		CompactUi.DockPanel[] runtimeRef = new CompactUi.DockPanel[1];
		onEdt(() -> runtimeRef[0] = studio.studioDockPanel("runtime"));
		CompactUi.DockPanel runtime = runtimeRef[0];
		CompactUi.DockPanel[] consoleRef = new CompactUi.DockPanel[1];
		onEdt(() -> consoleRef[0] = studio.studioDockPanel("console"));
		CompactUi.DockPanel console = consoleRef[0];
		onEdt(() -> TestSupport.check(toolbar.isPrimary(), "Toolbar pane is the dock anchor"));
		onEdt(() -> {
			TestSupport.check(explorer.leader() != null && editor.leader() != null && runtime.leader() != null && console.leader() != null,
					"Explorer, editor, runtime and console panes start magnetically docked into the cluster");
		});
		onEdt(() -> TestSupport.check(studio.runtimeViewport() == runtime, "runtimeViewport() is the runtime DockPanel"));

		// The default side-by-side arrangement (editor beside the live runtime viewport) is shown on CODE / UI BUILDER;
		// the APP start screen shows the application in the centre and hides the side viewport.
		onEdt(() -> studio.switchTab("CODE"));
		onEdt(() -> CompactUi.layoutTree(root));

		// Panes tile the desktop edge to edge with no gaps or overlaps in the default arrangement.
		onEdt(() -> TestSupport.check(toolbar.panelY() == 0 && toolbar.panelW() == desktop.getWidth(), "Toolbar spans the top of the desktop"));
		onEdt(() -> TestSupport.check(explorer.panelX() == 0 && explorer.panelY() == toolbar.panelH(), "Explorer sits flush under the toolbar at the left edge"));
		onEdt(() -> TestSupport.check(editor.panelX() == explorer.panelX() + explorer.panelW(), "Editor is flush against the explorer"));
		onEdt(() -> TestSupport.check(runtime.panelX() == editor.panelX() + editor.panelW(), "Runtime is flush against the editor"));
		onEdt(() -> TestSupport.check(runtime.panelX() + runtime.panelW() == desktop.getWidth(), "Runtime reaches the right desktop edge"));
		onEdt(() -> {
			TestSupport.check(console.panelY() == editor.panelY() + editor.panelH() && console.panelY() + console.panelH() == desktop.getHeight(),
					"Console sits flush under the editor and reaches the bottom edge");
		});

		// 2. The shell chrome uses CompactUi widgets rather than raw Swing buttons/labels/sliders.
		int[] compactWidgets = { 0 };
		List<java.awt.Component> rawSwing = new ArrayList<>();
		java.util.ArrayDeque<java.awt.Component> queue = new java.util.ArrayDeque<>();
		onEdt(() -> queue.add(root));
		onEdt(() -> {
			while (!queue.isEmpty()) {
				java.awt.Component c = queue.poll();
				String cn = c.getClass().getName();
				if (cn.startsWith("compactui.CompactUi$")) compactWidgets[0]++;
				if (c instanceof javax.swing.JButton || c instanceof javax.swing.JToggleButton
						|| c instanceof javax.swing.JSlider || c instanceof javax.swing.JLabel) {
					rawSwing.add(c);
				}
				boolean compactLeaf = cn.startsWith("compactui.CompactUi$") && !(c instanceof CompactUi.DockPanel) && !(c instanceof CompactUi.DockDesktop);
				if (c instanceof java.awt.Container ct && !compactLeaf && !(c instanceof DagPanel) && !(c instanceof studio.UiBuilderPanel) && !(c instanceof studio.FeaturesPanel)) {
					for (java.awt.Component k : ct.getComponents()) queue.add(k);
				}
			}
		});
		onEdt(() -> TestSupport.check(compactWidgets[0] >= 10, "Studio shell is built from CompactUi widgets, found " + compactWidgets[0]));
		onEdt(() -> TestSupport.check(rawSwing.isEmpty(), "Studio shell chrome has no raw Swing buttons/labels/sliders, found " + rawSwing.size()));

		// Pane contents fill the area under each title bar.
		onEdt(() -> {
			for (String id : ids) {
				CompactUi.DockPanel p = studio.studioDockPanel(id);
				if (p == toolbar) continue;
				java.awt.Component content = null;
				for (java.awt.Component k : p.getComponents()) if (k instanceof JPanel) content = k;
				TestSupport.check(content != null && content.getWidth() > p.getWidth() / 2 && content.getHeight() > p.getHeight() / 2,
						"Pane '" + id + "' content fills the panel under its title bar");
			}
		});

		// 3. Individual panes resize from their edge grips and snap magnetically to neighbours.
		int[] explorerWRef = new int[1];
		onEdt(() -> explorerWRef[0] = explorer.panelW());
		int explorerW = explorerWRef[0];
		int[] edgeXRef = new int[1];
		onEdt(() -> edgeXRef[0] = explorer.panelX() + explorerW);
		int edgeX = edgeXRef[0];
		onEdt(() -> explorer.beginResize(CompactUi.DockPanel.EDGE_RIGHT, edgeX - 1, explorer.panelY() + 100));
		onEdt(() -> explorer.resizeTo(edgeX - 1 + 60, explorer.panelY() + 100));
		onEdt(() -> explorer.endResize());
		onEdt(() -> TestSupport.check(explorer.panelW() == explorerW + 60, "Explorer right-edge grip widens the pane by 60px: " + explorerW + " -> " + explorer.panelW()));
		// Drag the editor's left edge to within the snap distance of the explorer's right edge: it snaps flush.
		int[] edLRef = new int[1];
		onEdt(() -> edLRef[0] = editor.panelX());
		int edL = edLRef[0];
		onEdt(() -> editor.beginResize(CompactUi.DockPanel.EDGE_LEFT, edL + 2, editor.panelY() + 100));
		onEdt(() -> editor.resizeTo(edL + 2 - (edL - (explorer.panelX() + explorer.panelW())) + 3, editor.panelY() + 100));
		onEdt(() -> editor.endResize());
		onEdt(() -> {
			TestSupport.check(editor.panelX() == explorer.panelX() + explorer.panelW(),
					"Editor left edge snaps magnetically flush to the explorer while resizing: editor.x=" + editor.panelX()
							+ " explorer.right=" + (explorer.panelX() + explorer.panelW()));
		});

		int[] consoleHRef = new int[1];
		onEdt(() -> consoleHRef[0] = console.panelH());
		int consoleH = consoleHRef[0];
		int[] topYRef = new int[1];
		onEdt(() -> topYRef[0] = console.panelY());
		int topY = topYRef[0];
		onEdt(() -> console.beginResize(CompactUi.DockPanel.EDGE_TOP, console.panelX() + 200, topY + 1));
		onEdt(() -> console.resizeTo(console.panelX() + 200, topY + 1 - 40));
		onEdt(() -> console.endResize());
		onEdt(() -> {
			TestSupport.check(console.panelH() == consoleH + 40 && console.panelY() == topY - 40,
					"Console top-edge grip makes the console taller: h " + consoleH + " -> " + console.panelH());
		});

		// 4. Panes can be dragged and magnetically snap to each other / desktop edges.
		onEdt(() -> console.detach());
		onEdt(() -> desktop.beginDrag(console, console.panelX() + 100, console.panelY() + 5));
		onEdt(() -> desktop.dragTo(console, console.panelX() + 100 + 40, console.panelY() + 5 - 30));
		onEdt(() -> desktop.endDrag(console));
		onEdt(() -> TestSupport.check(console.leader() == null, "Dragging the console pane away detaches it from the cluster"));
		int[] cxcy = new int[2];
		onEdt(() -> { cxcy[0] = console.panelX(); cxcy[1] = console.panelY(); });
		int cx = cxcy[0], cy = cxcy[1];
		onEdt(() -> desktop.beginDrag(console, cx + 100, cy + 5));
		// Move so the console's left edge lands 3px from the explorer's right edge and its bottom near the desktop bottom.
		int[] targetXRef = new int[1];
		onEdt(() -> targetXRef[0] = explorer.panelX() + explorer.panelW() + 3);
		int targetX = targetXRef[0];
		int[] targetYRef = new int[1];
		onEdt(() -> targetYRef[0] = desktop.getHeight() - console.panelH() - 2);
		int targetY = targetYRef[0];
		onEdt(() -> desktop.dragTo(console, cx + 100 + (targetX - cx), cy + 5 + (targetY - cy)));
		onEdt(() -> desktop.endDrag(console));
		onEdt(() -> TestSupport.check(console.panelX() == explorer.panelX() + explorer.panelW(), "Dragged console snaps magnetically to the explorer's right edge: " + console.panelX()));
		onEdt(() -> TestSupport.check(console.panelY() + console.panelH() == desktop.getHeight(), "Dragged console snaps magnetically to the bottom desktop edge"));
		onEdt(() -> TestSupport.check(console.leader() != null, "Snapped console re-docks into the cluster"));

		// 5. Desktop resize keeps the arrangement filling the window.
		int[] explorerBeforeScaleRef = new int[1];
		onEdt(() -> explorerBeforeScaleRef[0] = explorer.panelW());
		int explorerBeforeScale = explorerBeforeScaleRef[0];
		onEdt(() -> {
			root.setSize(1500, 900);
			CompactUi.layoutTree(root);
		});
		onEdt(() -> { });
		onEdt(() -> TestSupport.check(desktop.getWidth() == 1500 && desktop.getHeight() == 900 - studio.topBar().getHeight(), "Workbench DockDesktop follows the studio root size below the top bar"));
		onEdt(() -> TestSupport.check(toolbar.panelW() == 1500, "Toolbar follows the desktop width after resize"));
		// Coupled docked-wall resizing means the explorer width before scaling is whatever the wall drags left it at.
		onEdt(() -> {
			TestSupport.check(Math.abs(explorer.panelW() - Math.round(explorerBeforeScale * 1500 / 1300.0)) <= 2,
					"Explorer width scales proportionally with the desktop: " + explorerBeforeScale + " -> " + explorer.panelW());
		});
		onEdt(() -> TestSupport.check(explorer.panelX() == 0 && explorer.panelY() == toolbar.panelH(), "Explorer stays flush under the toolbar after resize"));
		onEdt(() -> {
			TestSupport.check(Math.abs(runtime.panelX() + runtime.panelW() - 1500) <= 2,
					"Runtime pane still reaches the right desktop edge after resize: " + (runtime.panelX() + runtime.panelW()));
		});
		onEdt(() -> {
			TestSupport.check(Math.abs(explorer.panelY() + explorer.panelH() - desktop.getHeight()) <= 2,
					"Explorer still reaches the bottom desktop edge after resize: " + (explorer.panelY() + explorer.panelH()));
		});

		// 6. DELTA-DAG still hides and pauses the runtime pane, and restores it.
		int[] editorBeforeRef = new int[1];
		onEdt(() -> editorBeforeRef[0] = editor.panelW());
		int editorBefore = editorBeforeRef[0];
		onEdt(() -> studio.switchTab("DAG"));
		onEdt(() -> CompactUi.layoutTree(root));
		onEdt(() -> TestSupport.check(!runtime.isVisible() && !studio.isRuntimeViewportVisible(), "DELTA-DAG hides the runtime DockPanel"));
		onEdt(() -> TestSupport.check(studio.isHistoryPaused() && !studio.isAppLoopRunning(), "DELTA-DAG pauses the live project loop"));
		onEdt(() -> studio.switchTab("CODE"));
		onEdt(() -> CompactUi.layoutTree(root));
		onEdt(() -> TestSupport.check(runtime.isVisible() && !studio.isAppLoopRunning(), "Returning to CODE IDE restores the runtime DockPanel but keeps the loop paused"));
		onEdt(() -> studio.switchTab("APP"));
		onEdt(() -> CompactUi.layoutTree(root));
		onEdt(() -> TestSupport.check(!runtime.isVisible() && studio.isAppViewInCentre() && studio.isAppLoopRunning(), "Returning to APP shows the application in the centre and restarts the loop"));
		onEdt(() -> studio.switchTab("CODE"));
		onEdt(() -> CompactUi.layoutTree(root));
		onEdt(() -> TestSupport.check(editor.panelW() == editorBefore, "Returning from DELTA-DAG restores the editor pane width: " + editor.panelW() + " vs " + editorBefore));

		// 7. Generic project loading still works for every discovered project.
		onEdt(() -> {
			for (Path dir : ProjectLoader.discoverProjects(workspaceRoot)) {
				CompactUiStudio st = new CompactUiStudio(workspaceRoot, dir);
				onEdt(st::buildStudioUi);
				JPanel r2 = st.buildStudioUi();
				r2.setSize(1200, 760);
				CompactUi.layoutTree(r2);
				TestSupport.check(st.dockDesktop() != null && st.dockDesktop().panels().size() == 5,
						"Project " + dir.getFileName() + " opens in the CompactUi dock shell");
				TestSupport.check(st.activeApp() != null, "Project " + dir.getFileName() + " runs live in the runtime pane");
			}
		});
		onEdt(() -> {
			System.out.println("[PASS] Studio shell runs on CompactUi: DockDesktop with dockable toolbar/explorer/editor/runtime/console DockPanels, "
					+ "CompactUi chrome, edge-grip resizing, magnetic snap while resizing and dragging, proportional desktop resize, "
					+ "and DELTA-DAG runtime hide/pause/restore");
		});
	}

	static void verifyStudioTopTabs(Path workspaceRoot) throws Exception {
		CompactUiStudio[] studioRef = new CompactUiStudio[1];
		onEdt(() -> studioRef[0] = new CompactUiStudio(workspaceRoot, workspaceRoot.resolve("projects").resolve("blank-app")));
		CompactUiStudio studio = studioRef[0];
		onEdt(studio::buildStudioUi);
		JPanel[] rootRef = new JPanel[1];
		onEdt(() -> rootRef[0] = studio.buildStudioUi());
		JPanel root = rootRef[0];
		onEdt(() -> {
			root.setSize(1360, 820);
			CompactUi.layoutTree(root);
		});
		onEdt(() -> TestSupport.check("Blank App".equals(studio.project().name()), "Studio opened Blank App, got " + studio.project().name()));

		// 1. The top bar has exactly two primary tabs: APP | CAPABILITIES, plus the minimal project selector.
		CompactUi.TabBar[] tabsRef = new CompactUi.TabBar[1];
		onEdt(() -> tabsRef[0] = studio.topTabs());
		CompactUi.TabBar tabs = tabsRef[0];
		onEdt(() -> TestSupport.check(tabs != null && tabs.getParent() == studio.topBar(), "Studio top bar hosts the primary CompactUi.TabBar"));
		onEdt(() -> {
			TestSupport.check(tabs.tabCount() == 2 && tabs.tabIds().equals(List.of("APP", "CAPABILITIES")),
					"Top-level TabBar has exactly 2 tabs (APP, CAPABILITIES): " + tabs.tabIds());
		});
		onEdt(() -> TestSupport.check("APP".equals(tabs.tabLabel(0)) && "CAPABILITIES".equals(tabs.tabLabel(1)), "Top-bar tabs are labelled APP and CAPABILITIES"));
		CompactUi.Dropdown[] selectorRef = new CompactUi.Dropdown[1];
		onEdt(() -> selectorRef[0] = studio.projectSelector());
		CompactUi.Dropdown selector = selectorRef[0];
		onEdt(() -> TestSupport.check(selector != null && selector.getParent() == studio.topBar(), "Top bar keeps the minimal project selector"));
		onEdt(() -> TestSupport.check("Blank App".equals(selector.selectedItem()), "Project selector shows the open project, got " + selector.selectedItem()));
		onEdt(() -> {
			TestSupport.check(selector.itemCount() == studio.discoveredProjects().size() && selector.items().contains("Blank App"),
					"Project selector lists every discovered project: " + selector.items());
		});
		onEdt(() -> TestSupport.check(studio.topBar().getParent() == root && studio.topBar().getY() == 0, "Top bar sits at the top of the Studio window"));

		// 2. APP: only the running application, full-bleed below the top bar; IDE workbench hidden; live loop runs.
		onEdt(() -> TestSupport.check("APP".equals(studio.activeTab()) && "APP".equals(tabs.selectedId()), "Studio opens Blank App on the APP tab"));
		onEdt(() -> TestSupport.check(studio.isAppViewInCentre() && studio.isAppLoopRunning(), "APP tab shows the live application and runs it"));
		onEdt(() -> TestSupport.check(!studio.isWorkbenchVisible(), "APP hides the IDE workbench (file tree, editor, builder, console, commit controls)"));
		onEdt(() -> TestSupport.check(studio.isAppOnlyView(), "APP shows only the application host at full width below the top bar"));
		onEdt(() -> TestSupport.check(studio.appHost().getWidth() == root.getWidth(), "APP application host spans the full window width: " + studio.appHost().getWidth()));
		onEdt(() -> TestSupport.check(studio.appHost().getHeight() == root.getHeight() - studio.topBar().getHeight(), "APP application host fills everything below the top bar"));
		onEdt(() -> TestSupport.check(!studio.studioDockPanel("explorer").isShowing() || !studio.isWorkbenchVisible(), "Project file tree is not shown on APP"));
		onEdt(() -> TestSupport.check(studio.activeApp() != null && studio.activeApp().createView() != null, "Blank App provides its live view"));
		onEdt(() -> {
			for (String id : List.of("toolbar", "explorer", "editor", "console")) {
				CompactUi.DockPanel p = studio.studioDockPanel(id);
				TestSupport.check(!javax.swing.SwingUtilities.isDescendingFrom(p, root) || !studio.dockDesktop().isVisible(),
						"Workbench pane '" + id + "' is hidden while APP is active");
			}
		});

		// 3. Mouse click on the CAPABILITIES tab in the top bar.
		final int DOWN = java.awt.event.MouseEvent.BUTTON1_DOWN_MASK;
		java.awt.Rectangle[] rcRef = new java.awt.Rectangle[1];
		onEdt(() -> rcRef[0] = tabs.tabBounds(1));
		java.awt.Rectangle rc = rcRef[0];
		int[] cxcy = new int[2];
		onEdt(() -> { cxcy[0] = rc.x + rc.width / 2; cxcy[1] = rc.y + rc.height / 2; });
		int cx = cxcy[0], cy = cxcy[1];
		java.awt.Component[] hitRef = new java.awt.Component[1];
		onEdt(() -> hitRef[0] = javax.swing.SwingUtilities.getDeepestComponentAt(tabs, cx, cy));
		java.awt.Component hit = hitRef[0];
		onEdt(() -> TestSupport.check(hit == tabs, "Click on the top bar lands on the TabBar"));
		onEdt(() -> tabs.dispatchEvent(new java.awt.event.MouseEvent(tabs, java.awt.event.MouseEvent.MOUSE_PRESSED, System.currentTimeMillis(), DOWN, cx, cy, 1, false, java.awt.event.MouseEvent.BUTTON1)));
		onEdt(() -> tabs.dispatchEvent(new java.awt.event.MouseEvent(tabs, java.awt.event.MouseEvent.MOUSE_RELEASED, System.currentTimeMillis(), 0, cx, cy, 1, false, java.awt.event.MouseEvent.BUTTON1)));
		onEdt(() -> {
			root.setSize(1360, 820);
			CompactUi.layoutTree(root);
		});
		onEdt(() -> TestSupport.check("CAPABILITIES".equals(studio.activeTab()), "Clicking CAPABILITIES switches Studio to the capabilities workbench, got " + studio.activeTab()));
		onEdt(() -> TestSupport.check(studio.isWorkbenchVisible() && !studio.isAppOnlyView(), "CAPABILITIES shows the Studio workbench"));
		onEdt(() -> TestSupport.check(!studio.isAppLoopRunning() && studio.isHistoryPaused(), "CAPABILITIES pauses the live project"));
		onEdt(() -> TestSupport.check(!studio.isAppViewInCentre(), "CAPABILITIES returns the application view to the side viewport host"));
		onEdt(() -> {
			TestSupport.check(studio.featuresPanel() != null && studio.featuresPanel().isShowing() || (studio.featuresPanel().isVisible() && studio.featuresPanel().getWidth() > 0),
					"FeaturesPanel backs the CAPABILITIES sub-tab and is visible by default");
		});
		onEdt(() -> TestSupport.check(!studio.isExplorerVisible(), "CAPABILITIES (Feature DAG) hides the project file tree"));

		// 4. Inner workbench sub-tabs: CAPABILITIES | CODE | UI BUILDER | DELTA-DAG.
		CompactUi.TabBar[] innerRef = new CompactUi.TabBar[1];
		onEdt(() -> innerRef[0] = studio.workbenchTabs());
		CompactUi.TabBar inner = innerRef[0];
		onEdt(() -> TestSupport.check(inner != null && inner.getParent() == studio.studioDockPanel("toolbar"), "Workbench toolbar hosts the inner CompactUi.TabBar"));
		onEdt(() -> TestSupport.check(inner.tabIds().equals(List.of("CAPABILITIES", "CODE", "UI", "DAG")), "Inner workbench tabs are CAPABILITIES | CODE | UI BUILDER | DELTA-DAG: " + inner.tabIds()));
		onEdt(() -> TestSupport.check("CAPABILITIES".equals(inner.tabLabel(0)) && "UI BUILDER".equals(inner.tabLabel(2)) && "DELTA-DAG".equals(inner.tabLabel(3)), "Inner tabs carry the expected labels"));
		onEdt(() -> TestSupport.check("CAPABILITIES".equals(inner.selectedId()), "Inner strip highlights CAPABILITIES by default"));

		onEdt(() -> inner.keyPressed(java.awt.event.KeyEvent.VK_RIGHT));
		onEdt(() -> TestSupport.check("CODE".equals(studio.activeTab()) && "CODE".equals(inner.selectedId()), "Right arrow moves from CAPABILITIES to CODE"));
		onEdt(() -> TestSupport.check("CAPABILITIES".equals(tabs.selectedId()) && "CAPABILITIES".equals(studio.activePrimaryTab()), "CODE keeps the top-level CAPABILITIES tab selected"));
		onEdt(() -> TestSupport.check(!studio.isAppLoopRunning(), "CODE pauses the live project"));
		onEdt(() -> TestSupport.check(studio.isRuntimeViewportVisible() && !studio.isAppViewInCentre(), "CODE shows the editor with the side runtime viewport"));
		onEdt(() -> TestSupport.check(studio.isExplorerVisible(), "CODE shows the project file tree"));
		onEdt(() -> inner.keyPressed(java.awt.event.KeyEvent.VK_END));
		onEdt(() -> TestSupport.check("DAG".equals(studio.activeTab()), "End moves to DELTA-DAG"));
		onEdt(() -> TestSupport.check(!studio.isAppLoopRunning() && !studio.isRuntimeViewportVisible(), "DELTA-DAG pauses the project and hides the side viewport"));
		onEdt(() -> TestSupport.check(!studio.isExplorerVisible(), "DELTA-DAG hides the project file tree"));
		onEdt(() -> TestSupport.check("CAPABILITIES".equals(tabs.selectedId()), "DELTA-DAG keeps the top-level CAPABILITIES tab selected"));
		onEdt(() -> inner.keyPressed(java.awt.event.KeyEvent.VK_HOME));
		onEdt(() -> TestSupport.check("CAPABILITIES".equals(studio.activeTab()), "Home moves back to the CAPABILITIES sub-tab"));
		onEdt(() -> TestSupport.check(!studio.isAppLoopRunning() && studio.featuresPanel().isVisible(), "CAPABILITIES sub-tab shows FeaturesPanel with the project paused"));
		onEdt(() -> inner.keyPressed(java.awt.event.KeyEvent.VK_RIGHT));
		onEdt(() -> inner.keyPressed(java.awt.event.KeyEvent.VK_RIGHT));
		onEdt(() -> TestSupport.check("UI".equals(studio.activeTab()), "Arrow navigation reaches UI BUILDER"));
		onEdt(() -> TestSupport.check(studio.isAppLoopRunning() && studio.isRuntimeViewportVisible(), "UI BUILDER keeps the live preview running beside the builder"));
		onEdt(() -> TestSupport.check(studio.isExplorerVisible(), "UI BUILDER shows the project file tree"));
		onEdt(() -> inner.keyPressed(java.awt.event.KeyEvent.VK_LEFT));
		onEdt(() -> TestSupport.check("CODE".equals(studio.activeTab()) && !studio.isAppLoopRunning(), "Left arrow returns to CODE and pauses the project"));

		// Top-level keyboard: Right from APP selects CAPABILITIES; Left returns to APP.
		onEdt(() -> studio.switchTab("APP"));
		onEdt(() -> tabs.keyPressed(java.awt.event.KeyEvent.VK_RIGHT));
		onEdt(() -> TestSupport.check("CAPABILITIES".equals(studio.activePrimaryTab()) && studio.isWorkbenchVisible(), "Top-bar Right arrow moves from APP to CAPABILITIES"));
		onEdt(() -> tabs.keyPressed(java.awt.event.KeyEvent.VK_LEFT));
		onEdt(() -> TestSupport.check("APP".equals(studio.activeTab()) && studio.isAppOnlyView() && studio.isAppLoopRunning(), "Top-bar Left arrow returns to the bare APP view and resumes the project"));

		// Programmatic navigation to CODE / UI / DAG activates the top-level CAPABILITIES tab and the inner sub-tab.
		onEdt(() -> {
			for (String sub : List.of("CODE", "UI", "DAG", "CAPABILITIES")) {
				studio.switchTab("APP");
				studio.switchTab(sub);
				TestSupport.check(sub.equals(studio.activeTab()), "switchTab(" + sub + ") selects " + sub);
				TestSupport.check("CAPABILITIES".equals(tabs.selectedId()) && studio.isWorkbenchVisible(), "switchTab(" + sub + ") activates the top-level CAPABILITIES tab");
				TestSupport.check(sub.equals(inner.selectedId()), "switchTab(" + sub + ") selects the inner " + sub + " sub-tab, got " + inner.selectedId());
			}
		});
		onEdt(() -> studio.switchTab("FEATURES"));
		onEdt(() -> TestSupport.check("CAPABILITIES".equals(studio.activeTab()) && "CAPABILITIES".equals(inner.selectedId()), "FEATURES alias selects the CAPABILITIES sub-tab"));

		// 5. Project switching (including Blank App) from every screen keeps the screen and stays smooth.
		onEdt(() -> {
			for (String from : List.of("CODE", "DAG", "CAPABILITIES", "UI", "APP")) {
				studio.switchTab(from);
				for (String proj : List.of("winamp", "blank-app", "grooverack", "liero")) {
					studio.openProject(workspaceRoot.resolve("projects").resolve(proj));
					onEdt(() -> CompactUi.layoutTree(root));
					TestSupport.check(from.equals(studio.activeTab()), "Opening " + proj + " keeps the " + from + " tab, got " + studio.activeTab());
					TestSupport.check(studio.activeApp() != null, proj + " compiled and runs after switching from " + from);
					TestSupport.check(studio.project().name().equals(selector.selectedItem()), "Project selector follows opening " + proj + ": " + selector.selectedItem());
					boolean live = "APP".equals(from) || "UI".equals(from);
					TestSupport.check(studio.isAppLoopRunning() == live, "Loop state after opening " + proj + " on " + from + " matches live=" + live);
					if ("APP".equals(from)) {
						TestSupport.check(studio.isAppOnlyView(), "APP stays a bare full-width application view after opening " + proj);
					} else {
						TestSupport.check(studio.isWorkbenchVisible(), "Workbench stays visible on " + from + " after opening " + proj);
					}
				}
			}
		});
		// Selecting a project through the top-bar selector opens it.
		int[] winampIdxRef = new int[1];
		onEdt(() -> winampIdxRef[0] = studio.discoveredProjects().indexOf(workspaceRoot.resolve("projects").resolve("winamp")));
		int winampIdx = winampIdxRef[0];
		onEdt(() -> TestSupport.check(winampIdx >= 0, "Project selector lists Winamp: " + selector.items()));
		onEdt(() -> studio.openProject(workspaceRoot.resolve("projects").resolve("blank-app")));
		onEdt(() -> studio.switchTab("APP"));
		onEdt(() -> {
			TestSupport.check(selector.selectedIndex() == studio.discoveredProjects().indexOf(workspaceRoot.resolve("projects").resolve("blank-app")),
					"Project selector highlights Blank App");
		});
		onEdt(() -> studio.openProject(workspaceRoot.resolve("projects").resolve("winamp")));
		onEdt(() -> TestSupport.check(selector.selectedIndex() == winampIdx && studio.isAppOnlyView(), "Selector follows the open project (Winamp) and APP stays bare"));
		onEdt(() -> studio.openProject(workspaceRoot.resolve("projects").resolve("blank-app")));
		onEdt(() -> studio.switchTab("CAPABILITIES"));
		onEdt(() -> TestSupport.check("CAPABILITIES".equals(studio.activeTab()) && studio.repo().featureDag() != null, "Blank App opens cleanly in CAPABILITIES"));
		onEdt(() -> studio.switchTab("APP"));
		onEdt(() -> TestSupport.check("APP".equals(studio.activeTab()) && studio.isAppViewInCentre() && studio.isAppLoopRunning(), "Blank App opens cleanly in APP"));
		onEdt(() -> TestSupport.check("APP".equals(tabs.selectedId()), "Top-bar strip highlight follows programmatic tab switches"));
		onEdt(() -> TestSupport.check("Blank App".equals(selector.selectedItem()), "Project selector returns to Blank App"));
		boolean[] threw = { false };
		onEdt(() -> {
			try { studio.switchTab("NOPE"); } catch (IllegalArgumentException ex) { threw[0] = true; }
		});
		onEdt(() -> TestSupport.check(threw[0], "Unknown tab ids are rejected"));
		onEdt(() -> {
			System.out.println("[PASS] Studio two-tab top bar (APP | CAPABILITIES) with project selector: APP shows only the running application full-bleed, "
					+ "CAPABILITIES sequesters the workbench with inner CAPABILITIES | CODE | UI BUILDER | DELTA-DAG sub-tabs, "
					+ "runtime ticks only on APP / UI BUILDER, and project switching from every screen works");
		});
	}

	static KeyEvent studioKey(java.awt.Component source, int id, int keyCode) {
		char ch = keyCode == KeyEvent.VK_SPACE ? ' ' : KeyEvent.CHAR_UNDEFINED;
		return new KeyEvent(source, id, System.currentTimeMillis(), 0, keyCode, ch);
	}

	static void focusAndWait(java.awt.Component c) throws Exception {
		for (int i = 0; i < 40 && !c.isShowing(); i++) Thread.sleep(25);
		for (int i = 0; i < 20 && !c.isFocusOwner(); i++) {
			onEdt(c::requestFocusInWindow);
			Thread.sleep(25);
			onEdt(() -> { });
		}
	}

	/**
	 * Regression: keypresses must reach running apps such as Liero 1⅓. The project selector and tab strips keep
	 * focus after a click, and the runtime canvas used to be unfocusable, so the tab focus guard dropped every key.
	 */
	static void verifyRuntimeKeyboardFocus(Path workspaceRoot) throws Exception {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			// The headless path never sleeps, so the whole body can run on the EDT.
			onEdt(() -> verifyRuntimeKeyboardFocusBody(workspaceRoot));
			return;
		}
		verifyRuntimeKeyboardFocusBody(workspaceRoot);
	}

	static void verifyRuntimeKeyboardFocusBody(Path workspaceRoot) throws Exception {
		Path liero = workspaceRoot.resolve("projects").resolve("liero-1-third");
		CompactUiStudio studio = new CompactUiStudio(workspaceRoot, liero);
		onEdt(studio::buildStudioUi);
		JPanel root = studio.buildStudioUi();
		onEdt(() -> {
			root.setSize(1360, 820);
			CompactUi.layoutTree(root);
		});
		TestSupport.check(studio.activeApp() != null, "Liero 1⅓ compiled and runs in Studio: " + studio.project().name());
		TestSupport.check(studio.activeAppView() == null, "Liero 1⅓ renders through the shared runtime canvas");
		CompactUi.Canvas canvas = studio.runtimeCanvas();
		TestSupport.check(canvas != null && canvas.isFocusable(), "Runtime canvas is focusable so it can receive keyboard focus");
		TestSupport.check(!canvas.getFocusTraversalKeysEnabled(), "Runtime canvas disables focus traversal keys so Tab reaches the app");
		TestSupport.check(canvas.getMouseListeners().length > 0, "Runtime canvas has a mouse listener");

		StudioContext ctx = studio.context();
		// 1. With no chrome or text control focused, a key press reaches the live app and its context.
		boolean consumed = studio.dispatchStudioKey(studioKey(canvas, KeyEvent.KEY_PRESSED, KeyEvent.VK_SPACE));
		TestSupport.check(ctx.isKeyDown(KeyEvent.VK_SPACE), "Space press is forwarded to the running Liero 1⅓ context");
		TestSupport.check(!consumed, "Keys are not consumed while the runtime canvas does not own focus");
		studio.dispatchStudioKey(studioKey(canvas, KeyEvent.KEY_RELEASED, KeyEvent.VK_SPACE));
		TestSupport.check(!ctx.isKeyDown(KeyEvent.VK_SPACE), "Space release is forwarded to the running Liero 1⅓ context");

		// Clicking the canvas asks for focus (requestFocusInWindow is a no-op while not showing).
		canvas.dispatchEvent(new java.awt.event.MouseEvent(canvas, java.awt.event.MouseEvent.MOUSE_PRESSED,
				System.currentTimeMillis(), java.awt.event.MouseEvent.BUTTON1_DOWN_MASK, 10, 10, 1, false,
				java.awt.event.MouseEvent.BUTTON1));

		if (java.awt.GraphicsEnvironment.isHeadless()) {
			System.out.println("[SKIP] Focus-owner checks for runtime keyboard focus need a display (headless run)");
		} else {
			javax.swing.JFrame frame = new javax.swing.JFrame("Studio keyboard focus test");
			try {
				frame.setContentPane(root);
				frame.setSize(1360, 820);
				frame.setVisible(true);
				onEdt(() -> CompactUi.layoutTree(root));

				// 2. Picking a project / switching to APP hands focus to the runtime canvas.
				focusAndWait(studio.projectSelector());
				TestSupport.check(studio.projectSelector().isFocusOwner(), "Project selector can hold keyboard focus");
				studio.dispatchStudioKey(studioKey(canvas, KeyEvent.KEY_PRESSED, KeyEvent.VK_RIGHT));
				TestSupport.check(!ctx.isKeyDown(KeyEvent.VK_RIGHT), "Keys stay with the focused project selector instead of the app");
				studio.dispatchStudioKey(studioKey(canvas, KeyEvent.KEY_RELEASED, KeyEvent.VK_RIGHT));

				studio.switchTab("CAPABILITIES");
				studio.switchTab("APP");
				for (int i = 0; i < 40 && !canvas.isFocusOwner(); i++) {
					Thread.sleep(25);
					onEdt(() -> { });
				}
				TestSupport.check(canvas.isFocusOwner(), "Switching to the APP tab moves keyboard focus to the runtime canvas");
				TestSupport.check(!studio.projectSelector().isFocusOwner() && !studio.topTabs().isFocusOwner(),
						"Project selector and top tabs no longer hold focus on APP");

				consumed = studio.dispatchStudioKey(studioKey(canvas, KeyEvent.KEY_PRESSED, KeyEvent.VK_SPACE));
				TestSupport.check(ctx.isKeyDown(KeyEvent.VK_SPACE), "Space press reaches Liero 1⅓ while the runtime canvas owns focus");
				TestSupport.check(consumed, "Key presses are consumed while the runtime canvas owns focus");
				consumed = studio.dispatchStudioKey(studioKey(canvas, KeyEvent.KEY_RELEASED, KeyEvent.VK_SPACE));
				TestSupport.check(!ctx.isKeyDown(KeyEvent.VK_SPACE) && consumed, "Space release reaches Liero 1⅓ and is consumed");

				// 3. Clicking the canvas after using the selector returns focus to it.
				focusAndWait(studio.topTabs());
				TestSupport.check(studio.topTabs().isFocusOwner(), "Top tab strip can hold keyboard focus");
				studio.dispatchStudioKey(studioKey(canvas, KeyEvent.KEY_PRESSED, KeyEvent.VK_LEFT));
				TestSupport.check(!ctx.isKeyDown(KeyEvent.VK_LEFT), "Keys stay with the focused top tab strip");
				studio.dispatchStudioKey(studioKey(canvas, KeyEvent.KEY_RELEASED, KeyEvent.VK_LEFT));
				canvas.dispatchEvent(new java.awt.event.MouseEvent(canvas, java.awt.event.MouseEvent.MOUSE_PRESSED,
						System.currentTimeMillis(), java.awt.event.MouseEvent.BUTTON1_DOWN_MASK, 10, 10, 1, false,
						java.awt.event.MouseEvent.BUTTON1));
				for (int i = 0; i < 40 && !canvas.isFocusOwner(); i++) {
					Thread.sleep(25);
					onEdt(() -> { });
				}
				TestSupport.check(canvas.isFocusOwner(), "Clicking the runtime canvas gives it keyboard focus");

				// 4. Selecting a project from the selector on APP hands focus back to the runtime canvas.
				focusAndWait(studio.projectSelector());
				studio.openProject(workspaceRoot.resolve("projects").resolve("liero"));
				studio.openProject(liero);
				studio.focusRuntimeView();
				for (int i = 0; i < 40 && !canvas.isFocusOwner(); i++) {
					Thread.sleep(25);
					onEdt(() -> { });
				}
				TestSupport.check(canvas.isFocusOwner(), "After selecting a project on APP, focus returns to the runtime canvas");
				ctx = studio.context();

				// 5. Text input keeps its keys.
				studio.switchTab("CODE");
				onEdt(() -> CompactUi.layoutTree(root));
				java.awt.Component editor = studio.codeEditorWidget();
				focusAndWait(editor);
				TestSupport.check(editor.isFocusOwner(), "Code editor can hold keyboard focus on CODE");
				studio.dispatchStudioKey(studioKey(editor, KeyEvent.KEY_PRESSED, KeyEvent.VK_A));
				TestSupport.check(!ctx.isKeyDown(KeyEvent.VK_A), "Typing in the code editor is not forwarded to the live app");
				studio.dispatchStudioKey(studioKey(editor, KeyEvent.KEY_RELEASED, KeyEvent.VK_A));

				studio.switchTab("APP");
				for (int i = 0; i < 40 && !canvas.isFocusOwner(); i++) {
					Thread.sleep(25);
					onEdt(() -> { });
				}
				TestSupport.check(canvas.isFocusOwner(), "Returning from CODE to APP moves keyboard focus back to the runtime canvas");
				studio.dispatchStudioKey(studioKey(canvas, KeyEvent.KEY_PRESSED, KeyEvent.VK_ENTER));
				TestSupport.check(ctx.isKeyDown(KeyEvent.VK_ENTER), "Enter reaches Liero 1⅓ after returning to APP");
				studio.dispatchStudioKey(studioKey(canvas, KeyEvent.KEY_RELEASED, KeyEvent.VK_ENTER));
			} finally {
				frame.dispose();
			}
		}
		System.out.println("[PASS] Runtime keyboard focus: runtime canvas is focusable with traversal keys disabled, and key presses reach the running app"
				+ (java.awt.GraphicsEnvironment.isHeadless()
					? " (focus-owner checks skipped while headless)"
					: "; focus moves to the canvas on APP switches, canvas clicks and project selection, and stays respected for tab strips, the project selector and the code editor"));
	}

}
