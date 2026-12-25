import deltavcs.dag.DagEngine;
import deltavcs.dag.PatchEngine;
import deltavcs.model.FeatureComment;
import deltavcs.model.FeatureDag;
import deltavcs.model.FeatureType;
import deltavcs.model.LinePatch;
import deltavcs.model.PlannedFeature;
import deltavcs.store.RepoStore;
import deltavcs.model.BugFix;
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
 * CompactUi DockDesktop / DockPanel checks: magnetic docking, resize grips, coupled edge resize and single-target dispatch.
 * Extracted from src/Main.java so production sources ship no test code.
 */
final class CompactUiDockingTests {

	private CompactUiDockingTests() {}

	static void verifyMagneticDocking() {
		CompactUi.DockDesktop desktop = CompactUi.dockDesktop();
		desktop.setSize(600, 400);
		CompactUi.DockPanel p1 = desktop.addPanel("p1", "PRIMARY", 40, 40, 200, 100, true);
		CompactUi.DockPanel p2 = desktop.addPanel("p2", "PANEL 2", 300, 220, 200, 80, false);
		CompactUi.DockPanel p3 = desktop.addPanel("p3", "PANEL 3", 40, 260, 160, 180, false);

		// Drag p2 within SNAP_DIST (6px) of p1 bottom edge (40, 140) -> snaps flush & docks
		desktop.beginDrag(p2, 310, 228);
		desktop.dragTo(p2, 54, 152); // raw target (44, 144), within 6px of (40, 140)
		desktop.endDrag(p2);
		TestSupport.check(p2.panelX() == 40 && p2.panelY() == 140 && p2.leader() == p1,
				"p2 magnetically snapped below p1: (" + p2.panelX() + "," + p2.panelY() + ") leader=" + p2.leader());

		// Drag p3 within SNAP_DIST (6px) of p1 right edge (240, 40) -> snaps flush & docks
		desktop.beginDrag(p3, 50, 268);
		desktop.dragTo(p3, 254, 51); // raw target (244, 43), within 6px of (240, 40)
		desktop.endDrag(p3);
		TestSupport.check(p3.panelX() == 240 && p3.panelY() == 40 && p3.leader() == p1,
				"p3 magnetically snapped right of p1: (" + p3.panelX() + "," + p3.panelY() + ") leader=" + p3.leader());

		// Drag primary panel p1 by (+30, +25) -> entire docked cluster moves together
		desktop.beginDrag(p1, 50, 48);
		desktop.dragTo(p1, 80, 73);
		desktop.endDrag(p1);
		TestSupport.check(p1.panelX() == 70 && p1.panelY() == 65, "Primary p1 moved to (70,65)");
		TestSupport.check(p2.panelX() == 70 && p2.panelY() == 165, "Docked follower p2 moved with p1 to (70,165)");
		TestSupport.check(p3.panelX() == 270 && p3.panelY() == 65, "Docked follower p3 moved with p1 to (270,65)");

		// Pull secondary panel p2 far past SNAP_DIST -> detaches cleanly without moving p1 or p3
		desktop.beginDrag(p2, 80, 173);
		desktop.dragTo(p2, 180, 308);
		desktop.endDrag(p2);
		TestSupport.check(p2.leader() == null && p2.panelX() == 170 && p2.panelY() == 300,
				"Secondary p2 detached cleanly past snap threshold: (" + p2.panelX() + "," + p2.panelY() + ") leader=" + p2.leader());

		// Re-dock p2 magnetically below p3 (bottom edge y=245, left x=270)
		desktop.beginDrag(p2, 180, 308);
		desktop.dragTo(p2, 284, 257); // raw (274, 249), within 6px of (270, 245)
		desktop.endDrag(p2);
		TestSupport.check(p2.panelX() == 270 && p2.panelY() == 245 && p2.leader() == p1,
				"Secondary p2 re-docked magnetically below p3: (" + p2.panelX() + "," + p2.panelY() + ")");
		TestSupport.check(p1.panelX() == 70 && p1.panelY() == 65 && p3.panelX() == 270 && p3.panelY() == 65, "Cluster stayed put when p2 detached");

		// Visibility toggle
		desktop.togglePanel("p2");
		TestSupport.check(!p2.isVisible(), "togglePanel hid p2");
		desktop.togglePanel("p2");
		TestSupport.check(p2.isVisible(), "togglePanel showed p2");
		System.out.println("[PASS] CompactUi.DockDesktop magnetic edge snapping, cluster group movement, detach/re-dock & toggle verified");
	}

	static void verifyDockPanelResize() {
		CompactUi.DockDesktop desktop = CompactUi.dockDesktop();
		desktop.setSize(800, 600);
		CompactUi.DockPanel p = desktop.addPanel("r1", "RESIZE", 100, 100, 200, 120, true);
		CompactUi.DockPanel n = desktop.addPanel("r2", "NEIGHBOUR", 400, 100, 150, 120, false);
		int G = CompactUi.DockPanel.RESIZE_GRIP;
		TestSupport.check(G >= 6 && G <= 8, "Resize grip is 6-8px, got " + G);

		// Hit zones on every edge and corner, and cursors.
		TestSupport.check(p.resizeEdgeAt(199, 60) == CompactUi.DockPanel.EDGE_RIGHT, "Right edge grip detected");
		TestSupport.check(p.resizeEdgeAt(1, 60) == CompactUi.DockPanel.EDGE_LEFT, "Left edge grip detected");
		TestSupport.check(p.resizeEdgeAt(100, 119) == CompactUi.DockPanel.EDGE_BOTTOM, "Bottom edge grip detected");
		TestSupport.check(p.resizeEdgeAt(60, 1) == CompactUi.DockPanel.EDGE_TOP, "Top edge grip detected");
		TestSupport.check(p.resizeEdgeAt(199, 119) == (CompactUi.DockPanel.EDGE_RIGHT | CompactUi.DockPanel.EDGE_BOTTOM), "SE corner grip detected");
		TestSupport.check(p.resizeEdgeAt(0, 0) == (CompactUi.DockPanel.EDGE_LEFT | CompactUi.DockPanel.EDGE_TOP), "NW corner grip detected");
		TestSupport.check(p.resizeEdgeAt(199, 0) == CompactUi.DockPanel.EDGE_RIGHT, "NE corner keeps the title buttons clickable (right edge only)");
		TestSupport.check(p.resizeEdgeAt(0, 119) == (CompactUi.DockPanel.EDGE_LEFT | CompactUi.DockPanel.EDGE_BOTTOM), "SW corner grip detected");
		TestSupport.check(p.resizeEdgeAt(100, 60) == 0, "Panel interior is not a resize grip");
		TestSupport.check(CompactUi.DockPanel.cursorForEdges(CompactUi.DockPanel.EDGE_RIGHT) == java.awt.Cursor.E_RESIZE_CURSOR, "Right edge uses E_RESIZE cursor");
		TestSupport.check(CompactUi.DockPanel.cursorForEdges(CompactUi.DockPanel.EDGE_BOTTOM) == java.awt.Cursor.S_RESIZE_CURSOR, "Bottom edge uses S_RESIZE cursor");
		TestSupport.check(CompactUi.DockPanel.cursorForEdges(CompactUi.DockPanel.EDGE_RIGHT | CompactUi.DockPanel.EDGE_BOTTOM) == java.awt.Cursor.SE_RESIZE_CURSOR, "SE corner uses SE_RESIZE cursor");
		TestSupport.check(CompactUi.DockPanel.cursorForEdges(CompactUi.DockPanel.EDGE_LEFT | CompactUi.DockPanel.EDGE_TOP) == java.awt.Cursor.NW_RESIZE_CURSOR, "NW corner uses NW_RESIZE cursor");
		TestSupport.check(p.getComponentAt(199, 60) == p, "Edge grip receives mouse events even if children cover it");

		// Right edge drag grows width only.
		p.beginResize(CompactUi.DockPanel.EDGE_RIGHT, 300, 160);
		p.resizeTo(340, 160);
		p.endResize();
		TestSupport.check(p.panelW() == 240 && p.panelH() == 120 && p.panelX() == 100 && p.panelY() == 100,
				"Dragging right edge by +40 sets width 240: " + p.panelW() + "x" + p.panelH());
		TestSupport.check(p.getWidth() == 240 && p.getHeight() == 120, "Component bounds follow resized panel size");

		// Bottom edge drag grows height only.
		p.beginResize(CompactUi.DockPanel.EDGE_BOTTOM, 200, 220);
		p.resizeTo(200, 250);
		p.endResize();
		TestSupport.check(p.panelW() == 240 && p.panelH() == 150, "Dragging bottom edge by +30 sets height 150: " + p.panelW() + "x" + p.panelH());

		// SE corner drag grows both.
		p.beginResize(CompactUi.DockPanel.EDGE_RIGHT | CompactUi.DockPanel.EDGE_BOTTOM, 340, 250);
		p.resizeTo(360, 270);
		p.endResize();
		TestSupport.check(p.panelW() == 260 && p.panelH() == 170, "Dragging SE corner by (+20,+20) grows both: " + p.panelW() + "x" + p.panelH());

		// Left / top edges move the origin and keep the opposite edge fixed.
		p.beginResize(CompactUi.DockPanel.EDGE_LEFT | CompactUi.DockPanel.EDGE_TOP, 100, 100);
		p.resizeTo(80, 90);
		p.endResize();
		TestSupport.check(p.panelX() == 80 && p.panelY() == 90 && p.panelW() == 280 && p.panelH() == 180,
				"Dragging NW corner outward moves origin and grows: (" + p.panelX() + "," + p.panelY() + ") " + p.panelW() + "x" + p.panelH());
		TestSupport.check(p.panelX() + p.panelW() == 360 && p.panelY() + p.panelH() == 270, "Opposite edges stay fixed while resizing from left/top");

		// Minimum size.
		p.minSize(80, 50);
		p.beginResize(CompactUi.DockPanel.EDGE_RIGHT | CompactUi.DockPanel.EDGE_BOTTOM, 360, 270);
		p.resizeTo(0, 0);
		p.endResize();
		TestSupport.check(p.panelW() == 80 && p.panelH() == 50, "Shrinking past the minimum clamps to min size: " + p.panelW() + "x" + p.panelH());
		p.beginResize(CompactUi.DockPanel.EDGE_LEFT, 80, 120);
		p.resizeTo(900, 120);
		p.endResize();
		TestSupport.check(p.panelW() == 80 && p.panelX() + p.panelW() == 160, "Dragging left edge past minimum keeps min width and fixed right edge: x=" + p.panelX() + " w=" + p.panelW());

		// Magnetic snapping while resizing: right edge within SNAP_DIST of neighbour's left edge (400).
		p.setPanelBounds(100, 100, 200, 120);
		p.beginResize(CompactUi.DockPanel.EDGE_RIGHT, 300, 160);
		p.resizeTo(396, 160);   // raw right edge 396, 4px from neighbour left 400
		p.endResize();
		TestSupport.check(p.panelX() + p.panelW() == 400, "Right edge snaps to adjacent panel left edge while resizing, right=" + (p.panelX() + p.panelW()));

		// Bottom edge snaps to neighbour bottom edge (220).
		p.beginResize(CompactUi.DockPanel.EDGE_BOTTOM, 200, 220);
		p.resizeTo(200, 217);   // raw bottom 217, 3px from neighbour bottom 220
		p.endResize();
		TestSupport.check(p.panelY() + p.panelH() == 220, "Bottom edge snaps to adjacent panel bottom edge while resizing, bottom=" + (p.panelY() + p.panelH()));

		// Left edge snaps to desktop left bound.
		p.setPanelBounds(20, 300, 200, 100);
		p.beginResize(CompactUi.DockPanel.EDGE_LEFT, 20, 350);
		p.resizeTo(4, 350);
		p.endResize();
		TestSupport.check(p.panelX() == 0 && p.panelX() + p.panelW() == 220, "Left edge snaps to desktop bound while resizing: x=" + p.panelX() + " w=" + p.panelW());

		// Far from any edge: no snap.
		p.setPanelBounds(100, 100, 200, 120);
		p.beginResize(CompactUi.DockPanel.EDGE_RIGHT, 300, 160);
		p.resizeTo(330, 160);
		p.endResize();
		TestSupport.check(p.panelW() == 230, "Resize away from neighbours does not snap: w=" + p.panelW());
		TestSupport.check(n.panelX() == 400 && n.panelW() == 150, "Neighbour panel unchanged by resizing");
		System.out.println("[PASS] CompactUi.DockPanel resizes from every edge and corner (" + G + "px grips, resize cursors), respects minimum size, and snaps magnetically to neighbouring edges while resizing");
	}


	static void verifyDockedEdgeCoupledResize() {
		final int L = CompactUi.DockPanel.EDGE_LEFT, R = CompactUi.DockPanel.EDGE_RIGHT;
		final int T = CompactUi.DockPanel.EDGE_TOP, B = CompactUi.DockPanel.EDGE_BOTTOM;

		// 1. Shared vertical seam between two side-by-side docked panels.
		CompactUi.DockDesktop d = CompactUi.dockDesktop();
		d.setSize(800, 600);
		CompactUi.DockPanel a = d.addPanel("a", "LEFT", 100, 100, 200, 200, true);
		CompactUi.DockPanel b = d.addPanel("b", "RIGHT", 300, 100, 200, 200, false);
		a.minSize(80, 50);
		b.minSize(90, 50);
		a.beginResize(R, 299, 200);
		TestSupport.check(a.resizeTargets().size() == 2 && a.resizeTargets().contains(a) && a.resizeTargets().contains(b),
			"Press on a docked vertical wall locks exactly the two panels on that wall, got " + a.resizeTargets().size());
		a.resizeTo(339, 200);
		a.endResize();
		TestSupport.check(d.activeInteraction() == null, "Mouse release clears the locked resize target set");
		TestSupport.check(a.panelW() == 240 && b.panelX() == 340 && b.panelW() == 160 && b.panelX() + b.panelW() == 500,
			"Dragging the left panel's right edge moves the shared vertical seam: both panels resize together (a.w="
				+ a.panelW() + " b.x=" + b.panelX() + " b.w=" + b.panelW() + ")");
		TestSupport.check(a.panelX() + a.panelW() == b.panelX(), "Shared vertical seam stays flush with zero gap and zero overlap");
		b.beginResize(L, 341, 200);
		b.resizeTo(311, 200);
		b.endResize();
		TestSupport.check(a.panelX() + a.panelW() == 310 && b.panelX() == 310 && a.panelW() == 210 && b.panelW() == 190,
			"Dragging the right panel's left edge moves the shared vertical seam back: a.w=" + a.panelW()
				+ " b.x=" + b.panelX() + " b.w=" + b.panelW());
		// Repeated drag frames at the same pointer never drift (no iterative mutation, no jumpiness).
		a.beginResize(R, 309, 200);
		String prev = null;
		for (int i = 0; i < 6; i++) {
			a.resizeTo(329, 200);
			String now = TestSupport.boundsOf(a) + " | " + TestSupport.boundsOf(b);
			if (prev != null) TestSupport.check(prev.equals(now), "Repeated identical drag frames keep identical bounds: " + prev + " vs " + now);
			prev = now;
		}
		// Back and forth through the same pointer positions reproduces the same bounds.
		a.resizeTo(289, 200);
		String back = TestSupport.boundsOf(a) + " | " + TestSupport.boundsOf(b);
		a.resizeTo(329, 200);
		a.resizeTo(289, 200);
		TestSupport.check(back.equals(TestSupport.boundsOf(a) + " | " + TestSupport.boundsOf(b)), "Returning to a pointer position reproduces the same wall position");
		a.resizeTo(309, 200);
		a.endResize();
		TestSupport.check(a.panelW() == 210 && b.panelX() == 310 && b.panelW() == 190, "Wall returns to its press position when the pointer returns: " + TestSupport.boundsOf(a));
		// Minimum widths on both sides stop the seam cleanly.
		a.beginResize(R, 309, 200);
		a.resizeTo(309 + 1000, 200);
		a.resizeTo(309 + 1200, 200);
		a.endResize();
		TestSupport.check(b.panelW() == 90 && a.panelX() + a.panelW() == b.panelX() && b.panelX() + b.panelW() == 500,
			"Shared seam stops when the right panel reaches its minimum width: b.w=" + b.panelW());
		b.beginResize(L, b.panelX() + 1, 200);
		b.resizeTo(b.panelX() + 1 - 1000, 200);
		b.endResize();
		TestSupport.check(a.panelW() == 80 && b.panelX() == 180 && a.panelX() + a.panelW() == b.panelX() && b.panelX() + b.panelW() == 500,
			"Shared seam stops when the left panel reaches its minimum width: a.w=" + a.panelW() + " b.x=" + b.panelX());

		// 2. Shared horizontal seam between stacked docked panels.
		CompactUi.DockDesktop d2 = CompactUi.dockDesktop();
		d2.setSize(800, 600);
		CompactUi.DockPanel top = d2.addPanel("top", "TOP", 50, 50, 300, 200, true);
		CompactUi.DockPanel bot = d2.addPanel("bot", "BOTTOM", 50, 250, 300, 200, false);
		top.beginResize(B, 200, 249);
		top.resizeTo(200, 289);
		top.endResize();
		TestSupport.check(top.panelH() == 240 && bot.panelY() == 290 && bot.panelH() == 160 && bot.panelY() + bot.panelH() == 450,
			"Dragging the top panel's bottom edge moves the shared horizontal seam: top.h=" + top.panelH()
				+ " bot.y=" + bot.panelY() + " bot.h=" + bot.panelH());
		bot.beginResize(T, 200, 291);
		bot.resizeTo(200, 261);
		bot.endResize();
		TestSupport.check(top.panelY() + top.panelH() == 260 && bot.panelY() == 260 && bot.panelH() == 190,
			"Dragging the bottom panel's top edge moves the shared horizontal seam back: bot.y=" + bot.panelY());

		// 3. T-junction: two side-by-side panes above one wide bottom console pane.
		CompactUi.DockDesktop d3 = CompactUi.dockDesktop();
		d3.setSize(1000, 700);
		CompactUi.DockPanel ed = d3.addPanel("ed", "EDITOR", 0, 0, 600, 500, true);
		CompactUi.DockPanel rt = d3.addPanel("rt", "RUNTIME", 600, 0, 400, 500, false);
		CompactUi.DockPanel co = d3.addPanel("co", "CONSOLE", 0, 500, 1000, 200, false);
		ed.beginResize(B, 300, 499);
		TestSupport.check(ed.resizeTargets().size() == 3, "T-junction press locks all three panels on the horizontal wall, got " + ed.resizeTargets().size());
		ed.resizeTo(300, 459);
		ed.endResize();
		TestSupport.check(ed.panelH() == 460 && rt.panelH() == 460 && co.panelY() == 460 && co.panelH() == 240,
			"T-junction: dragging the editor bottom edge moves the runtime bottom and console top together: ed.h="
				+ ed.panelH() + " rt.h=" + rt.panelH() + " co.y=" + co.panelY() + " co.h=" + co.panelH());
		co.beginResize(T, 800, 461);
		co.resizeTo(800, 491);
		co.endResize();
		TestSupport.check(ed.panelH() == 490 && rt.panelH() == 490 && co.panelY() == 490 && co.panelH() == 210,
			"T-junction: dragging the console top edge moves both panes above it: ed.h=" + ed.panelH()
				+ " rt.h=" + rt.panelH() + " co.y=" + co.panelY());
		rt.beginResize(B, 800, 489);
		rt.resizeTo(800, 509);
		rt.endResize();
		TestSupport.check(ed.panelY() + ed.panelH() == 510 && rt.panelY() + rt.panelH() == 510 && co.panelY() == 510,
			"T-junction: dragging the runtime bottom edge keeps the whole seam flush: rt.bottom="
				+ (rt.panelY() + rt.panelH()) + " co.y=" + co.panelY());
		// Vertical seam of the T: editor right / runtime left, above the console.
		ed.beginResize(R, 599, 200);
		TestSupport.check(ed.resizeTargets().size() == 2 && !ed.resizeTargets().contains(co),
			"Vertical wall press locks editor + runtime only, got " + ed.resizeTargets().size());
		ed.resizeTo(649, 200);
		ed.endResize();
		TestSupport.check(ed.panelW() == 650 && rt.panelX() == 650 && rt.panelW() == 350 && co.panelX() == 0 && co.panelW() == 1000,
			"Vertical seam between editor and runtime moves both, console unchanged: ed.w=" + ed.panelW() + " rt.x=" + rt.panelX());
		// Corner drag: vertical seam coupled, horizontal seam coupled, both move together.
		ed.beginResize(R | B, 649, 509);
		ed.resizeTo(629, 489);
		ed.resizeTo(629, 489);
		ed.endResize();
		TestSupport.check(ed.panelW() == 630 && rt.panelX() == 630 && ed.panelH() == 490 && rt.panelH() == 490 && co.panelY() == 490,
			"Corner drag moves the coupled vertical and horizontal seams together: ed=" + ed.panelW() + "x" + ed.panelH()
				+ " rt.x=" + rt.panelX() + " co.y=" + co.panelY());
		TestSupport.check(ed.panelX() + ed.panelW() == rt.panelX() && ed.panelY() + ed.panelH() == co.panelY() && rt.panelY() + rt.panelH() == co.panelY(),
			"Corner drag leaves zero gaps and zero overlaps at the T-junction");

		// 4. Free (undocked) edge: only that panel resizes, and it still snaps magnetically.
		CompactUi.DockDesktop d4 = CompactUi.dockDesktop();
		d4.setSize(800, 600);
		CompactUi.DockPanel p = d4.addPanel("p", "FREE", 100, 100, 200, 120, true);
		CompactUi.DockPanel n = d4.addPanel("n", "NEAR", 400, 100, 150, 120, false);
		p.beginResize(R, 300, 160);
		TestSupport.check(p.resizeTargets().size() == 1 && p.resizeTargets().contains(p), "Free edge press locks only the dragged panel");
		p.resizeTo(330, 160);
		p.endResize();
		TestSupport.check(p.panelW() == 230 && n.panelX() == 400 && n.panelW() == 150,
			"Free edge drag resizes only the dragged panel: p.w=" + p.panelW());
		p.beginResize(R, 330, 160);
		p.resizeTo(396, 160);
		p.endResize();
		TestSupport.check(p.panelX() + p.panelW() == 400 && n.panelX() == 400 && n.panelW() == 150,
			"Free edge still snaps magnetically to the neighbour without moving it: right=" + (p.panelX() + p.panelW()));
		// Panels 3px apart are not docked flush: dragging one edge leaves the other alone.
		CompactUi.DockDesktop d5 = CompactUi.dockDesktop();
		d5.setSize(800, 600);
		CompactUi.DockPanel g1 = d5.addPanel("g1", "G1", 100, 100, 200, 120, true);
		CompactUi.DockPanel g2 = d5.addPanel("g2", "G2", 303, 100, 150, 120, false);
		g1.beginResize(R, 300, 160);
		g1.resizeTo(320, 160);
		g1.endResize();
		TestSupport.check(g1.panelW() == 220 && g2.panelX() == 303 && g2.panelW() == 150,
			"Panels separated by a 3px gap are not coupled: g1.w=" + g1.panelW() + " g2.x=" + g2.panelX());
		System.out.println("[PASS] Docked-edge coupled resize: shared vertical/horizontal seams (incl. T-junctions and corner drags) move every connected panel together with zero gap/overlap, stop at minimum sizes, never drift across repeated drag frames, and free edges keep single-panel resize + magnetic snapping");
	}

	static void verifySingleTargetDispatch() {
		final int DOWN = java.awt.event.MouseEvent.BUTTON1_DOWN_MASK;

		// 1. Dragging a child slider near the panel's right edge only changes the slider.
		CompactUi.DockDesktop d = CompactUi.dockDesktop();
		d.setSize(800, 600);
		CompactUi.DockPanel p = d.addPanel("p", "CONTROLS", 100, 100, 200, 160, true);
		CompactUi.DockPanel q = d.addPanel("q", "SIDE", 300, 100, 200, 160, false);
		CompactUi.Slider vol = p.slider(200 - 16, 40, 16, 100, 0.5, null);
		String pBefore = TestSupport.boundsOf(p), qBefore = TestSupport.boundsOf(q);
		// Slider spans panel x 184..200, inside the 7px right resize grip.
		TestSupport.check(p.getComponentAt(196, 90) != p, "Slider near the panel edge keeps its own mouse events (grip does not steal them)");
		TestSupport.check(p.getComponentAt(196, 30) == p, "Empty grip area still belongs to the panel for resizing");
		java.awt.Component hit = TestSupport.routeMouse(d, java.awt.event.MouseEvent.MOUSE_PRESSED, 100 + 192, 100 + 90, DOWN);
		TestSupport.check(hit == vol, "Press on the edge slider is delivered to the slider, got " + hit.getClass().getSimpleName());
		double v0 = vol.value();
		TestSupport.routeMouse(d, java.awt.event.MouseEvent.MOUSE_DRAGGED, 100 + 192, 100 + 60, DOWN);
		TestSupport.routeMouse(d, java.awt.event.MouseEvent.MOUSE_DRAGGED, 100 + 192, 100 + 50, DOWN);
		TestSupport.routeMouse(d, java.awt.event.MouseEvent.MOUSE_RELEASED, 100 + 192, 100 + 50, 0);
		TestSupport.check(vol.value() != v0, "Dragging the slider changes its value: " + v0 + " -> " + vol.value());
		TestSupport.check(pBefore.equals(TestSupport.boundsOf(p)) && qBefore.equals(TestSupport.boundsOf(q)),
			"Dragging a slider near the panel edge leaves every panel's X/Y/W/H untouched: " + pBefore + " -> " + TestSupport.boundsOf(p));
		TestSupport.check(!p.isResizing() && d.activeInteraction() == null, "No panel resize/move session remains after a control drag");

		// Button near the left edge: pressing/dragging it must not move the panel.
		p.button(0, 100, 30, 18, "EDGE", null);
		pBefore = TestSupport.boundsOf(p);
		TestSupport.dragGesture(d, 100 + 3, 100 + 108, new int[][]{{100 + 20, 100 + 120}, {100 + 40, 100 + 130}});
		TestSupport.check(pBefore.equals(TestSupport.boundsOf(p)), "Dragging a button on the left grip leaves the panel untouched: " + TestSupport.boundsOf(p));

		// 2. Real mouse gesture on a docked wall resizes the whole wall.
		// Right edge of p at desktop x=300 (grip), y away from the slider.
		TestSupport.dragGesture(d, 299, 100 + 20, new int[][]{{309, 120}, {319, 120}, {319, 120}});
		TestSupport.check(p.panelW() == 220 && q.panelX() == 320 && q.panelW() == 180,
			"Mouse drag on the docked wall between p and q moves both panels: p=" + TestSupport.boundsOf(p) + " q=" + TestSupport.boundsOf(q));
		TestSupport.check(p.panelX() + p.panelW() == q.panelX(), "Docked wall stays flush after mouse drag");

		// 3. Title-bar drag moves the single cluster; panels outside stay put.
		CompactUi.DockDesktop d2 = CompactUi.dockDesktop();
		d2.setSize(800, 600);
		CompactUi.DockPanel m1 = d2.addPanel("m1", "ANCHOR", 40, 40, 200, 100, true);
		CompactUi.DockPanel m2 = d2.addPanel("m2", "DOCKED", 240, 40, 150, 100, false);
		CompactUi.DockPanel lone = d2.addPanel("lone", "LONE", 500, 400, 120, 80, false);
		m2.dockRight(m1);
		String loneBefore = TestSupport.boundsOf(lone);
		TestSupport.routeMouse(d2, java.awt.event.MouseEvent.MOUSE_PRESSED, 100, 48, DOWN);
		CompactUi.DockDesktop.InteractionSession s = d2.activeInteraction();
		TestSupport.check(s != null && s.kind() == CompactUi.DockDesktop.InteractionKind.MOVE && s.targets().contains(m1) && s.targets().contains(m2) && !s.targets().contains(lone),
			"Title-bar press locks exactly the docked cluster {m1, m2}");
		for (int i = 1; i <= 5; i++) TestSupport.routeMouse(d2, java.awt.event.MouseEvent.MOUSE_DRAGGED, 100 + 10 * i, 48 + 6 * i, DOWN);
		for (int i = 0; i < 4; i++) TestSupport.routeMouse(d2, java.awt.event.MouseEvent.MOUSE_DRAGGED, 150, 78, DOWN);
		TestSupport.routeMouse(d2, java.awt.event.MouseEvent.MOUSE_RELEASED, 150, 78, 0);
		TestSupport.check(m1.panelX() == 90 && m1.panelY() == 70 && m2.panelX() == 290 && m2.panelY() == 70,
			"Cluster moves rigidly by the pointer delta: m1=" + TestSupport.boundsOf(m1) + " m2=" + TestSupport.boundsOf(m2));
		TestSupport.check(loneBefore.equals(TestSupport.boundsOf(lone)), "Panel outside the moving cluster is untouched");
		TestSupport.check(d2.activeInteraction() == null, "Mouse release clears the locked move cluster");
		// Returning the pointer to the press point restores the press-time positions exactly.
		TestSupport.dragGesture(d2, 150, 78, new int[][]{{170, 90}, {150, 78}});
		TestSupport.check(m1.panelX() == 90 && m1.panelY() == 70 && m2.panelX() == 290 && m2.panelY() == 70,
			"Move is computed from the press origin: returning the pointer restores positions: m1=" + TestSupport.boundsOf(m1));
		System.out.println("[PASS] Single-target-set dispatch: child-control drags (incl. controls on a resize grip) never move or resize panels, docked-wall mouse drags resize the whole wall, and title-bar drags move exactly one locked cluster");
	}
}
