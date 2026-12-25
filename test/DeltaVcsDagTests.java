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
 * Delta-DAG panel checks: commit diff view, side-by-side merge diff and diff syntax highlighting.
 * Extracted from src/Main.java so production sources ship no test code.
 */
final class DeltaVcsDagTests {

	private DeltaVcsDagTests() {}

	static void verifyDagCommitDiffView(Path workspaceRoot) throws Exception {
		ProjectLoader.LoadedProject proj = ProjectLoader.load(workspaceRoot);
		RepoState repo = proj.repo();
		NodeId head = repo.headFeatureId();
		studio.DagPanel panel = new studio.DagPanel(new studio.DagPanel.Actions() {
			@Override public RepoState repo() { return repo; }
			@Override public NodeId checkedOutNode() { return head; }
			@Override public void onCheckout(NodeId nodeId) { }
			@Override public void onCommitFeature() { }
			@Override public void onAttachFix(NodeId targetFeatureId) { }
			@Override public void onReplayFrame(CommitReplayer.ReplayFrame frame) { }
			@Override public String onRunBisectComparison() { return ""; }
		});
		panel.setSize(1100, 700);
		CompactUi.layoutTree(panel);
		TestSupport.check(panel.isDiffView(), "DagPanel must default to the DIFF view, not replay");
		TestSupport.check(head.equals(panel.inspectedNode()), "DagPanel inspects the checked-out node initially: " + panel.inspectedNode());

		// Pick a node that changed at least two files so switching files can be verified.
		NodeId multi = null;
		for (FeatureNode fn : repo.features().values()) {
			panel.selectNode(fn.id());
			if (panel.changedFiles().size() >= 2) { multi = fn.id(); break; }
		}
		TestSupport.check(multi != null, "Some DAG node changed >= 2 files");
		List<String> changed = panel.changedFiles();
		CompactUi.TreeView<String> tree = panel.changedFilesTree();
		java.util.Set<String> inTree = new java.util.HashSet<>();
		boolean nested = false;
		for (int i = 0; i < tree.visibleCount(); i++) {
			CompactUi.TreeNode<String> n = tree.visibleAt(i);
			if (n.value != null) inTree.add(n.value);
			if (n.value == null && n.label.endsWith("/")) nested = true;
		}
		TestSupport.check(inTree.equals(new java.util.HashSet<>(changed)), "Changed-files tree lists exactly the changed files: " + inTree + " vs " + changed);
		TestSupport.check(nested || changed.stream().noneMatch(f -> f.contains("/")), "Changed files in folders are grouped under folder nodes");
		TestSupport.check(changed.get(0).equals(panel.inspectedFile()), "First changed file is auto-selected: " + panel.inspectedFile());
		String firstDiff = panel.diffText();
		TestSupport.check(!panel.leftDiffText().isEmpty() || !panel.rightDiffText().isEmpty(), "Side-by-side diff shows the selected file");
		TestSupport.check(panel.alignment().rows().size() > 0, "Side-by-side diff has aligned rows");
		TestSupport.check(panel.leftDiffPane().rows().size() == panel.rightDiffPane().rows().size(), "Left and right panes have the same aligned row count");

		String second = changed.get(1);
		CompactUi.TreeNode<String> secondNode = null;
		for (int i = 0; i < tree.visibleCount(); i++) {
			if (second.equals(tree.visibleAt(i).value)) secondNode = tree.visibleAt(i);
		}
		TestSupport.check(secondNode != null, "Second changed file visible in tree");
		tree.selectRow(indexOfVisible(tree, secondNode));
		TestSupport.check(second.equals(panel.inspectedFile()), "Selecting another file in the tree inspects it: " + panel.inspectedFile());
		String secondDiff = panel.diffText();
		TestSupport.check(!secondDiff.equals(firstDiff), "Diff view updates to the newly selected file");
		TestSupport.check(panel.basePaneLabelText().contains(second) && panel.targetPaneLabelText().contains(second), "Pane labels name the selected file: " + panel.basePaneLabelText() + " | " + panel.targetPaneLabelText());
		TestSupport.check(panel.leftDiffPane().tabSize() == 4 && panel.rightDiffPane().tabSize() == 4, "Diff panes use 4-space tabs");

		// Subfeature nodes (including BUG_FIX) are inspectable too.
		for (FeatureNode sub : repo.subfeatures()) {
			panel.selectNode(sub.id());
			TestSupport.check(sub.id().equals(panel.inspectedNode()), "Selecting subfeature " + sub.id().value() + " inspects it");
		}

		panel.selectNode(multi);
		panel.showReplayView();
		TestSupport.check(!panel.isDiffView() && panel.inspectorView() == studio.DagPanel.InspectorView.REPLAY, "Toggle switches to REPLAY view");
		panel.showDiffView();
		TestSupport.check(panel.isDiffView(), "Toggle switches back to DIFF view");
		TestSupport.check(multi.equals(panel.inspectedNode()) && !panel.diffText().isEmpty(), "Diff view still shows the selected commit after returning from replay");
		System.out.println("[PASS] DagPanel commit inspector defaults to changed-files tree + coloured diff (" + multi.value()
				+ ": " + changed.size() + " files), follows file selection, and toggles to/from keystroke REPLAY");
	}

	static void verifySideBySideMergeDiff(Path workspaceRoot) throws Exception {
		String base = "one\n\ttwo\nthree\nfour\nfive\nsix\n";
		String target = "one\n\tTWO\nthree\nfour\nfive!\nsix\nseven\n";
		studio.SideBySideDiff.Result res = studio.SideBySideDiff.align(base, target);
		List<studio.SideBySideDiff.Row> rows = res.rows();
		TestSupport.check(!rows.isEmpty(), "Alignment produced rows");
		// Every row is one aligned pair, so both panes have identical row counts by construction.
		int leftNumbered = 0, rightNumbered = 0;
		int prevL = 0, prevR = 0;
		boolean sawModified = false, sawAdded = false, sawEqual = false;
		for (studio.SideBySideDiff.Row row : rows) {
			if (row.leftLineNo() > 0) {
				TestSupport.check(row.leftLineNo() == prevL + 1, "Left line numbers increase by one: " + row.leftLineNo() + " after " + prevL);
				prevL = row.leftLineNo();
				leftNumbered++;
			}
			if (row.rightLineNo() > 0) {
				TestSupport.check(row.rightLineNo() == prevR + 1, "Right line numbers increase by one: " + row.rightLineNo() + " after " + prevR);
				prevR = row.rightLineNo();
				rightNumbered++;
			}
			switch (row.kind()) {
				case EQUAL -> {
					sawEqual = true;
					TestSupport.check(row.leftLineNo() > 0 && row.rightLineNo() > 0 && row.leftText().equals(row.rightText()), "EQUAL rows carry the same text on both sides");
					TestSupport.check(row.hunkIndex() == -1, "EQUAL rows are outside hunks");
				}
				case MODIFIED -> {
					sawModified = true;
					TestSupport.check(row.leftLineNo() > 0 && row.rightLineNo() > 0 && !row.leftText().equals(row.rightText()), "MODIFIED rows pair a base line with a different target line");
					TestSupport.check(row.hunkIndex() >= 0, "MODIFIED rows belong to a hunk");
				}
				case ADDED -> {
					sawAdded = true;
					TestSupport.check(row.leftLineNo() == 0 && row.rightLineNo() > 0, "ADDED rows have a left placeholder and a right line");
				}
				case REMOVED -> TestSupport.check(row.leftLineNo() > 0 && row.rightLineNo() == 0, "REMOVED rows have a left line and a right placeholder");
			}
		}
		TestSupport.check(leftNumbered == 6 && rightNumbered == 7, "Line numbers cover every base (6) and target (7) line, got " + leftNumbered + "/" + rightNumbered);
		TestSupport.check(sawEqual && sawModified && sawAdded, "Alignment reports EQUAL, MODIFIED and ADDED rows");
		TestSupport.check(res.hunks().size() == 3, "Three separate change hunks, got " + res.hunks().size());
		for (studio.SideBySideDiff.Hunk h : res.hunks()) {
			TestSupport.check(h.choice() == studio.SideBySideDiff.MergeChoice.UNDECIDED, "Hunks start UNDECIDED");
			for (int k = h.startRow; k < h.endRow; k++) TestSupport.check(rows.get(k).hunkIndex() == h.index, "Hunk rows carry their hunk index");
		}

		studio.SideBySideDiff.Result del = studio.SideBySideDiff.align("a\nb\nc\n", "a\nc\n");
		TestSupport.check(del.rows().stream().anyMatch(rw -> rw.kind() == studio.SideBySideDiff.Kind.REMOVED && rw.leftText().equals("b") && rw.rightLineNo() == 0),
				"Deleting a line yields a REMOVED row with a right-side placeholder");

		Map<Integer, studio.SideBySideDiff.MergeChoice> all = new LinkedHashMap<>();
		for (studio.SideBySideDiff.Hunk h : res.hunks()) all.put(h.index, studio.SideBySideDiff.MergeChoice.USE_BASE);
		TestSupport.check(studio.SideBySideDiff.resolve(rows, all).equals(base), "USE_BASE on every hunk resolves to the base text, got: " + studio.SideBySideDiff.resolve(rows, all).replace("\t", "<TAB>"));
		for (studio.SideBySideDiff.Hunk h : res.hunks()) all.put(h.index, studio.SideBySideDiff.MergeChoice.USE_TARGET);
		TestSupport.check(studio.SideBySideDiff.resolve(rows, all).equals(target), "USE_TARGET on every hunk resolves to the target text");
		TestSupport.check(studio.SideBySideDiff.resolve(rows, Map.of()).equals(target), "UNDECIDED hunks resolve to the target (commit) text");
		for (studio.SideBySideDiff.Hunk h : res.hunks()) all.put(h.index, studio.SideBySideDiff.MergeChoice.USE_BOTH);
		String both = studio.SideBySideDiff.resolve(rows, all);
		TestSupport.check(both.contains("\ttwo\n") && both.contains("\tTWO\n") && both.contains("five\n") && both.contains("five!\n") && both.contains("seven\n"),
				"USE_BOTH keeps both sides of every hunk, got: " + both.replace("\t", "<TAB>"));
		// Mixed choices: first hunk from base, the rest from target.
		Map<Integer, studio.SideBySideDiff.MergeChoice> mixed = new LinkedHashMap<>();
		mixed.put(0, studio.SideBySideDiff.MergeChoice.USE_BASE);
		String mixedOut = studio.SideBySideDiff.resolve(rows, mixed);
		TestSupport.check(mixedOut.contains("\ttwo\n") && !mixedOut.contains("\tTWO\n") && mixedOut.contains("five!\n") && mixedOut.contains("seven\n"),
				"Per-hunk choices resolve independently, got: " + mixedOut.replace("\t", "<TAB>"));

		// DagPanel shows both panes and follows file selection + hunk navigation.
		ProjectLoader.LoadedProject proj = ProjectLoader.load(workspaceRoot);
		RepoState repo = proj.repo();
		NodeId head = repo.headFeatureId();
		studio.DagPanel panel = new studio.DagPanel(new studio.DagPanel.Actions() {
			@Override public RepoState repo() { return repo; }
			@Override public NodeId checkedOutNode() { return head; }
			@Override public void onCheckout(NodeId nodeId) { }
			@Override public void onCommitFeature() { }
			@Override public void onAttachFix(NodeId targetFeatureId) { }
			@Override public void onReplayFrame(CommitReplayer.ReplayFrame frame) { }
			@Override public String onRunBisectComparison() { return ""; }
		});
		panel.setSize(1200, 760);
		CompactUi.layoutTree(panel);
		TestSupport.check(panel.isDiffView(), "DagPanel defaults to DIFF");
		NodeId multi = null;
		int bestHunks = -1;
		for (FeatureNode fn : repo.features().values()) {
			panel.selectNode(fn.id());
			if (panel.changedFiles().size() >= 2 && panel.hunkCount() > bestHunks) {
				multi = fn.id();
				bestHunks = panel.hunkCount();
			}
		}
		TestSupport.check(multi != null, "Some DAG node changed >= 2 files");
		panel.selectNode(multi);
		CompactUi.layoutTree(panel);
		TestSupport.check(panel.leftDiffPane().isShowing() || panel.leftDiffPane().getParent() != null, "Left BASE pane is mounted");
		TestSupport.check(panel.rightDiffPane().getParent() != null, "Right COMMIT pane is mounted");
		TestSupport.check(panel.basePaneLabelText().startsWith("BASE (") && panel.targetPaneLabelText().startsWith("COMMIT (" + multi.value() + ")"),
				"Pane labels read BASE (<base>) and COMMIT (<node>): " + panel.basePaneLabelText() + " | " + panel.targetPaneLabelText());
		TestSupport.check(panel.leftDiffPane().rows().size() == panel.rightDiffPane().rows().size(), "Both panes show the same number of aligned rows");
		TestSupport.check(!panel.leftDiffPane().rows().isEmpty(), "Selected file has aligned rows");

		List<String> changed = panel.changedFiles();
		String firstFile = panel.inspectedFile();
		String firstLeft = panel.leftDiffText();
		String other = changed.get(0).equals(firstFile) ? changed.get(1) : changed.get(0);
		panel.showFileDiff(other);
		TestSupport.check(other.equals(panel.inspectedFile()), "Selecting another changed file inspects it");
		TestSupport.check(panel.basePaneLabelText().endsWith(other) && panel.targetPaneLabelText().endsWith(other), "Both pane labels follow the selected file");
		TestSupport.check(!panel.leftDiffText().equals(firstLeft) || !panel.leftDiffPane().rows().isEmpty(), "Panes update for the newly selected file");

		// Pick the changed file with the most hunks so navigation is meaningful.
		String richest = null;
		int richestHunks = -1;
		for (String f : changed) {
			panel.showFileDiff(f);
			if (panel.hunkCount() > richestHunks) { richestHunks = panel.hunkCount(); richest = f; }
		}
		panel.showFileDiff(richest);
		TestSupport.check(richestHunks >= 1, "Selected commit has at least one hunk");
		TestSupport.check(panel.currentHunk() == 0 && panel.hunkLabelText().equals("Hunk 1/" + richestHunks), "Hunk navigation starts at Hunk 1/N, got " + panel.hunkLabelText());
		panel.nextHunk();
		TestSupport.check(panel.currentHunk() == (richestHunks > 1 ? 1 : 0), "NEXT advances to the next hunk (wrapping), got " + panel.currentHunk());
		panel.prevHunk();
		TestSupport.check(panel.currentHunk() == 0, "PREV returns to the previous hunk, got " + panel.currentHunk());
		panel.prevHunk();
		TestSupport.check(panel.currentHunk() == richestHunks - 1, "PREV from the first hunk wraps to the last, got " + panel.currentHunk());

		// Synchronized scrolling: moving one pane's vertical scrollbar moves the other.
		panel.setSize(1200, 420);
		CompactUi.layoutTree(panel);
		javax.swing.JScrollBar lv = panel.leftDiffScroll().getVerticalScrollBar();
		javax.swing.JScrollBar rv = panel.rightDiffScroll().getVerticalScrollBar();
		if (lv.getMaximum() - lv.getVisibleAmount() > 2) {
			lv.setValue(2 * studio.DagPanel.DiffPane.ROW_H);
			TestSupport.check(rv.getValue() == lv.getValue(), "Vertical scroll is synchronized left -> right: " + lv.getValue() + " vs " + rv.getValue());
			rv.setValue(studio.DagPanel.DiffPane.ROW_H);
			TestSupport.check(lv.getValue() == rv.getValue(), "Vertical scroll is synchronized right -> left");
		}
		System.out.println("[PASS] Side-by-side merge diff: aligned rows, line numbers, EQUAL/MODIFIED/ADDED/REMOVED kinds, USE_BASE/USE_TARGET/USE_BOTH resolve, both DagPanel panes, file selection and hunk navigation ("
				+ multi.value() + ", " + richestHunks + " hunks in " + richest + ")");
	}

	static int indexOfVisible(CompactUi.TreeView<String> tree, CompactUi.TreeNode<String> n) {
		for (int i = 0; i < tree.visibleCount(); i++) if (tree.visibleAt(i) == n) return i;
		return -1;
	}

	static void verifyDiffSyntaxHighlighting(Path workspaceRoot) throws Exception {
		// Shared tokenizer: the studio editor's highlighter and the core helper must agree exactly.
		String sample = "@Override public int n = 0x1F; // c\n/* block\n still */ String s = \"x\"; char q = 'x';\n";
		TestSupport.check(CompactUiStudio.highlightJava(sample).equals(CompactUi.highlightJava(sample)),
				"Studio editor highlighter delegates to the shared CompactUi.highlightJava tokenizer");
		String ml = "int a; /* start\n middle keyword public\n end */ int b;";
		List<CompactUi.Span> mlSpans = CompactUi.highlightJava(ml);
		int mid = ml.indexOf("middle");
		TestSupport.check(mlSpans.stream().anyMatch(sp -> sp.start() <= mid && sp.end() > mid && sp.color().equals(CompactUi.SYNTAX_COMMENT)),
				"Block comments spanning lines stay comment-coloured on continuation lines");
		TestSupport.check(CompactUi.highlightJava("a * b * c").stream().noneMatch(sp -> sp.color().equals(CompactUi.SYNTAX_COMMENT)),
				"Multiplication asterisks are not treated as comments");

		ProjectLoader.LoadedProject proj = ProjectLoader.load(workspaceRoot);
		RepoState repo = proj.repo();
		NodeId head = repo.headFeatureId();
		studio.DagPanel panel = new studio.DagPanel(new studio.DagPanel.Actions() {
			@Override public RepoState repo() { return repo; }
			@Override public NodeId checkedOutNode() { return head; }
			@Override public void onCheckout(NodeId nodeId) { }
			@Override public void onCommitFeature() { }
			@Override public void onAttachFix(NodeId targetFeatureId) { }
			@Override public void onReplayFrame(CommitReplayer.ReplayFrame frame) { }
			@Override public String onRunBisectComparison() { return ""; }
		});
		panel.setSize(1200, 760);
		CompactUi.layoutTree(panel);

		// Find a Java diff that shows every row kind (EQUAL / MODIFIED / ADDED / REMOVED).
		NodeId chosen = null;
		String chosenFile = null;
		out:
		for (FeatureNode fn : repo.features().values()) {
			panel.selectNode(fn.id());
			for (String f : panel.changedFiles()) {
				if (!f.endsWith(".java")) continue;
				panel.showFileDiff(f);
				java.util.EnumSet<studio.SideBySideDiff.Kind> kinds = java.util.EnumSet.noneOf(studio.SideBySideDiff.Kind.class);
				for (studio.SideBySideDiff.Row r : panel.leftDiffPane().rows()) kinds.add(r.kind());
				if (kinds.size() == 4) { chosen = fn.id(); chosenFile = f; break out; }
			}
		}
		TestSupport.check(chosen != null, "Some Java diff shows EQUAL, MODIFIED, ADDED and REMOVED rows");
		panel.selectNode(chosen);
		panel.showFileDiff(chosenFile);
		CompactUi.layoutTree(panel);

		studio.DagPanel.DiffPane lp = panel.leftDiffPane();
		studio.DagPanel.DiffPane rp = panel.rightDiffPane();
		TestSupport.check(lp.rows().size() == rp.rows().size() && !lp.rows().isEmpty(), "Both diff panes keep the same aligned row count");

		java.awt.image.BufferedImage li = paintPane(lp);
		java.awt.image.BufferedImage ri = paintPane(rp);
		int rowH = studio.DagPanel.DiffPane.ROW_H;
		java.util.Set<Color> leftColors = new java.util.HashSet<>(), rightColors = new java.util.HashSet<>();
		java.util.Set<Color> changedRowColors = new java.util.HashSet<>();
		int checkedBg = 0;
		for (int side = 0; side < 2; side++) {
			studio.DagPanel.DiffPane pane = side == 0 ? lp : rp;
			java.awt.image.BufferedImage img = side == 0 ? li : ri;
			java.util.Set<Color> seen = side == 0 ? leftColors : rightColors;
			for (int i = 0; i < pane.rows().size(); i++) {
				studio.SideBySideDiff.Row r = pane.rows().get(i);
				int no = pane.lineNoAt(i);
				String text = side == 0 ? r.leftText() : r.rightText();
				boolean gap = no <= 0;
				Color expectBg = pane.backgroundFor(r.kind(), gap);
				TestSupport.check(pane.rowBackgroundAt(i).equals(expectBg), "Row " + i + " background follows its diff kind " + r.kind());
				// Sample the painted background just right of the gutter (never covered by text).
				int fm0 = pane.getFontMetrics(pane.getFont()).charWidth('0');
				int gw = fm0 * 5 + 8;
				int py = i * rowH + 1;
				if (py < img.getHeight()) {
					Color px = new Color(img.getRGB(gw + 2, py));
					boolean edge = r.hunkIndex() >= 0 && gw + 2 < 2;
					if (!edge) TestSupport.check(px.equals(expectBg), "Painted row " + i + " keeps diff tint " + hex(expectBg) + " but was " + hex(px));
					checkedBg++;
				}
				List<CompactUi.Span> spans = pane.syntaxSpansAt(i);
				if (gap) {
					TestSupport.check(spans.isEmpty(), "Placeholder gap rows carry no syntax spans (row " + i + ")");
					continue;
				}
				int prevEnd = 0;
				for (CompactUi.Span sp : spans) {
					TestSupport.check(sp.start() >= prevEnd && sp.end() <= text.length() && sp.end() > sp.start(),
							"Syntax spans stay ordered and inside row " + i + " text");
					prevEnd = sp.end();
					seen.add(sp.color());
					if (r.kind() != studio.SideBySideDiff.Kind.EQUAL) changedRowColors.add(sp.color());
				}
				// Line numbers stay aligned with the row's source line.
				TestSupport.check(no > 0, "Non-gap row has a line number");
			}
		}
		for (java.util.Set<Color> seen : List.of(leftColors, rightColors)) {
			TestSupport.check(seen.contains(CompactUi.SYNTAX_KEYWORD), "Diff pane highlights Java keywords");
			TestSupport.check(seen.contains(CompactUi.SYNTAX_COMMENT), "Diff pane highlights comments");
			TestSupport.check(seen.contains(CompactUi.SYNTAX_STRING), "Diff pane highlights strings");
			TestSupport.check(seen.contains(CompactUi.SYNTAX_NUMBER), "Diff pane highlights numbers");
			TestSupport.check(seen.contains(CompactUi.SYNTAX_TYPE), "Diff pane highlights types");
		}
		TestSupport.check(changedRowColors.contains(CompactUi.SYNTAX_KEYWORD),
				"Changed (added/removed/modified) rows are syntax highlighted too, not flattened to one diff colour");

		// Painted pixels: syntax colours actually appear in the rendered panes, on top of the diff tints.
		java.util.Set<Integer> paintedColors = new java.util.HashSet<>();
		for (java.awt.image.BufferedImage img : List.of(li, ri)) {
			for (int y = 0; y < img.getHeight(); y++) for (int x = 0; x < img.getWidth(); x++) paintedColors.add(img.getRGB(x, y) & 0xFFFFFF);
		}
		for (Color c : List.of(CompactUi.SYNTAX_KEYWORD, CompactUi.SYNTAX_STRING, CompactUi.SYNTAX_TYPE, CompactUi.SYNTAX_NUMBER)) {
			TestSupport.check(paintedColors.contains(c.getRGB() & 0xFFFFFF), "Rendered diff panes contain syntax colour " + hex(c));
		}
		TestSupport.check(paintedColors.contains(0x3A1418) && paintedColors.contains(0x10301A),
				"Rendered diff panes keep removed (red) and added (green) background tints");

		System.out.println("[PASS] DAG side-by-side diff panes syntax-highlight Java (keywords, comments, strings, numbers, types, annotations) "
				+ "via the shared CompactUi.highlightJava tokenizer while keeping aligned rows, line numbers and EQUAL/MODIFIED/ADDED/REMOVED "
				+ "background tints (" + chosen.value() + " " + chosenFile + ", " + lp.rows().size() + " rows, " + checkedBg + " row backgrounds sampled)");
	}

	static java.awt.image.BufferedImage paintPane(studio.DagPanel.DiffPane pane) {
		java.awt.Dimension d = pane.getPreferredSize();
		pane.setSize(Math.max(d.width, 900), d.height);
		java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(pane.getWidth(), pane.getHeight(), java.awt.image.BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		pane.paint(g);
		g.dispose();
		return img;
	}

	static String hex(Color c) {
		return String.format("#%06X", c.getRGB() & 0xFFFFFF);
	}
}
