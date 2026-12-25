package project;

import compactui.CompactUi;
import studio.StudioApp;
import studio.StudioContext;

import javax.swing.JComponent;
import java.awt.Dimension;
import java.awt.Graphics2D;

/**
 * Minimal, empty CompactUi starter application: a bare DockDesktop canvas with no panels,
 * title bars, or widgets. Iterate from here.
 */
public final class BlankApp implements StudioApp {
	private StudioContext ctx;
	private CompactUi.DockDesktop desktop;

	@Override
	public void init(StudioContext ctx) {
		this.ctx = ctx;
		buildUi();
	}

	private void buildUi() {
		// Bare empty canvas: no dock panels, title bars, or widgets. Add panels here.
		desktop = CompactUi.dockDesktop();
		desktop.setPreferredSize(new Dimension(UiLayout.WINDOW_WIDTH, UiLayout.WINDOW_HEIGHT));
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

	@Override
	public String statusLine() {
		return UiLayout.WINDOW_TITLE;
	}
}
