package project;

import compactui.CompactUi;
import studio.StudioApp;
import studio.StudioContext;

import javax.swing.JComponent;
import java.awt.Dimension;
import java.awt.Graphics2D;

/**
 * Minimal, empty CompactUi starter application: one dockable panel on a DockDesktop.
 * Iterate from here.
 */
public final class BlankApp implements StudioApp {
	private StudioContext ctx;
	private CompactUi.DockDesktop desktop;
	private CompactUi.DockPanel mainPanel;

	@Override
	public void init(StudioContext ctx) {
		this.ctx = ctx;
		buildUi();
	}

	private void buildUi() {
		desktop = CompactUi.dockDesktop();
		desktop.setPreferredSize(new Dimension(UiLayout.WINDOW_WIDTH, UiLayout.WINDOW_HEIGHT));

		// Single empty primary panel; add widgets and further panels here.
		mainPanel = desktop.addPanel("main", UiLayout.WINDOW_TITLE, 8, 8, 240, 140, true);
	}

	@Override
	public void step(double dt) {
	}

	@Override
	public void render(Graphics2D g, int w, int h) {
		if (desktop == null) {
			return;
		}
		desktop.setSize(Math.max(w, UiLayout.WINDOW_WIDTH), Math.max(h, UiLayout.WINDOW_HEIGHT));
		CompactUi.layoutTree(desktop);
		desktop.printAll(g);
	}

	@Override
	public JComponent createView() {
		return desktop;
	}

	public CompactUi.DockDesktop desktop() {
		return desktop;
	}

	public CompactUi.DockPanel mainPanel() {
		return mainPanel;
	}

	@Override
	public String statusLine() {
		return UiLayout.WINDOW_TITLE;
	}
}
