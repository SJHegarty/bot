package studio;

import compactui.CompactUi;
import studio.UiBuilderModel.WidgetDef;
import studio.UiBuilderModel.WidgetType;

import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.Locale;

/**
 * Interactive CompactUi Visual UI Builder panel:
 * 8px snap grid, drag-to-move, 4-corner resize handles, widget palette, and property inspector.
 */
@SuppressWarnings({"serial", "this-escape"})
public final class UiBuilderPanel extends JPanel {

	private final UiBuilderModel model;
	private final Runnable onChange;
	private final DesignCanvas canvas;

	private final CompactUi.TextField fId = field();
	private final CompactUi.TextField fLabel = field();
	private final CompactUi.TextField fAction = field();
	private final CompactUi.TextField fColor = field();
	private final CompactUi.TextField fMin = field();
	private final CompactUi.TextField fMax = field();
	private final CompactUi.TextField fValue = field();
	private final CompactUi.Label fTypeInfo = CompactUi.label("No selection");

	public UiBuilderPanel(UiBuilderModel model, Runnable onChange) {
		this.model = model;
		this.onChange = onChange;
		setLayout(new BorderLayout(4, 4));
		setBackground(CompactUi.BG);
		canvas = new DesignCanvas();

		// Top widget palette
		JPanel palette = new JPanel(new FlowLayout(FlowLayout.LEFT, 3, 3));
		palette.setBackground(CompactUi.BG_LO);
		CompactUi.Label palTitle = CompactUi.label("ADD:");
		palTitle.setFont(CompactUi.font(9, true));
		palTitle.color(CompactUi.ACCENT);
		palette.add(palTitle);

		for (WidgetType type : WidgetType.values()) {
			CompactUi.Button btn = styledButton("+" + type.displayName);
			btn.onClick(() -> {
				model.addWidget(type);
				syncInspector();
				canvas.repaint();
				fireChanged();
			});
			palette.add(btn);
		}
		add(palette, BorderLayout.NORTH);

		// Center interactive design surface
		add(canvas, BorderLayout.CENTER);

		// Right property inspector
		JPanel inspector = new JPanel(new GridBagLayout());
		inspector.setBackground(CompactUi.BG_LO);
		inspector.setPreferredSize(new Dimension(176, 260));
		GridBagConstraints gc = new GridBagConstraints();
		gc.insets = new Insets(2, 4, 2, 4);
		gc.fill = GridBagConstraints.HORIZONTAL;
		gc.weightx = 1.0;

		int row = 0;
		fTypeInfo.setFont(CompactUi.font(9, true));
		fTypeInfo.color(CompactUi.LED);
		gc.gridx = 0; gc.gridy = row++; gc.gridwidth = 2;
		inspector.add(fTypeInfo, gc);

		gc.gridwidth = 1;
		row = addProp(inspector, gc, row, "ID", fId);
		row = addProp(inspector, gc, row, "Label", fLabel);
		row = addProp(inspector, gc, row, "Action", fAction);
		row = addProp(inspector, gc, row, "Color", fColor);
		row = addProp(inspector, gc, row, "Min", fMin);
		row = addProp(inspector, gc, row, "Max", fMax);
		row = addProp(inspector, gc, row, "Value", fValue);

		CompactUi.Button applyBtn = styledButton("APPLY");
		applyBtn.onClick(() -> applyInspector());
		CompactUi.Button delBtn = styledButton("DELETE");
		delBtn.onClick(() -> {
			WidgetDef sel = model.selected();
			if (sel != null && model.deleteWidget(sel.id)) {
				syncInspector();
				canvas.repaint();
				fireChanged();
			}
		});

		gc.gridx = 0; gc.gridy = row; gc.gridwidth = 1;
		inspector.add(applyBtn, gc);
		gc.gridx = 1;
		inspector.add(delBtn, gc);

		add(inspector, BorderLayout.EAST);
		syncInspector();
	}

	public void refresh() {
		syncInspector();
		canvas.repaint();
	}

	private void fireChanged() {
		if (onChange != null) {
			onChange.run();
		}
	}

	private int addProp(JPanel panel, GridBagConstraints gc, int row, String name, CompactUi.TextField field) {
		CompactUi.Label lbl = CompactUi.label(name);
		lbl.setFont(CompactUi.font(9, false));
		lbl.color(CompactUi.TEXT_DIM);
		gc.gridx = 0; gc.gridy = row; gc.weightx = 0.35;
		panel.add(lbl, gc);
		gc.gridx = 1; gc.weightx = 0.65;
		panel.add(field, gc);
		return row + 1;
	}

	private void syncInspector() {
		WidgetDef sel = model.selected();
		if (sel == null) {
			fTypeInfo.text("NO SELECTION");
			fId.text("");
			fLabel.text("");
			fAction.text("");
			fColor.text("");
			fMin.text("");
			fMax.text("");
			fValue.text("");
			return;
		}
		fTypeInfo.text(sel.type.displayName.toUpperCase(Locale.ROOT)
				+ " (" + sel.x + "," + sel.y + " " + sel.w + "x" + sel.h + ")");
		fId.text(sel.id);
		fLabel.text(sel.label);
		fAction.text(sel.action);
		fColor.text(sel.colorHex);
		fMin.text(String.format(Locale.ROOT, "%.2f", sel.min));
		fMax.text(String.format(Locale.ROOT, "%.2f", sel.max));
		fValue.text(String.format(Locale.ROOT, "%.2f", sel.value));
	}

	private void applyInspector() {
		WidgetDef sel = model.selected();
		if (sel == null) {
			return;
		}
		double min = parseDouble(fMin.text(), sel.min);
		double max = parseDouble(fMax.text(), sel.max);
		double val = parseDouble(fValue.text(), sel.value);
		if (model.updateWidget(sel.id, fId.text(), fLabel.text(), fAction.text(), fColor.text(), min, max, val)) {
			syncInspector();
			canvas.repaint();
			fireChanged();
		}
	}

	private static double parseDouble(String text, double fallback) {
		try {
			return Double.parseDouble(text.trim());
		} catch (Exception e) {
			return fallback;
		}
	}

	private static CompactUi.TextField field() {
		CompactUi.TextField tf = CompactUi.textField("");
		tf.setPreferredSize(new Dimension(90, 18));
		return tf;
	}


	private static CompactUi.Button styledButton(String text) {
		CompactUi.Button b = CompactUi.button(text, null);
		b.setPreferredSize(new Dimension(Math.max(36, text.length() * 6 + 14), 17));
		return b;
	}


	private final class DesignCanvas extends JPanel {
		private static final int HANDLE = 6;
		private WidgetDef dragTarget;
		private String resizeCorner; // NW, NE, SW, SE or null for move
		private Point dragStart;
		private Rectangle origBounds;

		DesignCanvas() {
			setBackground(CompactUi.LCD_BG);
			MouseAdapter mouse = new MouseAdapter() {
				@Override
				public void mousePressed(MouseEvent e) {
					WidgetDef sel = model.selected();
					if (sel != null) {
						String corner = hitCorner(sel, e.getX(), e.getY());
						if (corner != null) {
							dragTarget = sel;
							resizeCorner = corner;
							dragStart = e.getPoint();
							origBounds = new Rectangle(sel.x, sel.y, sel.w, sel.h);
							return;
						}
					}
					WidgetDef hit = hitWidget(e.getX(), e.getY());
					model.select(hit != null ? hit.id : null);
					dragTarget = hit;
					resizeCorner = null;
					if (hit != null) {
						dragStart = e.getPoint();
						origBounds = new Rectangle(hit.x, hit.y, hit.w, hit.h);
					}
					syncInspector();
					repaint();
				}

				@Override
				public void mouseDragged(MouseEvent e) {
					if (dragTarget == null || dragStart == null || origBounds == null) {
						return;
					}
					int dx = e.getX() - dragStart.x;
					int dy = e.getY() - dragStart.y;
					boolean changed = false;
					if (resizeCorner == null) {
						changed = model.moveWidget(dragTarget.id, origBounds.x + dx, origBounds.y + dy);
					} else {
						int nx = origBounds.x;
						int ny = origBounds.y;
						int nw = origBounds.width;
						int nh = origBounds.height;
						if (resizeCorner.contains("E")) nw = origBounds.width + dx;
						if (resizeCorner.contains("S")) nh = origBounds.height + dy;
						if (resizeCorner.contains("W")) { nx = origBounds.x + dx; nw = origBounds.width - dx; }
						if (resizeCorner.contains("N")) { ny = origBounds.y + dy; nh = origBounds.height - dy; }
						changed = model.moveWidget(dragTarget.id, nx, ny) | model.resizeWidget(dragTarget.id, nw, nh);
					}
					if (changed) {
						syncInspector();
						repaint();
						fireChanged();
					}
				}

				@Override
				public void mouseMoved(MouseEvent e) {
					WidgetDef sel = model.selected();
					if (sel != null && hitCorner(sel, e.getX(), e.getY()) != null) {
						setCursor(Cursor.getPredefinedCursor(Cursor.NW_RESIZE_CURSOR));
					} else if (hitWidget(e.getX(), e.getY()) != null) {
						setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
					} else {
						setCursor(Cursor.getDefaultCursor());
					}
				}

				@Override
				public void mouseReleased(MouseEvent e) {
					dragTarget = null;
					resizeCorner = null;
				}
			};
			addMouseListener(mouse);
			addMouseMotionListener(mouse);
		}

		private WidgetDef hitWidget(int x, int y) {
			List<WidgetDef> list = model.widgets();
			for (int i = list.size() - 1; i >= 0; i--) {
				WidgetDef w = list.get(i);
				if (x >= w.x && x <= w.x + w.w && y >= w.y && y <= w.y + w.h) {
					return w;
				}
			}
			return null;
		}

		private String hitCorner(WidgetDef w, int x, int y) {
			if (near(x, y, w.x, w.y)) return "NW";
			if (near(x, y, w.x + w.w, w.y)) return "NE";
			if (near(x, y, w.x, w.y + w.h)) return "SW";
			if (near(x, y, w.x + w.w, w.y + w.h)) return "SE";
			return null;
		}

		private boolean near(int x, int y, int cx, int cy) {
			return Math.abs(x - cx) <= HANDLE && Math.abs(y - cy) <= HANDLE;
		}

		@Override
		protected void paintComponent(Graphics g0) {
			super.paintComponent(g0);
			Graphics2D g = (Graphics2D) g0.create();
			g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
			int w = getWidth();
			int h = getHeight();

			// 8px snap grid
			g.setColor(new Color(0x16221A));
			for (int gx = 0; gx < w; gx += UiBuilderModel.GRID) {
				for (int gy = 0; gy < h; gy += UiBuilderModel.GRID) {
					g.fillRect(gx, gy, 1, 1);
				}
			}

			WidgetDef selected = model.selected();
			for (WidgetDef wd : model.widgets()) {
				drawWidgetPreview(g, wd, wd == selected);
			}
			g.dispose();
		}

		private void drawWidgetPreview(Graphics2D g, WidgetDef wd, boolean selected) {
			Color accent = Color.decode(wd.colorHex);
			switch (wd.type) {
				case WINDOW -> {
					g.setColor(CompactUi.BG);
					g.fillRect(wd.x, wd.y, wd.w, wd.h);
					g.setColor(CompactUi.TITLE_TOP);
					g.fillRect(wd.x + 1, wd.y + 1, wd.w - 2, 13);
					CompactUi.bevel(g, wd.x, wd.y, wd.w, wd.h, false);
					g.setFont(CompactUi.font(8, true));
					g.setColor(CompactUi.TITLE_TEXT);
					g.drawString(wd.label, wd.x + 6, wd.y + 10);
				}
				case CANVAS -> {
					g.setColor(new Color(0x0A1014));
					g.fillRect(wd.x, wd.y, wd.w, wd.h);
					CompactUi.bevel(g, wd.x, wd.y, wd.w, wd.h, true);
					g.setFont(CompactUi.font(9, false));
					g.setColor(CompactUi.TEXT_DIM);
					g.drawString("[CANVAS: " + wd.id + "]", wd.x + 6, wd.y + 14);
				}
				case BUTTON, TOGGLE -> {
					g.setColor(wd.type == WidgetType.TOGGLE && wd.value >= 0.5 ? CompactUi.SEL : CompactUi.BG_HI);
					g.fillRect(wd.x, wd.y, wd.w, wd.h);
					CompactUi.bevel(g, wd.x, wd.y, wd.w, wd.h, false);
					g.setFont(CompactUi.font(8, true));
					g.setColor(accent);
					g.drawString(wd.label, wd.x + 5, wd.y + wd.h - 4);
				}
				case READOUT -> {
					g.setColor(CompactUi.LCD_BG);
					g.fillRect(wd.x, wd.y, wd.w, wd.h);
					CompactUi.bevel(g, wd.x, wd.y, wd.w, wd.h, true);
					g.setFont(CompactUi.font(9, true));
					g.setColor(accent);
					g.drawString(wd.label, wd.x + 4, wd.y + wd.h - 4);
				}
				case SLIDER -> {
					g.setColor(CompactUi.BG_LO);
					g.fillRect(wd.x, wd.y + wd.h / 2 - 2, wd.w, 4);
					double norm = (wd.max > wd.min) ? (wd.value - wd.min) / (wd.max - wd.min) : 0.5;
					int tx = wd.x + (int) Math.round(Math.max(0.0, Math.min(1.0, norm)) * (wd.w - 10));
					g.setColor(CompactUi.FILL);
					g.fillRect(wd.x + 1, wd.y + wd.h / 2 - 1, Math.max(2, tx - wd.x), 2);
					g.setColor(CompactUi.THUMB);
					g.fillRect(tx, wd.y + 2, 10, wd.h - 4);
					CompactUi.bevel(g, tx, wd.y + 2, 10, wd.h - 4, false);
				}
				case LABEL -> {
					g.setFont(CompactUi.font(9, false));
					g.setColor(accent);
					g.drawString(wd.label, wd.x + 2, wd.y + 11);
				}
				case TREEVIEW -> {
					g.setColor(CompactUi.LCD_BG);
					g.fillRect(wd.x, wd.y, wd.w, wd.h);
					CompactUi.bevel(g, wd.x, wd.y, wd.w, wd.h, true);
					g.setFont(CompactUi.font(8, false));
					g.setColor(CompactUi.LED);
					g.drawString("v " + wd.label, wd.x + 5, wd.y + 12);
					g.setColor(CompactUi.TEXT_DIM);
					g.drawString("  |- item_1", wd.x + 5, wd.y + 24);
				}
			}

			if (selected) {
				g.setColor(CompactUi.ACCENT);
				g.drawRect(wd.x - 1, wd.y - 1, wd.w + 2, wd.h + 2);
				drawHandle(g, wd.x, wd.y);
				drawHandle(g, wd.x + wd.w, wd.y);
				drawHandle(g, wd.x, wd.y + wd.h);
				drawHandle(g, wd.x + wd.w, wd.y + wd.h);
			}
		}

		private void drawHandle(Graphics2D g, int cx, int cy) {
			g.setColor(CompactUi.ACCENT);
			g.fillRect(cx - 3, cy - 3, 6, 6);
			g.setColor(Color.BLACK);
			g.drawRect(cx - 3, cy - 3, 6, 6);
		}
	}
}
