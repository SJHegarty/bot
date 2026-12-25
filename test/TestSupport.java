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
 * Shared assertions and mouse/file helpers for the CompactUi Studio test suites.
 */
final class TestSupport {

	private TestSupport() {}

	/** Sends a mouse event to whichever component Swing would pick at a desktop point. */
	static java.awt.Component routeMouse(CompactUi.DockDesktop d, int id, int dx, int dy, int mods) {
		java.awt.Component target = javax.swing.SwingUtilities.getDeepestComponentAt(d, dx, dy);
		if (target == null) target = d;
		java.awt.Point pt = javax.swing.SwingUtilities.convertPoint(d, new java.awt.Point(dx, dy), target);
		int button = id == java.awt.event.MouseEvent.MOUSE_MOVED ? java.awt.event.MouseEvent.NOBUTTON : java.awt.event.MouseEvent.BUTTON1;
		target.dispatchEvent(new java.awt.event.MouseEvent(target, id, System.currentTimeMillis(), mods, pt.x, pt.y, dx, dy, 1, false, button));
		return target;
	}

	/** Like Swing, drags and the release go to the component that received the press. */
	static void sendTo(CompactUi.DockDesktop d, java.awt.Component target, int id, int dx, int dy, int mods) {
		java.awt.Point pt = javax.swing.SwingUtilities.convertPoint(d, new java.awt.Point(dx, dy), target);
		int button = id == java.awt.event.MouseEvent.MOUSE_RELEASED ? java.awt.event.MouseEvent.BUTTON1 : java.awt.event.MouseEvent.BUTTON1;
		target.dispatchEvent(new java.awt.event.MouseEvent(target, id, System.currentTimeMillis(), mods, pt.x, pt.y, dx, dy, 1, false, button));
	}

	static void dragGesture(CompactUi.DockDesktop d, int x0, int y0, int[][] path) {
		java.awt.Component pressed = TestSupport.routeMouse(d, java.awt.event.MouseEvent.MOUSE_PRESSED, x0, y0, java.awt.event.MouseEvent.BUTTON1_DOWN_MASK);
		for (int[] pt : path) TestSupport.sendTo(d, pressed, java.awt.event.MouseEvent.MOUSE_DRAGGED, pt[0], pt[1], java.awt.event.MouseEvent.BUTTON1_DOWN_MASK);
		int[] last = path[path.length - 1];
		TestSupport.sendTo(d, pressed, java.awt.event.MouseEvent.MOUSE_RELEASED, last[0], last[1], 0);
	}

	static void deleteRecursive(Path p) {
		try {
			if (Files.isDirectory(p)) {
				try (var s = Files.list(p)) {
					for (Path child : s.toList()) TestSupport.deleteRecursive(child);
				}
			}
			Files.deleteIfExists(p);
		} catch (Exception ignored) {
		}
	}

	static void check(boolean condition, String msg) {
		if (!condition) {
			throw new AssertionError("FAILED: " + msg);
		}
	}

	static String boundsOf(CompactUi.DockPanel p) {
		return p.panelX() + "," + p.panelY() + " " + p.panelW() + "x" + p.panelH();
	}

}
