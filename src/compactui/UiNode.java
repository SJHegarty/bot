package compactui;

import java.util.ArrayList;
import java.util.List;

/**
 * Lightweight platform-agnostic widget base. Pure Java: no {@code java.awt} or {@code javax.swing}.
 *
 * <p>A node knows its bounds relative to its parent, lays out its children, paints itself onto a
 * {@link UiSurface}, and handles {@link UiEvent}s. Hosts embed a root node (see {@link SwingUiHost}).
 */
public abstract class UiNode {
	public int x, y, w, h;
	public UiNode parent;
	public boolean visible = true;
	protected boolean dirty = true;
	protected final List<UiNode> children = new ArrayList<>();
	private Runnable repaintRequest;

	public UiNode add(UiNode child) {
		if (child.parent != null) child.parent.children.remove(child);
		child.parent = this;
		children.add(child);
		invalidate();
		return child;
	}

	public List<UiNode> children() { return children; }

	/** Place this node at {@code (x, y)} with size {@code (w, h)} and lay out children. */
	public void layout(int x, int y, int w, int h) {
		this.x = x; this.y = y; this.w = Math.max(0, w); this.h = Math.max(0, h);
	}

	/** Paint this node (and, by convention, its children) onto {@code s}. */
	public abstract void paint(UiSurface s);

	/** Handle an event in local coordinates. Return true if handled. */
	public boolean onEvent(UiEvent e) { return false; }

	public boolean contains(int px, int py) { return px >= x && py >= y && px < x + w && py < y + h; }

	/** Topmost visible child containing parent-relative {@code (px, py)}, or null. */
	public UiNode childAt(int px, int py) {
		for (int i = children.size() - 1; i >= 0; i--) {
			UiNode c = children.get(i);
			if (c.visible && c.contains(px, py)) return c;
		}
		return null;
	}

	/**
	 * Dispatch an event given in this node's local coordinates: offer it to the deepest child under
	 * the pointer first (for pointer/wheel events), then to this node.
	 */
	public boolean dispatch(UiEvent e) {
		if (!visible) return false;
		if (e.isPointer() || e.type == UiEvent.Type.WHEEL) {
			UiNode c = childAt(e.x, e.y);
			if (c != null && c.dispatch(e.translated(c.x, c.y))) return true;
		} else {
			for (int i = children.size() - 1; i >= 0; i--) if (children.get(i).dispatch(e)) return true;
		}
		return onEvent(e);
	}

	/** Paint children clipped to their own bounds, translated to their positions. */
	protected void paintChildren(UiSurface s) {
		for (UiNode c : children) {
			if (!c.visible || c.w <= 0 || c.h <= 0) continue;
			s.save();
			s.translate(c.x, c.y);
			s.setClip(0, 0, c.w, c.h);
			c.paint(s);
			s.restore();
		}
	}

	public boolean dirty() { return dirty; }
	public void markClean() { dirty = false; }

	/** Mark this node (and ancestors) dirty and ask the host to repaint. */
	public void invalidate() {
		dirty = true;
		if (parent != null) parent.invalidate();
		else if (repaintRequest != null) repaintRequest.run();
	}

	/** Root nodes: host callback invoked when something needs repainting. */
	public void onRepaintRequest(Runnable r) { repaintRequest = r; }

	public int preferredWidth() { return w; }
	public int preferredHeight() { return h; }
}
