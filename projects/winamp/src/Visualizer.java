package project;

import java.awt.Color;
import java.awt.Graphics2D;

/**
 * Phosphor spectrum analyzer with falling peak-hold dots + oscilloscope waveform mode.
 */
public final class Visualizer {
	private static final int BARS = 24;
	private final double[] levels = new double[BARS];
	private final double[] peaks = new double[BARS];
	private boolean spectrumMode = true;

	public void setSpectrumMode(boolean spectrum) { this.spectrumMode = spectrum; }
	public boolean isSpectrumMode() { return spectrumMode; }

	public void update(double[] pcm, double dt) {
		int n = pcm.length;
		for (int b = 0; b < BARS; b++) {
			double re = 0, im = 0;
			int k = b + 1;
			for (int i = 0; i < n; i += 2) {
				double ang = 2.0 * Math.PI * k * i / n;
				re += pcm[i] * Math.cos(ang);
				im -= pcm[i] * Math.sin(ang);
			}
			double mag = Math.min(1.0, Math.hypot(re, im) / 24.0);
			levels[b] = Math.max(mag, levels[b] - dt * 2.2);
			if (levels[b] > peaks[b]) peaks[b] = levels[b];
			else peaks[b] = Math.max(0.0, peaks[b] - dt * 0.55);
		}
	}

	public void render(Graphics2D g, int x, int y, int w, int h, double[] pcm) {
		g.setColor(new Color(0x050906));
		g.fillRect(x, y, w, h);
		g.setColor(new Color(0x0E1F13));
		for (int gy = y + 12; gy < y + h; gy += 12) g.drawLine(x, gy, x + w, gy);

		if (spectrumMode) {
			int gap = 2;
			int bw = Math.max(4, (w - (BARS + 1) * gap) / BARS);
			for (int b = 0; b < BARS; b++) {
				int bx = x + gap + b * (bw + gap);
				int barH = (int) Math.round(levels[b] * (h - 10));
				for (int sy = 0; sy < barH; sy += 4) {
					double frac = sy / (double) Math.max(1, h - 10);
					Color col = frac > 0.78 ? new Color(0xFF4242) : (frac > 0.50 ? new Color(0xF2C230) : new Color(0x21E65F));
					g.setColor(col);
					g.fillRect(bx, y + h - 4 - sy, bw, 3);
				}
				int py = y + h - 5 - (int) Math.round(peaks[b] * (h - 10));
				g.setColor(new Color(0xD6FFE0));
				g.fillRect(bx, py, bw, 2);
			}
		} else {
			g.setColor(new Color(0x21E65F));
			int mid = y + h / 2;
			int prevX = x, prevY = mid;
			for (int i = 0; i < pcm.length; i++) {
				int px = x + (i * w) / pcm.length;
				int py = mid - (int) Math.round(pcm[i] * (h * 0.42));
				if (i > 0) g.drawLine(prevX, prevY, px, py);
				prevX = px; prevY = py;
			}
		}
	}
}
