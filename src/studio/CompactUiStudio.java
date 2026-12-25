package studio;

import compactui.CompactUi;
import deltavcs.bisect.BisectEngine;
import deltavcs.dag.DagEngine;
import deltavcs.dag.PatchEngine;
import deltavcs.model.DeltaCommit;
import deltavcs.model.FeatureNode;
import deltavcs.model.FeatureType;
import deltavcs.model.KeystrokeEvent;
import deltavcs.model.LinePatch;
import deltavcs.model.NodeId;
import deltavcs.model.FeatureComment;
import deltavcs.model.PlannedFeature;
import deltavcs.model.RepoState;
import deltavcs.store.RepoStore;
import deltavcs.replay.CommitReplayer;
import deltavcs.replay.KeystrokeRecorder;

import javax.imageio.ImageIO;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;
import javax.swing.Timer;
import javax.swing.text.AbstractDocument;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DocumentFilter;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.KeyEventDispatcher;
import java.awt.KeyboardFocusManager;
import java.awt.RenderingHints;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;

/**
 * CompactUi Studio — Zero-dependency, completely generic Java 21 IDE, Visual UI Builder,
 * live in-memory compiler, and Delta-DAG workbench styled with {@link compactui.CompactUi}.
 */
public final class CompactUiStudio {

	private final Path workspaceRoot;
	private List<Path> discoveredProjects = new ArrayList<>();

	private ProjectLoader.LoadedProject project;
	private StudioContext context;
	private RepoState repo;
	private NodeId checkedOutNode;
	private Map<String, String> workingFiles = new LinkedHashMap<>();
	/**
	 * The open project's {@code .deltavcs/} files keyed as {@code .deltavcs/<relPath>}, browsable in the CODE
	 * tree. Kept separate from {@link #workingFiles} so they are never compiled, materialized or committed.
	 */
	private Map<String, String> deltaVcsFiles = new LinkedHashMap<>();
	/** Edited {@code .deltavcs/} files not yet written back to disk. */
	private final Set<String> dirtyDeltaVcsFiles = new java.util.LinkedHashSet<>();
	private String activeFile;
	private boolean suppressDocEvents = false;

	private final KeystrokeRecorder recorder = new KeystrokeRecorder();
	private final UiBuilderModel uiBuilderModel = new UiBuilderModel();

	private InMemoryJavaCompiler.CompileResult lastCompile;
	private StudioApp activeApp;
	private int customCommitSeq = 1;

	// Swing components (created when launching GUI)
	private JFrame frame;
	private CompactUi.TreeView<Path> projectTree;
	private CompactUi.TreeView<String> fileTree;
	private CompactUi.TextArea codeEditor;
	private UiBuilderPanel uiBuilderPanel;
	private DagPanel dagPanel;
	private FeaturesPanel featuresPanel;
	private JPanel runtimeHost;
	/** Side runtime viewport content that normally hosts {@link #runtimeHost}. */
	private JPanel runtimeSideContent;
	private CompactUi.Canvas runtimeCanvas;
	private javax.swing.JComponent activeAppView;
	private JPanel dynamicControlsBar;
	private CompactUi.Readout diagBanner;
	private CompactUi.Readout statusReadout;
	private CompactUi.Label recLabel;
	private CardLayout centerCards;
	private JPanel centerDeck;
	private Timer appLoop;
	private JPanel runtimePanel;
	private JPanel studioRoot;
	/** Top-bar primary tab strip: APP | CAPABILITIES (exactly two tabs). */
	private CompactUi.TabBar topTabs;
	/** Minimal top-bar project selector (switch between Blank App, Winamp, Liero, GrooveRack, ...). */
	private CompactUi.Dropdown projectSelector;
	private final List<Path> selectorProjects = new ArrayList<>();
	private boolean syncingSelector = false;
	/** Slim top bar hosting the project selector and the two primary tabs. */
	private JPanel topBar;
	/** Card deck below the top bar: the full-bleed APP host, or the CAPABILITIES workbench (dock desktop). */
	private CardLayout shellCards;
	private JPanel shellDeck;
	/** Inner workbench tab strip inside CAPABILITIES: CAPABILITIES | CODE | UI BUILDER | DELTA-DAG. */
	private CompactUi.TabBar workbenchTabs;
	/** Explorer bounds saved while a workbench screen hides the project file tree. */
	private Rectangle explorerBoundsBeforeHidden;
	private static final String CARD_WORKBENCH = "WORKBENCH";
	/** Centre-deck card hosting the live application view while the APP tab is active. */
	private JPanel appHost;
	/** The CompactUi dock desktop hosting every studio pane. */
	private CompactUi.DockDesktop dockDesktop;
	private CompactUi.DockPanel toolbarPanel;
	private CompactUi.DockPanel explorerPanel;
	private CompactUi.DockPanel editorPanel;
	private CompactUi.DockPanel consolePanel;
	private final Map<CompactUi.DockPanel, JPanel> dockContents = new LinkedHashMap<>();
	/** Last desktop size the panes were laid out / scaled for (0 until first layout). */
	private int laidOutW = 0, laidOutH = 0;
	/** Runtime pane bounds saved while the DELTA-DAG screen hides it. */
	private Rectangle runtimeBoundsBeforeHistory;
	private String activeTab = TAB_APP;
	/** True while a non-live screen (CODE, CAPABILITIES, DELTA-DAG) has paused the live project. */
	private boolean historyPaused = false;
	/** Whether the live project was playing when the history screen paused it. */
	private boolean resumePlaybackAfterHistory = false;

	public CompactUiStudio(Path workspaceRoot, Path initialProjectDir) throws IOException {
		this.workspaceRoot = workspaceRoot.toAbsolutePath().normalize();
		this.uiBuilderModel.attachRecorder(recorder);
		this.recorder.start();
		refreshDiscoveredProjects();
		if (initialProjectDir != null) {
			openProject(initialProjectDir);
		} else if (!discoveredProjects.isEmpty()) {
			openProject(discoveredProjects.get(0));
		} else {
			Path fallback = this.workspaceRoot.resolve("projects").resolve("starter");
			ProjectLoader.createBlankProject(fallback, "Starter Project");
			refreshDiscoveredProjects();
			openProject(fallback);
		}
	}

	public void refreshDiscoveredProjects() throws IOException {
		this.discoveredProjects = ProjectLoader.discoverProjects(workspaceRoot);
	}

	public List<Path> discoveredProjects() {
		return List.copyOf(discoveredProjects);
	}

	public ProjectLoader.LoadedProject project() {
		return project;
	}

	public StudioContext context() {
		return context;
	}

	public RepoState repo() {
		return repo;
	}

	public NodeId checkedOutNode() {
		return checkedOutNode;
	}

	public Map<String, String> workingFiles() {
		return workingFiles;
	}

	/** The open project's {@code .deltavcs/} files shown in the CODE tree, keyed as {@code .deltavcs/<relPath>}. */
	public Map<String, String> deltaVcsFiles() {
		refreshDeltaVcsFiles();
		return deltaVcsFiles;
	}

	/** Every file key listed in the CODE tab's project file tree: working-tree files plus {@code .deltavcs/} files. */
	public List<String> codeTreeFiles() {
		refreshDeltaVcsFiles();
		TreeSet<String> all = new TreeSet<>(workingFiles.keySet());
		all.addAll(deltaVcsFiles.keySet());
		return new ArrayList<>(all);
	}

	/** The CODE tab's project file tree (null before {@link #buildStudioUi()}). */
	public CompactUi.TreeView<String> fileTree() {
		return fileTree;
	}

	/** Opens a CODE-tree file (working-tree or {@code .deltavcs/}) in the code editor, as clicking it in the tree does. */
	public void openCodeFile(String key) {
		if (isBrowsableFile(key) || (ProjectLoader.isDeltaVcsKey(key) && deltaVcsFiles().containsKey(key))) {
			openFile(key);
		}
	}

	public String activeFile() {
		return activeFile;
	}

	/** Current text of the code editor (empty before the UI is built). */
	public String codeEditorText() {
		return codeEditor == null ? "" : codeEditor.text();
	}

	/** Replaces the code editor's text as if the user edited it, recording it for the active file. */
	public void editActiveCode(String text) {
		if (codeEditor == null || activeFile == null) return;
		suppressDocEvents = true;
		codeEditor.text(text == null ? "" : text);
		suppressDocEvents = false;
		storeEditorText(codeEditor.text());
	}

	/** Writes any edited {@code .deltavcs/} files back to disk (also done when leaving the file or persisting). */
	public void saveDeltaVcsEdits() {
		flushDeltaVcsEdits();
	}

	public UiBuilderModel uiBuilderModel() {
		return uiBuilderModel;
	}

	public KeystrokeRecorder recorder() {
		return recorder;
	}

	public StudioApp activeApp() {
		return activeApp;
	}

	public InMemoryJavaCompiler.CompileResult lastCompile() {
		return lastCompile;
	}

	public void openProject(Path projectDir) throws IOException {
		if (activeApp != null) {
			try { activeApp.dispose(); } catch (Exception ignored) { }
			activeApp = null;
		}
		this.project = ProjectLoader.load(projectDir);
		this.context = new StudioContext(this.project.dir(), 1337L);
		this.repo = this.project.repo();
		this.checkedOutNode = this.repo.headFeatureId();
		this.activeFile = null;
		this.dirtyDeltaVcsFiles.clear();
		this.deltaVcsFiles = new LinkedHashMap<>();
		checkout(this.checkedOutNode);
	}

	/**
	 * DAG select used for checkouts: the full select, minus every node disabled (explicitly or
	 * transitively) through {@code .deltavcs/DISABLED}, so disabled features stay out of the working tree.
	 */
	private DagEngine.MaterializedState selectForCheckout(NodeId nodeId) {
		try {
			Set<String> disabled = RepoStore.loadDisabled(project.dir());
			if (!disabled.isEmpty()) {
				return DagEngine.materializeActive(repo, nodeId, disabled);
			}
		} catch (IOException ignored) {
			// Unreadable DISABLED file: fall back to the full select.
		}
		return DagEngine.materialize(repo, nodeId);
	}

	/**
	 * Checks out a DAG node by selecting it: the working tree gets every feature the node depends
	 * on plus every bug fix attached to any of those included features.
	 */
	public void checkout(NodeId nodeId) {
		this.checkedOutNode = nodeId;
		DagEngine.MaterializedState state = selectForCheckout(nodeId);
		this.workingFiles = new LinkedHashMap<>(state.files());

		String layoutFile = findLayoutFile();
		if (layoutFile != null) {
			uiBuilderModel.parseFromJava(workingFiles.get(layoutFile), project.name().toUpperCase(Locale.ROOT));
		} else {
			uiBuilderModel.loadDefaultPreset(project.name().toUpperCase(Locale.ROOT));
		}

		if (activeFile == null || !(workingFiles.containsKey(activeFile) || deltaVcsFiles.containsKey(activeFile))) {
			String preferred = project.entryClass().contains(".")
					? project.entryClass().replace('.', '/') + ".java"
					: project.entryClass() + ".java";
			this.activeFile = workingFiles.containsKey(preferred)
					? preferred
					: workingFiles.keySet().stream().findFirst().orElse(null);
		}
		recorder.clear();
		compileAndRun();
		syncUiFromState();
	}

	private String findLayoutFile() {
		String expected = project.layoutClass() + ".java";
		if (workingFiles.containsKey(expected)) return expected;
		for (String k : workingFiles.keySet()) {
			if (k.endsWith("/" + expected) || k.equals(expected)) return k;
		}
		return null;
	}

	public InMemoryJavaCompiler.CompileResult compileAndRun() {
		if (activeApp != null) {
			try { activeApp.dispose(); } catch (Exception ignored) { }
			activeApp = null;
		}
		lastCompile = InMemoryJavaCompiler.compile(workingFiles);
		if (lastCompile.success()) {
			try {
				StudioApp app = lastCompile.instantiateApp(project.entryClass());
				context = new StudioContext(project.dir(), 1337L);
				app.init(context);
				activeApp = app;
				mountRuntimeView();
				// A rebuild while the history screen is open must not restart playback behind it.
				if (historyPaused) {
					resumePlaybackAfterHistory = activeApp.playbackActive();
					activeApp.onControl("pause", Boolean.TRUE);
				}
			} catch (Exception ex) {
				activeApp = null;
				lastCompile = new InMemoryJavaCompiler.CompileResult(
						false,
						List.of(new InMemoryJavaCompiler.DiagnosticEntry("<runtime>", 0, 0, "ERROR", ex.toString())),
						null,
						List.of(),
						lastCompile.elapsedMs()
				);
			}
		}
		updateDiagnosticUi();
		rebuildDynamicControls();
		return lastCompile;
	}


	private void mountRuntimeView() {
		if (runtimeHost == null) return;
		runtimeHost.removeAll();
		activeAppView = activeApp != null ? activeApp.createView() : null;
		if (activeAppView != null) {
			runtimeHost.add(activeAppView, BorderLayout.CENTER);
		} else {
			runtimeHost.add(runtimeCanvas, BorderLayout.CENTER);
		}
		runtimeHost.revalidate();
		runtimeHost.repaint();
		if (TAB_APP.equals(activeTab)) focusRuntimeViewLater();
	}

	/**
	 * Hands keyboard focus to the live application view: the app's own {@code createView()} component when it
	 * is focusable, otherwise the shared {@code runtimeCanvas}. Without this, the top-bar project selector or
	 * tab strip keeps focus after a click and the key dispatcher treats later keys as chrome navigation.
	 */
	public void focusRuntimeView() {
		Component target = null;
		if (activeAppView != null && activeAppView.isFocusable()) {
			target = activeAppView;
		} else if (runtimeCanvas != null) {
			target = runtimeCanvas;
		}
		if (target != null && target.isShowing()) target.requestFocusInWindow();
	}

	private void focusRuntimeViewLater() {
		SwingUtilities.invokeLater(this::focusRuntimeView);
	}

	public CompactUi.Canvas runtimeCanvas() {
		return runtimeCanvas;
	}

	public javax.swing.JComponent activeAppView() {
		return activeAppView;
	}

	public javax.swing.JComponent codeEditorWidget() {
		return codeEditor.widget();
	}

	public void commitFeature(String name, String message) {
		commitFeature(name, message, "");
	}

	public void commitFeature(String name, String message, String plannedFeatureId) {
		saveActiveEditorToMap();
		flushDeltaVcsEdits();
		// The working tree is a DAG select (attached fixes folded in). Store the commit as a delta
		// against the authored history, which is the lineage replay and later selects apply it on.
		Map<String, String> builtBase = selectForCheckout(checkedOutNode).files();
		Map<String, String> base = DagEngine.authoredState(repo, checkedOutNode);
		Map<String, String> committed = builtBase.equals(base)
				? workingFiles
				: DagEngine.rebaseOntoAuthoredHistory(repo, checkedOutNode, workingFiles);
		List<LinePatch> patches = computePatches(base, committed);
		NodeId newId = new NodeId("u" + (customCommitSeq++));
		List<KeystrokeEvent> tape = committed == workingFiles ? recorder.snapshot() : List.of();
		if (tape.isEmpty()) {
			tape = synthesizeTape(base, committed);
		}
		DeltaCommit commit = new DeltaCommit(
				new NodeId("c-" + newId.value()),
				"studio",
				Instant.now().toEpochMilli(),
				message,
				patches,
				tape,
				plannedFeatureId == null ? "" : plannedFeatureId
		);
		FeatureNode fn = new FeatureNode(newId, name, List.of(checkedOutNode), message, List.of(commit));
		Map<NodeId, FeatureNode> features = new LinkedHashMap<>(repo.features());
		features.put(newId, fn);
		repo = new RepoState(features, newId, repo.featureDag());
		checkedOutNode = newId;
		recorder.clear();
		persistActiveProject();
		syncUiFromState();
	}

	public void addPlannedFeature(PlannedFeature pf) {
		saveActiveEditorToMap();
		flushDeltaVcsEdits();
		repo = repo.withPlannedFeature(pf);
		persistActiveProject();
		syncUiFromState();
	}

	public void addFeatureComment(String featureId, FeatureComment comment) {
		saveActiveEditorToMap();
		flushDeltaVcsEdits();
		repo = repo.withFeatureComment(featureId, comment);
		persistActiveProject();
		syncUiFromState();
	}

	public void attachFix(NodeId targetFeatureId, String summary) {
		attachSubfeature(targetFeatureId, FeatureType.BUG_FIX, summary, summary);
	}

	public void attachSubfeature(NodeId parentFeatureId, FeatureType type, String name, String description) {
		saveActiveEditorToMap();
		flushDeltaVcsEdits();
		// Subfeatures (including BUG_FIX) are authored on top of the DAG-selected state of their parent feature.
		Map<String, String> base = selectForCheckout(parentFeatureId).files();
		List<LinePatch> patches = computePatches(base, workingFiles);
		String prefix = type == FeatureType.BUG_FIX ? "fix-" : "sub-";
		NodeId subId = new NodeId(prefix + (customCommitSeq++));
		List<KeystrokeEvent> tape = recorder.snapshot();
		if (tape.isEmpty()) {
			tape = synthesizeTape(base, workingFiles);
		}
		long nowMs = Instant.now().toEpochMilli();
		DeltaCommit commit = new DeltaCommit(
				new NodeId("c-" + subId.value()),
				"studio",
				nowMs,
				description,
				patches,
				tape
		);
		FeatureNode sub = new FeatureNode(subId, name, List.of(), description, List.of(commit), type, parentFeatureId);
		repo = repo.withSubfeature(sub);
		recorder.clear();
		persistActiveProject();
		checkout(checkedOutNode);
	}

	private void persistActiveProject() {
		try {
			ProjectLoader.saveWorkingTree(project.dir(), workingFiles);
			ProjectLoader.saveRepo(project.dir(), repo);
		} catch (IOException ignored) {
		}
	}

	/**
	 * Runs generic bisect on the currently open project using {@link StudioApp#selfCheck()}.
	 * Every probed commit is a DAG select, so fixes attached to included features are applied and
	 * already-fixed bugs are not rediscovered. Knows nothing about any specific project.
	 */
	public String runBisect() {
		Function<DagEngine.MaterializedState, BisectEngine.TestVerdict> oracle = state -> {
			InMemoryJavaCompiler.CompileResult cr = InMemoryJavaCompiler.compile(state.files());
			if (!cr.success()) {
				return BisectEngine.TestVerdict.fail("COMPILE", cr.firstErrorSummary());
			}
			StudioApp app = null;
			try {
				app = cr.instantiateApp(project.entryClass());
				StudioContext ctx = new StudioContext(project.dir(), 1337L);
				app.init(ctx);
				for (int i = 0; i < 12; i++) app.step(1.0 / 60.0);
				String issue = app.selfCheck();
				if (issue != null && !issue.isBlank()) {
					int colon = issue.indexOf(':');
					String cat = colon > 0 ? issue.substring(0, colon).trim() : "CHECK_FAIL";
					String msg = colon > 0 ? issue.substring(colon + 1).trim() : issue;
					return BisectEngine.TestVerdict.fail(cat, msg);
				}
				return BisectEngine.TestVerdict.pass("selfCheck() passed");
			} catch (Exception ex) {
				return BisectEngine.TestVerdict.fail("RUNTIME", ex.toString());
			} finally {
				if (app != null) {
					try { app.dispose(); } catch (Exception ignored) { }
				}
			}
		};

		BisectEngine.BisectResult result = BisectEngine.bisect(repo, repo.headFeatureId(), oracle);
		if (result.culprit() == null) {
			return "PASS";
		}
		return result.culprit().featureId().value() + " [" + result.culpritVerdict().category() + "]";
	}

	/** Java syntax highlighting; delegates to the shared {@link CompactUi#highlightJava} tokenizer used by the diff panes too. */
	public static List<CompactUi.Span> highlightJava(String text) {
		return CompactUi.highlightJava(text);
	}

	// -------------------------------------------------------------------------
	// Interactive Swing GUI
	// -------------------------------------------------------------------------

	public void launchGui() {
		SwingUtilities.invokeLater(() -> {
			frame = new JFrame("CompactUi Studio — " + project.name());
			frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
			frame.addWindowListener(new WindowAdapter() {
				@Override public void windowClosing(WindowEvent e) {
					if (appLoop != null) appLoop.stop();
					if (activeApp != null) {
						try { activeApp.dispose(); } catch (Exception ignored) { }
						activeApp = null;
					}
				}
			});
			frame.setSize(1300, 800);
			frame.setLocationRelativeTo(null);

			JPanel root = buildStudioUi();
			frame.setContentPane(root);
			frame.setVisible(true);
		});
	}

	/**
	 * Builds the Studio window contents (toolbar, project/file trees, centre deck, live runtime viewport)
	 * without creating a top-level frame, so the layout can also be exercised headlessly by tests.
	 */
	public JPanel buildStudioUi() {
		if (studioRoot != null) return studioRoot;
		{
			JPanel root = new JPanel(new BorderLayout());
			root.setBackground(CompactUi.BG_LO);

			// Slim top bar: minimal project selector + the two primary tabs APP | CAPABILITIES.
			topBar = new JPanel(null) {
				@Override protected void paintComponent(java.awt.Graphics g0) {
					Graphics2D g = (Graphics2D) g0.create();
					int w = getWidth(), h = getHeight();
					g.setPaint(new GradientPaint(0, 0, CompactUi.TITLE_TOP, 0, h, CompactUi.TITLE_BOT));
					g.fillRect(0, 0, w, h);
					g.setColor(CompactUi.BG_LO);
					g.drawLine(0, h - 1, w, h - 1);
					g.dispose();
				}
			};
			topBar.setPreferredSize(new Dimension(1300, TOPBAR_H));
			projectSelector = new CompactUi.Dropdown(new String[0], idx -> {
				if (syncingSelector || idx == null || idx < 0 || idx >= selectorProjects.size()) return;
				Path dir = selectorProjects.get(idx);
				if (project != null && dir.equals(project.dir())) return;
				try {
					openProject(dir);
					if (frame != null) frame.setTitle("CompactUi Studio — " + project.name());
					// The selector keeps focus after a pick; hand it to the live app so keys reach the game.
					if (TAB_APP.equals(activeTab)) focusRuntimeViewLater();
				} catch (IOException ex) {
					JOptionPane.showMessageDialog(frame, "Failed to open project: " + ex.getMessage());
				}
			});
			projectSelector.setBounds(6, 4, 190, 18);
			topBar.add(projectSelector);
			topTabs = CompactUi.tabBar(TAB_APP, TAB_CAPABILITIES);
			topTabs.setBounds(206, 4, 220, 18);
			topTabs.setSelectedId(TAB_APP);
			topTabs.onSelect(id -> switchTab(TAB_APP.equals(id) ? TAB_APP : TAB_CAPABILITIES));
			topBar.add(topTabs);
			root.add(topBar, BorderLayout.NORTH);

			shellCards = new CardLayout();
			shellDeck = new JPanel(shellCards);
			shellDeck.setBackground(CompactUi.LCD_BG);
			root.add(shellDeck, BorderLayout.CENTER);

			dockDesktop = CompactUi.dockDesktop();
			shellDeck.add(dockDesktop, CARD_WORKBENCH);

			// Toolbar pane (anchor): CompactUi buttons for build / project / screen switching.
			toolbarPanel = dockDesktop.addPanel("toolbar", "COMPACTUI STUDIO", 0, 0, 1300, TOOLBAR_H, true);
			toolbarPanel.minSize(520, TOOLBAR_H);
			CompactUi.Button btnRun = toolbarPanel.button(6, 19, 104, 17, "RUN / REBUILD", () -> {
				saveActiveEditorToMap();
				compileAndRun();
			});
			CompactUi.Button btnOpen = toolbarPanel.button(114, 19, 112, 17, "OPEN PROJECT...", this::promptOpenProject);
			CompactUi.Button btnNew = toolbarPanel.button(230, 19, 96, 17, "NEW PROJECT", this::promptNewProject);
			workbenchTabs = toolbarPanel.tabBar(334, 18, 420, 18);
			workbenchTabs.addTab(TAB_CAPABILITIES, "CAPABILITIES").addTab("CODE", "CODE")
				.addTab("UI", "UI BUILDER").addTab("DAG", "DELTA-DAG");
			workbenchTabs.setSelectedId(TAB_CAPABILITIES);
			workbenchTabs.onSelect(this::switchTab);
			recLabel = toolbarPanel.label(766, 23, 220, "REC: 0 evts").color(new Color(0xFF7B7B));

			// Project / file explorer pane.
			explorerPanel = dockDesktop.addPanel("explorer", "PROJECT EXPLORER", 0, TOOLBAR_H, 210, 700, false);
			explorerPanel.minSize(120, 120);
			JPanel explorerContent = dockContent(explorerPanel);
			explorerContent.setLayout(new BorderLayout(0, 3));
			JPanel projSection = new JPanel(new BorderLayout(0, 1));
			projSection.setOpaque(false);
			projSection.setPreferredSize(new Dimension(200, 130));
			projSection.add(sectionLabel("PROJECTS"), BorderLayout.NORTH);
			projectTree = CompactUi.treeView(node -> {
				if (node != null && node.value != null && !node.value.equals(project.dir())) {
					try {
						openProject(node.value);
						if (frame != null) frame.setTitle("CompactUi Studio — " + project.name());
					} catch (IOException ex) {
						JOptionPane.showMessageDialog(frame, "Failed to open project: " + ex.getMessage());
					}
				}
			});
			projSection.add(projectTree, BorderLayout.CENTER);
			JPanel filesSection = new JPanel(new BorderLayout(0, 1));
			filesSection.setOpaque(false);
			filesSection.add(sectionLabel("PROJECT FILES"), BorderLayout.NORTH);
			fileTree = CompactUi.treeView(node -> {
				if (node != null && node.value != null && isBrowsableFile(node.value)) {
					openFile(node.value);
				}
			});
			filesSection.add(fileTree, BorderLayout.CENTER);
			explorerContent.add(projSection, BorderLayout.NORTH);
			explorerContent.add(filesSection, BorderLayout.CENTER);

			// Main pane: Code IDE / UI Builder / Delta-DAG deck.
			editorPanel = dockDesktop.addPanel("editor", "CAPABILITIES / CODE / UI BUILDER / DELTA-DAG", 210, TOOLBAR_H, 600, 560, false);
			editorPanel.minSize(220, 140);
			JPanel editorContent = dockContent(editorPanel);
			centerCards = new CardLayout();
			centerDeck = new JPanel(centerCards);
			centerDeck.setBackground(CompactUi.BG);

			CompactUi.Window editorHost = CompactUi.window("EDITOR", 620, 640);
			codeEditor = editorHost.textArea(0, 0, 620, 640);
			codeEditor.wrap(false).highlighter(CompactUiStudio::highlightJava);
			installKeystrokeFilter();

			uiBuilderPanel = new UiBuilderPanel(uiBuilderModel, () -> {
				String layoutKey = findLayoutFile();
				if (layoutKey == null) layoutKey = "UiLayout.java";
				String generated = uiBuilderModel.generateJavaSource();
				workingFiles.put(layoutKey, generated);
				if (layoutKey.equals(activeFile)) {
					suppressDocEvents = true;
					codeEditor.text(generated);
					suppressDocEvents = false;
				}
				updateRecLabel();
				compileAndRun();
			});

			dagPanel = new DagPanel(new DagPanel.Actions() {
				@Override public RepoState repo() { return repo; }
				@Override public NodeId checkedOutNode() { return checkedOutNode; }
				@Override public void onCheckout(NodeId nodeId) { checkout(nodeId); }
				@Override public void onCommitFeature() {
					onCommitFeature("");
				}
				@Override public void onCommitFeature(String plannedFeatureId) {
					saveActiveEditorToMap();
					String name = JOptionPane.showInputDialog(frame, "Feature branch name:", "feature/edit-" + customCommitSeq);
					if (name != null && !name.isBlank()) {
						commitFeature(name.trim(), "Studio commit: " + name.trim(), plannedFeatureId);
					}
				}
				@Override public void onAttachFix(NodeId targetFeatureId) {
					saveActiveEditorToMap();
					String summary = JOptionPane.showInputDialog(frame, "Fix summary for " + targetFeatureId.value() + ":", "fix/patch");
					if (summary != null && !summary.isBlank()) {
						attachFix(targetFeatureId, summary.trim());
					}
				}
				@Override public void onReplayFrame(CommitReplayer.ReplayFrame rf) {
					workingFiles = new LinkedHashMap<>(rf.files());
					if (rf.activeFile() != null && workingFiles.containsKey(rf.activeFile())) {
						activeFile = rf.activeFile();
					}
					applyEditorHighlighter(activeFile);
					suppressDocEvents = true;
					codeEditor.text(editorContent(activeFile));
					suppressDocEvents = false;
					switchTab("CODE");
				}
				@Override public String onRunBisectComparison() {
					return runBisect();
				}
			});

			appHost = new JPanel(new BorderLayout());
			appHost.setBackground(CompactUi.LCD_BG);
			shellDeck.add(appHost, TAB_APP);
			centerDeck.add(codeEditor, "CODE");
			centerDeck.add(uiBuilderPanel, "UI");
			featuresPanel = new FeaturesPanel(new FeaturesPanel.Actions() {
				@Override public RepoState repo() { return repo; }
				@Override public void onAddPlannedFeature(PlannedFeature pf) { addPlannedFeature(pf); }
				@Override public void onAddFeatureComment(String fid, FeatureComment cm) { addFeatureComment(fid, cm); }
				@Override public void onStatusMessage(String msg) { if (statusReadout != null) statusReadout.text(msg); }
				@Override public Path projectDir() { return project.dir(); }
				@Override public void onActiveWorkingTreeChanged() {
					checkout(checkedOutNode);
					syncUiFromState();
				}
			});

			centerDeck.add(dagPanel, "DAG");
			centerDeck.add(featuresPanel, TAB_CAPABILITIES);
			editorContent.add(centerDeck, BorderLayout.CENTER);

			// Live runtime viewport pane.
			CompactUi.DockPanel runtimeDock = dockDesktop.addPanel("runtime", "LIVE RUNTIME VIEWPORT (60 FPS)", 810, TOOLBAR_H, 490, 560, false);
			runtimeDock.minSize(200, 120);
			runtimePanel = runtimeDock;
			JPanel runtimeContent = dockContent(runtimeDock);
			runtimeSideContent = runtimeContent;

			CompactUi.Window rtHost = CompactUi.window("RUNTIME", 422, 260);
			runtimeCanvas = rtHost.canvas(0, 0, 422, 260, (g, w, h) -> {
				if (activeApp != null) {
					activeApp.render(g, w, h);
				} else {
					g.setColor(CompactUi.LCD_BG);
					g.fillRect(0, 0, w, h);
					g.setColor(new Color(0xFF7B7B));
					g.setFont(CompactUi.font(10, true));
					g.drawString("BUILD ERROR — FIX CODE TO RUN", 14, 30);
				}
			});
			runtimeCanvas.setFocusable(true);
			// Tab, arrows, Space and Enter belong to the running app while the canvas has focus.
			runtimeCanvas.setFocusTraversalKeysEnabled(false);
			runtimeCanvas.addMouseListener(new MouseAdapter() {
				@Override public void mousePressed(MouseEvent e) {
					runtimeCanvas.requestFocusInWindow();
					if (activeApp != null) activeApp.onPointer(e.getX(), e.getY(), true);
				}
				@Override public void mouseReleased(MouseEvent e) {
					if (activeApp != null) activeApp.onPointer(e.getX(), e.getY(), false);
				}
			});
			runtimeHost = new JPanel(new BorderLayout());
			runtimeHost.setBackground(CompactUi.LCD_BG);
			runtimeHost.add(runtimeCanvas, BorderLayout.CENTER);
			runtimeContent.add(runtimeHost, BorderLayout.CENTER);

			// Output / console pane: generated project controls, compiler diagnostics, status line.
			consolePanel = dockDesktop.addPanel("console", "OUTPUT / CONSOLE", 210, 600, 1090, 140, false);
			consolePanel.minSize(200, 70);
			JPanel consoleContent = dockContent(consolePanel);
			consoleContent.setLayout(new BorderLayout(0, 2));
			dynamicControlsBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
			dynamicControlsBar.setOpaque(false);
			diagBanner = consolePanel.readout(0, 0, 100, 18, "READY");
			consolePanel.remove(diagBanner);
			diagBanner.setPreferredSize(new Dimension(100, 18));
			statusReadout = consolePanel.readout(0, 0, 100, 16, "READY");
			consolePanel.remove(statusReadout);
			statusReadout.setPreferredSize(new Dimension(100, 16));
			statusReadout.color(CompactUi.TEXT);
			JPanel consoleBottom = new JPanel(new BorderLayout(0, 2));
			consoleBottom.setOpaque(false);
			consoleBottom.add(diagBanner, BorderLayout.NORTH);
			consoleBottom.add(statusReadout, BorderLayout.SOUTH);
			consoleContent.add(dynamicControlsBar, BorderLayout.CENTER);
			consoleContent.add(consoleBottom, BorderLayout.SOUTH);

			// Initial magnetic cluster: everything hangs off the toolbar anchor.
			explorerPanel.dockBelow(toolbarPanel);
			editorPanel.dockRight(explorerPanel);
			runtimeDock.dockRight(editorPanel);
			consolePanel.dockBelow(editorPanel);

			dockDesktop.addComponentListener(new ComponentAdapter() {
				@Override public void componentResized(ComponentEvent e) { layoutDockPanes(); }
			});
			layoutDockPanes();

			syncUiFromState();
			mountRuntimeView();
			updateDiagnosticUi();
			rebuildDynamicControls();
			switchTab(TAB_APP);

			KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(this::dispatchStudioKey);

			appLoop = new Timer(16, e -> {
				// Snapshot the live app: a project switch on another thread may clear it mid-tick.
				StudioApp app = activeApp;
				if (app != null) {
					app.step(1.0 / 60.0);
					if (activeAppView != null) activeAppView.repaint(); else runtimeCanvas.repaint();
					statusReadout.text("HEAD=" + checkedOutNode.value() + " | " + app.statusLine());
				}
			});
			appLoop.start();
			studioRoot = root;
			return root;
		}
	}

	/**
	 * Studio-wide {@link KeyEventDispatcher}: forwards key presses and releases to the live application unless
	 * focus sits on the tab strips, the project selector, or a text input, and consumes them while the runtime
	 * canvas owns focus so Swing does not steal Tab, arrows, Space, Enter or Alt from the app.
	 */
	public boolean dispatchStudioKey(KeyEvent e) {
		// Keys aimed at the top-bar tab strip or project selector navigate chrome instead of driving the live app.
		boolean chromeFocused = (topTabs != null && topTabs.isFocusOwner())
				|| (workbenchTabs != null && workbenchTabs.isFocusOwner())
				|| (projectSelector != null && projectSelector.isFocusOwner());
		// Typing in the code editor or any other text field must never leak into the live app.
		Component focusOwner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
		boolean textFocused = focusOwner instanceof JTextComponent
				|| (codeEditor != null && codeEditor.widget().isFocusOwner());
		if (activeApp != null && context != null && !chromeFocused && !textFocused) {
			if (e.getID() == KeyEvent.KEY_PRESSED) {
				context.setKeyDown(e.getKeyCode(), true);
				activeApp.onKey(e.getKeyCode(), true);
			} else if (e.getID() == KeyEvent.KEY_RELEASED) {
				context.setKeyDown(e.getKeyCode(), false);
				activeApp.onKey(e.getKeyCode(), false);
			}
		}
		// While the runtime canvas owns focus, consume key presses/releases so Swing focus traversal,
		// buttons and menu mnemonics cannot steal Tab, arrows, Space, Enter or Alt from the app.
		if (runtimeCanvas != null && runtimeCanvas.isFocusOwner()
				&& (e.getID() == KeyEvent.KEY_PRESSED || e.getID() == KeyEvent.KEY_RELEASED)) {
			return true;
		}
		return false;
	}

	private static final int TOOLBAR_H = 40;
	private static final int TOPBAR_H = 26;

	private CompactUi.Label sectionLabel(String text) {
		CompactUi.Label l = explorerPanel.label(0, 0, 100, text);
		explorerPanel.remove(l);
		l.color(CompactUi.TITLE_TEXT);
		l.setPreferredSize(new Dimension(100, 11));
		return l;
	}

	/**
	 * Adds a BorderLayout content host to a {@link CompactUi.DockPanel} that fills the area under the
	 * title bar, inset so the panel's 7px edge/corner resize grips stay reachable.
	 */
	private JPanel dockContent(CompactUi.DockPanel panel) {
		JPanel content = new JPanel(new BorderLayout());
		content.setOpaque(false);
		panel.add(content);
		dockContents.put(panel, content);
		panel.addComponentListener(new ComponentAdapter() {
			@Override public void componentResized(ComponentEvent e) { fitDockContent(panel); }
		});
		fitDockContent(panel);
		return content;
	}

	private void fitDockContent(CompactUi.DockPanel panel) {
		JPanel content = dockContents.get(panel);
		if (content == null) return;
		int inset = 4;
		int top = CompactUi.DockPanel.TITLE_H + 3;
		content.setBounds(inset, top, Math.max(0, panel.getWidth() - inset * 2), Math.max(0, panel.getHeight() - top - inset));
		content.revalidate();
	}

	public CompactUi.DockDesktop dockDesktop() { return dockDesktop; }

	public CompactUi.DockPanel studioDockPanel(String id) {
		return dockDesktop == null ? null : dockDesktop.panel(id);
	}

	/**
	 * Tiles the dock panes across the desktop the first time it has a size, and afterwards scales the
	 * user's arrangement proportionally when the desktop is resized, so panes keep filling the window.
	 */
	void layoutDockPanes() {
		if (dockDesktop == null) return;
		int W = dockDesktop.getWidth(), H = dockDesktop.getHeight();
		if (W <= 0 || H <= 0) return;
		CompactUi.DockPanel runtimeDock = dockDesktop.panel("runtime");
		if (laidOutW <= 0 || laidOutH <= 0) {
			int left = Math.max(150, Math.min(260, Math.round(W * 0.16f)));
			int right = Math.max(280, Math.min(620, Math.round(W * 0.38f)));
			int console = Math.max(80, Math.min(220, Math.round(H * 0.17f)));
			boolean history = hidesSideRuntime(activeTab);
			boolean noExplorer = !showsExplorer(activeTab);
			int rightW = history ? 0 : right;
			int leftW = noExplorer ? 0 : left;
			toolbarPanel.setPanelBounds(0, 0, W, TOOLBAR_H);
			explorerPanel.setPanelBounds(0, TOOLBAR_H, left, H - TOOLBAR_H);
			if (noExplorer) {
				explorerBoundsBeforeHidden = new Rectangle(0, TOOLBAR_H, left, H - TOOLBAR_H);
				explorerPanel.setPanelVisible(false);
			}
			editorPanel.setPanelBounds(leftW, TOOLBAR_H, W - leftW - rightW, H - TOOLBAR_H - console);
			runtimeDock.setPanelBounds(W - right, TOOLBAR_H, right, H - TOOLBAR_H - console);
			if (history) runtimeBoundsBeforeHistory = new Rectangle(W - right, TOOLBAR_H, right, H - TOOLBAR_H - console);
			consolePanel.setPanelBounds(leftW, H - console, W - leftW, console);
		} else if (W != laidOutW || H != laidOutH) {
			// The toolbar keeps its fixed height; the panes below it share the remaining height.
			double sx = W / (double) laidOutW;
			double sy = (H - TOOLBAR_H) / (double) Math.max(1, laidOutH - TOOLBAR_H);
			for (CompactUi.DockPanel p : dockDesktop.panels()) {
				Rectangle b = (p == runtimeDock && !p.isVisible() && runtimeBoundsBeforeHistory != null)
						? runtimeBoundsBeforeHistory
						: (p == explorerPanel && !p.isVisible() && explorerBoundsBeforeHidden != null)
						? explorerBoundsBeforeHidden
						: new Rectangle(p.panelX(), p.panelY(), p.panelW(), p.isShaded() ? p.panelH() : p.getHeight());
				int nx = (int) Math.round(b.x * sx);
				int ny = TOOLBAR_H + (int) Math.round((b.y - TOOLBAR_H) * sy);
				int nw = Math.max(p.minWidth(), (int) Math.round((b.x + b.width) * sx) - nx);
				int nh = Math.max(p.minHeight(), TOOLBAR_H + (int) Math.round((b.y + b.height - TOOLBAR_H) * sy) - ny);
				if (p == toolbarPanel) { nx = 0; ny = 0; nw = W; nh = TOOLBAR_H; }
				if (p == runtimeDock && !p.isVisible() && runtimeBoundsBeforeHistory != null) {
					runtimeBoundsBeforeHistory = new Rectangle(nx, ny, nw, nh);
					p.setPanelBounds(nx, ny, nw, nh);
				} else {
					p.setPanelBounds(nx, ny, nw, nh);
				}
				if (p == explorerPanel && !p.isVisible() && explorerBoundsBeforeHidden != null) {
					explorerBoundsBeforeHidden = new Rectangle(nx, ny, nw, nh);
				}
			}
		}
		laidOutW = W;
		laidOutH = H;
		for (CompactUi.DockPanel p : dockDesktop.panels()) fitDockContent(p);
	}

	// -------------------------------------------------------------------------
	// Screen switching: APP shows the live application in full focus and ticks it; UI BUILDER keeps the
	// side live preview running. CODE, CAPABILITIES and DELTA-DAG pause the live project.
	// -------------------------------------------------------------------------

	public static final String TAB_APP = "APP";
	public static final String TAB_CAPABILITIES = "CAPABILITIES";

	public String activeTab() { return activeTab; }
	public JPanel runtimeViewport() { return runtimePanel; }
	public boolean isRuntimeViewportVisible() { return runtimePanel != null && runtimePanel.isVisible(); }
	public boolean isAppLoopRunning() { return appLoop != null && appLoop.isRunning(); }
	public boolean isHistoryPaused() { return historyPaused; }
	public CompactUi.TabBar topTabs() { return topTabs; }
	/** Inner workbench tab strip (CAPABILITIES | CODE | UI BUILDER | DELTA-DAG) inside the CAPABILITIES tab. */
	public CompactUi.TabBar workbenchTabs() { return workbenchTabs; }
	public CompactUi.Dropdown projectSelector() { return projectSelector; }
	public JPanel topBar() { return topBar; }
	/** The primary top-level tab currently shown: APP or CAPABILITIES. */
	public String activePrimaryTab() { return TAB_APP.equals(activeTab) ? TAB_APP : TAB_CAPABILITIES; }
	/** True when the CAPABILITIES workbench (dock desktop with IDE panes) is showing below the top bar. */
	public boolean isWorkbenchVisible() { return dockDesktop != null && dockDesktop.isVisible() && shellDeck != null && dockDesktop.getParent() == shellDeck; }
	/** True when the project explorer / file tree pane is showing. */
	public boolean isExplorerVisible() { return explorerPanel != null && explorerPanel.isVisible(); }
	/** True when only the top bar and the full-bleed application host are showing. */
	public boolean isAppOnlyView() {
		if (studioRoot == null || appHost == null || topBar == null) return false;
		if (!appHost.isVisible() || (dockDesktop != null && dockDesktop.isVisible())) return false;
		if (runtimeHost == null || runtimeHost.getParent() != appHost) return false;
		return appHost.getWidth() >= shellDeck.getWidth() && appHost.getY() == 0;
	}
	public JPanel appHost() { return appHost; }
	/** True when the live application view is mounted in the centre APP card. */
	public boolean isAppViewInCentre() { return runtimeHost != null && appHost != null && runtimeHost.getParent() == appHost; }

	/** Normalizes tab ids; "FEATURES" is kept as an alias of the CAPABILITIES tab. */
	static String normalizeTab(String tab) {
		if (tab == null) return null;
		String t = tab.trim().toUpperCase(Locale.ROOT);
		if ("FEATURES".equals(t)) return TAB_CAPABILITIES;
		return t;
	}

	/** Screens that tick the live project: the APP tab and the UI BUILDER live preview. */
	static boolean runsLiveRuntime(String tab) {
		return TAB_APP.equals(tab) || "UI".equals(tab);
	}

	/** Screens where the side runtime viewport is hidden so the centre pane uses the full width. */
	static boolean hidesSideRuntime(String tab) {
		return TAB_APP.equals(tab) || TAB_CAPABILITIES.equals(tab) || "DAG".equals(tab);
	}

	/** Workbench screens that show the project explorer / file tree: CODE and UI BUILDER. */
	static boolean showsExplorer(String tab) {
		return "CODE".equals(tab) || "UI".equals(tab);
	}

	public FeaturesPanel featuresPanel() { return featuresPanel; }
	public DagPanel dagPanel() { return dagPanel; }

	/**
	 * Switches between "APP", "CAPABILITIES" (alias "FEATURES"), "CODE", "UI" and "DAG".
	 * APP shows only the running application, full-bleed below the slim top bar, with the whole IDE
	 * workbench hidden. CAPABILITIES, CODE, UI and DAG show the workbench with the top-level CAPABILITIES
	 * tab selected and the matching inner workbench sub-tab. CAPABILITIES and DELTA-DAG also hide the side viewport so the
	 * capabilities / history screens use the full width. The live project only ticks on APP and UI BUILDER;
	 * CODE, CAPABILITIES and DELTA-DAG pause it (loop timer + generic "pause" control) so it is not ticking
	 * or playing sound, and returning to a live screen resumes playback only if it was playing before.
	 */
	public void switchTab(String requested) {
		String tab = normalizeTab(requested);
		if (!TAB_APP.equals(tab) && !"CODE".equals(tab) && !"UI".equals(tab) && !"DAG".equals(tab) && !TAB_CAPABILITIES.equals(tab)) {
			throw new IllegalArgumentException("Unknown studio tab: " + requested);
		}
		boolean wasLive = runsLiveRuntime(activeTab);
		boolean live = runsLiveRuntime(tab);
		if (!live && wasLive) {
			pauseRuntimeForHistory();
		}
		activeTab = tab;
		if ("UI".equals(tab) && uiBuilderPanel != null) uiBuilderPanel.refresh();
		if ("DAG".equals(tab) && dagPanel != null) dagPanel.refresh();
		if (TAB_CAPABILITIES.equals(tab) && featuresPanel != null) featuresPanel.refresh();
		boolean app = TAB_APP.equals(tab);
		placeRuntimeHost(app);
		if (centerCards != null && centerDeck != null && !app) centerCards.show(centerDeck, tab);
		if (shellCards != null && shellDeck != null) shellCards.show(shellDeck, app ? TAB_APP : CARD_WORKBENCH);
		if (runtimePanel != null) {
			applyRuntimeVisibilityForHistory(hidesSideRuntime(tab));
		}
		if (explorerPanel != null) {
			applyExplorerVisibility(!showsExplorer(tab));
		}
		if (live && !wasLive) {
			resumeRuntimeFromHistory();
		}
		highlightActiveTab();
		if (app) focusRuntimeViewLater();
	}

	/** Mounts the live application view in the centre APP card, or back in the side runtime viewport. */
	private void placeRuntimeHost(boolean inCentre) {
		if (runtimeHost == null || appHost == null) return;
		java.awt.Container want = inCentre ? appHost : runtimeSideContent;
		if (want == null || runtimeHost.getParent() == want) return;
		if (runtimeHost.getParent() != null) runtimeHost.getParent().remove(runtimeHost);
		want.add(runtimeHost, BorderLayout.CENTER);
		want.revalidate();
		want.repaint();
	}

	/**
	 * Hides the runtime dock pane on the APP, CAPABILITIES and DELTA-DAG screens and lets the editor and console panes grow into
	 * the freed strip when they were sitting flush against it; restores the saved arrangement on return.
	 */
	private void applyRuntimeVisibilityForHistory(boolean history) {
		CompactUi.DockPanel rt = (CompactUi.DockPanel) runtimePanel;
		if (history) {
			if (rt.isVisible()) {
				runtimeBoundsBeforeHistory = new Rectangle(rt.panelX(), rt.panelY(), rt.panelW(), rt.panelH());
				Rectangle rb = runtimeBoundsBeforeHistory;
				for (CompactUi.DockPanel p : new CompactUi.DockPanel[]{editorPanel, consolePanel}) {
					boolean touchesLeft = Math.abs((p.panelX() + p.panelW()) - rb.x) <= CompactUi.DockDesktop.SNAP_DIST;
					boolean overlapsY = p.panelY() < rb.y + rb.height && p.panelY() + p.panelH() > rb.y;
					if (touchesLeft && overlapsY) {
						p.setPanelBounds(p.panelX(), p.panelY(), rb.x + rb.width - p.panelX(), p.panelH());
					}
				}
				rt.setPanelVisible(false);
			}
		} else if (!rt.isVisible()) {
			if (runtimeBoundsBeforeHistory != null) {
				Rectangle rb = runtimeBoundsBeforeHistory;
				for (CompactUi.DockPanel p : new CompactUi.DockPanel[]{editorPanel, consolePanel}) {
					boolean extended = Math.abs((p.panelX() + p.panelW()) - (rb.x + rb.width)) <= CompactUi.DockDesktop.SNAP_DIST
							&& p.panelX() < rb.x;
					boolean overlapsY = p.panelY() < rb.y + rb.height && p.panelY() + p.panelH() > rb.y;
					if (extended && overlapsY) {
						p.setPanelBounds(p.panelX(), p.panelY(), rb.x - p.panelX(), p.panelH());
					}
				}
				rt.setPanelBounds(rb.x, rb.y, rb.width, rb.height);
			}
			rt.setPanelVisible(true);
			runtimeBoundsBeforeHistory = null;
		}
		for (CompactUi.DockPanel p : dockDesktop.panels()) fitDockContent(p);
		dockDesktop.revalidate();
		dockDesktop.repaint();
	}

	private void pauseRuntimeForHistory() {
		if (historyPaused) return;
		resumePlaybackAfterHistory = activeApp != null && activeApp.playbackActive();
		if (appLoop != null) appLoop.stop();
		if (activeApp != null) activeApp.onControl("pause", Boolean.TRUE);
		historyPaused = true;
	}

	private void resumeRuntimeFromHistory() {
		if (!historyPaused) return;
		historyPaused = false;
		if (appLoop != null) appLoop.start();
		if (activeApp != null && resumePlaybackAfterHistory) activeApp.onControl("play", Boolean.TRUE);
		resumePlaybackAfterHistory = false;
	}

	private void highlightActiveTab() {
		if (topTabs != null) topTabs.setSelectedId(activePrimaryTab());
		if (workbenchTabs != null && !TAB_APP.equals(activeTab)) workbenchTabs.setSelectedId(activeTab);
	}

	/**
	 * Hides the project explorer / file tree on the CAPABILITIES and DELTA-DAG workbench screens (and while the
	 * APP tab shows the bare application), letting the editor and console panes grow into its strip when they
	 * sit flush against it; restores the saved arrangement on CODE / UI BUILDER.
	 */
	private void applyExplorerVisibility(boolean hide) {
		CompactUi.DockPanel ex = explorerPanel;
		if (hide) {
			if (ex.isVisible()) {
				explorerBoundsBeforeHidden = new Rectangle(ex.panelX(), ex.panelY(), ex.panelW(), ex.panelH());
				Rectangle eb = explorerBoundsBeforeHidden;
				for (CompactUi.DockPanel p : new CompactUi.DockPanel[]{editorPanel, consolePanel}) {
					boolean touchesRight = Math.abs(p.panelX() - (eb.x + eb.width)) <= CompactUi.DockDesktop.SNAP_DIST;
					boolean overlapsY = p.panelY() < eb.y + eb.height && p.panelY() + p.panelH() > eb.y;
					if (touchesRight && overlapsY) {
						p.setPanelBounds(eb.x, p.panelY(), p.panelX() + p.panelW() - eb.x, p.panelH());
					}
				}
				ex.setPanelVisible(false);
			}
		} else if (!ex.isVisible()) {
			if (explorerBoundsBeforeHidden != null) {
				Rectangle eb = explorerBoundsBeforeHidden;
				for (CompactUi.DockPanel p : new CompactUi.DockPanel[]{editorPanel, consolePanel}) {
					boolean extended = Math.abs(p.panelX() - eb.x) <= CompactUi.DockDesktop.SNAP_DIST
							&& p.panelX() + p.panelW() > eb.x + eb.width;
					boolean overlapsY = p.panelY() < eb.y + eb.height && p.panelY() + p.panelH() > eb.y;
					if (extended && overlapsY) {
						p.setPanelBounds(eb.x + eb.width, p.panelY(), p.panelX() + p.panelW() - (eb.x + eb.width), p.panelH());
					}
				}
				ex.setPanelBounds(eb.x, eb.y, eb.width, eb.height);
			}
			ex.setPanelVisible(true);
			explorerBoundsBeforeHidden = null;
		}
		for (CompactUi.DockPanel p : dockDesktop.panels()) fitDockContent(p);
		dockDesktop.revalidate();
		dockDesktop.repaint();
	}

	private void promptOpenProject() {
		JFileChooser chooser = new JFileChooser(workspaceRoot.resolve("projects").toFile());
		chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
		chooser.setDialogTitle("Open CompactUi Studio Project Folder");
		if (chooser.showOpenDialog(frame) == JFileChooser.APPROVE_OPTION) {
			try {
				openProject(chooser.getSelectedFile().toPath());
				refreshDiscoveredProjects();
				syncUiFromState();
				if (frame != null) frame.setTitle("CompactUi Studio — " + project.name());
			} catch (IOException ex) {
				JOptionPane.showMessageDialog(frame, "Could not open project: " + ex.getMessage());
			}
		}
	}

	private void promptNewProject() {
		String name = JOptionPane.showInputDialog(frame, "New project name:", "My Studio App");
		if (name == null || name.isBlank()) return;
		String slug = name.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
		if (slug.isEmpty()) slug = "project-" + System.currentTimeMillis();
		Path dir = workspaceRoot.resolve("projects").resolve(slug);
		try {
			ProjectLoader.createBlankProject(dir, name.trim());
			refreshDiscoveredProjects();
			openProject(dir);
			if (frame != null) frame.setTitle("CompactUi Studio — " + project.name());
		} catch (IOException ex) {
			JOptionPane.showMessageDialog(frame, "Could not create project: " + ex.getMessage());
		}
	}

	private void rebuildDynamicControls() {
		if (dynamicControlsBar == null) return;
		dynamicControlsBar.removeAll();
		for (UiBuilderModel.WidgetDef w : uiBuilderModel.widgets()) {
			String act = w.action.isEmpty() ? w.id : w.action;
			switch (w.type) {
				case BUTTON -> {
					CompactUi.Button b = consolePanel.button(0, 0, 0, 0, w.label, () -> {
						if (activeApp != null) activeApp.onControl(act, Boolean.TRUE);
					});
					consolePanel.remove(b);
					b.setPreferredSize(controlSize(w.label));
					dynamicControlsBar.add(b);
				}
				case TOGGLE -> {
					CompactUi.Button tb = consolePanel.toggle(0, 0, 0, 0, w.label, w.value >= 0.5, on -> {
						if (context != null) context.setToggle(act, on);
						if (activeApp != null) activeApp.onControl(act, on);
					});
					consolePanel.remove(tb);
					tb.setPreferredSize(controlSize(w.label));
					dynamicControlsBar.add(tb);
				}
				case SLIDER -> {
					double norm = (w.max > w.min) ? (w.value - w.min) / (w.max - w.min) : 0.5;
					CompactUi.Label lbl = consolePanel.label(0, 0, 0, w.label);
					consolePanel.remove(lbl);
					lbl.setPreferredSize(new Dimension(Math.max(24, w.label.length() * 6 + 4), 16));
					CompactUi.Slider sl = consolePanel.slider(0, 0, 78, 14, Math.max(0, Math.min(1, norm)), v -> {
						double val = w.min + v * (w.max - w.min);
						if (context != null) context.setSlider(act, val);
						if (activeApp != null) activeApp.onControl(act, val);
					});
					consolePanel.remove(sl);
					sl.setPreferredSize(new Dimension(78, 14));
					sl.setToolTipText(w.label);
					dynamicControlsBar.add(lbl);
					dynamicControlsBar.add(sl);
				}
				default -> { }
			}
		}
		dynamicControlsBar.revalidate();
		dynamicControlsBar.repaint();
	}

	private static Dimension controlSize(String label) {
		return new Dimension(Math.max(36, label.length() * 6 + 14), 17);
	}

	private void installKeystrokeFilter() {
		AbstractDocument doc = (AbstractDocument) codeEditor.widget().getDocument();
		doc.setDocumentFilter(new DocumentFilter() {
			@Override
			public void insertString(FilterBypass fb, int offset, String string, AttributeSet attr) throws BadLocationException {
				super.insertString(fb, offset, string, attr);
				if (!suppressDocEvents && recordsKeystrokes() && string != null && !string.isEmpty()) {
					recorder.recordInsert(activeFile, offset, string);
					storeEditorText(codeEditor.text());
					updateRecLabel();
				}
			}

			@Override
			public void remove(FilterBypass fb, int offset, int length) throws BadLocationException {
				String removed = (!suppressDocEvents && length > 0) ? fb.getDocument().getText(offset, length) : "";
				super.remove(fb, offset, length);
				if (!suppressDocEvents && activeFile != null && !removed.isEmpty()) {
					if (recordsKeystrokes()) recorder.recordDelete(activeFile, offset, removed);
					storeEditorText(codeEditor.text());
					updateRecLabel();
				}
			}

			@Override
			public void replace(FilterBypass fb, int offset, int length, String text, AttributeSet attrs) throws BadLocationException {
				String removed = (!suppressDocEvents && length > 0) ? fb.getDocument().getText(offset, length) : "";
				super.replace(fb, offset, length, text, attrs);
				if (!suppressDocEvents && recordsKeystrokes()) {
					if (!removed.isEmpty()) recorder.recordDelete(activeFile, offset, removed);
					if (text != null && !text.isEmpty()) recorder.recordInsert(activeFile, offset, text);
					storeEditorText(codeEditor.text());
					updateRecLabel();
				}
			}
		});
	}

	private void saveActiveEditorToMap() {
		if (codeEditor != null && activeFile != null) {
			storeEditorText(codeEditor.text());
		}
	}

	/** Keystroke tapes belong to working-tree commits; edits to {@code .deltavcs/} files are plain file saves and are not recorded. */
	private boolean recordsKeystrokes() {
		return activeFile != null && !ProjectLoader.isDeltaVcsKey(activeFile);
	}

	/** Records the editor's current text for the active file: {@code .deltavcs/} files in their own map, others in the working tree. */
	private void storeEditorText(String text) {
		if (activeFile == null) return;
		if (ProjectLoader.isDeltaVcsKey(activeFile)) {
			if (!text.equals(deltaVcsFiles.get(activeFile))) {
				deltaVcsFiles.put(activeFile, text);
				dirtyDeltaVcsFiles.add(activeFile);
			}
		} else {
			workingFiles.put(activeFile, text);
		}
	}

	/** True when {@code key} is a working-tree file or one of the project's {@code .deltavcs/} files shown in the CODE tree. */
	private boolean isBrowsableFile(String key) {
		return key != null && (workingFiles.containsKey(key) || deltaVcsFiles.containsKey(key));
	}

	/**
	 * Java syntax colouring for source files. {@code .deltavcs/} files are shown as plain text: they are not Java,
	 * and the Java tokenizer's regex can overflow the stack on very large commit files (hundreds of KB).
	 */
	private void applyEditorHighlighter(String key) {
		if (codeEditor == null) return;
		boolean plain = ProjectLoader.isDeltaVcsKey(key);
		if (plain != editorPlainText) {
			editorPlainText = plain;
			codeEditor.highlighter(plain ? null : CompactUiStudio::highlightJava);
		}
	}

	private boolean editorPlainText = false;

	/** Editor text for {@code key}, from the {@code .deltavcs/} map or the working tree. */
	private String editorContent(String key) {
		if (key == null) return "";
		if (ProjectLoader.isDeltaVcsKey(key)) return deltaVcsFiles.getOrDefault(key, "");
		return workingFiles.getOrDefault(key, "");
	}

	/**
	 * Re-reads the project's {@code .deltavcs/} files from disk for the CODE tree, keeping unsaved edits.
	 * Called whenever the tree is rebuilt, so commits, checkouts and external writes show up.
	 */
	private void refreshDeltaVcsFiles() {
		if (project == null) return;
		Map<String, String> fresh;
		try {
			fresh = ProjectLoader.readDeltaVcsFiles(project.dir());
		} catch (IOException ex) {
			return;
		}
		for (String dirty : dirtyDeltaVcsFiles) {
			if (deltaVcsFiles.containsKey(dirty)) fresh.put(dirty, deltaVcsFiles.get(dirty));
		}
		deltaVcsFiles = fresh;
		dirtyDeltaVcsFiles.retainAll(fresh.keySet());
	}

	/**
	 * Writes edited {@code .deltavcs/} files back to disk. If the edit changed DAG metadata, the in-memory
	 * repository is reloaded from disk so the next repository save does not overwrite the edit; an edit that
	 * no longer parses is left on disk untouched and the in-memory repository is kept.
	 */
	private void flushDeltaVcsEdits() {
		if (project == null || dirtyDeltaVcsFiles.isEmpty()) return;
		saveActiveEditorToMap();
		boolean wrote = false;
		for (String key : new ArrayList<>(dirtyDeltaVcsFiles)) {
			String text = deltaVcsFiles.get(key);
			if (text == null) continue;
			try {
				ProjectLoader.saveDeltaVcsFile(project.dir(), key, text);
				dirtyDeltaVcsFiles.remove(key);
				wrote = true;
			} catch (IOException ex) {
				if (statusReadout != null) statusReadout.text("Could not save " + key + ": " + ex.getMessage());
			}
		}
		if (wrote) reloadRepoFromDisk();
	}

	private void reloadRepoFromDisk() {
		Path dvcsDir = project.dir().resolve(".deltavcs");
		if (!java.nio.file.Files.isDirectory(dvcsDir) || !java.nio.file.Files.isRegularFile(dvcsDir.resolve("HEAD"))) return;
		try {
			RepoState loaded = deltavcs.store.RepoStore.load(project.dir()).withUnlinkedCommitsSurfaced();
			this.repo = loaded;
			if (checkedOutNode == null || !repo.features().containsKey(checkedOutNode)) {
				checkedOutNode = repo.headFeatureId();
			}
		} catch (Exception ex) {
			if (statusReadout != null) statusReadout.text(".deltavcs edit saved, but it does not parse; DAG view kept previous state");
		}
	}

	private void openFile(String fileName) {
		saveActiveEditorToMap();
		if (activeFile != null && !activeFile.equals(fileName) && ProjectLoader.isDeltaVcsKey(activeFile)) {
			flushDeltaVcsEdits();
		}
		activeFile = fileName;
		if (codeEditor != null) {
			applyEditorHighlighter(fileName);
			suppressDocEvents = true;
			codeEditor.text(editorContent(fileName));
			suppressDocEvents = false;
		}
		if (fileTree != null) fileTree.highlightValue(activeFile);
	}

	private String projectLabel(Path dir) {
		try {
			return ProjectLoader.load(dir).name();
		} catch (Exception ex) {
			return String.valueOf(dir.getFileName());
		}
	}

	private void syncUiFromState() {
		if (projectTree != null) {
			CompactUi.TreeNode<Path> rootNode = CompactUi.node("workspace/", null);
			for (Path p : discoveredProjects) {
				String label = p.equals(workspaceRoot) ? ". (Studio IDE)" : "projects/" + p.getFileName();
				rootNode.add(CompactUi.node(label, p));
			}
			projectTree.roots(List.of(rootNode)).expandAll().highlightValue(project.dir());
		}
		if (projectSelector != null) {
			syncingSelector = true;
			try {
				selectorProjects.clear();
				List<String> labels = new ArrayList<>();
				for (Path p : discoveredProjects) {
					selectorProjects.add(p);
					labels.add(p.equals(workspaceRoot) ? "Studio IDE" : projectLabel(p));
				}
				if (project != null && !selectorProjects.contains(project.dir())) {
					selectorProjects.add(project.dir());
					labels.add(project.name());
				}
				projectSelector.setItems(labels);
				if (project != null) projectSelector.setSelectedIndex(selectorProjects.indexOf(project.dir()));
			} finally {
				syncingSelector = false;
			}
		}
		refreshDeltaVcsFiles();
		if (fileTree != null) {
			TreeSet<String> allKeys = new TreeSet<>(workingFiles.keySet());
			allKeys.addAll(deltaVcsFiles.keySet());
			List<String> files = new ArrayList<>(allKeys);
			CompactUi.TreeNode<String> rootNode = CompactUi.node(project.dir().getFileName() + "/", null);
			Map<String, CompactUi.TreeNode<String>> dirs = new LinkedHashMap<>();
			for (String f : files) {
				String[] parts = f.split("/");
				CompactUi.TreeNode<String> parent = rootNode;
				StringBuilder dirKey = new StringBuilder();
				for (int i = 0; i < parts.length - 1; i++) {
					if (dirKey.length() > 0) dirKey.append('/');
					dirKey.append(parts[i]);
					String key = dirKey.toString();
					CompactUi.TreeNode<String> dirNode = dirs.get(key);
					if (dirNode == null) {
						dirNode = CompactUi.node(parts[i] + "/", null);
						parent.add(dirNode);
						dirs.put(key, dirNode);
					}
					parent = dirNode;
				}
				parent.add(CompactUi.node(parts[parts.length - 1], f));
			}
			fileTree.roots(List.of(rootNode)).expandAll().highlightValue(activeFile);
		}
		if (codeEditor != null && activeFile != null) {
			applyEditorHighlighter(activeFile);
			suppressDocEvents = true;
			codeEditor.text(editorContent(activeFile));
			suppressDocEvents = false;
		}
		if (uiBuilderPanel != null) uiBuilderPanel.refresh();
		if (dagPanel != null) dagPanel.refresh();
		if (featuresPanel != null) featuresPanel.refresh();
		updateRecLabel();
	}

	private void updateDiagnosticUi() {
		if (diagBanner == null || lastCompile == null) return;
		if (lastCompile.success()) {
			diagBanner.color(CompactUi.LED);
			diagBanner.text("COMPILED OK (" + lastCompile.elapsedMs() + " ms) — " + lastCompile.classNames().size() + " classes");
		} else {
			diagBanner.color(new Color(0xFF9C9C));
			diagBanner.text("ERROR: " + lastCompile.firstErrorSummary());
		}
	}

	private void updateRecLabel() {
		if (recLabel != null) {
			recLabel.text("REC: " + recorder.count() + " evts");
		}
	}



	private static List<LinePatch> computePatches(Map<String, String> before, Map<String, String> after) {
		List<LinePatch> patches = new ArrayList<>();
		TreeSet<String> all = new TreeSet<>();
		all.addAll(before.keySet());
		all.addAll(after.keySet());
		for (String f : all) {
			String a = before.getOrDefault(f, "");
			String b = after.getOrDefault(f, "");
			if (!a.equals(b)) patches.add(PatchEngine.diff(f, a, b));
		}
		return patches;
	}

	private static List<KeystrokeEvent> synthesizeTape(Map<String, String> before, Map<String, String> after) {
		List<KeystrokeEvent> out = new ArrayList<>();
		TreeSet<String> all = new TreeSet<>();
		all.addAll(before.keySet());
		all.addAll(after.keySet());
		long t = 0L;
		for (String f : all) {
			String a = before.getOrDefault(f, "");
			String b = after.getOrDefault(f, "");
			if (!a.equals(b)) t = ProjectLoader.appendKeystrokes(f, a, b, out, t);
		}
		return out;
	}

	// -------------------------------------------------------------------------
	// Generic Headless Studio Preview Renderer (--render)
	// -------------------------------------------------------------------------

	public void renderPreviewPng(Path outPath) throws Exception {
		if (activeApp != null) {
			for (int i = 0; i < 95; i++) {
				activeApp.step(1.0 / 60.0);
			}
		}
		String bisectSummary = runBisect();

		int W = 1360;
		int H = 820;
		BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

		g.setPaint(new GradientPaint(0, 0, new Color(0x161920), 0, H, new Color(0x0B0D11)));
		g.fillRect(0, 0, W, H);

		int pad = 14;
		int wx = pad, wy = pad, ww = W - pad * 2, wh = H - pad * 2;
		g.setColor(CompactUi.BG);
		g.fillRect(wx, wy, ww, wh);
		CompactUi.bevel(g, wx, wy, ww, wh, false);

		// Titlebar
		g.setPaint(new GradientPaint(0, wy, CompactUi.TITLE_TOP, 0, wy + 24, CompactUi.TITLE_BOT));
		g.fillRect(wx + 1, wy + 1, ww - 2, 24);
		g.setFont(new Font(Font.MONOSPACED, Font.BOLD, 12));
		g.setColor(CompactUi.TITLE_TEXT);
		g.drawString("COMPACTUI STUDIO  —  PROJECT: " + project.name().toUpperCase(Locale.ROOT), wx + 12, wy + 17);
		g.setColor(CompactUi.LED);
		String okBadge = "JAVAC IN-MEMORY: OK (" + (lastCompile != null ? lastCompile.elapsedMs() : 0) + "ms)";
		g.drawString(okBadge, wx + ww - 265, wy + 17);

		// Toolbar strip
		int ty = wy + 27;
		g.setColor(CompactUi.BG_LO);
		g.fillRect(wx + 4, ty, ww - 8, 24);
		String[] pills = {"[RUN / REBUILD]", "[OPEN PROJECT]", "[NEW PROJECT]", "[CODE IDE]", "[UI BUILDER]", "[DELTA-DAG]"};
		int px = wx + 10;
		g.setFont(new Font(Font.MONOSPACED, Font.BOLD, 10));
		for (int i = 0; i < pills.length; i++) {
			int pw = g.getFontMetrics().stringWidth(pills[i]) + 10;
			g.setColor(i == 0 ? new Color(0x163822) : CompactUi.BG_HI);
			g.fillRect(px, ty + 3, pw, 18);
			CompactUi.bevel(g, px, ty + 3, pw, 18, false);
			g.setColor(i == 0 ? CompactUi.LED : (i == 1 ? CompactUi.ACCENT : CompactUi.TEXT));
			g.drawString(pills[i], px + 5, ty + 15);
			px += pw + 6;
		}
		g.setColor(new Color(0xFF7B7B));
		g.drawString("● REC KEYSTROKES  |  HEAD=" + checkedOutNode.value(), wx + ww - 315, ty + 15);

		int topY = ty + 30;
		int topH = 430;

		// 1) Left Sidebar: Projects + Project Files
		int leftX = wx + 6, leftW = 205;
		drawPanelFrame(g, leftX, topY, leftW, topH, "WORKSPACE & FILES");
		int fy = topY + 34;
		g.setFont(new Font(Font.MONOSPACED, Font.BOLD, 10));
		g.setColor(CompactUi.ACCENT);
		g.drawString("v PROJECTS (open any):", leftX + 8, fy);
		fy += 17;
		g.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 10));
		for (Path p : discoveredProjects) {
			boolean cur = p.equals(project.dir());
			if (cur) {
				g.setColor(CompactUi.SEL);
				g.fillRect(leftX + 5, fy - 11, leftW - 10, 15);
			}
			g.setColor(cur ? CompactUi.LED : CompactUi.TEXT_DIM);
			String lbl = p.equals(workspaceRoot) ? ". (Studio IDE)" : "projects/" + p.getFileName();
			g.drawString((cur ? " * " : "   ") + lbl, leftX + 8, fy);
			fy += 16;
		}
		fy += 10;
		g.setFont(new Font(Font.MONOSPACED, Font.BOLD, 10));
		g.setColor(CompactUi.LED);
		g.drawString("v files (" + workingFiles.size() + "):", leftX + 8, fy);
		fy += 17;
		g.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 10));
		List<String> files = new ArrayList<>(new TreeSet<>(workingFiles.keySet()));
		String shownFile = activeFile != null ? activeFile : files.get(0);
		int maxShow = Math.min(files.size(), 15);
		for (int i = 0; i < maxShow; i++) {
			String f = files.get(i);
			boolean sel = f.equals(shownFile);
			if (sel) {
				g.setColor(CompactUi.SEL);
				g.fillRect(leftX + 5, fy - 11, leftW - 10, 15);
			}
			g.setColor(sel ? CompactUi.TITLE_TEXT : CompactUi.TEXT);
			String disp = f.length() > 23 ? "..." + f.substring(f.length() - 20) : f;
			g.drawString(" |- " + disp, leftX + 8, fy);
			fy += 16;
		}

		// 2) Center Java Editor
		int edX = leftX + leftW + 8, edW = 530;
		drawPanelFrame(g, edX, topY, edW, topH, "JAVA EDITOR — " + shownFile + " (Tabs · Keystroke Tape)");
		String src = workingFiles.getOrDefault(shownFile, "");
		String[] lines = src.split("\n", -1);
		g.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
		int ly = topY + 34;
		int maxLines = Math.min(lines.length, 24);
		for (int i = 0; i < maxLines; i++) {
			g.setColor(new Color(0x4E5866));
			g.drawString(String.format("%2d", i + 1), edX + 8, ly);
			String line = lines[i].replace("\t", "    ");
			if (line.length() > 66) line = line.substring(0, 65) + "~";
			drawHighlightedLine(g, line, edX + 30, ly);
			ly += 16;
		}

		// 3) Right Live Runtime Viewport
		int rtX = edX + edW + 8, rtW = ww - (rtX - wx) - 6;
		drawPanelFrame(g, rtX, topY, rtW, topH, "LIVE RUNTIME VIEWPORT — " + project.entryClass() + " (60 FPS)");
		int vpX = rtX + 8, vpY = topY + 24, vpW = rtW - 16, vpH = 310;
		g.setColor(Color.BLACK);
		g.fillRect(vpX, vpY, vpW, vpH);
		if (activeApp != null) {
			Graphics2D gv = (Graphics2D) g.create(vpX, vpY, vpW, vpH);
			javax.swing.JComponent view = activeApp.createView();
			if (view != null) {
				view.setSize(vpW, vpH);
				CompactUi.layoutTree(view);
				view.printAll(gv);
			} else {
				activeApp.render(gv, vpW, vpH);
			}
			gv.dispose();
		}
		CompactUi.bevel(g, vpX, vpY, vpW, vpH, true);

		int dy = vpY + vpH + 10;
		g.setColor(new Color(0x0E2B18));
		g.fillRect(vpX, dy, vpW, 24);
		g.setColor(CompactUi.LED);
		g.drawRect(vpX, dy, vpW, 24);
		g.setFont(new Font(Font.MONOSPACED, Font.BOLD, 11));
		g.drawString("BUILD OK: " + workingFiles.size() + " .java files compiled in memory ("
				+ (lastCompile != null ? lastCompile.elapsedMs() : 0) + " ms)", vpX + 8, dy + 16);

		g.setColor(CompactUi.LCD_BG);
		g.fillRect(vpX, dy + 32, vpW, 44);
		CompactUi.bevel(g, vpX, dy + 32, vpW, 44, true);
		g.setColor(CompactUi.TEXT);
		g.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
		String st = activeApp != null ? activeApp.statusLine() : "IDLE";
		if (st.length() > 64) st = st.substring(0, 63) + "~";
		g.drawString("STATUS: " + st, vpX + 8, dy + 49);
		g.setColor(CompactUi.ACCENT);
		g.drawString("PROJECT DIR: " + project.dir().getFileName() + "/  |  ENTRY: " + project.entryClass(), vpX + 8, dy + 66);

		// Bottom Row
		int botY = topY + topH + 8;
		int botH = (wy + wh) - botY - 8;

		// 4) Bottom-Left Visual UI Builder Preview
		int ubX = wx + 6, ubW = 460;
		drawPanelFrame(g, ubX, botY, ubW, botH, "VISUAL UI BUILDER (8px Grid -> Live UiLayout.java)");
		int cx = ubX + 8, cy = botY + 24, cw = ubW - 16, ch = botH - 32;
		g.setColor(CompactUi.LCD_BG);
		g.fillRect(cx, cy, cw, ch);
		g.setColor(new Color(0x16241B));
		for (int gx = cx; gx < cx + cw; gx += 8) {
			for (int gy = cy; gy < cy + ch; gy += 8) {
				g.fillRect(gx, gy, 1, 1);
			}
		}
		Graphics2D gu = (Graphics2D) g.create(cx, cy, cw, ch);
		double uScale = Math.min((cw - 12) / 360.0, (ch - 12) / 252.0);
		gu.scale(uScale, uScale);
		for (UiBuilderModel.WidgetDef wd : uiBuilderModel.widgets()) {
			Color acc = Color.decode(wd.colorHex);
			if (wd.type == UiBuilderModel.WidgetType.WINDOW) {
				gu.setColor(CompactUi.BG);
				gu.fillRect(wd.x, wd.y, wd.w, wd.h);
				gu.setColor(CompactUi.TITLE_TOP);
				gu.fillRect(wd.x + 1, wd.y + 1, wd.w - 2, 13);
				gu.setColor(CompactUi.TITLE_TEXT);
				gu.setFont(CompactUi.font(8, true));
				gu.drawString(wd.label, wd.x + 6, wd.y + 10);
				CompactUi.bevel(gu, wd.x, wd.y, wd.w, wd.h, false);
			} else {
				gu.setColor(wd.type == UiBuilderModel.WidgetType.CANVAS ? new Color(0x0E161E) : CompactUi.BG_HI);
				gu.fillRect(wd.x, wd.y, wd.w, wd.h);
				gu.setColor(acc);
				gu.setFont(CompactUi.font(8, true));
				gu.drawString(wd.label, wd.x + 4, wd.y + Math.min(wd.h - 4, 12));
				CompactUi.bevel(gu, wd.x, wd.y, wd.w, wd.h, wd.type == UiBuilderModel.WidgetType.READOUT);
			}
			if (wd == uiBuilderModel.selected()) {
				gu.setColor(CompactUi.ACCENT);
				gu.drawRect(wd.x - 1, wd.y - 1, wd.w + 2, wd.h + 2);
			}
		}
		gu.dispose();

		// 5) Bottom-Right Live Delta-DAG & Generic Bisect Strip
		int dgX = ubX + ubW + 8, dgW = ww - (dgX - wx) - 6;
		drawPanelFrame(g, dgX, botY, dgW, botH, "DELTA-DAG (.deltavcs/ · DAG Select · Replay · Bisect)");
		Graphics2D gd = (Graphics2D) g.create(dgX + 8, botY + 24, dgW - 16, botH - 56);
		DagPanel.paintDag(gd, dgW - 16, botH - 56, repo, checkedOutNode, checkedOutNode, null, null, null);
		gd.dispose();

		int bsY = botY + botH - 28;
		g.setColor(new Color(0x132236));
		g.fillRect(dgX + 8, bsY, dgW - 16, 20);
		g.setColor(new Color(0x63B3FF));
		g.drawRect(dgX + 8, bsY, dgW - 16, 20);
		g.setFont(new Font(Font.MONOSPACED, Font.BOLD, 10));
		g.drawString("BISECT: " + bisectSummary, dgX + 14, bsY + 14);

		g.dispose();
		ImageIO.write(img, "PNG", outPath.toFile());
	}

	private static void drawPanelFrame(Graphics2D g, int x, int y, int w, int h, String title) {
		g.setColor(CompactUi.LCD_BG);
		g.fillRect(x, y, w, h);
		g.setPaint(new GradientPaint(0, y, CompactUi.TITLE_TOP, 0, y + 19, CompactUi.TITLE_BOT));
		g.fillRect(x + 1, y + 1, w - 2, 19);
		g.setFont(new Font(Font.MONOSPACED, Font.BOLD, 10));
		g.setColor(CompactUi.TITLE_TEXT);
		g.drawString(title, x + 8, y + 14);
		CompactUi.bevel(g, x, y, w, h, true);
	}

	private static void drawHighlightedLine(Graphics2D g, String line, int x, int y) {
		List<CompactUi.Span> spans = highlightJava(line);
		int cursor = 0;
		int curX = x;
		for (CompactUi.Span s : spans) {
			if (s.start() > cursor) {
				String plain = line.substring(cursor, s.start());
				g.setColor(CompactUi.TEXT);
				g.drawString(plain, curX, y);
				curX += g.getFontMetrics().stringWidth(plain);
			}
			String tok = line.substring(s.start(), s.end());
			g.setColor(s.color());
			g.drawString(tok, curX, y);
			curX += g.getFontMetrics().stringWidth(tok);
			cursor = s.end();
		}
		if (cursor < line.length()) {
			g.setColor(CompactUi.TEXT);
			g.drawString(line.substring(cursor), curX, y);
		}
	}
}
