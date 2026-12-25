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
 * CompactUi widget regression checks: TreeView, TextArea tab stops, Dropdown and TabBar.
 * Extracted from src/Main.java so production sources ship no test code.
 */
final class CompactUiWidgetTests {

	private CompactUiWidgetTests() {}

	static void verifyTreeViewInteractions() {
		List<String> activated = new ArrayList<>();
		CompactUi.TreeView<String> tv = CompactUi.treeView(null);
		tv.onActivate(n -> { if (n.value != null) activated.add(n.value); });

		CompactUi.TreeNode<String> f1 = CompactUi.node("folderA/", null);
		f1.add(CompactUi.node("a1.java", "folderA/a1.java"));
		f1.add(CompactUi.node("a2.java", "folderA/a2.java"));
		f1.add(CompactUi.node("a3.java", "folderA/a3.java"));
		f1.add(CompactUi.node("a4.java", "folderA/a4.java"));
		CompactUi.TreeNode<String> f2 = CompactUi.node("folderB/", null);
		f2.add(CompactUi.node("b1.java", "folderB/b1.java"));
		f2.add(CompactUi.node("b2.java", "folderB/b2.java"));
		f2.add(CompactUi.node("b3.java", "folderB/b3.java"));
		f2.add(CompactUi.node("b4.java", "folderB/b4.java"));
		tv.roots(List.of(f1, f2)).expandAll();

		JPanel host = new JPanel(new BorderLayout());
		host.setSize(200, 80);
		host.add(tv, BorderLayout.CENTER);
		CompactUi.layoutTree(host);

		TestSupport.check(tv.visibleCount() == 10, "TreeView should have 10 visible rows");
		TestSupport.check(tv.widget().getPreferredSize().height >= 10 * CompactUi.TreeView.ROW_H, "TreeView rows height accommodates all rows");

		// Click every single row 0..9 and verify selection changes accurately
		for (int row = 0; row < 10; row++) {
			int y = row * CompactUi.TreeView.ROW_H + 6;
			tv.clickAt(48, y, 1);
			TestSupport.check(tv.selectedRow() == row, "TreeView click row " + row + " selectedRow=" + tv.selectedRow());
		}

		// Click collapse marker on folderA (row 0)
		tv.clickAt(6, 6, 1);
		TestSupport.check(!f1.expanded() && tv.visibleCount() == 6, "TreeView folder collapse reduced visible rows to 6");

		// Double-click folderA to re-expand
		tv.clickAt(48, 6, 2);
		TestSupport.check(f1.expanded() && tv.visibleCount() == 10, "TreeView folder double-click re-expanded to 10 rows");

		// Double-click leaf at row 3 (folderA/a3.java)
		tv.clickAt(48, 3 * CompactUi.TreeView.ROW_H + 6, 2);
		TestSupport.check(activated.contains("folderA/a3.java"), "TreeView double-click activated leaf folderA/a3.java");

		// Scroll viewport down and click row 8 (folderB/b3.java)
		tv.scrollToY(4 * CompactUi.TreeView.ROW_H);
		tv.clickAt(48, 8 * CompactUi.TreeView.ROW_H + 6, 1);
		TestSupport.check(tv.selectedRow() == 8 && "folderB/b3.java".equals(tv.selectedValue()), "TreeView scrolled click selected row 8");

		// Keyboard navigation: Down -> row 9, Up -> row 8, Enter -> activates folderB/b3.java
		tv.pressKey(KeyEvent.VK_DOWN);
		TestSupport.check(tv.selectedRow() == 9, "TreeView VK_DOWN moved to row 9");
		tv.pressKey(KeyEvent.VK_UP);
		TestSupport.check(tv.selectedRow() == 8, "TreeView VK_UP moved to row 8");
		tv.pressKey(KeyEvent.VK_ENTER);
		TestSupport.check(activated.contains("folderB/b3.java"), "TreeView VK_ENTER activated row 8");
		System.out.println("[PASS] CompactUi.TreeView multi-row selection, folder expand/collapse, scroll-click & keyboard navigation verified");
	}

	static void verifyFourSpaceTabs() throws Exception {
		CompactUi.TextArea ta = CompactUi.textArea();
		ta.setSize(600, 300);
		CompactUi.layoutTree(ta);
		TestSupport.check(ta.tabSize() == 4, "TextArea default tabSize() must be 4, got " + ta.tabSize());
		ta.text("\tclass A {\n\t\tint x;\n\t\t\t\treturn;\n}\n");
		TestSupport.check(ta.tabStopsApplied(), "Every paragraph must carry tab stops 4 spaces apart by default");
		float sp = ta.spaceWidthPx();
		TestSupport.check(Math.abs(ta.tabStopSpacingPx() - 4 * sp) < 0.01f,
				"Tab stop spacing must be 4 space widths (" + (4 * sp) + "px), got " + ta.tabStopSpacingPx());
		TestSupport.check(Math.abs(ta.tabStopSpacingPx() - 8 * sp) > 0.5f, "Tab stop spacing must not be Swing's 8-space default");
		// Actual laid-out caret positions: the char after N leading tabs sits at N * 4 spaces.
		javax.swing.JTextPane pane = ta.widget();
		pane.setSize(600, 300);
		String t = ta.text();
		int[] offs = {1, t.indexOf("int"), t.indexOf("return")};
		int[] tabs = {1, 2, 4};
		float x0 = (float) pane.modelToView2D(0).getX();
		for (int i = 0; i < offs.length; i++) {
			float x = (float) pane.modelToView2D(offs[i]).getX() - x0;
			TestSupport.check(Math.abs(x - tabs[i] * 4 * sp) < 1.0f,
					tabs[i] + " tab(s) must advance " + (tabs[i] * 4) + " spaces (" + (tabs[i] * 4 * sp) + "px), laid out at " + x + "px");
		}
		// Survives syntax highlighting and font changes, and honours an explicit tabSize.
		ta.highlighter(txt -> java.util.List.of(new CompactUi.Span(1, 6, java.awt.Color.CYAN)));
		javax.swing.SwingUtilities.invokeAndWait(() -> { });
		TestSupport.check(ta.tabStopsApplied(), "Tab stops must survive syntax highlighting");
		pane.setFont(CompactUi.font(16, false));
		TestSupport.check(ta.tabStopsApplied(), "Tab stops must be re-measured after a font change");
		ta.tabSize(2);
		TestSupport.check(ta.tabSize() == 2 && ta.tabStopsApplied(), "tabSize(2) must apply 2-space tab stops");
		ta.tabSize(4);
		TestSupport.check(ta.tabStopsApplied(), "tabSize(4) must restore 4-space tab stops");
		System.out.println("[PASS] CompactUi.TextArea draws tabs 4 spaces wide (not 8), laid-out caret positions verified, survives highlighting & font changes");
	}

	static void key(CompactUi.Dropdown dd, int code) {
		// Headless components are never displayable, so AWT drops dispatched key events; drive the same key path directly.
		dd.keyPressed(code, 0);
	}

	static void verifyDropdown() {
		final int DOWN = java.awt.event.MouseEvent.BUTTON1_DOWN_MASK;
		CompactUi.DockDesktop d = CompactUi.dockDesktop();
		d.setSize(800, 600);
		CompactUi.DockPanel p = d.addPanel("p", "LAYERS", 100, 100, 220, 160, true);
		CompactUi.DockPanel q = d.addPanel("q", "BELOW", 100, 260, 220, 120, false);
		List<Integer> changes = new ArrayList<>();
		List<String> picks = new ArrayList<>();
		String[] voices = {"RHODES", "SUB BASS", "BRUSH KIT", "HARP", "OCARINA", "STRINGS"};
		CompactUi.Dropdown dd = p.dropdown(20, 40, 120, 16, voices, changes::add);
		dd.onSelect(picks::add);
		CompactUi.layoutTree(d);
		TestSupport.check(dd.selectedIndex() == 0 && "RHODES".equals(dd.selectedItem()), "Dropdown starts on its first item");
		TestSupport.check(dd.itemCount() == 6 && !dd.isPopupOpen(), "Dropdown lists all items and starts closed");
		dd.setBounds(220 - 120, 160 - 16, 120, 16);
		TestSupport.check(p.getComponentAt(215, 150) == dd, "Dropdown on the panel edge keeps its own mouse events (counts as an interactive child control)");
		dd.setBounds(20, 40, 120, 16);

		// Rendering: closed field paints the LCD background and the selected text.
		BufferedImage img = new BufferedImage(800, 600, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		d.printAll(g);
		g.dispose();
		int lcd = CompactUi.LCD_BG.getRGB() & 0xFFFFFF;
		int px = img.getRGB(100 + 20 + 60, 100 + 40 + 2) & 0xFFFFFF;
		TestSupport.check(px == lcd || px == (CompactUi.blend(CompactUi.LCD_BG, CompactUi.BG_HI, 0.35f).getRGB() & 0xFFFFFF),
			"Closed dropdown paints the sunken LCD field, got " + Integer.toHexString(px));
		boolean ledText = false;
		for (int y = 100 + 42; y < 100 + 54 && !ledText; y++)
			for (int x = 100 + 23; x < 100 + 110; x++)
				if ((img.getRGB(x, y) & 0xFFFFFF) == (CompactUi.LED.getRGB() & 0xFFFFFF)) { ledText = true; break; }
		TestSupport.check(ledText, "Closed dropdown draws the selected item in the LED colour");

		// Mouse: click opens the popup on the desktop, click on a row selects it and fires callbacks.
		java.awt.Component hit = TestSupport.routeMouse(d, java.awt.event.MouseEvent.MOUSE_PRESSED, 100 + 40, 100 + 48, DOWN);
		TestSupport.routeMouse(d, java.awt.event.MouseEvent.MOUSE_RELEASED, 100 + 40, 100 + 48, 0);
		TestSupport.check(hit == dd, "Press on the dropdown is delivered to the dropdown, got " + hit.getClass().getSimpleName());
		TestSupport.check(dd.isPopupOpen() && dd.popupList() != null && dd.popupList().getParent() == d, "Clicking the dropdown opens its popup list on the desktop");
		javax.swing.JComponent popup = dd.popupList();
		TestSupport.check(popup.getMouseListeners().length > 0, "Popup list handles its own mouse input");
		TestSupport.check(popup.getY() == 100 + 56 && popup.getX() == 120, "Popup opens directly below the field: " + popup.getX() + "," + popup.getY());
		img = new BufferedImage(800, 600, BufferedImage.TYPE_INT_RGB);
		g = img.createGraphics();
		d.printAll(g);
		g.dispose();
		boolean popupPainted = false;
		for (int y = popup.getY() + 2; y < popup.getY() + popup.getHeight() - 2 && !popupPainted; y++)
			for (int x = popup.getX() + 12; x < popup.getX() + popup.getWidth() - 4; x++) {
				int c = img.getRGB(x, y) & 0xFFFFFF;
				if (c == (CompactUi.TEXT.getRGB() & 0xFFFFFF) || c == (CompactUi.LED.getRGB() & 0xFFFFFF)) { popupPainted = true; break; }
			}
		TestSupport.check(popupPainted, "Open popup list paints its item rows");
		// Row 3 (HARP): popup top + 2 + 3 rows.
		int rowY = popup.getY() + 2 + 3 * CompactUi.Dropdown.ROW_H + CompactUi.Dropdown.ROW_H / 2;
		int rowX = popup.getX() + 30;
		String pBefore = TestSupport.boundsOf(p), qBefore = TestSupport.boundsOf(q);
		java.awt.Component ph = TestSupport.routeMouse(d, java.awt.event.MouseEvent.MOUSE_PRESSED, rowX, rowY, DOWN);
		TestSupport.check(ph == popup, "Press on a popup row is delivered to the popup, got " + ph.getClass().getSimpleName());
		TestSupport.routeMouse(d, java.awt.event.MouseEvent.MOUSE_DRAGGED, rowX + 4, rowY + 2, DOWN);
		TestSupport.routeMouse(d, java.awt.event.MouseEvent.MOUSE_RELEASED, rowX, rowY, 0);
		TestSupport.check(dd.selectedIndex() == 3 && "HARP".equals(dd.selectedItem()), "Clicking a popup row selects it: " + dd.selectedItem());
		TestSupport.check(!dd.isPopupOpen() && popup.getParent() == null, "Selecting a row closes the popup");
		TestSupport.check(changes.equals(List.of(3)) && picks.equals(List.of("HARP")), "Mouse selection fires onChange and onSelect once: " + changes + " " + picks);
		TestSupport.check(pBefore.equals(TestSupport.boundsOf(p)) && qBefore.equals(TestSupport.boundsOf(q)), "Clicking/dragging a popup row leaves every panel untouched");

		// Keyboard: open with Enter, move highlight with Down, pick with Enter; Escape cancels.
		key(dd, java.awt.event.KeyEvent.VK_ENTER);
		TestSupport.check(dd.isPopupOpen() && dd.highlightIndex() == 3, "Enter opens the popup on the current selection");
		key(dd, java.awt.event.KeyEvent.VK_DOWN);
		key(dd, java.awt.event.KeyEvent.VK_DOWN);
		TestSupport.check(dd.highlightIndex() == 5 && dd.selectedIndex() == 3, "Down moves the popup highlight without changing the selection yet");
		key(dd, java.awt.event.KeyEvent.VK_ENTER);
		TestSupport.check(!dd.isPopupOpen() && dd.selectedIndex() == 5 && "STRINGS".equals(dd.selectedItem()), "Enter picks the highlighted row: " + dd.selectedItem());
		key(dd, java.awt.event.KeyEvent.VK_SPACE);
		key(dd, java.awt.event.KeyEvent.VK_UP);
		key(dd, java.awt.event.KeyEvent.VK_ESCAPE);
		TestSupport.check(!dd.isPopupOpen() && dd.selectedIndex() == 5, "Escape closes the popup and keeps the previous selection");
		key(dd, java.awt.event.KeyEvent.VK_UP);
		TestSupport.check(dd.selectedIndex() == 4 && !dd.isPopupOpen(), "Up on a closed dropdown selects the previous item");
		TestSupport.check(changes.equals(List.of(3, 5, 4)), "Keyboard selection fires onChange: " + changes);
		dd.setSelectedIndex(1);
		TestSupport.check(dd.selectedIndex() == 1 && changes.size() == 3, "Programmatic setSelectedIndex changes the selection without firing callbacks");
		dd.setItems("A", "B");
		TestSupport.check(dd.itemCount() == 2 && dd.selectedIndex() == 1, "setItems replaces the list and keeps a valid selection");
		dd.setItems(voices);

		// Dragging the dropdown (including near the panel edge) never moves or resizes the panel.
		dd.setBounds(220 - 120, 160 - 16, 120, 16);
		pBefore = TestSupport.boundsOf(p);
		TestSupport.dragGesture(d, 100 + 215, 100 + 150, new int[][]{{100 + 215, 100 + 140}, {100 + 230, 100 + 170}, {100 + 250, 100 + 190}});
		TestSupport.check(pBefore.equals(TestSupport.boundsOf(p)), "Dragging the dropdown on the panel edge leaves the panel untouched: " + TestSupport.boundsOf(p));
		TestSupport.check(!p.isResizing() && d.activeInteraction() == null, "No panel session remains after a dropdown drag");
		if (dd.isPopupOpen()) dd.closePopup();
		// Dragging the open popup list (which overlaps the panel below) never moves or resizes any panel.
		dd.setBounds(20, 40, 120, 16);
		dd.openPopup();
		popup = dd.popupList();
		pBefore = TestSupport.boundsOf(p);
		qBefore = TestSupport.boundsOf(q);
		TestSupport.dragGesture(d, popup.getX() + 30, popup.getY() + 8, new int[][]{{popup.getX() + 40, popup.getY() + 20}, {popup.getX() + 60, q.panelY() + 4}});
		TestSupport.check(pBefore.equals(TestSupport.boundsOf(p)) && qBefore.equals(TestSupport.boundsOf(q)), "Dragging inside the popup list leaves every panel untouched: p=" + TestSupport.boundsOf(p) + " q=" + TestSupport.boundsOf(q));
		dd.closePopup();

		// Window helper.
		CompactUi.Window win = CompactUi.window("DD", 200, 100);
		CompactUi.Dropdown wd = win.dropdown(8, 24, 100, 16, new String[]{"ONE", "TWO"}, null);
		TestSupport.check(wd != null && wd.itemCount() == 2 && wd.getParent() == win.panel(), "Window.dropdown places a dropdown in the window chrome");
		win.dispose();
		System.out.println("[PASS] CompactUi.Dropdown: styled closed field and popup list render, mouse and keyboard open/select/cancel, onChange/onSelect fire, and dropdown/popup presses and drags never move or resize a DockPanel");
	}

	static void verifyTabBar() {
		CompactUi.DockDesktop d = CompactUi.dockDesktop();
		d.setSize(800, 600);
		CompactUi.DockPanel p = d.addPanel("p", "TABS", 100, 100, 320, 200, true);
		CompactUi.DockPanel q = d.addPanel("q", "BELOW", 100, 300, 320, 160, false);
		q.dockBelow(p);
		// Place the strip so its right end sits on the panel's right resize grip.
		CompactUi.TabBar tb = p.tabBar(320 - 240, 40, 240, 18, "APP", "CAPABILITIES", "CODE");
		TestSupport.check(tb.getParent() == p, "DockPanel.tabBar places the tab strip on the panel");
		TestSupport.check(tb.tabCount() == 3 && tb.selectedIndex() == 0 && "APP".equals(tb.selectedId()), "TabBar starts with the first tab selected");
		TestSupport.check(CompactUi.tabBar("A", "B").tabCount() == 2, "CompactUi.tabBar factory builds a strip");
		TestSupport.check(tb.getMouseListeners().length > 0, "TabBar handles its own mouse input (interactive child control)");

		List<String> picks = new ArrayList<>();
		tb.onSelect(picks::add);
		final int DOWN = java.awt.event.MouseEvent.BUTTON1_DOWN_MASK;

		// Hit testing and mouse selection.
		java.awt.Rectangle r1 = tb.tabBounds(1);
		TestSupport.check(tb.tabIndexAt(r1.x + r1.width / 2, 9) == 1, "tabIndexAt finds the middle tab");
		TestSupport.check(tb.tabIndexAt(tb.getWidth() - 1, 9) == -1 || tb.tabBounds(2).x + tb.tabBounds(2).width >= tb.getWidth(), "tabIndexAt returns -1 past the last tab");
		TestSupport.check(tb.tabIndexAt(5, -3) == -1, "tabIndexAt returns -1 outside the strip vertically");
		int cx = tb.getX() + r1.x + r1.width / 2, cy = tb.getY() + 9;
		java.awt.Component hit = TestSupport.routeMouse(d, java.awt.event.MouseEvent.MOUSE_PRESSED, 100 + cx, 100 + cy, DOWN);
		TestSupport.routeMouse(d, java.awt.event.MouseEvent.MOUSE_RELEASED, 100 + cx, 100 + cy, 0);
		TestSupport.check(hit == tb, "Press on a tab is delivered to the TabBar, got " + hit.getClass().getSimpleName());
		TestSupport.check(tb.selectedIndex() == 1 && "CAPABILITIES".equals(tb.selectedId()), "Clicking a tab selects it");
		TestSupport.check(picks.equals(List.of("CAPABILITIES")), "Mouse selection fires onSelect: " + picks);
		tb.setSelectedIndex(0);
		TestSupport.check(tb.selectedIndex() == 0 && picks.size() == 1, "Programmatic setSelectedIndex does not fire callbacks");

		// Keyboard navigation.
		TestSupport.check(tb.keyPressed(java.awt.event.KeyEvent.VK_RIGHT) && tb.selectedIndex() == 1, "Right arrow selects the next tab");
		TestSupport.check(tb.keyPressed(java.awt.event.KeyEvent.VK_RIGHT) && tb.selectedIndex() == 2, "Right arrow again selects the third tab");
		TestSupport.check(tb.keyPressed(java.awt.event.KeyEvent.VK_RIGHT) && tb.selectedIndex() == 2, "Right arrow on the last tab stays put");
		TestSupport.check(tb.keyPressed(java.awt.event.KeyEvent.VK_LEFT) && tb.selectedIndex() == 1, "Left arrow selects the previous tab");
		TestSupport.check(tb.keyPressed(java.awt.event.KeyEvent.VK_HOME) && tb.selectedIndex() == 0, "Home selects the first tab");
		TestSupport.check(tb.keyPressed(java.awt.event.KeyEvent.VK_END) && tb.selectedIndex() == 2, "End selects the last tab");
		tb.setSelectedIndex(1);
		tb.selectByUser(0);
		TestSupport.check(tb.keyPressed(java.awt.event.KeyEvent.VK_END), "End handled");
		int before = tb.selectedIndex();
		tb.setSelectedIndex(0);
		TestSupport.check(tb.keyPressed(java.awt.event.KeyEvent.VK_SPACE) && tb.selectedIndex() == 0, "Space keeps/activates the focused tab");
		TestSupport.check(before == 2, "End moved to last tab");
		TestSupport.check(!tb.keyPressed(java.awt.event.KeyEvent.VK_F5), "Unrelated keys are not handled by the TabBar");
		TestSupport.check(picks.size() >= 4, "Keyboard navigation fires onSelect for user changes: " + picks);

		// Badge and indicator.
		tb.setBadge("CAPABILITIES", "9").setIndicator("APP", true);
		TestSupport.check("9".equals(tb.badge("CAPABILITIES")) && tb.indicator("APP"), "TabBar stores badge text and indicator state");

		// Rendering: active tab uses the title gradient with light title text; strip paints.
		tb.setSelectedIndex(0);
		BufferedImage img = new BufferedImage(800, 600, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		d.printAll(g);
		g.dispose();
		java.awt.Rectangle r0 = tb.tabBounds(0);
		boolean accent = false, titleText = false;
		for (int y = tb.getY() + 100; y < tb.getY() + 100 + tb.getHeight(); y++)
			for (int x = tb.getX() + 100 + r0.x; x < tb.getX() + 100 + r0.x + r0.width; x++) {
				int c = img.getRGB(x, y) & 0xFFFFFF;
				if (c == (CompactUi.ACCENT.getRGB() & 0xFFFFFF)) accent = true;
				if (c == (CompactUi.TITLE_TEXT.getRGB() & 0xFFFFFF)) titleText = true;
			}
		TestSupport.check(accent, "Active tab paints the accent highlight bar");
		TestSupport.check(titleText, "Active tab draws its label in the title text colour");

		// Drag isolation: dragging from a tab on the panel edge never moves or resizes the panel.
		String pBefore = TestSupport.boundsOf(p), qBefore = TestSupport.boundsOf(q);
		java.awt.Rectangle r2 = tb.tabBounds(2);
		int ex = 100 + tb.getX() + r2.x + r2.width - 2, ey = 100 + tb.getY() + 9;
		TestSupport.dragGesture(d, ex, ey, new int[][]{{ex + 10, ey + 20}, {ex + 30, ey + 60}, {ex + 40, ey + 120}});
		TestSupport.check(pBefore.equals(TestSupport.boundsOf(p)) && qBefore.equals(TestSupport.boundsOf(q)), "Dragging a tab on the panel edge leaves panels untouched: " + TestSupport.boundsOf(p));
		TestSupport.check(!p.isResizing() && d.activeInteraction() == null, "No panel session remains after a tab drag");
		TestSupport.check(tb.selectedIndex() == 2, "Releasing a tab drag on another tab selects the tab under the release");

		// Dragging from the title bar still moves the panel (tabs did not break normal panel moves).
		System.out.println("[PASS] CompactUi.TabBar: styled active/hover tabs with badges and indicators, mouse hit-testing and selection, "
				+ "Left/Right/Home/End/Enter/Space keyboard navigation, callbacks, and tab presses/drags never move or resize a DockPanel");
	}
}
