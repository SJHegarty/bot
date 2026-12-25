import deltavcs.dag.PatchEngine;
import deltavcs.model.DeltaCommit;
import deltavcs.model.FeatureDag;
import deltavcs.model.FeatureNode;
import deltavcs.model.LinePatch;
import deltavcs.model.NodeId;
import deltavcs.model.RepoState;
import deltavcs.store.RepoStore;
import studio.CompactUiStudio;
import studio.FeaturesPanel;
import studio.SideBySideDiff;

import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.Point;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
* Diff navigation bar in {@link FeaturesPanel}: PREV / NEXT diff-hunk buttons and a hunk-position indicator
* to the left of the "ASSOCIATED SOURCE CHANGES" header, hunk detection, wrap-around stepping,
* reset on file/feature switches, and synchronized scrolling of both diff panes to the target hunk.
*/
final class DiffNavigationTests {

	private DiffNavigationTests() {}

	private static final long T0 = 1_798_000_000_000L;
	private static final int ROW_H = 15;

	static void verifyDiffNavigation(Path workspaceRoot) throws Exception {
		// 1. Hunk detection across contiguous changed blocks.
		TestSupport.check(FeaturesPanel.diffHunkStartRows(null).isEmpty(), "null rows -> no hunks");
		TestSupport.check(FeaturesPanel.diffHunkStartRows(List.of()).isEmpty(), "empty rows -> no hunks");
		TestSupport.check(FeaturesPanel.diffHunkStartRows(rows("EEEEE")).isEmpty(), "unchanged file -> no hunks");
		TestSupport.check(FeaturesPanel.diffHunkStartRows(rows("EAAMERRAE")).equals(List.of(1, 5)),
				"runs of added/modified/removed rows form hunks: " + FeaturesPanel.diffHunkStartRows(rows("EAAMERRAE")));
		TestSupport.check(FeaturesPanel.diffHunkStartRows(rows("MME")).equals(List.of(0)), "hunk at first row");
		TestSupport.check(FeaturesPanel.diffHunkStartRows(rows("EERR")).equals(List.of(2)), "hunk running to last row");

		String base = numbered(60);
		String changed = base
				.replace("line 3\n", "line 3 modified\n")          // modified
				.replace("line 20\n", "line 20\ninserted a\ninserted b\n") // added
				.replace("line 40\n", "")                          // removed
				.replace("line 55\n", "line 55 changed\n");        // modified
		SideBySideDiff.Result aligned = SideBySideDiff.align(base, changed);
		List<Integer> starts = FeaturesPanel.diffHunkStartRows(aligned.rows());
		TestSupport.check(starts.size() == 4, "four separated edits -> four hunks, got " + starts);
		TestSupport.check(starts.equals(aligned.hunks().stream().map(h -> h.startRow).toList()),
				"computed hunk starts match SideBySideDiff hunks: " + starts);
		for (int s : starts) {
			TestSupport.check(aligned.rows().get(s).changed() && (s == 0 || !aligned.rows().get(s - 1).changed()),
					"hunk start " + s + " begins a run of changed rows");
		}
		TestSupport.check(FeaturesPanel.diffHunkStartRows(SideBySideDiff.align(base, base).rows()).isEmpty(),
				"identical texts -> zero hunks");
		TestSupport.check(FeaturesPanel.diffHunkStartRows(SideBySideDiff.align("", changed).rows()).equals(List.of(0)),
				"added file -> single hunk from row 0");
		TestSupport.check(FeaturesPanel.diffHunkStartRows(SideBySideDiff.align(changed, "").rows()).equals(List.of(0)),
				"deleted file -> single hunk from row 0");

		// 2. Next / Prev stepping and wrap-around.
		TestSupport.check(FeaturesPanel.nextDiffHunkIndex(-1, 3) == 0, "next from none -> first");
		TestSupport.check(FeaturesPanel.nextDiffHunkIndex(0, 3) == 1 && FeaturesPanel.nextDiffHunkIndex(1, 3) == 2, "next steps forward");
		TestSupport.check(FeaturesPanel.nextDiffHunkIndex(2, 3) == 0, "next wraps last -> first");
		TestSupport.check(FeaturesPanel.prevDiffHunkIndex(-1, 3) == 2, "prev from none -> last");
		TestSupport.check(FeaturesPanel.prevDiffHunkIndex(2, 3) == 1 && FeaturesPanel.prevDiffHunkIndex(1, 3) == 0, "prev steps backward");
		TestSupport.check(FeaturesPanel.prevDiffHunkIndex(0, 3) == 2, "prev wraps first -> last");
		TestSupport.check(FeaturesPanel.nextDiffHunkIndex(0, 1) == 0 && FeaturesPanel.prevDiffHunkIndex(0, 1) == 0, "single hunk stays");
		TestSupport.check(FeaturesPanel.nextDiffHunkIndex(-1, 0) == -1 && FeaturesPanel.prevDiffHunkIndex(0, 0) == -1, "no hunks -> -1");
		TestSupport.check(FeaturesPanel.diffNavScrollYForRow(0) == 0 && FeaturesPanel.diffNavScrollYForRow(1) == 0,
				"rows within the context margin scroll to the top");
		TestSupport.check(FeaturesPanel.diffNavScrollYForRow(20) == 18 * ROW_H, "target row sits 2 context rows below the top");

		// 3. Panel integration: layout, navigation, scrolling, resets.
		Path tmp = Files.createTempDirectory("diff-navigation-");
		Path proj = tmp.resolve("nav-app");
		Files.createDirectories(proj.resolve("src"));
		Files.writeString(proj.resolve("project.properties"), "name=Nav App\nentryClass=NavApp\n", StandardCharsets.UTF_8);
		Files.writeString(proj.resolve("src/NavApp.java"), "package project;\npublic final class NavApp {\n}\n", StandardCharsets.UTF_8);

		String same = numbered(30);
		Map<String, String> v0 = new LinkedHashMap<>();
		Map<String, String> v1 = new LinkedHashMap<>();
		v1.put("NavApp.java", base);
		v1.put("Same.java", same);
		v1.put("Other.java", numbered(10));
		Map<String, String> v2 = new LinkedHashMap<>();
		v2.put("NavApp.java", changed);
		v2.put("Same.java", same);
		v2.put("Other.java", numbered(10).replace("line 4\n", "line 4\nextra\n").replace("line 9\n", "nine\n"));
		Map<NodeId, FeatureNode> nodes = new LinkedHashMap<>();
		nodes.put(NodeId.of("n0"), new FeatureNode(NodeId.of("n0"), "root", List.of(), "Create nav app",
				List.of(commit("c-n0", "Create nav app", T0, v0, v1, "feat-a"))));
		nodes.put(NodeId.of("n1"), new FeatureNode(NodeId.of("n1"), "feature/edits", List.of(NodeId.of("n0")), "Edit files",
				List.of(commit("c-n1", "Edit files", T0 + 1000L, v1, v2, "feat-b"))));
		RepoState repo = new RepoState(nodes, NodeId.of("n1"), FeatureDag.empty());
		RepoStore.save(proj, repo);

		CompactUiStudio studio = new CompactUiStudio(workspaceRoot, proj);
		SwingUtilities.invokeAndWait(() -> {
			studio.buildStudioUi();
			studio.switchTab("CAPABILITIES");
		});
		FeaturesPanel fp = studio.featuresPanel();
		SwingUtilities.invokeAndWait(() -> {
			fp.refresh();
			fp.setSize(1200, 800);
			layoutDeep(fp);
		});

		// Layout: navigation bar immediately left of the header label.
		Component bar = fp.diffNavBar();
		Component hdr = fp.associatedChangesHeader();
		TestSupport.check(bar.getParent() != null && bar.getParent() == hdr.getParent(), "nav bar and header share the header row");
		Point barPos = SwingUtilities.convertPoint(bar, 0, 0, fp);
		Point hdrPos = SwingUtilities.convertPoint(hdr, 0, 0, fp);
		TestSupport.check(barPos.x + bar.getWidth() <= hdrPos.x + 2,
				"nav bar is left of the header: bar x=" + barPos.x + " w=" + bar.getWidth() + " header x=" + hdrPos.x);
		TestSupport.check(fp.associatedChangesHeader().text().contains("ASSOCIATED SOURCE CHANGES"), "header text");
		// Header text is centred horizontally across the whole header row; the nav bar stays anchored left.
		Container hdrRow = hdr.getParent();
		Point rowPos = SwingUtilities.convertPoint(hdrRow, 0, 0, fp);
		compactui.CompactUi.Label hdrLabel = fp.associatedChangesHeader();
		int textW = hdrLabel.getFontMetrics(compactui.CompactUi.font(8, true)).stringWidth(hdrLabel.text());
		double textCentre = hdrPos.x + (hdr.getWidth() - textW) / 2.0 + textW / 2.0;
		double rowCentre = rowPos.x + hdrRow.getWidth() / 2.0;
		TestSupport.check(Math.abs(textCentre - rowCentre) <= 1.5,
				"ASSOCIATED SOURCE CHANGES is horizontally centred in the header row: text centre=" + textCentre
						+ " row centre=" + rowCentre + " row w=" + hdrRow.getWidth());
		TestSupport.check(hdrPos.x + (hdr.getWidth() - textW) / 2 >= barPos.x + bar.getWidth(),
				"centred header text does not overlap the nav bar");
		TestSupport.check(barPos.x - rowPos.x <= 6, "nav bar stays anchored on the left: bar x=" + barPos.x + " row x=" + rowPos.x);
		System.out.println("[INFO] header row w=" + hdrRow.getWidth() + " text centre=" + textCentre + " row centre=" + rowCentre
				+ " nav bar right=" + (barPos.x + bar.getWidth()) + " text left=" + (hdrPos.x + (hdr.getWidth() - textW) / 2));
		TestSupport.check(isDescendant(bar, fp.prevDiffButton()) && isDescendant(bar, fp.nextDiffButton())
				&& isDescendant(bar, fp.diffHunkIndicator()), "PREV, NEXT and indicator live in the nav bar");
		TestSupport.check(fp.prevDiffButton() instanceof compactui.CompactUi.Button
				&& fp.nextDiffButton() instanceof compactui.CompactUi.Button, "navigation buttons are CompactUi buttons");
		Point prevPos = SwingUtilities.convertPoint(fp.prevDiffButton(), 0, 0, fp);
		Point nextPos = SwingUtilities.convertPoint(fp.nextDiffButton(), 0, 0, fp);
		Point indPos = SwingUtilities.convertPoint(fp.diffHunkIndicator(), 0, 0, fp);
		TestSupport.check(prevPos.x < nextPos.x && nextPos.x < indPos.x, "order PREV, NEXT, indicator");

		// Select feat-b / n1 / NavApp.java (four hunks).
		SwingUtilities.invokeAndWait(() -> fp.selectFeature("auto-commit-n1"));
		selectFile(fp, "NavApp.java");
		TestSupport.check("NavApp.java".equals(fp.selectedChangedFile()), "NavApp.java selected, got " + fp.selectedChangedFile());
		TestSupport.check(fp.diffHunkStarts().equals(starts), "panel hunks for NavApp.java: " + fp.diffHunkStarts());
		TestSupport.check(fp.currentDiffHunkIndex() == -1 && fp.diffHunkIndicatorText().equals("0/4"),
				"fresh file shows 0/4, got " + fp.diffHunkIndicatorText());
		TestSupport.check(fp.prevDiffButton().isEnabled() && fp.nextDiffButton().isEnabled(), "buttons enabled with hunks");

		// Next via the button, stepping through and wrapping.
		for (int expect = 0; expect < 4; expect++) {
			SwingUtilities.invokeAndWait(() -> fp.nextDiffButton().click());
			checkAt(fp, expect, 4, "next -> hunk " + (expect + 1));
		}
		SwingUtilities.invokeAndWait(() -> fp.nextDiffButton().click());
		checkAt(fp, 0, 4, "next wraps to first");
		SwingUtilities.invokeAndWait(() -> fp.prevDiffButton().click());
		checkAt(fp, 3, 4, "prev wraps to last");
		SwingUtilities.invokeAndWait(() -> fp.prevDiffButton().click());
		checkAt(fp, 2, 4, "prev -> hunk 3");

		// The scroll really moved for a hunk further down (viewport laid out).
		int laidOutScroll = fp.diffScrollY();
		TestSupport.check(laidOutScroll > 0, "laid-out diff viewport scrolled down to hunk 3, scrollY=" + laidOutScroll);

		// Switching to another file resets.
		selectFile(fp, "Other.java");
		TestSupport.check("Other.java".equals(fp.selectedChangedFile()), "Other.java selected");
		int otherHunks = fp.diffHunkStarts().size();
		TestSupport.check(otherHunks == 2, "Other.java has two hunks, got " + otherHunks);
		TestSupport.check(fp.currentDiffHunkIndex() == -1 && fp.diffHunkIndicatorText().equals("0/" + otherHunks),
				"file switch resets hunk index, got " + fp.diffHunkIndicatorText());
		TestSupport.check(fp.diffNavScrollY() == 0 && fp.diffScrollY() == 0 && fp.rightDiffScrollY() == 0,
				"file switch scrolls back to top");
		SwingUtilities.invokeAndWait(() -> fp.prevDiffButton().click());
		checkAt(fp, otherHunks - 1, otherHunks, "prev from none -> last hunk of Other.java");

		// Refreshing the same feature keeps the position.
		SwingUtilities.invokeAndWait(fp::refresh);
		TestSupport.check(fp.currentDiffHunkIndex() == otherHunks - 1, "refresh of same diff keeps hunk position");

		// Switching feature resets.
		SwingUtilities.invokeAndWait(() -> fp.selectFeature("auto-commit-n0"));
		TestSupport.check(fp.currentDiffHunkIndex() == -1, "feature switch resets hunk index");
		TestSupport.check(fp.diffHunkIndicatorText().equals("0/" + fp.diffHunkStarts().size()),
				"feature switch updates indicator: " + fp.diffHunkIndicatorText());

		// A commit summary (no file diff) has no hunks: 0/0 and disabled buttons.
		SwingUtilities.invokeAndWait(() -> {
			fp.selectFeature("auto-commit-n1");
			fp.changedFilesTree().select(fp.changedFilesTree().roots().get(0));
		});
		TestSupport.check(fp.selectedChangedFile() == null, "commit node shows summary");
		TestSupport.check(fp.diffHunkStarts().isEmpty() && fp.diffHunkIndicatorText().equals("0/0"),
				"commit summary -> 0/0, got " + fp.diffHunkIndicatorText());
		TestSupport.check(!fp.prevDiffButton().isEnabled() && !fp.nextDiffButton().isEnabled(), "buttons disabled without hunks");
		SwingUtilities.invokeAndWait(() -> { fp.nextDiff(); fp.prevDiff(); });
		TestSupport.check(fp.currentDiffHunkIndex() == -1, "navigation is a no-op without hunks");

		System.out.println("[PASS] Diff navigation: PREV/NEXT diff buttons + hunk indicator left of ASSOCIATED SOURCE CHANGES; "
				+ "hunk detection, wrap-around stepping, reset on file/feature switch, synchronized scroll to hunk");
		TestSupport.deleteRecursive(tmp);
	}

	private static void checkAt(FeaturesPanel fp, int hunk, int count, String what) {
		TestSupport.check(fp.currentDiffHunkIndex() == hunk, what + ": index " + fp.currentDiffHunkIndex() + " expected " + hunk);
		TestSupport.check(fp.diffHunkIndicatorText().equals((hunk + 1) + "/" + count),
				what + ": indicator " + fp.diffHunkIndicatorText());
		int row = fp.diffHunkStarts().get(hunk);
		int expectY = FeaturesPanel.diffNavScrollYForRow(row);
		TestSupport.check(fp.diffNavScrollY() == expectY, what + ": nav scroll " + fp.diffNavScrollY() + " expected " + expectY);
		TestSupport.check(fp.leftDiffPane().rows().get(row).changed(), what + ": target row " + row + " is a changed row");
	}

	private static void selectFile(FeaturesPanel fp, String file) throws Exception {
		SwingUtilities.invokeAndWait(() -> {
			for (compactui.CompactUi.TreeNode<FeaturesPanel.ChangeRef> root : fp.changedFilesTree().roots()) {
				for (compactui.CompactUi.TreeNode<FeaturesPanel.ChangeRef> leaf : root.children()) {
					if (leaf.value != null && file.equals(leaf.value.file())) {
						fp.changedFilesTree().select(leaf);
						return;
					}
				}
			}
		});
	}

	private static boolean isDescendant(Component ancestor, Component c) {
		for (Component p = c; p != null; p = p.getParent()) if (p == ancestor) return true;
		return false;
	}

	private static void layoutDeep(Container c) {
		c.doLayout();
		for (Component ch : c.getComponents()) if (ch instanceof Container cc) layoutDeep(cc);
		c.doLayout();
		for (Component ch : c.getComponents()) if (ch instanceof Container cc) layoutDeep(cc);
	}

	private static List<SideBySideDiff.Row> rows(String kinds) {
		List<SideBySideDiff.Row> out = new ArrayList<>();
		for (char k : kinds.toCharArray()) {
			SideBySideDiff.Kind kind = switch (k) {
				case 'A' -> SideBySideDiff.Kind.ADDED;
				case 'R' -> SideBySideDiff.Kind.REMOVED;
				case 'M' -> SideBySideDiff.Kind.MODIFIED;
				default -> SideBySideDiff.Kind.EQUAL;
			};
			out.add(new SideBySideDiff.Row(1, "x", 1, "x", kind, -1));
		}
		return out;
	}

	private static String numbered(int n) {
		StringBuilder sb = new StringBuilder();
		for (int i = 1; i <= n; i++) sb.append("line ").append(i).append('\n');
		return sb.toString();
	}

	private static DeltaCommit commit(String id, String message, long ts, Map<String, String> before, Map<String, String> after, String featureId) {
		List<LinePatch> patches = PatchEngine.diffTrees(before, after);
		return new DeltaCommit(NodeId.of(id), "test", ts, message, patches, List.of(), featureId);
	}
}
