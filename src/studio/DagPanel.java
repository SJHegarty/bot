package studio;

import compactui.CompactUi;
import deltavcs.bisect.BisectEngine;
import deltavcs.dag.DagEngine;
import deltavcs.dag.PatchEngine;
import deltavcs.model.FeatureType;
import deltavcs.model.DeltaCommit;
import deltavcs.model.FeatureNode;
import deltavcs.model.LinePatch;
import deltavcs.model.NodeId;
import deltavcs.model.PlannedFeature;
import deltavcs.model.RepoState;
import deltavcs.replay.CommitReplayer;

import javax.swing.Scrollable;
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
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Interactive Swing Delta-DAG panel:
 * renders feature nodes, attached bug-fix nodes, parent/fix edges,
 * checkout (a DAG select: the node's dependencies plus every fix attached to them),
 * Commit Feature, Attach Fix, live Keystroke Replay, and Bisect.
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
		void onCheckout(NodeId nodeId);
		void onCommitFeature();
		default void onCommitFeature(String plannedFeatureId) { onCommitFeature(); }
		void onAttachFix(NodeId targetFeatureId);
		void onReplayFrame(CommitReplayer.ReplayFrame frame);
		String onRunBisectComparison();
	}

	private final Actions actions;
	private final GraphCanvas graphCanvas;
	private final CompactUi.ScrollView graphScroll;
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
	private final CompactUi.ScrollView leftScroll = diffScroll(leftPane);
	private final CompactUi.ScrollView rightScroll = diffScroll(rightPane);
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

		CompactUi.Button btnCheckout = btn("CHECKOUT");
		btnCheckout.setToolTipText("Select this node on the DAG: its dependencies plus every fix attached to them");
		btnCheckout.onClick(() -> {
			NodeId target = selectedFeatureId != null ? selectedFeatureId : actions.checkedOutNode();
			actions.onCheckout(target);
			refresh();
		});

		CompactUi.Button btnBisect = btn("BISECT");
		btnBisect.setToolTipText("Bisect with every fix attached to an included feature applied");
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
		top.add(btnCheckout);
		top.add(btnBisect);
		add(top, BorderLayout.NORTH);

		// Center DAG graph canvas, scrollable so wide/tall layouts (many features or stacked fixes) are never clipped
		graphCanvas = new GraphCanvas();
		graphScroll = CompactUi.scrollView(graphCanvas).viewBackground(CompactUi.LCD_BG);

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
		CompactUi.SplitPane panes = CompactUi.splitPane(true, leftSide, rightSide);
		panes.dividerRatio(0.5);
		panes.dividerSize(8);
		panes.setBackground(CompactUi.BG_LO);
		sideBySide.add(panes, BorderLayout.CENTER);
		leftScroll.syncScrollWith(rightScroll);

		CompactUi.SplitPane diffSplit = CompactUi.splitPane(true, changedFilesTree, sideBySide);
		diffSplit.dividerLocation(230);
		diffSplit.dividerSize(8);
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

		CompactUi.SplitPane mainSplit = CompactUi.splitPane(false, graphScroll, bottom);
		mainSplit.dividerRatio(0.5);
		mainSplit.dividerSize(8);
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
		graphCanvas.revalidate();
		graphCanvas.repaint();
		graphScroll.revalidate();
		NodeId cur = actions.checkedOutNode();
		if (selectedFeatureId == null && selectedFixId == null) {
			selectedFeatureId = cur;
		}
		List<FeatureNode> subs = actions.repo().subfeatures();
		long bugFixCount = subs.stream().filter(FeatureNode::isBugFix).count();
		statusLabel.text("HEAD=" + cur.value()
				+ " | FEATURES=" + actions.repo().topLevelFeatures().size()
				+ " | SUBFEATURES=" + subs.size() + " (" + bugFixCount + " BUG_FIX)");
		inspectSelectedNode();
	}

	public void setStatus(String text) {
		statusLabel.text(text);
	}

	private void prepareReplayer() {
		RepoState repo = actions.repo();
		NodeId fid = selectedFixId != null
				? selectedFixId
				: (selectedFeatureId != null ? selectedFeatureId : actions.checkedOutNode());
		FeatureNode fn = repo.feature(fid);
		if (fn != null && !fn.commits().isEmpty()) {
			Map<String, String> base = DagEngine.replayBaseForFeature(repo, fid);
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


	// --- DAG graph layout geometry ---
	static final int DAG_SUB_W = 126;
	static final int DAG_SUB_H = 34;
	static final int DAG_SUB_ROW_GAP = 12;
	static final int DAG_GUTTER = 14;
	static final int DAG_COL_GAP = 18;
	static final int DAG_MARGIN_X = 16;
	static final int DAG_MARGIN_TOP = 20;
	static final int DAG_MARGIN_BOTTOM = 16;
	static final int DAG_FEATURE_TO_SUB_GAP = 28;
	static final int DAG_FEATURE_H = 42;
	static final int DAG_FEATURE_W = 108;

	/**
	 * Computed DAG graph geometry: every top-level feature and every attached subfeature (BUG_FIX or typed
	 * subfeature, including subfeatures nested under other subfeatures) gets its own non-overlapping rectangle,
	 * plus the full content size needed to show all of them without clipping.
	 */
	public static final class DagLayout {
		public final Map<NodeId, Rectangle> featureBoxes = new LinkedHashMap<>();
		public final Map<NodeId, Rectangle> subBoxes = new LinkedHashMap<>();
		/** Owning top-level feature column of each laid-out subfeature. */
		public final Map<NodeId, NodeId> subColumn = new LinkedHashMap<>();
		/** Left edge of each top-level feature column. */
		public final Map<NodeId, Integer> columnLeft = new LinkedHashMap<>();
		public int columnWidth;
		public int width;
		public int height;
	}

	/**
	 * Lays out the DAG: one column per top-level feature, wide enough for a subfeature box plus edge gutters.
	 * All subfeatures owned by a top-level feature (directly or through nested subfeature parents) are stacked
	 * vertically in distinct rows of that column, so siblings never share a position. Columns keep a minimum
	 * pitch and spread out when the viewport is wider than the content.
	 */
	public static DagLayout layoutDag(int viewportW, int viewportH, RepoState repo) {
		DagLayout out = new DagLayout();
		List<FeatureNode> nodes = new ArrayList<>(repo.topLevelFeatures());
		int count = Math.max(1, nodes.size());
		int colW = DAG_GUTTER + DAG_SUB_W + DAG_GUTTER;
		out.columnWidth = colW;
		int minContentW = DAG_MARGIN_X * 2 + count * colW + (count - 1) * DAG_COL_GAP;
		int extra = Math.max(0, viewportW - minContentW);
		int gap = DAG_COL_GAP + (count > 1 ? extra / (count - 1) : 0);
		int startX = DAG_MARGIN_X + (count == 1 ? extra / 2 : 0);

		Map<NodeId, List<FeatureNode>> children = new LinkedHashMap<>();
		for (FeatureNode sub : repo.subfeatures()) {
			if (sub.parentFeatureId() != null) {
				children.computeIfAbsent(sub.parentFeatureId(), k -> new ArrayList<>()).add(sub);
			}
		}

		int boxW = Math.min(DAG_FEATURE_W, colW - 4);
		int rowY = DAG_MARGIN_TOP;
		for (int i = 0; i < nodes.size(); i++) {
			FeatureNode fn = nodes.get(i);
			int colX = startX + i * (colW + gap);
			out.columnLeft.put(fn.id(), colX);
			out.featureBoxes.put(fn.id(), new Rectangle(colX + (colW - boxW) / 2, rowY, boxW, DAG_FEATURE_H));
		}

		int maxRows = 0;
		Set<NodeId> seen = new HashSet<>();
		for (FeatureNode fn : nodes) {
			List<FeatureNode> owned = new ArrayList<>();
			collectOwnedSubfeatures(fn.id(), children, seen, owned);
			int colX = out.columnLeft.get(fn.id());
			for (int k = 0; k < owned.size(); k++) {
				FeatureNode sub = owned.get(k);
				int y = rowY + DAG_FEATURE_H + DAG_FEATURE_TO_SUB_GAP + k * (DAG_SUB_H + DAG_SUB_ROW_GAP);
				out.subBoxes.put(sub.id(), new Rectangle(colX + DAG_GUTTER, y, DAG_SUB_W, DAG_SUB_H));
				out.subColumn.put(sub.id(), fn.id());
			}
			maxRows = Math.max(maxRows, owned.size());
		}

		int contentH = rowY + DAG_FEATURE_H + DAG_MARGIN_BOTTOM;
		if (maxRows > 0) {
			contentH = rowY + DAG_FEATURE_H + DAG_FEATURE_TO_SUB_GAP + maxRows * DAG_SUB_H
					+ (maxRows - 1) * DAG_SUB_ROW_GAP + DAG_MARGIN_BOTTOM;
		}
		out.width = Math.max(viewportW, minContentW);
		out.height = Math.max(viewportH, contentH);
		return out;
	}

	/** Depth-first (parent before descendants) collection of subfeatures owned by {@code parent}. */
	private static void collectOwnedSubfeatures(NodeId parent, Map<NodeId, List<FeatureNode>> children,
			Set<NodeId> seen, List<FeatureNode> out) {
		for (FeatureNode c : children.getOrDefault(parent, List.of())) {
			if (!seen.add(c.id())) continue;
			out.add(c);
			collectOwnedSubfeatures(c.id(), children, seen, out);
		}
	}

	/**
	 * Hit-tests a DAG point exactly like the graph canvas mouse handler: subfeature boxes first, then features.
	 */
	public static NodeId hitTestDag(Point p, Map<NodeId, Rectangle> featureBoxes, Map<NodeId, Rectangle> subBoxes) {
		if (subBoxes != null) {
			for (Map.Entry<NodeId, Rectangle> en : subBoxes.entrySet()) {
				if (en.getValue().contains(p)) return en.getKey();
			}
		}
		if (featureBoxes != null) {
			for (Map.Entry<NodeId, Rectangle> en : featureBoxes.entrySet()) {
				if (en.getValue().contains(p)) return en.getKey();
			}
		}
		return null;
	}

	/**
	 * Reusable static renderer so headless preview PNG can draw the exact same crisp DAG.
	 * Nodes are placed by {@link #layoutDag}; the passed hit-box maps receive the laid-out rectangles.
	 */
	public static void paintDag(
			Graphics2D g,
			int w,
			int h,
			RepoState repo,
			NodeId checkedOut,
			NodeId selectedFeature,
			NodeId selectedFix,
			Map<NodeId, Rectangle> featureHitboxes,
			Map<NodeId, Rectangle> fixHitboxes
	) {
		DagLayout layout = layoutDag(w, h, repo);
		int cw = Math.max(w, layout.width);
		int ch = Math.max(h, layout.height);
		g.setColor(CompactUi.LCD_BG);
		g.fillRect(0, 0, cw, ch);

		// Subtle grid
		g.setColor(new Color(0x111A14));
		for (int x = 0; x < cw; x += 24) g.drawLine(x, 0, x, ch);
		for (int y = 0; y < ch; y += 24) g.drawLine(0, y, cw, y);

		List<FeatureNode> nodes = new ArrayList<>(repo.topLevelFeatures());
		int boxH = DAG_FEATURE_H;
		Map<NodeId, Rectangle> featureBoxes = layout.featureBoxes;
		Map<NodeId, Rectangle> subBoxes = layout.subBoxes;
		if (featureHitboxes != null) featureHitboxes.putAll(featureBoxes);
		if (fixHitboxes != null) fixHitboxes.putAll(subBoxes);

		// Parent edges
		g.setStroke(new BasicStroke(1.6f));
		for (FeatureNode fn : nodes) {
			Rectangle to = featureBoxes.get(fn.id());
			for (NodeId base : fn.bases()) {
				Rectangle from = featureBoxes.get(base);
				if (from != null && to != null) {
					int fy = from.y + from.height / 2;
					int ty = to.y + to.height / 2;
					g.setColor(new Color(0x4A72B0));
					g.drawLine(from.x + from.width, fy, to.x, ty);
					// Arrowhead
					int ax = to.x;
					g.fillPolygon(new int[]{ax, ax - 5, ax - 5}, new int[]{ty, ty - 3, ty + 3}, 3);
				}
			}
		}

		// Attached subfeature nodes (BUG_FIX and general typed subfeatures) & dashed edges to their parent
		Stroke oldStroke = g.getStroke();
		Stroke dashed = new BasicStroke(1.4f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 4f, new float[]{4f, 3f}, 0f);
		for (FeatureNode sub : repo.subfeatures()) {
			Rectangle rect = subBoxes.get(sub.id());
			if (rect == null) continue;
			Rectangle parent = featureBoxes.get(sub.parentFeatureId());
			if (parent == null) parent = subBoxes.get(sub.parentFeatureId());
			if (parent == null) continue;
			boolean isBugFix = sub.type() == FeatureType.BUG_FIX;
			Color accent = isBugFix ? CompactUi.LED : new Color(0x5CCFE6);

			g.setStroke(dashed);
			g.setColor(accent);
			int pcx = parent.x + parent.width / 2;
			int pBottom = parent.y + parent.height;
			int gapBelow = rect.y - pBottom;
			if (gapBelow == DAG_SUB_ROW_GAP || gapBelow == DAG_FEATURE_TO_SUB_GAP) {
				// Directly below its parent: straight vertical connector.
				g.drawLine(pcx, pBottom, rect.x + rect.width / 2, rect.y);
			} else {
				// Lower in the stack: route down the column's left gutter so the edge never crosses sibling boxes.
				int colX = layout.columnLeft.get(layout.subColumn.get(sub.id()));
				int gx = colX + DAG_GUTTER / 2;
				int midY = pBottom + Math.min(gapBelow / 2, DAG_SUB_ROW_GAP);
				int cy = rect.y + rect.height / 2;
				g.drawLine(pcx, pBottom, pcx, midY);
				g.drawLine(pcx, midY, gx, midY);
				g.drawLine(gx, midY, gx, cy);
				g.drawLine(gx, cy, rect.x, cy);
			}
			g.setStroke(oldStroke);
		}

		for (FeatureNode sub : repo.subfeatures()) {
			Rectangle rect = subBoxes.get(sub.id());
			if (rect == null) continue;
			boolean isBugFix = sub.type() == FeatureType.BUG_FIX;
			Color accent = isBugFix ? CompactUi.LED : new Color(0x5CCFE6);
			Color fill = isBugFix ? new Color(0x10341C) : new Color(0x142A3A);
			boolean isSel = sub.id().equals(selectedFix) || sub.id().equals(selectedFeature);
			g.setColor(fill);
			g.fillRect(rect.x, rect.y, rect.width, rect.height);
			g.setColor(isSel ? CompactUi.ACCENT : accent);
			g.drawRect(rect.x, rect.y, rect.width, rect.height);

			g.setFont(CompactUi.font(8, true));
			g.setColor(accent);
			String badge = sub.type().name();
			g.drawString(sub.id().value() + " [" + badge + " -> " + sub.parentFeatureId().value() + "]", rect.x + 5, rect.y + 12);
			g.setFont(CompactUi.font(8, false));
			g.setColor(CompactUi.TEXT);
			g.drawString(truncate(sub.name(), 19), rect.x + 5, rect.y + 25);
		}

		// Feature boxes
		for (FeatureNode fn : nodes) {
			Rectangle rect = featureBoxes.get(fn.id());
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
	public CompactUi.ScrollView leftDiffScroll() { return leftScroll; }

	/** Scroll view hosting the DAG graph canvas (scrollbars appear when the laid-out DAG exceeds the panel). */
	public CompactUi.ScrollView graphScroll() { return graphScroll; }
	public CompactUi.ScrollView rightDiffScroll() { return rightScroll; }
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
		if (!repo.features().containsKey(id)) {
			return;
		}
		FeatureNode fn = repo.feature(id);
		if (fn.isSubfeature()) {
			selectedFixId = id;
			selectedFeatureId = null;
		} else {
			selectedFeatureId = id;
			selectedFixId = null;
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
		NodeId fid = selectedFixId != null
				? selectedFixId
				: (selectedFeatureId != null ? selectedFeatureId : actions.checkedOutNode());
		if (!repo.features().containsKey(fid)) return;
		FeatureNode fn = repo.feature(fid);
		inspectedNode = fn.id();
		if (fn.isSubfeature()) {
			before = DagEngine.replayBaseForFeature(repo, fn.id());
			after = DagEngine.replayExpectedForFeature(repo, fn.id());
			title = fn.type().name() + " " + fn.id().value() + " -> " + fn.parentFeatureId().value() + "   " + fn.name();
			baseLabel = fn.parentFeatureId().value() + " before " + fn.type().label().toLowerCase();
		} else {
			before = fn.bases().isEmpty()
					? Map.of()
					: DagEngine.materialize(repo, fn.bases().get(0)).files();
			after = DagEngine.materialize(repo, fn.id()).files();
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
		leftScroll.setScrollY(y);
		rightScroll.setScrollY(y);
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

	private static JPanel labelledPane(CompactUi.Label label, CompactUi.ScrollView scroll) {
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

	private static CompactUi.ScrollView diffScroll(DiffPane pane) {
		CompactUi.ScrollView sp = CompactUi.scrollView(pane);
		sp.viewBackground(CompactUi.LCD_BG);
		sp.unitIncrement(DiffPane.ROW_H);
		return sp;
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
					NodeId hit = hitTestDag(e.getPoint(), featureBoxes, fixBoxes);
					if (hit != null && fixBoxes.containsKey(hit)) {
						selectedFixId = hit;
						selectedFeatureId = null;
						FeatureNode sub = actions.repo().feature(selectedFixId);
						statusLabel.text("Selected " + sub.type().name() + " " + selectedFixId.value() + " -> " + sub.parentFeatureId().value() + " — changed files and diff shown below.");
						inspectSelectedNode();
						repaint();
						return;
					}
					if (hit != null && featureBoxes.containsKey(hit)) {
						selectedFeatureId = hit;
						selectedFixId = null;
						statusLabel.text("Selected FEATURE " + selectedFeatureId.value() + " — changed files and diff shown below; CHECKOUT to open it.");
						inspectSelectedNode();
						repaint();
						return;
					}
				}
			});
		}

		@Override
		public Dimension getPreferredSize() {
			DagLayout layout = layoutDag(0, 0, actions.repo());
			return new Dimension(layout.width, layout.height);
		}

		@Override
		protected void paintComponent(Graphics g0) {
			super.paintComponent(g0);
			Graphics2D g = (Graphics2D) g0.create();
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
			featureBoxes.clear();
			fixBoxes.clear();
			paintDag(g, getWidth(), getHeight(), actions.repo(), actions.checkedOutNode(),
					selectedFeatureId, selectedFixId, featureBoxes, fixBoxes);
			g.dispose();
		}
	}
}
