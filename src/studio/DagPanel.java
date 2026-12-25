package studio;

import compactui.CompactUi;
import deltavcs.bisect.BisectEngine;
import deltavcs.dag.DagEngine;
import deltavcs.dag.PatchEngine;
import deltavcs.model.BugFix;
import deltavcs.model.DeltaCommit;
import deltavcs.model.FeatureNode;
import deltavcs.model.LinePatch;
import deltavcs.model.NodeId;
import deltavcs.model.PlannedFeature;
import deltavcs.model.RepoState;
import deltavcs.replay.CommitReplayer;

import javax.swing.JSplitPane;
import javax.swing.JScrollPane;
import javax.swing.Scrollable;
import javax.swing.ScrollPaneConstants;
import javax.swing.JPanel;
import javax.swing.Timer;
import java.awt.BasicStroke;
import java.awt.CardLayout;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Rectangle;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Set;
import java.util.TreeMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Interactive Swing Delta-DAG panel:
 * renders feature nodes, attached bug-fix nodes, parent/fix edges,
 * checkout (Fix-Aware / Raw), Commit Feature, Attach Fix, live Keystroke Replay,
 * and Classic vs Fix-Aware Bisect.
 *
 * Selecting a node opens the commit inspector below the graph: by default (DIFF)
 * a tree of the files that commit changed beside a coloured unified diff of the
 * selected file; keystroke playback is a secondary REPLAY view behind a toggle.
 */
@SuppressWarnings({"serial", "this-escape"})
public final class DagPanel extends JPanel {

	public interface Actions {
		RepoState repo();
		NodeId checkedOutNode();
		DagEngine.Mode checkoutMode();
		void onCheckout(NodeId nodeId, DagEngine.Mode mode);
		void onCommitFeature();
		default void onCommitFeature(String plannedFeatureId) { onCommitFeature(); }
		void onAttachFix(NodeId targetFeatureId);
		void onReplayFrame(CommitReplayer.ReplayFrame frame);
		String onRunBisectComparison();
	}

	private final Actions actions;
	private final GraphCanvas graphCanvas;
	private final CompactUi.Label statusLabel = CompactUi.label("Select a DAG node to checkout or replay.");
	private final CompactUi.Slider replayScrubber = CompactUi.slider(false, 0, null);
	private int replayScrubberMax = 1;
	private final CompactUi.Button playBtn;
	private final CompactUi.Button speedBtn;
	private final CompactUi.Dropdown commitFeatureDropdown = new CompactUi.Dropdown(new String[]{"(no feature link)"}, null);
	private final List<String> commitFeatureIds = new ArrayList<>();

	private NodeId selectedFeatureId;
	private NodeId selectedFixId;
	private CommitReplayer activeReplayer;
	private int replayEventIdx = 0;
	private int replaySpeed = 4;
	private boolean playing = false;
	private final Timer replayTimer;

	public enum InspectorView { DIFF, REPLAY }

	private InspectorView inspectorView = InspectorView.DIFF;
	private final CardLayout inspectorCards = new CardLayout();
	private final JPanel inspectorDeck = new JPanel(inspectorCards);
	private final CompactUi.Label inspectorTitle = CompactUi.label("COMMIT");
	private final CompactUi.Button diffModeBtn = CompactUi.toggle("DIFF", false, null);
	private final CompactUi.Button replayModeBtn = CompactUi.toggle("REPLAY", false, null);
	private final CompactUi.TreeView<String> changedFilesTree = CompactUi.treeView(this::onChangedFileSelected);
	private final DiffPane leftPane = new DiffPane(true);
	private final DiffPane rightPane = new DiffPane(false);
	private final JScrollPane leftScroll = diffScroll(leftPane);
	private final JScrollPane rightScroll = diffScroll(rightPane);
	private final CompactUi.Label basePaneLabel = CompactUi.label("BASE");
	private final CompactUi.Label targetPaneLabel = CompactUi.label("COMMIT");
	private final CompactUi.Label hunkLabel = CompactUi.label("Hunk 0/0");
	private final CompactUi.Button prevHunkBtn = btn("< PREV");
	private final CompactUi.Button nextHunkBtn = btn("NEXT >");
	private final CompactUi.Button hunkDiffBtn = CompactUi.toggle("DIFF", false, null);
	private final CompactUi.Button hunkReplayBtn = CompactUi.toggle("REPLAY", false, null);
	private SideBySideDiff.Result alignment = new SideBySideDiff.Result(List.of(), List.of());
	private int currentHunk = -1;
	private String baseLabel = "(none)";
	private boolean syncingScroll = false;
	private final Map<String, String> beforeFiles = new LinkedHashMap<>();
	private final Map<String, String> afterFiles = new LinkedHashMap<>();
	/** Changed files of the inspected node, path -> patch, in path order. */
	private final Map<String, LinePatch> changedPatches = new TreeMap<>();
	private final Map<String, int[]> changeCounts = new TreeMap<>();
	private String inspectedFile;
	private NodeId inspectedNode;

	public DagPanel(Actions actions) {
		this.actions = actions;
		this.selectedFeatureId = actions.checkedOutNode();

		setLayout(new BorderLayout(4, 4));
		setBackground(CompactUi.BG);

		// Top toolbar
		JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 3));
		top.setBackground(CompactUi.BG_LO);

		CompactUi.Button btnCommit = btn("COMMIT FEATURE");
		btnCommit.onClick(() -> {
			actions.onCommitFeature(selectedCommitFeatureId());
			selectedFeatureId = actions.checkedOutNode();
			selectedFixId = null;
			refresh();
		});

		CompactUi.Button btnFix = btn("ATTACH FIX");
		btnFix.onClick(() -> {
			NodeId target = selectedFeatureId != null ? selectedFeatureId : actions.checkedOutNode();
			actions.onAttachFix(target);
			refresh();
		});

		CompactUi.Button btnCheckoutFix = btn("CHECKOUT (FIX-AWARE)");
		btnCheckoutFix.onClick(() -> {
			NodeId target = selectedFeatureId != null ? selectedFeatureId : actions.checkedOutNode();
			actions.onCheckout(target, DagEngine.Mode.FIX_AWARE);
			refresh();
		});

		CompactUi.Button btnCheckoutRaw = btn("CHECKOUT (RAW)");
		btnCheckoutRaw.onClick(() -> {
			NodeId target = selectedFeatureId != null ? selectedFeatureId : actions.checkedOutNode();
			actions.onCheckout(target, DagEngine.Mode.RAW);
			refresh();
		});

		CompactUi.Button btnBisect = btn("CLASSIC vs FIX-AWARE BISECT");
		btnBisect.onClick(() -> {
			String summary = actions.onRunBisectComparison();
			statusLabel.text(summary);
		});

		CompactUi.Label featLbl = CompactUi.label("FEATURE:");
		featLbl.setFont(CompactUi.font(9, true));
		featLbl.color(CompactUi.TEXT_DIM);
		commitFeatureDropdown.setPreferredSize(new Dimension(170, 20));
		top.add(featLbl);
		top.add(commitFeatureDropdown);
		top.add(btnCommit);
		top.add(btnFix);
		top.add(btnCheckoutFix);
		top.add(btnCheckoutRaw);
		top.add(btnBisect);
		add(top, BorderLayout.NORTH);

		// Center DAG graph canvas
		graphCanvas = new GraphCanvas();

		// Bottom: commit inspector (changed-files tree + diff by default, replay secondary) + status bar
		JPanel bottom = new JPanel(new BorderLayout(4, 2));
		bottom.setBackground(CompactUi.BG_LO);

		JPanel inspector = new JPanel(new BorderLayout(0, 2));
		inspector.setBackground(CompactUi.BG_LO);
		JPanel header = new JPanel(new BorderLayout(4, 0));
		header.setBackground(CompactUi.BG_LO);
		inspectorTitle.setFont(CompactUi.font(9, true));
		inspectorTitle.color(CompactUi.TITLE_TEXT);
		inspectorTitle.setBorder(javax.swing.BorderFactory.createEmptyBorder(2, 6, 2, 6));
		JPanel modeToggle = new JPanel(new FlowLayout(FlowLayout.RIGHT, 3, 2));
		modeToggle.setBackground(CompactUi.BG_LO);
		diffModeBtn.onClick(() -> showDiffView());
		replayModeBtn.onClick(() -> showReplayView());
		modeToggle.add(diffModeBtn);
		modeToggle.add(replayModeBtn);
		header.add(inspectorTitle, BorderLayout.CENTER);
		header.add(modeToggle, BorderLayout.EAST);
		inspector.add(header, BorderLayout.NORTH);

		// DIFF view: changed-files tree | two-pane side-by-side merge diff (BASE | COMMIT)
		JPanel sideBySide = new JPanel(new BorderLayout(0, 2));
		sideBySide.setBackground(CompactUi.BG_LO);
		sideBySide.add(buildHunkToolbar(), BorderLayout.NORTH);

		JPanel leftSide = labelledPane(basePaneLabel, leftScroll);
		JPanel rightSide = labelledPane(targetPaneLabel, rightScroll);
		JSplitPane panes = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftSide, rightSide);
		panes.setResizeWeight(0.5);
		panes.setDividerLocation(0.5);
		panes.setDividerSize(8);
		panes.setContinuousLayout(true);
		panes.setBorder(null);
		panes.setBackground(CompactUi.BG_LO);
		sideBySide.add(panes, BorderLayout.CENTER);
		syncScrollBars(leftScroll, rightScroll);

		JSplitPane diffSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, changedFilesTree, sideBySide);
		diffSplit.setDividerLocation(230);
		diffSplit.setDividerSize(8);
		diffSplit.setContinuousLayout(true);
		diffSplit.setBorder(null);
		diffSplit.setBackground(CompactUi.BG_LO);
		inspectorDeck.add(diffSplit, "DIFF");

		// REPLAY view: keystroke playback controls
		JPanel replayView = new JPanel(new BorderLayout());
		replayView.setBackground(CompactUi.LCD_BG);
		JPanel replayBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 6));
		replayBar.setBackground(CompactUi.LCD_BG);

		playBtn = btn("PLAY REPLAY");
		playBtn.onClick(() -> toggleReplay());

		speedBtn = btn("4x");
		speedBtn.onClick(() -> {
			replaySpeed = switch (replaySpeed) {
				case 1 -> 4;
				case 4 -> 16;
				default -> 1;
			};
			speedBtn.text(replaySpeed + "x");
		});

		replayScrubber.setPreferredSize(new Dimension(220, 18));
				replayScrubber.onChange(v -> {
			if (activeReplayer != null && !playing) {
				replayEventIdx = Math.min(activeReplayer.totalEvents(), (int) Math.round(v * replayScrubberMax));
				applyReplayStep();
			}
		});

		CompactUi.Label repLbl = CompactUi.label("KEYSTROKE REPLAY:");
		repLbl.setFont(CompactUi.font(9, true));
		repLbl.color(CompactUi.TEXT_DIM);

		CompactUi.Button stepBtn = btn("STEP");
		stepBtn.onClick(() -> stepReplay());

		replayBar.add(repLbl);
		replayBar.add(playBtn);
		replayBar.add(stepBtn);
		replayBar.add(speedBtn);
		replayBar.add(replayScrubber);
		CompactUi.Label replayHint = CompactUi.label("  Plays back the recorded keystrokes of the selected commit in the code editor.");
		replayHint.setFont(CompactUi.font(9, false));
		replayHint.color(CompactUi.TEXT_DIM);
		replayBar.add(replayHint);
		replayView.add(replayBar, BorderLayout.NORTH);
		inspectorDeck.add(replayView, "REPLAY");

		inspectorDeck.setBackground(CompactUi.BG_LO);
		inspector.add(inspectorDeck, BorderLayout.CENTER);
		inspector.setPreferredSize(new Dimension(100, 250));

		statusLabel.setFont(CompactUi.font(9, false));
		statusLabel.color(CompactUi.TEXT);
		statusLabel.setBorder(javax.swing.BorderFactory.createEmptyBorder(2, 6, 4, 6));

		bottom.add(inspector, BorderLayout.CENTER);
		bottom.add(statusLabel, BorderLayout.SOUTH);

		JSplitPane mainSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, graphCanvas, bottom);
		mainSplit.setResizeWeight(0.5);
		mainSplit.setDividerSize(8);
		mainSplit.setContinuousLayout(true);
		mainSplit.setBorder(null);
		add(mainSplit, BorderLayout.CENTER);
		updateModeButtons();

		replayTimer = new Timer(45, e -> tickReplay());
		refresh();
	}

	public CompactUi.Dropdown commitFeatureDropdown() {
		return commitFeatureDropdown;
	}

	public String selectedCommitFeatureId() {
		int idx = commitFeatureDropdown.selectedIndex();
		if (idx <= 0 || idx > commitFeatureIds.size()) return "";
		return commitFeatureIds.get(idx - 1);
	}

	private void syncCommitFeatureDropdown() {
		RepoState repo = actions.repo();
		String prev = selectedCommitFeatureId();
		commitFeatureIds.clear();
		List<String> labels = new ArrayList<>();
		labels.add("(no feature link)");
		int restoreIdx = 0;
		if (repo != null) {
			for (PlannedFeature pf : repo.featureDag().topologicalOrder()) {
				commitFeatureIds.add(pf.id());
				labels.add(pf.id() + " :: " + pf.title());
				if (pf.id().equals(prev)) restoreIdx = commitFeatureIds.size();
			}
		}
		commitFeatureDropdown.setItems(labels);
		if (restoreIdx > 0 && restoreIdx < labels.size()) {
			commitFeatureDropdown.setSelectedIndex(restoreIdx);
		}
	}

	public void refresh() {
		syncCommitFeatureDropdown();
		graphCanvas.repaint();
		NodeId cur = actions.checkedOutNode();
		if (selectedFeatureId == null && selectedFixId == null) {
			selectedFeatureId = cur;
		}
		statusLabel.text("HEAD=" + cur.value()
				+ " | MODE=" + actions.checkoutMode()
				+ " | FEATURES=" + actions.repo().features().size()
				+ " | FIXES=" + actions.repo().fixes().size());
		inspectSelectedNode();
	}

	public void setStatus(String text) {
		statusLabel.text(text);
	}

	private void prepareReplayer() {
		RepoState repo = actions.repo();
		if (selectedFixId != null) {
			BugFix fix = repo.fixes().get(selectedFixId);
			if (fix != null) {
				Map<String, String> base = DagEngine.materialize(repo, fix.targetFeatureId(), DagEngine.Mode.RAW).files();
				activeReplayer = new CommitReplayer(base, fix.commit().keystrokes());
			}
		} else {
			NodeId fid = selectedFeatureId != null ? selectedFeatureId : actions.checkedOutNode();
			FeatureNode fn = repo.feature(fid);
			Map<String, String> base = fn.bases().isEmpty()
					? Map.of()
					: DagEngine.materialize(repo, fn.bases().get(0), DagEngine.Mode.RAW).files();
			DeltaCommit last = fn.commits().get(fn.commits().size() - 1);
			activeReplayer = new CommitReplayer(base, last.keystrokes());
		}
		if (activeReplayer != null) {
			replayScrubberMax = Math.max(1, activeReplayer.totalEvents());
			replayEventIdx = 0;
			replayScrubber.value(0);
		}
	}

	private void toggleReplay() {
		if (playing) {
			playing = false;
			replayTimer.stop();
			playBtn.text("PLAY REPLAY");
			return;
		}
		prepareReplayer();
		if (activeReplayer == null || activeReplayer.totalEvents() == 0) {
			statusLabel.text("No keystroke events recorded for selected node.");
			return;
		}
		playing = true;
		playBtn.text("PAUSE");
		replayTimer.start();
	}

	private void tickReplay() {
		if (activeReplayer == null) {
			toggleReplay();
			return;
		}
		replayEventIdx = Math.min(activeReplayer.totalEvents(), replayEventIdx + replaySpeed);
		replayScrubber.value(replayEventIdx / (double) replayScrubberMax);
		applyReplayStep();
		if (replayEventIdx >= activeReplayer.totalEvents()) {
			playing = false;
			replayTimer.stop();
			playBtn.text("PLAY REPLAY");
		}
	}

	private void applyReplayStep() {
		if (activeReplayer == null) return;
		CommitReplayer.ReplayFrame frame = activeReplayer.frameAtEvent(replayEventIdx);
		actions.onReplayFrame(frame);
		statusLabel.text("REPLAY event " + replayEventIdx + "/" + activeReplayer.totalEvents()
				+ " (" + frame.timestampMs() + "ms) file=" + frame.activeFile());
	}

	private static CompactUi.Button btn(String text) {
		CompactUi.Button b = CompactUi.button(text, null);
		b.setPreferredSize(new Dimension(Math.max(36, text.length() * 6 + 14), 17));
		return b;
	}


	/**
	 * Reusable static renderer so headless preview PNG can draw the exact same crisp DAG.
	 */
	public static void paintDag(
			Graphics2D g,
			int w,
			int h,
			RepoState repo,
			NodeId checkedOut,
			DagEngine.Mode mode,
			NodeId selectedFeature,
			NodeId selectedFix,
			Map<NodeId, Rectangle> featureHitboxes,
			Map<NodeId, Rectangle> fixHitboxes
	) {
		g.setColor(CompactUi.LCD_BG);
		g.fillRect(0, 0, w, h);

		// Subtle grid
		g.setColor(new Color(0x111A14));
		for (int x = 0; x < w; x += 24) g.drawLine(x, 0, x, h);
		for (int y = 0; y < h; y += 24) g.drawLine(0, y, w, y);

		List<FeatureNode> nodes = new ArrayList<>(repo.features().values());
		int count = Math.max(1, nodes.size());
		int marginX = 16;
		int boxW = Math.min(108, Math.max(76, (w - marginX * 2 - (count - 1) * 14) / count));
		int boxH = 42;
		int gapX = count > 1 ? Math.max(10, (w - marginX * 2 - boxW * count) / (count - 1)) : 0;
		int rowY = Math.max(20, (h - 110) / 2);

		Map<NodeId, Point> centers = new LinkedHashMap<>();
		for (int i = 0; i < nodes.size(); i++) {
			FeatureNode fn = nodes.get(i);
			int x = marginX + i * (boxW + gapX);
			int y = rowY;
			Rectangle rect = new Rectangle(x, y, boxW, boxH);
			if (featureHitboxes != null) featureHitboxes.put(fn.id(), rect);
			centers.put(fn.id(), new Point(x + boxW / 2, y + boxH / 2));
		}

		// Parent edges
		g.setStroke(new BasicStroke(1.6f));
		for (FeatureNode fn : nodes) {
			Point to = centers.get(fn.id());
			for (NodeId base : fn.bases()) {
				Point from = centers.get(base);
				if (from != null && to != null) {
					g.setColor(new Color(0x4A72B0));
					g.drawLine(from.x + boxW / 2, from.y, to.x - boxW / 2, to.y);
					// Arrowhead
					int ax = to.x - boxW / 2;
					g.fillPolygon(new int[]{ax, ax - 5, ax - 5}, new int[]{to.y, to.y - 3, to.y + 3}, 3);
				}
			}
		}

		// Attached BugFix nodes & dashed edges
		Stroke oldStroke = g.getStroke();
		Stroke dashed = new BasicStroke(1.4f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 4f, new float[]{4f, 3f}, 0f);
		int fixIdx = 0;
		for (BugFix fix : repo.fixes().values()) {
			Point target = centers.get(fix.targetFeatureId());
			if (target == null) continue;
			int fx = Math.max(10, Math.min(w - 122, target.x - 56 + fixIdx * 18));
			int fy = rowY + boxH + 28;
			Rectangle rect = new Rectangle(fx, fy, 114, 34);
			if (fixHitboxes != null) fixHitboxes.put(fix.id(), rect);

			g.setStroke(dashed);
			g.setColor(mode == DagEngine.Mode.FIX_AWARE ? CompactUi.LED : CompactUi.ACCENT);
			g.drawLine(fx + 57, fy, target.x, target.y + boxH / 2);
			g.setStroke(oldStroke);

			boolean isSel = fix.id().equals(selectedFix);
			g.setColor(mode == DagEngine.Mode.FIX_AWARE ? new Color(0x10341C) : new Color(0x302612));
			g.fillRect(rect.x, rect.y, rect.width, rect.height);
			g.setColor(isSel ? CompactUi.ACCENT : CompactUi.LED);
			g.drawRect(rect.x, rect.y, rect.width, rect.height);

			g.setFont(CompactUi.font(8, true));
			g.setColor(CompactUi.LED);
			g.drawString(fix.id().value() + " [FIX -> " + fix.targetFeatureId().value() + "]", rect.x + 5, rect.y + 12);
			g.setFont(CompactUi.font(8, false));
			g.setColor(CompactUi.TEXT);
			g.drawString(truncate(fix.summary(), 17), rect.x + 5, rect.y + 25);
			fixIdx++;
		}

		// Feature boxes
		for (FeatureNode fn : nodes) {
			Rectangle rect = featureHitboxes != null ? featureHitboxes.get(fn.id()) : null;
			if (rect == null) {
				Point c = centers.get(fn.id());
				rect = new Rectangle(c.x - boxW / 2, c.y - boxH / 2, boxW, boxH);
			}
			boolean isHead = fn.id().equals(checkedOut);
			boolean isSel = fn.id().equals(selectedFeature);

			g.setColor(isHead ? new Color(0x1E3557) : CompactUi.BG);
			g.fillRect(rect.x, rect.y, rect.width, rect.height);
			g.setColor(isSel ? CompactUi.ACCENT : (isHead ? new Color(0x63B3FF) : CompactUi.EDGE_HI));
			g.drawRect(rect.x, rect.y, rect.width, rect.height);

			g.setFont(CompactUi.font(8, true));
			g.setColor(isHead ? CompactUi.LED : CompactUi.TITLE_TEXT);
			g.drawString(fn.id().value() + (isHead ? " *HEAD" : ""), rect.x + 5, rect.y + 13);

			g.setFont(CompactUi.font(8, false));
			g.setColor(CompactUi.TEXT);
			g.drawString(truncate(fn.name().replace("feature/", ""), 12), rect.x + 5, rect.y + 25);

			int ks = fn.commits().stream().mapToInt(c -> c.keystrokes().size()).sum();
			g.setColor(CompactUi.TEXT_DIM);
			g.drawString(ks + " evts", rect.x + 5, rect.y + 36);
		}
	}

	private static String truncate(String s, int max) {
		if (s == null) return "";
		return s.length() <= max ? s : s.substring(0, max - 1) + "~";
	}


	// -------------------------------------------------------------------------
	// Commit inspector: changed-files tree + unified diff (primary), replay (secondary)
	// -------------------------------------------------------------------------

	public InspectorView inspectorView() { return inspectorView; }
	public boolean isDiffView() { return inspectorView == InspectorView.DIFF; }
	public CompactUi.TreeView<String> changedFilesTree() { return changedFilesTree; }
	public DiffPane leftDiffPane() { return leftPane; }
	public DiffPane rightDiffPane() { return rightPane; }
	public JScrollPane leftDiffScroll() { return leftScroll; }
	public JScrollPane rightDiffScroll() { return rightScroll; }
	public SideBySideDiff.Result alignment() { return alignment; }
	public int hunkCount() { return alignment.hunks().size(); }
	public int currentHunk() { return currentHunk; }
	public String hunkLabelText() { return hunkLabel.text(); }
	public String basePaneLabelText() { return basePaneLabel.text(); }
	public String targetPaneLabelText() { return targetPaneLabel.text(); }

	/** Text shown in the left (BASE / PARENT) pane, one aligned row per line. */
	public String leftDiffText() { return leftPane.plainText(); }
	/** Text shown in the right (COMMIT / TARGET) pane, one aligned row per line. */
	public String rightDiffText() { return rightPane.plainText(); }
	/** Both panes' aligned rows, for tests and callers that previously read the unified diff. */
	public String diffText() { return leftDiffText() + rightDiffText(); }
	public String inspectedFile() { return inspectedFile; }
	public NodeId inspectedNode() { return inspectedNode; }
	public NodeId selectedFeatureId() { return selectedFeatureId; }
	public NodeId selectedFixId() { return selectedFixId; }
	public List<String> changedFiles() { return new ArrayList<>(changedPatches.keySet()); }

	/** Programmatic node selection (same effect as clicking the node in the graph). */
	public void selectNode(NodeId id) {
		RepoState repo = actions.repo();
		if (repo.fixes().containsKey(id)) {
			selectedFixId = id;
			selectedFeatureId = null;
		} else if (repo.features().containsKey(id)) {
			selectedFeatureId = id;
			selectedFixId = null;
		} else {
			return;
		}
		inspectSelectedNode();
		graphCanvas.repaint();
	}

	public void showDiffView() {
		inspectorView = InspectorView.DIFF;
		inspectorCards.show(inspectorDeck, "DIFF");
		updateModeButtons();
	}

	public void showReplayView() {
		inspectorView = InspectorView.REPLAY;
		inspectorCards.show(inspectorDeck, "REPLAY");
		updateModeButtons();
		prepareReplayer();
		if (activeReplayer != null) {
			statusLabel.text("REPLAY ready: " + activeReplayer.totalEvents() + " keystroke events for "
					+ (inspectedNode == null ? "?" : inspectedNode.value()));
		}
	}

	private void updateModeButtons() {
		diffModeBtn.on(inspectorView == InspectorView.DIFF);
		replayModeBtn.on(inspectorView == InspectorView.REPLAY);
		updateHunkLabel();
	}

	private void stepReplay() {
		if (playing) toggleReplay();
		if (activeReplayer == null) prepareReplayer();
		if (activeReplayer == null || activeReplayer.totalEvents() == 0) {
			statusLabel.text("No keystroke events recorded for selected node.");
			return;
		}
		replayEventIdx = Math.min(activeReplayer.totalEvents(), replayEventIdx + 1);
		replayScrubber.value(replayEventIdx / (double) replayScrubberMax);
		applyReplayStep();
	}

	/** Computes the changed files of the selected node and shows the first one's diff. */
	private void inspectSelectedNode() {
		RepoState repo = actions.repo();
		Map<String, String> before;
		Map<String, String> after;
		String title;
		if (selectedFixId != null && repo.fixes().containsKey(selectedFixId)) {
			BugFix fix = repo.fixes().get(selectedFixId);
			inspectedNode = fix.id();
			Map<NodeId, BugFix> without = new LinkedHashMap<>(repo.fixes());
			without.remove(fix.id());
			RepoState prior = new RepoState(repo.features(), without, repo.headFeatureId(), repo.featureDag());
			before = DagEngine.materialize(prior, fix.targetFeatureId(), DagEngine.Mode.FIX_AWARE).files();
			after = DagEngine.materialize(repo, fix.targetFeatureId(), DagEngine.Mode.FIX_AWARE).files();
			title = "FIX " + fix.id().value() + " -> " + fix.targetFeatureId().value() + "   " + fix.summary();
			baseLabel = fix.targetFeatureId().value() + " before fix";
		} else {
			NodeId fid = selectedFeatureId != null ? selectedFeatureId : actions.checkedOutNode();
			FeatureNode fn = repo.feature(fid);
			if (fn == null) return;
			inspectedNode = fn.id();
			before = fn.bases().isEmpty()
					? Map.of()
					: DagEngine.materialize(repo, fn.bases().get(0), DagEngine.Mode.FIX_AWARE).files();
			after = DagEngine.materialize(repo, fn.id(), DagEngine.Mode.FIX_AWARE).files();
			title = "COMMIT " + fn.id().value() + "   " + fn.name() + "   — " + fn.description();
			baseLabel = fn.bases().isEmpty() ? "empty" : fn.bases().get(0).value();
		}
		changedPatches.clear();
		changeCounts.clear();
		beforeFiles.clear();
		afterFiles.clear();
		beforeFiles.putAll(before);
		afterFiles.putAll(after);
		Set<String> all = new java.util.TreeSet<>();
		all.addAll(before.keySet());
		all.addAll(after.keySet());
		for (String f : all) {
			String a = before.getOrDefault(f, "");
			String b = after.getOrDefault(f, "");
			if (a.equals(b)) continue;
			LinePatch lp = PatchEngine.diff(f, a, b);
			changedPatches.put(f, lp);
			int add = 0, rem = 0;
			for (LinePatch.Hunk h : lp.hunks()) {
				add += h.added().size();
				rem += h.removed().size();
			}
			changeCounts.put(f, new int[]{add, rem});
		}
		int totalAdd = changeCounts.values().stream().mapToInt(c -> c[0]).sum();
		int totalRem = changeCounts.values().stream().mapToInt(c -> c[1]).sum();
		inspectorTitle.text(title + "   |   " + changedPatches.size() + " file" + (changedPatches.size() == 1 ? "" : "s")
				+ " changed, +" + totalAdd + "/-" + totalRem);

		changedFilesTree.roots(buildChangedFileTree());
		changedFilesTree.expandAll();
		inspectedFile = null;
		CompactUi.TreeNode<String> first = firstFileNode(changedFilesTree.roots());
		if (first != null) {
			changedFilesTree.select(first);
		} else {
			showEmptyDiff(changedPatches.isEmpty() ? "(no file changes in this commit)" : "");
		}
		if (inspectorView == InspectorView.REPLAY) prepareReplayer();
	}

	private static final class Dir {
		final Map<String, Dir> dirs = new TreeMap<>();
		final Map<String, String> files = new TreeMap<>();
	}

	private List<CompactUi.TreeNode<String>> buildChangedFileTree() {
		Dir root = new Dir();
		for (String path : changedPatches.keySet()) {
			String[] parts = path.split("/");
			Dir d = root;
			for (int i = 0; i < parts.length - 1; i++) {
				d = d.dirs.computeIfAbsent(parts[i], k -> new Dir());
			}
			d.files.put(parts[parts.length - 1], path);
		}
		return dirNodes(root);
	}

	private List<CompactUi.TreeNode<String>> dirNodes(Dir d) {
		List<CompactUi.TreeNode<String>> out = new ArrayList<>();
		for (Map.Entry<String, Dir> e : d.dirs.entrySet()) {
			CompactUi.TreeNode<String> n = CompactUi.node(e.getKey() + "/", null);
			for (CompactUi.TreeNode<String> c : dirNodes(e.getValue())) n.add(c);
			out.add(n);
		}
		for (Map.Entry<String, String> e : d.files.entrySet()) {
			int[] c = changeCounts.getOrDefault(e.getValue(), new int[]{0, 0});
			out.add(CompactUi.node(e.getKey() + "  +" + c[0] + "/-" + c[1], e.getValue()));
		}
		return out;
	}

	private static CompactUi.TreeNode<String> firstFileNode(List<CompactUi.TreeNode<String>> nodes) {
		for (CompactUi.TreeNode<String> n : nodes) {
			if (n.value != null) return n;
			CompactUi.TreeNode<String> c = firstFileNode(n.children());
			if (c != null) return c;
		}
		return null;
	}

	private void onChangedFileSelected(CompactUi.TreeNode<String> n) {
		if (n == null || n.value == null) return;
		showFileDiff(n.value);
	}

	/** Show the side-by-side merge diff of {@code path} from the inspected commit. */
	public void showFileDiff(String path) {
		if (!changedPatches.containsKey(path)) return;
		inspectedFile = path;
		alignment = SideBySideDiff.align(beforeFiles.getOrDefault(path, ""), afterFiles.getOrDefault(path, ""));
		leftPane.rows(alignment.rows(), "");
		rightPane.rows(alignment.rows(), "");
		basePaneLabel.text("BASE (" + baseLabel + ")  " + path);
		targetPaneLabel.text("COMMIT (" + (inspectedNode == null ? "?" : inspectedNode.value()) + ")  " + path);
		currentHunk = alignment.hunks().isEmpty() ? -1 : 0;
		updateHunkLabel();
		leftPane.currentHunk(currentHunk);
		rightPane.currentHunk(currentHunk);
		scrollToRow(currentHunk >= 0 ? alignment.hunks().get(currentHunk).startRow : 0);
	}

	private void showEmptyDiff(String message) {
		alignment = new SideBySideDiff.Result(List.of(), List.of());
		leftPane.rows(List.of(), message);
		rightPane.rows(List.of(), message);
		basePaneLabel.text("BASE (" + baseLabel + ")");
		targetPaneLabel.text("COMMIT (" + (inspectedNode == null ? "?" : inspectedNode.value()) + ")");
		currentHunk = -1;
		updateHunkLabel();
	}

	public void nextHunk() {
		int n = alignment.hunks().size();
		if (n == 0) return;
		currentHunk = (currentHunk + 1) % n;
		jumpToCurrentHunk();
	}

	public void prevHunk() {
		int n = alignment.hunks().size();
		if (n == 0) return;
		currentHunk = (currentHunk - 1 + n) % n;
		jumpToCurrentHunk();
	}

	private void jumpToCurrentHunk() {
		updateHunkLabel();
		leftPane.currentHunk(currentHunk);
		rightPane.currentHunk(currentHunk);
		if (currentHunk >= 0) scrollToRow(alignment.hunks().get(currentHunk).startRow);
	}

	private void scrollToRow(int row) {
		int y = Math.max(0, row * DiffPane.ROW_H - DiffPane.ROW_H);
		leftScroll.getVerticalScrollBar().setValue(y);
		rightScroll.getVerticalScrollBar().setValue(y);
	}

	private void updateHunkLabel() {
		int n = alignment.hunks().size();
		hunkLabel.text("Hunk " + (currentHunk < 0 ? 0 : currentHunk + 1) + "/" + n);
		hunkDiffBtn.on(inspectorView == InspectorView.DIFF);
		hunkReplayBtn.on(inspectorView == InspectorView.REPLAY);
	}

	private JPanel buildHunkToolbar() {
		JPanel bar = new JPanel(new BorderLayout(4, 0));
		bar.setBackground(CompactUi.BG);
		JPanel nav = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
		nav.setBackground(CompactUi.BG);
		hunkLabel.setFont(CompactUi.font(9, true));
		hunkLabel.color(CompactUi.ACCENT);
		prevHunkBtn.onClick(() -> prevHunk());
		nextHunkBtn.onClick(() -> nextHunk());
		hunkDiffBtn.onClick(() -> showDiffView());
		hunkReplayBtn.onClick(() -> showReplayView());
		nav.add(prevHunkBtn);
		nav.add(hunkLabel);
		nav.add(nextHunkBtn);
		nav.add(hunkDiffBtn);
		nav.add(hunkReplayBtn);
		bar.add(nav, BorderLayout.WEST);
		return bar;
	}

	private static JPanel labelledPane(CompactUi.Label label, JScrollPane scroll) {
		JPanel p = new JPanel(new BorderLayout());
		p.setBackground(CompactUi.LCD_BG);
		label.setFont(CompactUi.font(9, true));
		label.color(CompactUi.TITLE_TEXT);
		label.setOpaque(true);
		label.setBackground(CompactUi.TITLE_TOP);
		label.setBorder(javax.swing.BorderFactory.createEmptyBorder(2, 6, 2, 6));
		p.add(label, BorderLayout.NORTH);
		p.add(scroll, BorderLayout.CENTER);
		return p;
	}

	private static JScrollPane diffScroll(DiffPane pane) {
		JScrollPane sp = new JScrollPane(pane);
		sp.setBorder(null);
		sp.getViewport().setBackground(CompactUi.LCD_BG);
		sp.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
		sp.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
		sp.getVerticalScrollBar().setUnitIncrement(DiffPane.ROW_H);
		return sp;
	}

	private void syncScrollBars(JScrollPane a, JScrollPane b) {
		a.getVerticalScrollBar().addAdjustmentListener(e -> mirror(a, b, true));
		b.getVerticalScrollBar().addAdjustmentListener(e -> mirror(b, a, true));
		a.getHorizontalScrollBar().addAdjustmentListener(e -> mirror(a, b, false));
		b.getHorizontalScrollBar().addAdjustmentListener(e -> mirror(b, a, false));
	}

	private void mirror(JScrollPane from, JScrollPane to, boolean vertical) {
		if (syncingScroll) return;
		syncingScroll = true;
		try {
			javax.swing.JScrollBar src = vertical ? from.getVerticalScrollBar() : from.getHorizontalScrollBar();
			javax.swing.JScrollBar dst = vertical ? to.getVerticalScrollBar() : to.getHorizontalScrollBar();
			if (dst.getValue() != src.getValue()) dst.setValue(src.getValue());
		} finally {
			syncingScroll = false;
		}
	}

	/**
	 * One side of the side-by-side diff. Paints aligned rows with a line-number gutter,
	 * 4-space tab expansion, and per-row background tints (red removed / left side of modified,
	 * green added / right side of modified, dim placeholder for gaps). Source text is drawn with
	 * the shared {@link CompactUi#highlightJava} syntax colours on every row, so the diff status
	 * (background) and the Java syntax (foreground) are both visible at once.
	 */
	@SuppressWarnings("serial")
	public static final class DiffPane extends JPanel implements Scrollable {
		public static final int ROW_H = 15;
		static final int TAB = 4;
		private static final Color REMOVED_BG = new Color(0x3A1418);
		private static final Color ADDED_BG = new Color(0x10301A);
		private static final Color GAP_BG = new Color(0x0B0F0C);
		private static final Color GUTTER_BG = new Color(0x0E1410);
		private static final Color CURRENT_EDGE = new Color(0xE6C36A);

		private final boolean left;
		private List<SideBySideDiff.Row> rows = List.of();
		private String message = "";
		private int currentHunk = -1;
		/** Syntax spans per aligned row, offsets relative to that row's raw (unexpanded) text. */
		private List<List<CompactUi.Span>> syntax = List.of();
		/** Background painted for each aligned row (diff status tint). */
		private List<Color> backgrounds = List.of();

		DiffPane(boolean left) {
			this.left = left;
			setBackground(CompactUi.LCD_BG);
			setFont(CompactUi.font(11, false));
		}

		void rows(List<SideBySideDiff.Row> rows, String message) {
			this.rows = rows;
			this.message = message == null ? "" : message;
			rehighlight();
			revalidate();
			repaint();
		}

		void currentHunk(int h) {
			currentHunk = h;
			repaint();
		}

		public List<SideBySideDiff.Row> rows() { return rows; }
		public boolean isLeftSide() { return left; }
		public int tabSize() { return TAB; }

		/** Kind of the aligned row, for tests. */
		public SideBySideDiff.Kind kindAt(int row) { return rows.get(row).kind(); }

		/** Line number shown in this side's gutter for {@code row} (0 = placeholder gap). */
		public int lineNoAt(int row) {
			SideBySideDiff.Row r = rows.get(row);
			return left ? r.leftLineNo() : r.rightLineNo();
		}

		public String plainText() {
			StringBuilder sb = new StringBuilder();
			for (SideBySideDiff.Row r : rows) {
				int no = left ? r.leftLineNo() : r.rightLineNo();
				String t = left ? r.leftText() : r.rightText();
				if (no > 0) sb.append(t);
				sb.append('\n');
			}
			return sb.toString();
		}

		/**
		 * Re-tokenizes this side's source as one whole file (so block comments and text blocks that span
		 * lines keep their colour) and splits the resulting spans back onto the aligned rows.
		 * Placeholder gap rows carry no source and get no spans.
		 */
		private void rehighlight() {
			StringBuilder src = new StringBuilder();
			List<Integer> srcRows = new ArrayList<>();
			List<Integer> srcStarts = new ArrayList<>();
			for (int i = 0; i < rows.size(); i++) {
				SideBySideDiff.Row r = rows.get(i);
				int no = left ? r.leftLineNo() : r.rightLineNo();
				if (no <= 0) continue;
				if (!srcRows.isEmpty()) src.append('\n');
				srcRows.add(i);
				srcStarts.add(src.length());
				src.append(left ? r.leftText() : r.rightText());
			}
			List<List<CompactUi.Span>> perRow = new ArrayList<>();
			for (int i = 0; i < rows.size(); i++) perRow.add(new ArrayList<>());
			List<CompactUi.Span> spans = CompactUi.highlightJava(src.toString());
			int li = 0;
			for (CompactUi.Span sp : spans) {
				while (li + 1 < srcRows.size() && srcStarts.get(li + 1) <= sp.start()) li++;
				for (int k = li; k < srcRows.size() && srcStarts.get(k) <= sp.end(); k++) {
					int lineStart = srcStarts.get(k);
					int row = srcRows.get(k);
					int len = (left ? rows.get(row).leftText() : rows.get(row).rightText()).length();
					int a = Math.max(sp.start(), lineStart) - lineStart;
					int b = Math.min(sp.end(), lineStart + len) - lineStart;
					if (b > a) perRow.get(row).add(new CompactUi.Span(a, b, sp.color()));
				}
			}
			List<List<CompactUi.Span>> frozen = new ArrayList<>();
			for (List<CompactUi.Span> l : perRow) frozen.add(List.copyOf(l));
			syntax = List.copyOf(frozen);
		}

		/** Syntax-highlight spans painted for aligned {@code row} (offsets into that row's raw text; empty for gaps). */
		public List<CompactUi.Span> syntaxSpansAt(int row) {
			return row >= 0 && row < syntax.size() ? syntax.get(row) : List.of();
		}

		/** Background colour last painted for aligned {@code row} (the diff-status tint). */
		public Color rowBackgroundAt(int row) {
			return row >= 0 && row < backgrounds.size() ? backgrounds.get(row) : getBackground();
		}

		/** Background tint for a diff kind on this side (gaps use the placeholder colour). */
		public Color backgroundFor(SideBySideDiff.Kind kind, boolean gap) {
			if (gap) return GAP_BG;
			return switch (kind) {
				case EQUAL -> CompactUi.LCD_BG;
				case REMOVED -> left ? REMOVED_BG : GAP_BG;
				case ADDED -> left ? GAP_BG : ADDED_BG;
				case MODIFIED -> left ? REMOVED_BG : ADDED_BG;
			};
		}

		static String expandTabs(String s) {
			if (s.indexOf('\t') < 0) return s;
			StringBuilder sb = new StringBuilder();
			int col = 0;
			for (int i = 0; i < s.length(); i++) {
				char c = s.charAt(i);
				if (c == '\t') {
					int n = TAB - (col % TAB);
					sb.append(" ".repeat(n));
					col += n;
				} else {
					sb.append(c);
					col++;
				}
			}
			return sb.toString();
		}

		private int gutterWidth() {
			FontMetrics fm = getFontMetrics(getFont());
			return fm.charWidth('0') * 5 + 8;
		}

		@Override
		public Dimension getPreferredSize() {
			FontMetrics fm = getFontMetrics(getFont());
			int max = 0;
			for (SideBySideDiff.Row r : rows) {
				String t = expandTabs(left ? r.leftText() : r.rightText());
				max = Math.max(max, fm.stringWidth(t));
			}
			return new Dimension(gutterWidth() + max + 16, Math.max(1, rows.size()) * ROW_H + 4);
		}

		@Override
		protected void paintComponent(Graphics g) {
			Graphics2D g2 = (Graphics2D) g;
			g2.setColor(CompactUi.LCD_BG);
			g2.fillRect(0, 0, getWidth(), getHeight());
			g2.setFont(getFont());
			FontMetrics fm = g2.getFontMetrics();
			int gw = gutterWidth();
			if (rows.isEmpty() && !message.isEmpty()) {
				g2.setColor(CompactUi.TEXT_DIM);
				g2.drawString(message, gw + 8, ROW_H);
				return;
			}
			Rectangle clip = g2.getClipBounds();
			int first = clip == null ? 0 : Math.max(0, clip.y / ROW_H);
			int last = clip == null ? rows.size() : Math.min(rows.size(), (clip.y + clip.height) / ROW_H + 1);
			List<Color> painted = new ArrayList<>(backgrounds);
			while (painted.size() < rows.size()) painted.add(CompactUi.LCD_BG);
			for (int i = first; i < last; i++) {
				SideBySideDiff.Row r = rows.get(i);
				int y = i * ROW_H;
				int no = left ? r.leftLineNo() : r.rightLineNo();
				String text = left ? r.leftText() : r.rightText();
				boolean gap = no <= 0;
				Color bg = backgroundFor(r.kind(), gap);
				painted.set(i, bg);
				g2.setColor(bg);
				g2.fillRect(0, y, getWidth(), ROW_H);
				g2.setColor(GUTTER_BG);
				g2.fillRect(0, y, gw, ROW_H);
				if (r.hunkIndex() >= 0 && r.hunkIndex() == currentHunk) {
					g2.setColor(CURRENT_EDGE);
					g2.fillRect(0, y, 2, ROW_H);
				}
				if (!gap) {
					String num = Integer.toString(no);
					g2.setColor(CompactUi.TEXT_DIM);
					g2.drawString(num, gw - 4 - fm.stringWidth(num), y + fm.getAscent() + 1);
					drawSyntaxLine(g2, text, syntaxSpansAt(i), gw + 6, y + fm.getAscent() + 1);
				} else {
					g2.setColor(new Color(0x1C2620));
					for (int x = gw + 4; x < getWidth(); x += 8) g2.drawLine(x, y + ROW_H / 2, x + 3, y + ROW_H / 2);
				}
			}
			backgrounds = painted;
			g2.setColor(CompactUi.EDGE_LO);
			g2.drawLine(gw, 0, gw, getHeight());
		}

		/**
		 * Draws one raw source line with its syntax spans, expanding tabs to {@link #TAB}-space stops so the
		 * highlighted text lines up exactly with the plain 4-space expansion used before.
		 */
		static void drawSyntaxLine(Graphics2D g, String raw, List<CompactUi.Span> spans, int x, int y) {
			FontMetrics fm = g.getFontMetrics();
			int cursor = 0;
			int col = 0;
			int cx = x;
			List<CompactUi.Span> ordered = new ArrayList<>(spans);
			ordered.add(new CompactUi.Span(raw.length(), raw.length(), CompactUi.TEXT));
			for (CompactUi.Span sp : ordered) {
				int a = Math.min(sp.start(), raw.length());
				if (a > cursor) {
					String plain = expandTabsFrom(raw.substring(cursor, a), col);
					col += plain.length();
					g.setColor(CompactUi.TEXT);
					g.drawString(plain, cx, y);
					cx += fm.stringWidth(plain);
					cursor = a;
				}
				int b = Math.min(sp.end(), raw.length());
				if (b > cursor) {
					String tok = expandTabsFrom(raw.substring(cursor, b), col);
					col += tok.length();
					g.setColor(sp.color());
					g.drawString(tok, cx, y);
					cx += fm.stringWidth(tok);
					cursor = b;
				}
			}
		}

		/** Expands tabs as if the fragment started at visual column {@code startCol}. */
		static String expandTabsFrom(String s, int startCol) {
			if (s.indexOf('\t') < 0) return s;
			StringBuilder sb = new StringBuilder();
			int col = startCol;
			for (int i = 0; i < s.length(); i++) {
				char c = s.charAt(i);
				if (c == '\t') {
					int n = TAB - (col % TAB);
					sb.append(" ".repeat(n));
					col += n;
				} else {
					sb.append(c);
					col++;
				}
			}
			return sb.toString();
		}

		@Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
		@Override public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return ROW_H; }
		@Override public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return Math.max(ROW_H, r.height - ROW_H); }
		@Override public boolean getScrollableTracksViewportWidth() { return getParent() != null && getPreferredSize().width < getParent().getWidth(); }
		@Override public boolean getScrollableTracksViewportHeight() { return false; }
	}

	static String unifiedDiff(LinePatch lp) {
		StringBuilder sb = new StringBuilder();
		sb.append("--- a/").append(lp.file()).append('\n');
		sb.append("+++ b/").append(lp.file()).append('\n');
		for (LinePatch.Hunk h : lp.hunks()) {
			sb.append(h.header()).append('\n');
			for (String l : h.contextBefore()) sb.append("  ").append(l).append('\n');
			for (String l : h.removed()) sb.append("- ").append(l).append('\n');
			for (String l : h.added()) sb.append("+ ").append(l).append('\n');
			for (String l : h.contextAfter()) sb.append("  ").append(l).append('\n');
		}
		return sb.toString();
	}

	static final Color DIFF_ADD = new Color(0x7EE787);
	static final Color DIFF_DEL = new Color(0xFF7B72);
	static final Color DIFF_HUNK = new Color(0x63D8FF);
	static final Color DIFF_HEAD = new Color(0xE6C36A);
	static final Color DIFF_CTX = new Color(0x8A968E);

	/** Colours unified-diff lines: headers, @@ hunks, + additions, - removals, muted context. */
	static List<CompactUi.Span> diffSpans(String text) {
		List<CompactUi.Span> spans = new ArrayList<>();
		int pos = 0;
		for (String line : text.split("\n", -1)) {
			Color c = DIFF_CTX;
			if (line.startsWith("+++") || line.startsWith("---")) c = DIFF_HEAD;
			else if (line.startsWith("@@")) c = DIFF_HUNK;
			else if (line.startsWith("+")) c = DIFF_ADD;
			else if (line.startsWith("-")) c = DIFF_DEL;
			if (line.length() > 0) spans.add(new CompactUi.Span(pos, pos + line.length(), c));
			pos += line.length() + 1;
		}
		return spans;
	}

	private final class GraphCanvas extends JPanel {
		private final Map<NodeId, Rectangle> featureBoxes = new LinkedHashMap<>();
		private final Map<NodeId, Rectangle> fixBoxes = new LinkedHashMap<>();

		GraphCanvas() {
			setBackground(CompactUi.LCD_BG);
			addMouseListener(new MouseAdapter() {
				@Override
				public void mousePressed(MouseEvent e) {
					for (Map.Entry<NodeId, Rectangle> en : fixBoxes.entrySet()) {
						if (en.getValue().contains(e.getPoint())) {
							selectedFixId = en.getKey();
							selectedFeatureId = null;
							statusLabel.text("Selected FIX " + selectedFixId.value() + " — changed files and diff shown below.");
							inspectSelectedNode();
							repaint();
							return;
						}
					}
					for (Map.Entry<NodeId, Rectangle> en : featureBoxes.entrySet()) {
						if (en.getValue().contains(e.getPoint())) {
							selectedFeatureId = en.getKey();
							selectedFixId = null;
							statusLabel.text("Selected FEATURE " + selectedFeatureId.value() + " — changed files and diff shown below; CHECKOUT to open it.");
							inspectSelectedNode();
							repaint();
							return;
						}
					}
				}
			});
		}

		@Override
		protected void paintComponent(Graphics g0) {
			super.paintComponent(g0);
			Graphics2D g = (Graphics2D) g0.create();
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
			featureBoxes.clear();
			fixBoxes.clear();
			paintDag(g, getWidth(), getHeight(), actions.repo(), actions.checkedOutNode(), actions.checkoutMode(),
					selectedFeatureId, selectedFixId, featureBoxes, fixBoxes);
			g.dispose();
		}
	}
}
