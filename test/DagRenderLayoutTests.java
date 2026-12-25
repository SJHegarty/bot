import deltavcs.model.DeltaCommit;
import deltavcs.model.FeatureNode;
import deltavcs.model.FeatureType;
import deltavcs.model.NodeId;
import deltavcs.model.RepoState;
import deltavcs.store.RepoStore;
import studio.DagPanel;

import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Delta-DAG graph layout checks: multiple BUG_FIX / subfeature nodes attached to the same feature
 * must occupy distinct, non-overlapping rectangles, hit-testing must resolve each one, and the
 * laid-out content bounds must contain every node.
 */
final class DagRenderLayoutTests {

	private DagRenderLayoutTests() {}

	static void verifyDagRenderLayout(Path workspaceRoot) throws Exception {
		// 1) Synthetic repo: root n0 <- n1 <- n2, with four BUG_FIX nodes on n1, two on n2,
		//    and a nested subfeature chain hanging off one of n2's fixes.
		Map<NodeId, FeatureNode> nodes = new LinkedHashMap<>();
		FeatureNode n0 = feature("n0", "root", List.of());
		FeatureNode n1 = feature("n1", "feature/one", List.of(n0.id()));
		FeatureNode n2 = feature("n2", "feature/two", List.of(n1.id()));
		nodes.put(n0.id(), n0);
		nodes.put(n1.id(), n1);
		nodes.put(n2.id(), n2);
		String[] fixesOnN1 = {"f1", "f2", "f3", "f4"};
		for (String f : fixesOnN1) nodes.put(NodeId.of(f), sub(f, FeatureType.BUG_FIX, n1.id()));
		nodes.put(NodeId.of("g1"), sub("g1", FeatureType.BUG_FIX, n2.id()));
		nodes.put(NodeId.of("g2"), sub("g2", FeatureType.BUG_FIX, n2.id()));
		nodes.put(NodeId.of("g3"), sub("g3", FeatureType.REFACTOR, NodeId.of("g2")));
		nodes.put(NodeId.of("g4"), sub("g4", FeatureType.BUG_FIX, NodeId.of("g3")));
		RepoState synthetic = new RepoState(nodes, n2.id());

		for (int[] wh : new int[][]{{400, 200}, {900, 300}, {1600, 500}}) {
			Painted p = paint(synthetic, wh[0], wh[1]);
			String tag = "synthetic " + wh[0] + "x" + wh[1];
			TestSupport.check(p.features.size() == 3, tag + ": all 3 features laid out, got " + p.features.size());
			TestSupport.check(p.subs.size() == 8, tag + ": all 8 subfeatures laid out, got " + p.subs.size());
			checkNoOverlap(tag, p);
			checkInsideContent(tag, p, synthetic, wh[0], wh[1]);
			checkHitTests(tag, p);

			// Fixes on the same feature share a column (same x) and occupy distinct rows.
			Rectangle first = p.subs.get(NodeId.of("f1"));
			java.util.Set<Integer> rows = new java.util.HashSet<>();
			for (String f : fixesOnN1) {
				Rectangle r = p.subs.get(NodeId.of(f));
				TestSupport.check(r.x == first.x, tag + ": fixes on n1 share the n1 column lane: " + f + " x=" + r.x);
				TestSupport.check(rows.add(r.y), tag + ": fix " + f + " gets its own row, y=" + r.y);
			}
			Rectangle n1Box = p.features.get(n1.id());
			TestSupport.check(first.y >= n1Box.y + n1Box.height, tag + ": fixes are stacked below their feature");
			Rectangle g1 = p.subs.get(NodeId.of("g1"));
			TestSupport.check(g1.x != first.x, tag + ": fixes on different features use different columns");
			for (String g : new String[]{"g2", "g3", "g4"}) {
				TestSupport.check(p.subs.get(NodeId.of(g)).x == g1.x, tag + ": nested subfeature " + g + " stays in its owning feature's column");
			}
		}

		// 2) Root studio repo (read-only).
		checkRepo("root .deltavcs", RepoStore.load(workspaceRoot));

		// 3) Liero 1⅓ project repo (read-only): several BUG_FIX nodes share parent features.
		Path liero = workspaceRoot.resolve("projects/liero-1-third");
		if (Files.isDirectory(liero.resolve(".deltavcs"))) {
			RepoState lr = RepoStore.load(liero);
			Map<NodeId, Integer> perParent = new LinkedHashMap<>();
			for (FeatureNode s : lr.subfeatures()) perParent.merge(s.parentFeatureId(), 1, Integer::sum);
			checkRepo("projects/liero-1-third/.deltavcs", lr);
			System.out.println("    liero-1-third subfeatures per parent: " + perParent);
		}

		// 4) The interactive graph canvas reports the full laid-out content as its preferred size and
		//    is hosted in a scroll view, so stacked fixes below the fold remain reachable.
		RepoState rootRepo = RepoStore.load(workspaceRoot);
		NodeId head = rootRepo.headFeatureId();
		DagPanel panel = new DagPanel(new DagPanel.Actions() {
			@Override public RepoState repo() { return rootRepo; }
			@Override public NodeId checkedOutNode() { return head; }
			@Override public void onCheckout(NodeId nodeId) { }
			@Override public void onCommitFeature() { }
			@Override public void onAttachFix(NodeId targetFeatureId) { }
			@Override public void onReplayFrame(deltavcs.replay.CommitReplayer.ReplayFrame frame) { }
			@Override public String onRunBisectComparison() { return ""; }
		});
		DagPanel.DagLayout rootLayout = DagPanel.layoutDag(0, 0, rootRepo);
		java.awt.Component canvas = panel.graphScroll().getComponentCount() > 0 ? findCanvas(panel.graphScroll()) : null;
		TestSupport.check(canvas != null, "DAG graph canvas is hosted inside the graph scroll view");
		java.awt.Dimension pref = canvas.getPreferredSize();
		TestSupport.check(pref.width >= rootLayout.width && pref.height >= rootLayout.height,
				"Graph canvas preferred size covers the laid-out DAG: " + pref + " vs " + rootLayout.width + "x" + rootLayout.height);

		System.out.println("[PASS] Delta-DAG layout gives every BUG_FIX / subfeature on the same feature its own"
				+ " non-overlapping lane row, hit-testing resolves each node, and the scrollable canvas covers the full layout");
	}

	private static java.awt.Component findCanvas(java.awt.Container c) {
		for (java.awt.Component ch : c.getComponents()) {
			if (ch.getClass().getName().equals("studio.DagPanel$GraphCanvas")) return ch;
			if (ch instanceof java.awt.Container inner) {
				java.awt.Component found = findCanvas(inner);
				if (found != null) return found;
			}
		}
		return null;
	}

	private static void checkRepo(String label, RepoState repo) {
		for (int[] wh : new int[][]{{600, 300}, {900, 300}, {1400, 400}}) {
			Painted p = paint(repo, wh[0], wh[1]);
			String tag = label + " " + wh[0] + "x" + wh[1];
			TestSupport.check(p.features.size() == repo.topLevelFeatures().size(), tag + ": every top-level feature laid out");
			TestSupport.check(p.subs.size() == repo.subfeatures().size(),
					tag + ": every subfeature laid out, got " + p.subs.size() + " of " + repo.subfeatures().size());
			checkNoOverlap(tag, p);
			checkInsideContent(tag, p, repo, wh[0], wh[1]);
			checkHitTests(tag, p);
		}
	}

	private record Painted(Map<NodeId, Rectangle> features, Map<NodeId, Rectangle> subs) {}

	private static Painted paint(RepoState repo, int w, int h) {
		Map<NodeId, Rectangle> fb = new LinkedHashMap<>();
		Map<NodeId, Rectangle> xb = new LinkedHashMap<>();
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		DagPanel.paintDag(g, w, h, repo, repo.headFeatureId(), null, null, fb, xb);
		g.dispose();
		return new Painted(fb, xb);
	}

	private static List<Map.Entry<NodeId, Rectangle>> all(Painted p) {
		List<Map.Entry<NodeId, Rectangle>> out = new ArrayList<>(p.features.entrySet());
		out.addAll(p.subs.entrySet());
		return out;
	}

	private static void checkNoOverlap(String tag, Painted p) {
		List<Map.Entry<NodeId, Rectangle>> boxes = all(p);
		for (int i = 0; i < boxes.size(); i++) {
			for (int j = i + 1; j < boxes.size(); j++) {
				Rectangle a = boxes.get(i).getValue();
				Rectangle b = boxes.get(j).getValue();
				TestSupport.check(!a.intersects(b), tag + ": " + boxes.get(i).getKey().value() + " " + a
						+ " overlaps " + boxes.get(j).getKey().value() + " " + b);
			}
		}
	}

	private static void checkInsideContent(String tag, Painted p, RepoState repo, int w, int h) {
		DagPanel.DagLayout layout = DagPanel.layoutDag(w, h, repo);
		for (Map.Entry<NodeId, Rectangle> en : all(p)) {
			Rectangle r = en.getValue();
			TestSupport.check(r.x >= 0 && r.y >= 0 && r.x + r.width <= layout.width && r.y + r.height <= layout.height,
					tag + ": " + en.getKey().value() + " " + r + " lies inside content " + layout.width + "x" + layout.height);
		}
	}

	private static void checkHitTests(String tag, Painted p) {
		for (Map.Entry<NodeId, Rectangle> en : all(p)) {
			Rectangle r = en.getValue();
			Point centre = new Point(r.x + r.width / 2, r.y + r.height / 2);
			NodeId hit = DagPanel.hitTestDag(centre, p.features, p.subs);
			TestSupport.check(en.getKey().equals(hit), tag + ": hit-test at centre of " + en.getKey().value() + " returns "
					+ (hit == null ? "null" : hit.value()));
			Point corner = new Point(r.x + 1, r.y + 1);
			NodeId hitCorner = DagPanel.hitTestDag(corner, p.features, p.subs);
			TestSupport.check(en.getKey().equals(hitCorner), tag + ": hit-test near corner of " + en.getKey().value() + " returns "
					+ (hitCorner == null ? "null" : hitCorner.value()));
		}
	}

	private static FeatureNode feature(String id, String name, List<NodeId> bases) {
		return new FeatureNode(NodeId.of(id), name, bases, name, List.<DeltaCommit>of());
	}

	private static FeatureNode sub(String id, FeatureType type, NodeId parent) {
		return new FeatureNode(NodeId.of(id), (type == FeatureType.BUG_FIX ? "fix/" : "sub/") + id, List.of(), id,
				List.<DeltaCommit>of(), type, parent);
	}
}
