package studio;

import compactui.CompactUi;
import deltavcs.dag.DagEngine;
import deltavcs.dag.PatchEngine;
import deltavcs.model.FeatureComment;
import deltavcs.model.FeatureDag;
import deltavcs.model.FeatureType;
import deltavcs.model.PlannedFeature;
import deltavcs.model.RepoState;
import java.io.IOException;
import deltavcs.store.RepoStore;

import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.nio.file.Path;
import java.util.ArrayList;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Dedicated project Features page in CompactUi Studio.
 * Displays the project's {@link FeatureDag}, lets the user inspect any feature's metadata,
 * rationale ({@code reason}), dependencies, linked commits, and syntax-highlighted side-by-side
 * source changes, add new planned features, and generate + compile an arbitrary feature-subset version.
 */
@SuppressWarnings("serial")
public final class FeaturesPanel extends JPanel {

	public interface Actions {
		RepoState repo();
		void onAddPlannedFeature(PlannedFeature feature);
		default void onAddFeatureComment(String featureId, FeatureComment comment) {}
		void onStatusMessage(String msg);
		/** Project directory whose {@code .deltavcs/DISABLED} the Disable / Enable toggle edits, or null if unavailable. */
		default Path projectDir() { return null; }
		/** Called after the Disable / Enable toggle re-materialized the project's active working tree. */
		default void onActiveWorkingTreeChanged() {}
	}

	public record GeneratedVersionReport(
			DagEngine.SubsetVersionResult subset,
			InMemoryJavaCompiler.CompileResult compile
	) {}

	private static final int ROW_H = 44;
	private static final DateTimeFormatter COMMENT_TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

	private final Actions actions;
	private final CompactUi.Label headerLabel = CompactUi.label("PROJECT FEATURES DAG");
	private final CompactUi.Label versionStatusLabel = CompactUi.label("Select features with [x] and click GENERATE VERSION.");
	private final CompactUi.Button newFeatureToggleBtn;
	private final CompactUi.Button disableToggleBtn;

	private final FeatureListCanvas featureList = new FeatureListCanvas();
	private final Set<String> checkedFeatureIds = new LinkedHashSet<>();
	private String selectedFeatureId;

	// Inline new-feature creation form
	private final JPanel newFeatureForm = new JPanel(new GridBagLayout());
	private final CompactUi.TextField idField = CompactUi.textField("feat-my-feature");
	private final CompactUi.TextField titleField = CompactUi.textField("Feature Title");
	private final CompactUi.Dropdown typeDropdown;
	private final CompactUi.TextField depsField = CompactUi.textField("dep-id-1, dep-id-2 (optional)");
	private final CompactUi.TextField descField = CompactUi.textField("What this feature does");
	private final CompactUi.TextField reasonField = CompactUi.textField("Why it exists / architectural rationale");
	private final CompactUi.TextField priorityField = CompactUi.textField("0");
	private final CompactUi.Label formErrorLabel = CompactUi.label("");

	// Selected feature details
	private final CompactUi.Label detailTitleLabel = CompactUi.label("No feature selected");
	private final CompactUi.Label detailMetaLabel = CompactUi.label("");
	private final CompactUi.TextArea detailArea = CompactUi.textArea();
	private final CompactUi.TextField commentField = CompactUi.textField("Add a comment on this feature...");
	private List<RepoState.LinkedCommit> currentLinkedCommits = List.of();

	// Associated source changes: commit tree (commits -> changed-file leaves) + syntax-highlighted side-by-side diff
	private final CompactUi.TreeView<ChangeRef> changedFilesTree;
	/** Per linked commit (same order as {@link #currentLinkedCommits}): before/after snapshots of that commit alone. */
	private final List<DagEngine.FeatureSourceChanges> commitChanges = new ArrayList<>();
	/** Feature whose commit tree is currently built, so refreshes of the same feature keep expansion/selection. */
	private String treeFeatureId;
	private int selectedCommitIndex = -1;
	private final DagPanel.DiffPane leftPane = new DagPanel.DiffPane(true);
	private final DagPanel.DiffPane rightPane = new DagPanel.DiffPane(false);
	private final CompactUi.Label leftHeader = CompactUi.label("BEFORE");
	private final CompactUi.Label rightHeader = CompactUi.label("AFTER");
	private DagEngine.FeatureSourceChanges currentChanges = new DagEngine.FeatureSourceChanges(
			java.util.Map.of(), java.util.Map.of(), List.of());
	private String selectedFile;

	// Diff navigation bar (PREV / NEXT diff hunk + hunk position) left of the "ASSOCIATED SOURCE CHANGES" header
	/** Context rows kept above the target hunk when jumping to it. */
	static final int DIFF_NAV_CONTEXT_ROWS = 2;
	private final CompactUi.Button prevDiffBtn = CompactUi.button("PREV", null);
	private final CompactUi.Button nextDiffBtn = CompactUi.button("NEXT", null);
	private final CompactUi.Label diffHunkLabel = CompactUi.label("0/0");
	private CompactUi.Label changesHdr;
	private JPanel diffNavBar;
	/** Start row of each contiguous run of changed rows in the displayed side-by-side diff. */
	private List<Integer> diffHunkStarts = List.of();
	/** Currently navigated hunk (0-based), or -1 before the first jump / when there are no hunks. */
	private int currentDiffHunk = -1;
	/** Identity of the displayed diff (feature, commit, file) so refreshes of the same diff keep the hunk position. */
	private String displayedDiffKey;
	/** Vertical scroll offset (px) last requested by diff navigation, kept even when the view is not laid out yet. */
	private int diffNavScrollY;

	/**
	 * Identifies a row of the associated-changes tree: {@code file == null} is a commit node,
	 * otherwise a changed-file leaf under the commit at {@code commitIndex}.
	 */
	public record ChangeRef(int commitIndex, String file) {
		public boolean isCommit() { return file == null; }
	}

	// Version generator output banner
	private final List<CompactUi.ScrollView> diffScrolls = new ArrayList<>();
	private final JPanel versionReportPanel = new JPanel(new BorderLayout(6, 2));
	private final CompactUi.Label versionReportTitle = CompactUi.label("CUSTOM VERSION GENERATOR");
	private final CompactUi.TextArea versionReportArea = CompactUi.textArea();
	private GeneratedVersionReport lastReport;

	public FeaturesPanel(Actions actions) {
		super(new BorderLayout(4, 4));
		this.actions = actions;
		setBackground(CompactUi.BG);
		setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));

		// Top action bar
		JPanel topBar = new JPanel(new BorderLayout(6, 2));
		topBar.setBackground(CompactUi.BG_LO);
		topBar.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createLineBorder(CompactUi.EDGE_LO),
				BorderFactory.createEmptyBorder(4, 6, 4, 6)));

		headerLabel.setFont(CompactUi.font(10, true));
		headerLabel.color(CompactUi.TITLE_TEXT);
		topBar.add(headerLabel, BorderLayout.WEST);

		JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
		btnRow.setOpaque(false);
		newFeatureToggleBtn = CompactUi.toggle("+ NEW FEATURE", false, this::toggleNewFeatureForm);
		newFeatureToggleBtn.setPreferredSize(new Dimension(112, 20));
		CompactUi.Button btnSelectAll = compactBtn("SELECT ALL", 84, this::selectAllFeatures);
		CompactUi.Button btnClear = compactBtn("CLEAR SEL", 78, this::clearSelection);
		CompactUi.Button btnGenerate = compactBtn("GENERATE VERSION", 132, () -> generateSelectedVersion());
		disableToggleBtn = compactBtn("DISABLE", 76, this::toggleSelectedFeatureDisabled);
		disableToggleBtn.setToolTipText("Disable or re-enable the selected feature persistently (.deltavcs/DISABLED) and re-materialize the active working tree");
		btnRow.add(newFeatureToggleBtn);
		btnRow.add(btnSelectAll);
		btnRow.add(btnClear);
		btnRow.add(btnGenerate);
		btnRow.add(disableToggleBtn);
		topBar.add(btnRow, BorderLayout.EAST);

		versionStatusLabel.setFont(CompactUi.font(9, false));
		versionStatusLabel.color(CompactUi.ACCENT);
		topBar.add(versionStatusLabel, BorderLayout.SOUTH);
		add(topBar, BorderLayout.NORTH);

		// Left top: Feature DAG list with checkboxes
		JPanel leftCol = new JPanel(new BorderLayout(0, 3));
		leftCol.setBackground(CompactUi.BG_LO);
		leftCol.setBorder(BorderFactory.createLineBorder(CompactUi.EDGE_LO));
		leftCol.setPreferredSize(new Dimension(300, 500));

		CompactUi.Label listHeader = CompactUi.label("  FEATURE DAG (CHECK FOR SUBSET, CLICK TO INSPECT)");
		listHeader.setFont(CompactUi.font(9, true));
		listHeader.color(CompactUi.TEXT_DIM);
		listHeader.setPreferredSize(new Dimension(280, 18));
		leftCol.add(listHeader, BorderLayout.NORTH);

		CompactUi.ScrollView listScroll = CompactUi.scrollView(featureList);
		listScroll.horizontalPolicy(CompactUi.ScrollPolicy.NEVER);
		listScroll.unitIncrement(ROW_H);
		leftCol.add(listScroll, BorderLayout.CENTER);

		// Right: inline form + version report + details/diff split
		JPanel rightCol = new JPanel(new BorderLayout(4, 4));
		rightCol.setBackground(CompactUi.BG);

		// Build inline new-feature form
		String[] typeNames = Arrays.stream(FeatureType.values()).map(FeatureType::name).toArray(String[]::new);
		typeDropdown = new CompactUi.Dropdown(typeNames, null);
		typeDropdown.setPreferredSize(new Dimension(120, 20));
		buildNewFeatureForm();
		newFeatureForm.setVisible(false);

		// Build version generator report banner
		versionReportPanel.setBackground(CompactUi.LCD_BG);
		versionReportPanel.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createLineBorder(CompactUi.ACCENT),
				BorderFactory.createEmptyBorder(4, 6, 4, 6)));
		versionReportTitle.setFont(CompactUi.font(9, true));
		versionReportTitle.color(CompactUi.ACCENT);
		CompactUi.Button closeReport = compactBtn("HIDE", 46, () -> {
			versionReportPanel.setVisible(false);
			revalidate();
		});
		JPanel repHdr = new JPanel(new BorderLayout());
		repHdr.setOpaque(false);
		repHdr.add(versionReportTitle, BorderLayout.WEST);
		repHdr.add(closeReport, BorderLayout.EAST);
		versionReportArea.editable(false).wrap(true);
		versionReportArea.setPreferredSize(new Dimension(400, 62));
		versionReportPanel.add(repHdr, BorderLayout.NORTH);
		versionReportPanel.add(versionReportArea, BorderLayout.CENTER);
		versionReportPanel.setVisible(false);

		JPanel topBanners = new JPanel(new BorderLayout(0, 4));
		topBanners.setOpaque(false);
		topBanners.add(newFeatureForm, BorderLayout.NORTH);
		topBanners.add(versionReportPanel, BorderLayout.SOUTH);
		rightCol.add(topBanners, BorderLayout.NORTH);

		// Feature detail card
		JPanel detailCard = new JPanel(new BorderLayout(4, 4));
		detailCard.setBackground(CompactUi.BG_LO);
		detailCard.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createLineBorder(CompactUi.EDGE_LO),
				BorderFactory.createEmptyBorder(6, 8, 6, 8)));

		JPanel detailHeader = new JPanel(new BorderLayout(6, 2));
		detailHeader.setOpaque(false);
		detailTitleLabel.setFont(CompactUi.font(12, true));
		detailTitleLabel.color(CompactUi.TITLE_TEXT);
		detailMetaLabel.setFont(CompactUi.font(9, false));
		detailMetaLabel.color(CompactUi.ACCENT);
		detailHeader.add(detailTitleLabel, BorderLayout.NORTH);
		detailHeader.add(detailMetaLabel, BorderLayout.SOUTH);

		detailArea.editable(false).wrap(true);
		detailArea.setPreferredSize(new Dimension(500, 118));
		JPanel commentBar = new JPanel(new BorderLayout(4, 0));
		commentBar.setOpaque(false);
		CompactUi.Label cmLbl = CompactUi.label("COMMENT:");
		cmLbl.setFont(CompactUi.font(9, true));
		cmLbl.color(CompactUi.TEXT_DIM);
		commentField.setPreferredSize(new Dimension(320, 20));
		CompactUi.Button postBtn = compactBtn("POST COMMENT", 104, this::submitCommentFromField);
		commentBar.add(cmLbl, BorderLayout.WEST);
		commentBar.add(commentField, BorderLayout.CENTER);
		commentBar.add(postBtn, BorderLayout.EAST);

		detailCard.add(detailHeader, BorderLayout.NORTH);
		detailCard.add(detailArea, BorderLayout.CENTER);
		detailCard.add(commentBar, BorderLayout.SOUTH);

		// Associated source changes panel (changed files tree + side-by-side diff)
		JPanel changesCard = new JPanel(new BorderLayout(4, 2));
		changesCard.setBackground(CompactUi.BG_LO);
		changesCard.setBorder(BorderFactory.createLineBorder(CompactUi.EDGE_LO));

		changesHdr = CompactUi.label("ASSOCIATED SOURCE CHANGES: SIDE-BY-SIDE SYNTAX DIFF", SwingConstants.CENTER);
		changesHdr.setFont(CompactUi.font(9, true));
		changesHdr.color(CompactUi.TEXT_DIM);
		changesHdr.setPreferredSize(new Dimension(300, 18));
		changesCard.add(buildDiffNavHeader(), BorderLayout.NORTH);

		// Associated commits & changed files: small titled card under the feature list
		JPanel changesTreeCard = new JPanel(new BorderLayout(0, 3));
		changesTreeCard.setBackground(CompactUi.BG_LO);
		changesTreeCard.setBorder(BorderFactory.createLineBorder(CompactUi.EDGE_LO));

		CompactUi.Label changesTreeHdr = CompactUi.label("  ASSOCIATED COMMITS & CHANGED FILES");
		changesTreeHdr.setFont(CompactUi.font(9, true));
		changesTreeHdr.color(CompactUi.TEXT_DIM);
		changesTreeHdr.setPreferredSize(new Dimension(280, 18));
		changesTreeCard.add(changesTreeHdr, BorderLayout.NORTH);

		changedFilesTree = CompactUi.treeView(this::onChangeTreeSelected);
		changedFilesTree.setPreferredSize(new Dimension(280, 200));
		changesTreeCard.add(changedFilesTree, BorderLayout.CENTER);

		JPanel diffPair = new JPanel(new GridLayout(1, 2, 3, 0));
		diffPair.setBackground(CompactUi.BG_LO);
		JPanel leftScroll = wrapDiffPane(leftPane, leftHeader);
		JPanel rightScroll = wrapDiffPane(rightPane, rightHeader);
		diffScrolls.get(0).syncScrollWith(diffScrolls.get(1));
		diffPair.add(leftScroll);
		diffPair.add(rightScroll);

		// The side-by-side diff takes the full width of the changes card
		changesCard.add(diffPair, BorderLayout.CENTER);

		CompactUi.SplitPane rightSplit = CompactUi.splitPane(false, detailCard, changesCard);
		rightSplit.dividerLocation(195);
		rightSplit.dividerSize(6);
		rightSplit.setBackground(CompactUi.BG);
		rightCol.add(rightSplit, BorderLayout.CENTER);

		// Left column: feature list on top, associated commits & changed files underneath
		CompactUi.SplitPane leftSplit = CompactUi.splitPane(false, leftCol, changesTreeCard);
		leftSplit.dividerRatio(0.55);
		leftSplit.dividerSize(6);
		leftSplit.minSizes(120, 80);
		leftSplit.setBackground(CompactUi.BG);

		CompactUi.SplitPane mainSplit = CompactUi.splitPane(true, leftSplit, rightCol);
		mainSplit.dividerRatio(0.28);
		mainSplit.dividerSize(6);
		mainSplit.setBackground(CompactUi.BG);
		add(mainSplit, BorderLayout.CENTER);
	}

	private void buildNewFeatureForm() {
		newFeatureForm.setBackground(CompactUi.BG_HI);
		newFeatureForm.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createLineBorder(CompactUi.ACCENT),
				BorderFactory.createEmptyBorder(6, 8, 6, 8)));
		GridBagConstraints c = new GridBagConstraints();
		c.insets = new Insets(2, 4, 2, 4);
		c.fill = GridBagConstraints.HORIZONTAL;

		idField.setPreferredSize(new Dimension(140, 20));
		titleField.setPreferredSize(new Dimension(180, 20));
		depsField.setPreferredSize(new Dimension(180, 20));
		descField.setPreferredSize(new Dimension(260, 20));
		reasonField.setPreferredSize(new Dimension(260, 20));
		priorityField.setPreferredSize(new Dimension(60, 20));
		priorityField.text("0");

		c.gridy = 0;
		c.gridx = 0; c.weightx = 0; newFeatureForm.add(formLbl("ID:"), c);
		c.gridx = 1; c.weightx = 0.25; newFeatureForm.add(idField, c);
		c.gridx = 2; c.weightx = 0; newFeatureForm.add(formLbl("TITLE:"), c);
		c.gridx = 3; c.weightx = 0.35; newFeatureForm.add(titleField, c);
		c.gridx = 4; c.weightx = 0; newFeatureForm.add(formLbl("TYPE:"), c);
		c.gridx = 5; c.weightx = 0.2; newFeatureForm.add(typeDropdown, c);

		c.gridy = 1;
		c.gridx = 0; c.weightx = 0; newFeatureForm.add(formLbl("DESC:"), c);
		c.gridx = 1; c.gridwidth = 3; c.weightx = 0.6; newFeatureForm.add(descField, c);
		c.gridwidth = 1;
		c.gridx = 4; c.weightx = 0; newFeatureForm.add(formLbl("DEPS:"), c);
		c.gridx = 5; c.weightx = 0.4; newFeatureForm.add(depsField, c);

		c.gridy = 2;
		c.gridx = 0; c.weightx = 0; newFeatureForm.add(formLbl("REASON:"), c);
		c.gridx = 1; c.gridwidth = 2; c.weightx = 0.6; newFeatureForm.add(reasonField, c);
		c.gridwidth = 1;
		c.gridx = 3; c.weightx = 0; newFeatureForm.add(formLbl("PRIORITY:"), c);
		c.gridx = 4; c.weightx = 0.1; newFeatureForm.add(priorityField, c);
		c.gridx = 5; c.weightx = 0.15;
		CompactUi.Button addBtn = compactBtn("ADD FEATURE", 108, this::submitNewFeatureForm);
		newFeatureForm.add(addBtn, c);

		formErrorLabel.setFont(CompactUi.font(9, false));
		formErrorLabel.color(new Color(0xFF7B7B));
		c.gridy = 3; c.gridx = 0; c.gridwidth = 6; c.weightx = 1.0;
		newFeatureForm.add(formErrorLabel, c);
	}

	private static CompactUi.Label formLbl(String text) {
		CompactUi.Label l = CompactUi.label(text);
		l.setFont(CompactUi.font(9, true));
		l.color(CompactUi.TEXT_DIM);
		return l;
	}

	private static CompactUi.Button compactBtn(String text, int w, Runnable action) {
		CompactUi.Button b = CompactUi.button(text, action);
		b.setPreferredSize(new Dimension(w, 20));
		return b;
	}

	/**
	 * Header row of the associated-changes card: a compact diff-navigation bar
	 * ({@code [PREV] [NEXT] 1/3}) anchored on the left, with the "ASSOCIATED SOURCE CHANGES" label
	 * centred horizontally across the whole header bar.
	 * <p>
	 * The label is laid out in the symmetric middle region between the nav bar and a matching
	 * right-hand margin, so its centred text sits on the header's centre line. When the header is too
	 * narrow for the text to fit in that middle region, the label instead takes all the space right of
	 * the nav bar, keeping the text clear of the nav bar.
	 */
	private JPanel buildDiffNavHeader() {
		JPanel header = new JPanel(new DiffNavHeaderLayout());
		header.setOpaque(false);
		diffNavBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 2, 1));
		diffNavBar.setOpaque(false);
		diffNavBar.setBorder(BorderFactory.createEmptyBorder(0, 3, 0, 0));
		prevDiffBtn.setPreferredSize(new Dimension(36, 16));
		nextDiffBtn.setPreferredSize(new Dimension(36, 16));
		prevDiffBtn.setToolTipText("Previous difference (wraps to the last)");
		nextDiffBtn.setToolTipText("Next difference (wraps to the first)");
		prevDiffBtn.onClick(this::prevDiff);
		nextDiffBtn.onClick(this::nextDiff);
		diffHunkLabel.setFont(CompactUi.font(9, true));
		diffHunkLabel.color(CompactUi.ACCENT);
		diffHunkLabel.setPreferredSize(new Dimension(30, 16));
		diffNavBar.add(prevDiffBtn);
		diffNavBar.add(nextDiffBtn);
		diffNavBar.add(diffHunkLabel);
		header.add(diffNavBar);
		header.add(changesHdr);
		updateDiffNavControls();
		return header;
	}

	/** Gap between the diff navigation bar and the header label. */
	static final int DIFF_NAV_HEADER_GAP = 4;

	/** Lays out the nav bar at the left edge and the centred header label beside (or clear of) it. */
	private final class DiffNavHeaderLayout implements LayoutManager {
		@Override public void addLayoutComponent(String name, Component c) {}
		@Override public void removeLayoutComponent(Component c) {}

		@Override public Dimension preferredLayoutSize(Container parent) {
			Dimension nav = diffNavBar.getPreferredSize();
			Dimension lbl = changesHdr.getPreferredSize();
			Insets in = parent.getInsets();
			return new Dimension(nav.width * 2 + lbl.width + 2 * DIFF_NAV_HEADER_GAP + in.left + in.right,
					Math.max(nav.height, lbl.height) + in.top + in.bottom);
		}

		@Override public Dimension minimumLayoutSize(Container parent) {
			Dimension nav = diffNavBar.getMinimumSize();
			Insets in = parent.getInsets();
			return new Dimension(nav.width + DIFF_NAV_HEADER_GAP + in.left + in.right,
					Math.max(nav.height, changesHdr.getMinimumSize().height) + in.top + in.bottom);
		}

		@Override public void layoutContainer(Container parent) {
			Insets in = parent.getInsets();
			int x0 = in.left, w = parent.getWidth() - in.left - in.right;
			int y0 = in.top, h = parent.getHeight() - in.top - in.bottom;
			int navW = Math.min(diffNavBar.getPreferredSize().width, Math.max(0, w));
			diffNavBar.setBounds(x0, y0, navW, h);
			int left = navW + DIFF_NAV_HEADER_GAP;
			int right = w - navW - DIFF_NAV_HEADER_GAP;
			int textW = changesHdr.getFontMetrics(CompactUi.font(8, true)).stringWidth(changesHdr.text());
			if (right - left < textW || right <= left) {
				// Too narrow to centre in the symmetric middle without touching the nav bar.
				right = w;
			}
			changesHdr.setBounds(x0 + left, y0, Math.max(0, right - left), h);
		}
	}

	/** Header label above a pure CompactUi {@link CompactUi.ScrollView} around one diff pane. */
	private JPanel wrapDiffPane(DagPanel.DiffPane pane, CompactUi.Label header) {
		header.setFont(CompactUi.font(9, true));
		header.color(CompactUi.TITLE_TEXT);
		header.setOpaque(true);
		header.setBackground(CompactUi.BG_HI);
		header.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
		CompactUi.ScrollView sp = CompactUi.scrollView(pane);
		sp.viewBackground(CompactUi.LCD_BG);
		sp.unitIncrement(DagPanel.DiffPane.ROW_H);
		diffScrolls.add(sp);
		JPanel p = new JPanel(new BorderLayout());
		p.setBackground(CompactUi.LCD_BG);
		p.setBorder(BorderFactory.createLineBorder(CompactUi.EDGE_LO));
		p.add(header, BorderLayout.NORTH);
		p.add(sp, BorderLayout.CENTER);
		return p;
	}

	private void toggleNewFeatureForm(boolean open) {
		newFeatureForm.setVisible(open);
		formErrorLabel.text("");
		revalidate();
		repaint();
	}

	private void submitNewFeatureForm() {
		try {
			String id = idField.text().trim();
			String title = titleField.text().trim();
			String desc = descField.text().trim();
			String reason = reasonField.text().trim();
			FeatureType type = FeatureType.valueOf(typeDropdown.selectedItem());
			List<String> deps = new ArrayList<>();
			String rawDeps = depsField.text().trim();
			if (!rawDeps.isEmpty()) {
				for (String part : rawDeps.split(",")) {
					String d = part.trim();
					if (!d.isEmpty()) deps.add(d);
				}
			}
			String rawPriority = priorityField.text().trim();
			int priority = rawPriority.isEmpty() ? 0 : Integer.parseInt(rawPriority);
			PlannedFeature pf = new PlannedFeature(id, title, type, desc, reason, deps)
					.withPriority(priority)
					.withCreatedAtEpochMs(System.currentTimeMillis());
			addPlannedFeature(pf);
			idField.text("");
			titleField.text("");
			descField.text("");
			reasonField.text("");
			depsField.text("");
			priorityField.text("0");
			formErrorLabel.text("");
			newFeatureToggleBtn.on(false);
			newFeatureForm.setVisible(false);
			revalidate();
		} catch (RuntimeException ex) {
			formErrorLabel.text("Error: " + ex.getMessage());
		}
	}

	public void addPlannedFeature(PlannedFeature pf) {
		actions.onAddPlannedFeature(pf);
		selectedFeatureId = pf.id();
		refresh();
	}

	private void submitCommentFromField() {
		String text = commentField.text().trim();
		if (text.isEmpty() || selectedFeatureId == null) return;
		addCommentToSelected("the-moon", text);
		commentField.text("");
	}

	public void addCommentToSelected(String author, String text) {
		if (selectedFeatureId == null) return;
		FeatureComment cm = new FeatureComment(author, Instant.now().toEpochMilli(), text);
		actions.onAddFeatureComment(selectedFeatureId, cm);
		refresh();
	}

	private Set<String> explicitDisabledIds() {
		Path dir = actions.projectDir();
		if (dir == null) {
			return Set.of();
		}
		try {
			return RepoStore.loadDisabled(dir);
		} catch (IOException ex) {
			return Set.of();
		}
	}

	/** True when every DAG node linked to the planned feature is disabled (explicitly or transitively). */
	public boolean isPlannedFeatureDisabled(String plannedFeatureId) {
		RepoState r = actions.repo();
		Path dir = actions.projectDir();
		if (r == null || dir == null || plannedFeatureId == null) {
			return false;
		}
		Set<String> explicit = explicitDisabledIds();
		if (explicit.isEmpty()) {
			return false;
		}
		if (explicit.contains(plannedFeatureId)) {
			return true;
		}
		return DagEngine.isNodeDisabled(r, explicit, plannedFeatureId);
	}

	/** Disables / re-enables the selected feature in {@code .deltavcs/DISABLED} and re-materializes the active tree. */
	public void toggleSelectedFeatureDisabled() {
		Path dir = actions.projectDir();
		if (dir == null || selectedFeatureId == null) {
			actions.onStatusMessage("No project or feature selected to disable.");
			return;
		}
		try {
			boolean wasDisabled = isPlannedFeatureDisabled(selectedFeatureId);
			if (wasDisabled) {
				DagEngine.enableFeature(dir, selectedFeatureId);
				// The feature may have been disabled through its node ID (e.g. n33) rather than its planned ID.
				RepoState r = actions.repo();
				if (r != null) {
					for (RepoState.LinkedCommit lc : r.commitsForPlannedFeature(selectedFeatureId)) {
						DagEngine.enableNode(dir, lc.nodeId().value());
					}
				}
			} else {
				DagEngine.disableFeature(dir, selectedFeatureId);
			}
			DagEngine.materializeActive(dir);
			actions.onActiveWorkingTreeChanged();
			boolean nowDisabled = isPlannedFeatureDisabled(selectedFeatureId);
			actions.onStatusMessage((wasDisabled ? "Re-enabled " : "Disabled ") + selectedFeatureId
					+ (wasDisabled && nowDisabled ? " (still disabled by a disabled dependency)" : "")
					+ "; active working tree re-materialized.");
			refresh();
		} catch (IOException | RuntimeException ex) {
			actions.onStatusMessage("Disable/Enable failed: " + ex.getMessage());
		}
	}

	public CompactUi.Button disableToggleButton() { return disableToggleBtn; }

	public void refresh() {
		RepoState repo = actions.repo();
		if (repo == null) return;
		FeatureDag dag = repo.featureDag();
		// Capabilities list: feature priority (highest first), then creation time (newest first).
		List<PlannedFeature> ordered = dag.displayOrder(repo);

		// Remove stale selections
		checkedFeatureIds.retainAll(dag.features().keySet());
		if (selectedFeatureId == null || !dag.features().containsKey(selectedFeatureId)) {
			selectedFeatureId = ordered.isEmpty() ? null : ordered.get(0).id();
		}

		int implemented = 0;
		for (PlannedFeature pf : ordered) {
			if (!repo.commitsForPlannedFeature(pf.id()).isEmpty()) {
				implemented++;
			}
		}
		headerLabel.text("PROJECT FEATURES DAG (" + ordered.size() + " features, "
				+ implemented + " with commits, " + checkedFeatureIds.size() + " selected)");
		featureList.setFeatures(ordered, repo);
		updateSelectedFeatureView();
		revalidate();
		repaint();
	}

	public void selectFeature(String featureId) {
		RepoState repo = actions.repo();
		if (repo != null && repo.featureDag().features().containsKey(featureId)) {
			selectedFeatureId = featureId;
			updateSelectedFeatureView();
			featureList.repaint();
		}
	}

	public PlannedFeature selectedFeature() {
		RepoState repo = actions.repo();
		if (repo == null || selectedFeatureId == null) return null;
		return repo.featureDag().find(selectedFeatureId).orElse(null);
	}

	public void toggleFeatureSelection(String featureId) {
		if (!checkedFeatureIds.add(featureId)) {
			checkedFeatureIds.remove(featureId);
		}
		refresh();
	}

	public Set<String> selectedSubsetIds() {
		return Set.copyOf(checkedFeatureIds);
	}

	public void selectAllFeatures() {
		RepoState repo = actions.repo();
		if (repo == null) return;
		checkedFeatureIds.clear();
		checkedFeatureIds.addAll(repo.featureDag().features().keySet());
		refresh();
	}

	public void clearSelection() {
		checkedFeatureIds.clear();
		refresh();
	}

	public GeneratedVersionReport generateSelectedVersion() {
		RepoState repo = actions.repo();
		if (repo == null) return null;
		if (checkedFeatureIds.isEmpty()) {
			versionStatusLabel.text("Select at least one feature checkbox [x] before generating a custom version.");
			return null;
		}
		DagEngine.SubsetVersionResult subset = DagEngine.materializeFeatureSubset(
				repo, checkedFeatureIds);
		InMemoryJavaCompiler.CompileResult compile = subset.files().isEmpty()
				? null
				: InMemoryJavaCompiler.compile(subset.files());
		lastReport = new GeneratedVersionReport(subset, compile);

		String closureIds = subset.resolvedFeatures().stream()
				.map(PlannedFeature::id)
				.collect(Collectors.joining(" -> "));
		StringBuilder sb = new StringBuilder();
		sb.append("REQUESTED: ").append(String.join(", ", subset.requestedFeatureIds())).append("\n");
		sb.append("TRANSITIVE CLOSURE (").append(subset.resolvedFeatures().size()).append("): ").append(closureIds).append("\n");
		sb.append("OVERLAPS: ").append(subset.overlaps().size())
				.append(" | PATCH CONFLICTS: ").append(subset.conflicts().size())
				.append(" | MATERIALIZED FILES: ").append(subset.files().size())
				.append(" | APPLIED STEPS: ").append(subset.appliedSteps().size()).append("\n");
		if (!subset.overlaps().isEmpty()) {
			for (PatchEngine.PatchOverlap ov : subset.overlaps()) {
				sb.append("  [OVERLAP] ").append(ov.detail()).append("\n");
			}
		}
		if (compile != null) {
			sb.append("IN-MEMORY COMPILE: ").append(compile.success() ? "PASS — " : "FAIL — ")
					.append(compile.firstErrorSummary());
		} else {
			sb.append("IN-MEMORY COMPILE: (No Java files materialized — selected features have no linked commits yet)");
		}

		versionReportArea.text(sb.toString());
		versionReportPanel.setVisible(true);
		String summary = "Custom version: " + subset.resolvedFeatures().size() + " features in closure, "
				+ subset.overlaps().size() + " overlaps, " + subset.files().size() + " files"
				+ (compile != null ? (compile.success() ? " [COMPILE PASS]" : " [COMPILE FAIL]") : " [PLANNED ONLY]");
		versionStatusLabel.text(summary);
		actions.onStatusMessage(summary);
		revalidate();
		repaint();
		return lastReport;
	}

	public GeneratedVersionReport lastGeneratedReport() {
		return lastReport;
	}

	public String detailText() {
		return detailArea.text();
	}

	public DagPanel.DiffPane leftDiffPane() {
		return leftPane;
	}

	public DagPanel.DiffPane rightDiffPane() {
		return rightPane;
	}

	public CompactUi.TreeView<ChangeRef> changedFilesTree() {
		return changedFilesTree;
	}

	/** Formats an epoch-millis creation time for display, or "unknown" when unset. */
	private static String createdText(long epochMs) {
		return epochMs > 0L ? COMMENT_TIME_FMT.format(Instant.ofEpochMilli(epochMs)) : "unknown";
	}

	/** Feature ids in the order currently displayed in the features list. */
	public List<String> displayedFeatureIds() {
		return featureList.items.stream().map(PlannedFeature::id).toList();
	}

	private void updateSelectedFeatureView() {
		RepoState repo = actions.repo();
		if (repo == null || selectedFeatureId == null) {
			detailTitleLabel.text("No planned features in this project yet");
			detailMetaLabel.text("Click '+ NEW FEATURE' to define this project's Feature DAG.");
			detailArea.text("Planned features capture what each capability does, why it exists (architectural reason), "
					+ "which other features it depends on, and all commits that implement it.");
			currentLinkedCommits = List.of();
			clearDiff("Select or add a feature to view its associated source changes.");
			return;
		}

		FeatureDag dag = repo.featureDag();
		PlannedFeature pf = dag.get(selectedFeatureId);
		List<PlannedFeature> dependents = dag.dependentsOf(pf.id());
		currentLinkedCommits = repo.commitsForPlannedFeature(pf.id());

		detailTitleLabel.text(pf.title() + "  [" + pf.type().label().toUpperCase() + "]");
		detailMetaLabel.text("ID: " + pf.id()
				+ "   |   STATUS: " + (currentLinkedCommits.isEmpty()
				? "PLANNED (0 commits)"
				: "IMPLEMENTED (" + currentLinkedCommits.size() + " commit" + (currentLinkedCommits.size() == 1 ? "" : "s") + ")")
				+ "   |   PRIORITY: " + pf.priority()
				+ "   |   CREATED: " + createdText(FeatureDag.effectiveCreatedAt(pf, repo))
				+ (isPlannedFeatureDisabled(pf.id()) ? "   |   [DISABLED]" : ""));
		if (disableToggleBtn != null) {
			disableToggleBtn.text(isPlannedFeatureDisabled(pf.id()) ? "ENABLE" : "DISABLE");
		}

		StringBuilder sb = new StringBuilder();
		sb.append("DESCRIPTION:\n").append(pf.description().isEmpty() ? "(none)" : pf.description()).append("\n\n");
		sb.append("REASON / ARCHITECTURAL RATIONALE:\n").append(pf.reason().isEmpty() ? "(none)" : pf.reason()).append("\n\n");
		sb.append("DEPENDS ON: ").append(pf.dependsOn().isEmpty() ? "(root — no dependencies)" : String.join(", ", pf.dependsOn())).append("\n");
		sb.append("REQUIRED BY: ").append(dependents.isEmpty()
				? "(leaf — no dependents)"
				: dependents.stream().map(PlannedFeature::id).collect(Collectors.joining(", ")));
		if (!currentLinkedCommits.isEmpty()) {
			sb.append("\nLINKED COMMITS:");
			for (RepoState.LinkedCommit lc : currentLinkedCommits) {
				sb.append("\n  - [").append(lc.nodeId().value()).append(" / ").append(lc.commit().id().value())
						.append("] ").append(lc.commit().message())
						.append(" (").append(lc.commit().patches().size()).append(" files)");
			}
		}
		sb.append("\n\nCOMMENTS (").append(pf.comments().size()).append("):");
		if (pf.comments().isEmpty()) {
			sb.append("\n  (No comments yet — post one below.)");
		} else {
			for (FeatureComment cm : pf.comments()) {
				String when = COMMENT_TIME_FMT.format(Instant.ofEpochMilli(cm.createdAtMs()));
				sb.append("\n  [").append(when).append("] ").append(cm.author()).append(": ").append(cm.text());
			}
		}
		detailArea.text(sb.toString());

		rebuildCommitTree(repo);
	}

	/**
	 * Rebuilds the associated-changes tree for the selected feature: one top-level node per linked commit,
	 * with that commit's changed files as leaves underneath. Commits start expanded; the first changed file
	 * of the first commit is selected so its diff shows immediately. When the same feature is refreshed
	 * (e.g. after posting a comment) the previous expansion and selection are kept.
	 */
	private void rebuildCommitTree(RepoState repo) {
		if (selectedFeatureId == null || currentLinkedCommits.isEmpty()) {
			treeFeatureId = null;
			commitChanges.clear();
			selectedCommitIndex = -1;
			clearDiff("Planned feature — no commits linked yet.\n"
					+ "Link commits to '" + (selectedFeatureId == null ? "" : selectedFeatureId)
					+ "' from the DELTA-DAG commit selector to inspect source changes here.");
			return;
		}

		boolean sameFeature = selectedFeatureId.equals(treeFeatureId);
		ChangeRef previous = sameFeature ? changedFilesTree.selectedValue() : null;
		Set<String> collapsed = new LinkedHashSet<>();
		if (sameFeature) {
			for (CompactUi.TreeNode<ChangeRef> root : changedFilesTree.roots()) {
				if (!root.expanded() && root.value != null) collapsed.add(commitKey(root.value.commitIndex()));
			}
		}

		commitChanges.clear();
		List<CompactUi.TreeNode<ChangeRef>> roots = new ArrayList<>();
		for (int i = 0; i < currentLinkedCommits.size(); i++) {
			RepoState.LinkedCommit lc = currentLinkedCommits.get(i);
			DagEngine.FeatureSourceChanges ch;
			try {
				ch = DagEngine.sourceChangesForCommit(repo, lc.commit().id());
			} catch (RuntimeException ex) {
				ch = new DagEngine.FeatureSourceChanges(java.util.Map.of(), java.util.Map.of(), List.of());
			}
			commitChanges.add(ch);
			List<String> files = ch.changedFiles();
			CompactUi.TreeNode<ChangeRef> commitNode = CompactUi.node(commitLabel(lc, files.size()), new ChangeRef(i, null));
			for (String f : files) {
				commitNode.add(CompactUi.node(fileStatus(ch, f) + "  " + f, new ChangeRef(i, f)));
			}
			if (files.isEmpty()) commitNode.branch(false);
			roots.add(commitNode);
		}
		treeFeatureId = selectedFeatureId;
		changedFilesTree.roots(roots);
		for (int i = 0; i < roots.size(); i++) {
			if (!collapsed.contains(commitKey(i))) changedFilesTree.expand(roots.get(i));
		}

		CompactUi.TreeNode<ChangeRef> target = previous == null ? null : findRef(roots, previous);
		if (target == null) target = firstFileLeaf(roots);
		if (target == null && !roots.isEmpty()) target = roots.get(0);
		if (target == null) {
			selectedCommitIndex = -1;
			selectedFile = null;
			clearDiff("Linked commits have no file deltas.");
			return;
		}
		// Make sure the restored leaf is visible even if its commit was collapsed.
		if (target.parent() != null && !target.parent().expanded()) changedFilesTree.expand(target.parent());
		changedFilesTree.select(target);
	}

	private String commitKey(int i) {
		if (i < 0 || i >= currentLinkedCommits.size()) return "#" + i;
		RepoState.LinkedCommit lc = currentLinkedCommits.get(i);
		return lc.nodeId().value() + "/" + lc.commit().id().value() + "/" + lc.commitIndex();
	}

	private static String commitLabel(RepoState.LinkedCommit lc, int fileCount) {
		String msg = lc.commit().message().replace('\n', ' ').trim();
		if (msg.length() > 48) msg = msg.substring(0, 47) + "…";
		String tag = lc.isBugFix() ? "BUG_FIX" : (lc.isSubfeature() ? "SUBFEATURE:" + lc.featureType().name() : lc.featureType().name());
		// Count comes before the branch/message so it stays visible when the tree column is narrow.
		String branch = lc.nodeName();
		if (branch.startsWith("feature/")) branch = branch.substring("feature/".length());
		return lc.nodeId().value() + "  [" + tag + "]  " + fileCount + (fileCount == 1 ? " file" : " files")
				+ "  " + branch + (msg.isEmpty() ? "" : "  — " + msg);
	}

	/** "+" added, "-" deleted, "~" modified, judged from that commit's own before/after snapshots. */
	private static String fileStatus(DagEngine.FeatureSourceChanges ch, String file) {
		boolean before = ch.beforeFiles().containsKey(file);
		boolean after = ch.afterFiles().containsKey(file);
		if (!before && after) return "+";
		if (before && !after) return "-";
		return "~";
	}

	private static CompactUi.TreeNode<ChangeRef> findRef(List<CompactUi.TreeNode<ChangeRef>> nodes, ChangeRef ref) {
		for (CompactUi.TreeNode<ChangeRef> n : nodes) {
			if (ref.equals(n.value)) return n;
			CompactUi.TreeNode<ChangeRef> c = findRef(n.children(), ref);
			if (c != null) return c;
		}
		return null;
	}

	private static CompactUi.TreeNode<ChangeRef> firstFileLeaf(List<CompactUi.TreeNode<ChangeRef>> roots) {
		for (CompactUi.TreeNode<ChangeRef> c : roots) {
			for (CompactUi.TreeNode<ChangeRef> leaf : c.children()) {
				if (leaf.value != null && !leaf.value.isCommit()) return leaf;
			}
		}
		return null;
	}

	/** File leaf: diff of that file in that commit. Commit node: commit summary. */
	private void onChangeTreeSelected(CompactUi.TreeNode<ChangeRef> node) {
		if (node == null || node.value == null) return;
		ChangeRef ref = node.value;
		if (ref.commitIndex() < 0 || ref.commitIndex() >= commitChanges.size()) return;
		selectedCommitIndex = ref.commitIndex();
		if (ref.isCommit()) {
			selectedFile = null;
			showCommitSummary(ref.commitIndex());
		} else {
			selectedFile = ref.file();
			currentChanges = commitChanges.get(ref.commitIndex());
			renderFileDiff();
		}
	}

	private void showCommitSummary(int idx) {
		RepoState.LinkedCommit lc = currentLinkedCommits.get(idx);
		DagEngine.FeatureSourceChanges ch = commitChanges.get(idx);
		List<String> lines = new ArrayList<>();
		String kindLabel = lc.isBugFix() ? "BUG_FIX " : (lc.isSubfeature() ? "SUBFEATURE[" + lc.featureType().name() + "] " : "FEATURE ");
		lines.add(kindLabel + lc.nodeId().value() + "  (" + lc.commit().id().value() + ")"
				+ (lc.isSubfeature() ? "  -> " + lc.parentFeatureId().value() : ""));
		lines.add("Branch:  " + lc.nodeName());
		lines.add("Author:  " + lc.commit().author() + "    "
				+ COMMENT_TIME_FMT.format(Instant.ofEpochMilli(lc.commit().createdAtMs())));
		lines.add("Message: " + lc.commit().message());
		lines.add("");
		lines.add("Changed files (" + ch.changedFiles().size() + "):");
		for (String f : ch.changedFiles()) {
			lines.add("  " + fileStatus(ch, f) + "  " + f);
		}
		lines.add("");
		lines.add("Click a file under this commit to open its side-by-side diff; click the [+]/[-] marker to collapse or expand.");
		List<SideBySideDiff.Row> rows = new ArrayList<>();
		for (String l : lines) rows.add(new SideBySideDiff.Row(0, l, 0, l, SideBySideDiff.Kind.EQUAL, -1));
		currentChanges = ch;
		leftHeader.text("COMMIT " + lc.nodeId().value() + " :: SUMMARY");
		rightHeader.text(lc.nodeName() + " :: " + ch.changedFiles().size() + " file" + (ch.changedFiles().size() == 1 ? "" : "s") + " changed");
		leftPane.rows(rows, "");
		rightPane.rows(rows, "");
		resetDiffNavigation(null);
	}

	/** Index of the linked commit currently shown (selected commit node or the commit owning the selected file), or -1. */
	public int selectedCommitIndex() {
		return selectedCommitIndex;
	}

	/** Changed file currently shown in the diff pane, or null when a commit summary is shown. */
	public String selectedChangedFile() {
		return selectedFile;
	}

	private void renderFileDiff() {
		if (selectedFile == null) {
			clearDiff("Select a changed file on the left to inspect its side-by-side diff.");
			return;
		}
		String before = currentChanges.beforeFiles().getOrDefault(selectedFile, "");
		String after = currentChanges.afterFiles().getOrDefault(selectedFile, "");
		SideBySideDiff.Result diff = SideBySideDiff.align(before, after);
		String commitId = selectedCommitIndex >= 0 && selectedCommitIndex < currentLinkedCommits.size()
				? currentLinkedCommits.get(selectedCommitIndex).nodeId().value() : "?";
		leftHeader.text("BEFORE " + commitId + " :: " + selectedFile);
		rightHeader.text("AFTER " + commitId + " :: " + selectedFile + " (" + diff.hunks().size() + " hunks)");
		leftPane.rows(diff.rows(), "");
		rightPane.rows(diff.rows(), "");
		resetDiffNavigation(selectedFeatureId + "|" + selectedCommitIndex + "|" + selectedFile);
	}

	// ---- Diff navigation -------------------------------------------------------------------------------------

	/**
	 * Start row index of each contiguous run of changed (non-{@link SideBySideDiff.Kind#EQUAL}) rows
	 * in an aligned side-by-side diff. Returns an empty list for {@code null}, empty or unchanged diffs.
	 */
	public static List<Integer> diffHunkStartRows(List<SideBySideDiff.Row> rows) {
		List<Integer> starts = new ArrayList<>();
		if (rows == null) return starts;
		boolean inHunk = false;
		for (int i = 0; i < rows.size(); i++) {
			boolean changed = rows.get(i).changed();
			if (changed && !inHunk) starts.add(i);
			inHunk = changed;
		}
		return starts;
	}

	/**
	 * Next hunk index after {@code current} among {@code count} hunks, wrapping from the last back to the first.
	 * From "no hunk selected" (-1) this is the first hunk; returns -1 when there are no hunks.
	 */
	public static int nextDiffHunkIndex(int current, int count) {
		if (count <= 0) return -1;
		if (current < 0) return 0;
		return (current + 1) % count;
	}

	/**
	 * Previous hunk index before {@code current} among {@code count} hunks, wrapping from the first back to the last.
	 * From "no hunk selected" (-1) this is the last hunk; returns -1 when there are no hunks.
	 */
	public static int prevDiffHunkIndex(int current, int count) {
		if (count <= 0) return -1;
		if (current < 0) return count - 1;
		return (current - 1 + count) % count;
	}

	/** Vertical scroll offset (px) that places {@code row} near the top of the viewport with a small context margin. */
	public static int diffNavScrollYForRow(int row) {
		return Math.max(0, row - DIFF_NAV_CONTEXT_ROWS) * DagPanel.DiffPane.ROW_H;
	}

	/**
	 * Recomputes the hunks of the currently displayed diff. When {@code key} identifies a different
	 * feature/commit/file than before (or is {@code null} for a cleared diff) the hunk position resets to
	 * "none selected" and both diff panes scroll back to the top; a refresh of the same diff keeps its position.
	 */
	private void resetDiffNavigation(String key) {
		diffHunkStarts = key == null ? List.of() : diffHunkStartRows(leftPane.rows());
		boolean sameDiff = key != null && key.equals(displayedDiffKey);
		displayedDiffKey = key;
		if (!sameDiff) {
			currentDiffHunk = -1;
			leftPane.currentHunk(-1);
			rightPane.currentHunk(-1);
			scrollDiffPanesTo(0);
		} else if (currentDiffHunk >= diffHunkStarts.size()) {
			currentDiffHunk = -1;
		}
		updateDiffNavControls();
	}

	/** Jump to the next diff hunk in the displayed file, wrapping from the last hunk back to the first. */
	public void nextDiff() {
		jumpToDiffHunk(nextDiffHunkIndex(currentDiffHunk, diffHunkStarts.size()));
	}

	/** Jump to the previous diff hunk in the displayed file, wrapping from the first hunk back to the last. */
	public void prevDiff() {
		jumpToDiffHunk(prevDiffHunkIndex(currentDiffHunk, diffHunkStarts.size()));
	}

	private void jumpToDiffHunk(int hunk) {
		if (hunk < 0 || hunk >= diffHunkStarts.size()) return;
		currentDiffHunk = hunk;
		leftPane.currentHunk(hunk);
		rightPane.currentHunk(hunk);
		scrollDiffPanesTo(diffNavScrollYForRow(diffHunkStarts.get(hunk)));
		updateDiffNavControls();
	}

	/** Scrolls the synchronized left/right diff panes to the same vertical offset. */
	private void scrollDiffPanesTo(int y) {
		diffNavScrollY = Math.max(0, y);
		for (CompactUi.ScrollView sp : diffScrolls) sp.setScrollY(diffNavScrollY);
	}

	private void updateDiffNavControls() {
		int n = diffHunkStarts.size();
		diffHunkLabel.text((currentDiffHunk < 0 ? 0 : currentDiffHunk + 1) + "/" + n);
		prevDiffBtn.setEnabled(n > 0);
		nextDiffBtn.setEnabled(n > 0);
		prevDiffBtn.repaint();
		nextDiffBtn.repaint();
	}

	/** Start rows of the diff hunks in the currently displayed side-by-side diff. */
	public List<Integer> diffHunkStarts() {
		return List.copyOf(diffHunkStarts);
	}

	/** Currently navigated diff hunk (0-based), or -1 before any jump / when there are no hunks. */
	public int currentDiffHunkIndex() {
		return currentDiffHunk;
	}

	/** Hunk-position indicator text shown beside the navigation buttons, e.g. {@code "1/3"} or {@code "0/0"}. */
	public String diffHunkIndicatorText() {
		return diffHunkLabel.text();
	}

	/** Vertical scroll offset (px) of the left diff pane. */
	public int diffScrollY() {
		return diffScrolls.isEmpty() ? 0 : diffScrolls.get(0).scrollY();
	}

	/** Vertical scroll offset (px) of the right diff pane. */
	public int rightDiffScrollY() {
		return diffScrolls.size() < 2 ? 0 : diffScrolls.get(1).scrollY();
	}

	/** Vertical scroll offset (px) last requested by diff navigation (independent of viewport layout). */
	public int diffNavScrollY() {
		return diffNavScrollY;
	}

	public CompactUi.Button prevDiffButton() { return prevDiffBtn; }
	public CompactUi.Button nextDiffButton() { return nextDiffBtn; }
	public CompactUi.Label diffHunkIndicator() { return diffHunkLabel; }
	public CompactUi.Label associatedChangesHeader() { return changesHdr; }
	/** Container holding the PREV / NEXT buttons and the hunk indicator. */
	public JPanel diffNavBar() { return diffNavBar; }

	private void clearDiff(String msg) {
		currentChanges = new DagEngine.FeatureSourceChanges(java.util.Map.of(), java.util.Map.of(), List.of());
		selectedFile = null;
		changedFilesTree.roots(List.of());
		leftHeader.text("BEFORE");
		rightHeader.text("AFTER");
		leftPane.rows(List.of(), msg);
		rightPane.rows(List.of(), msg);
		resetDiffNavigation(null);
	}

	private static Color badgeColor(FeatureType type) {
		return switch (type) {
			case FOUNDATION -> new Color(0xE6C36A);
			case ENGINE -> new Color(0x5CCFE6);
			case UI -> new Color(0x38D996);
			case FEATURE -> new Color(0x7FA8FF);
			case TOOLING -> new Color(0xC792EA);
			case REFACTOR -> new Color(0xFF8F6B);
			case BUG_FIX -> CompactUi.LED;
		};
	}

	private final class FeatureListCanvas extends JPanel {
		private List<PlannedFeature> items = List.of();
		private RepoState repo;

		FeatureListCanvas() {
			setBackground(CompactUi.LCD_BG);
			addMouseListener(new MouseAdapter() {
				@Override
				public void mousePressed(MouseEvent e) {
					int row = e.getY() / ROW_H;
					if (row < 0 || row >= items.size()) return;
					PlannedFeature pf = items.get(row);
					if (e.getX() >= 6 && e.getX() <= 26) {
						toggleFeatureSelection(pf.id());
					} else {
						selectFeature(pf.id());
					}
				}
			});
		}

		void setFeatures(List<PlannedFeature> list, RepoState repo) {
			this.items = list;
			this.repo = repo;
			setPreferredSize(new Dimension(280, Math.max(200, list.size() * ROW_H + 8)));
			revalidate();
			repaint();
		}

		@Override
		protected void paintComponent(Graphics g0) {
			super.paintComponent(g0);
			Graphics2D g = (Graphics2D) g0;
			g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
			int w = getWidth();

			if (items.isEmpty()) {
				g.setColor(CompactUi.TEXT_DIM);
				g.setFont(CompactUi.font(10, false));
				g.drawString("No planned features yet.", 12, 24);
				return;
			}

			for (int i = 0; i < items.size(); i++) {
				PlannedFeature pf = items.get(i);
				int y = i * ROW_H;
				boolean sel = pf.id().equals(selectedFeatureId);
				boolean checked = checkedFeatureIds.contains(pf.id());

				g.setColor(sel ? new Color(0x1E2F26) : (i % 2 == 0 ? CompactUi.LCD_BG : new Color(0x0F1511)));
				g.fillRect(0, y, w, ROW_H);
				if (sel) {
					g.setColor(CompactUi.ACCENT);
					g.fillRect(0, y, 3, ROW_H);
				}

				// Checkbox for subset version generation
				int bx = 8, by = y + 13;
				g.setColor(checked ? CompactUi.ACCENT : CompactUi.EDGE_HI);
				g.drawRect(bx, by, 13, 13);
				if (checked) {
					g.setColor(new Color(0x173B2A));
					g.fillRect(bx + 1, by + 1, 12, 12);
					g.setColor(CompactUi.ACCENT);
					g.setFont(CompactUi.font(10, true));
					g.drawString("x", bx + 3, by + 11);
				}

				// Type badge
				Color bc = badgeColor(pf.type());
				String badge = pf.type().name();
				Font bf = CompactUi.font(8, true);
				g.setFont(bf);
				FontMetrics bfm = g.getFontMetrics();
				int bw = bfm.stringWidth(badge) + 8;
				g.setColor(new Color(bc.getRed(), bc.getGreen(), bc.getBlue(), 45));
				g.fillRect(28, y + 5, bw, 13);
				g.setColor(bc);
				g.drawRect(28, y + 5, bw, 13);
				g.drawString(badge, 32, y + 15);

				// Feature title
				g.setFont(CompactUi.font(10, true));
				g.setColor(sel ? CompactUi.TITLE_TEXT : CompactUi.TEXT);
				g.drawString(pf.title(), 34 + bw, y + 16);

				// Second line: commit count + deps
				int commits = repo == null ? 0 : repo.commitsForPlannedFeature(pf.id()).size();
				g.setFont(CompactUi.font(9, false));
				g.setColor(commits > 0 ? CompactUi.ACCENT : CompactUi.TEXT_DIM);
				String status = commits > 0 ? (commits + (commits == 1 ? " commit" : " commits")) : "planned";
				String prText = pf.priority() != 0 ? "  [P" + pf.priority() + "]" : "";
				long createdAt = repo == null ? pf.createdAtEpochMs() : FeatureDag.effectiveCreatedAt(pf, repo);
				String createdText = createdAt > 0L ? "  " + createdText(createdAt) : "";
				String cmText = pf.comments().isEmpty() ? "" : "  [" + pf.comments().size() + "c]";
				String depText = pf.dependsOn().isEmpty() ? "" : "  <- " + String.join(", ", pf.dependsOn());
				String disText = isPlannedFeatureDisabled(pf.id()) ? "  [DISABLED]" : "";
				if (!disText.isEmpty()) {
					g.setColor(new Color(0xFF9B6B));
				}
				g.drawString(pf.id() + "  [" + status + "]" + prText + createdText + cmText + depText + disText, 28, y + 34);

				g.setColor(CompactUi.EDGE_LO);
				g.drawLine(0, y + ROW_H - 1, w, y + ROW_H - 1);
			}
		}
	}
}
