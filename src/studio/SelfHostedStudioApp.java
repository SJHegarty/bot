package studio;

import compactui.CompactUi;

import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

/**
 * Generic {@link StudioApp} entry point when CompactUi Studio opens its own root directory
 * as a self-hosted project (zero recursion, live architecture overview).
 */
public final class SelfHostedStudioApp implements StudioApp {

	private StudioContext ctx;
	private int ticks = 0;
	private int sourceFileCount = 0;
	private int pulseSpeed = 1;

	@Override
	public void init(StudioContext ctx) {
		this.ctx = ctx;
		this.ticks = 0;
		this.sourceFileCount = countJavaFiles(ctx.projectDir().resolve("src"));
		ctx.setReadout("ide_files", "SRC: " + sourceFileCount + " .java");
	}

	private static int countJavaFiles(Path srcDir) {
		if (!Files.isDirectory(srcDir)) return 0;
		try (Stream<Path> s = Files.walk(srcDir)) {
			return (int) s.filter(Files::isRegularFile)
					.filter(p -> p.getFileName().toString().endsWith(".java"))
					.count();
		} catch (Exception ex) {
			return 0;
		}
	}

	@Override
	public void step(double dt) {
		ticks += pulseSpeed;
	}

	@Override
	public void onControl(String id, Object value) {
		if ("ping".equals(id)) {
			pulseSpeed = pulseSpeed == 1 ? 2 : 1;
			if (ctx != null) ctx.setReadout("ide_files", "SPEED: " + pulseSpeed + "x");
		}
	}

	@Override
	public void render(Graphics2D g, int w, int h) {
		g.setPaint(new GradientPaint(0, 0, new Color(0x131720), 0, h, new Color(0x090B0F)));
		g.fillRect(0, 0, w, h);

		// Mini CompactUi IDE architecture diagram
		g.setPaint(new GradientPaint(0, 0, CompactUi.TITLE_TOP, 0, 20, CompactUi.TITLE_BOT));
		g.fillRect(8, 8, w - 16, 20);
		g.setFont(new Font(Font.MONOSPACED, Font.BOLD, 11));
		g.setColor(CompactUi.TITLE_TEXT);
		g.drawString("COMPACTUI STUDIO — SELF-HOSTED PROJECT", 16, 22);

		String[] modules = {
				"compactui/   Compact Swing UI Framework",
				"deltavcs/    Delta-DAG · DAG Select · Replay · Bisect",
				"studio/      InMemoryJavaCompiler · UiBuilder · IDE",
				"Main.java    Generic CLI (--open, --test, --render)"
		};
		int y = 50;
		for (int i = 0; i < modules.length; i++) {
			boolean active = ((ticks / 30) % modules.length) == i;
			g.setColor(active ? new Color(0x163822) : CompactUi.BG_LO);
			g.fillRect(14, y - 14, w - 28, 22);
			g.setColor(active ? CompactUi.LED : CompactUi.EDGE_HI);
			g.drawRect(14, y - 14, w - 28, 22);
			g.setColor(active ? CompactUi.LED : CompactUi.TEXT);
			g.setFont(new Font(Font.MONOSPACED, active ? Font.BOLD : Font.PLAIN, 10));
			g.drawString(modules[i], 22, y);
			y += 28;
		}

		g.setColor(CompactUi.ACCENT);
		g.setFont(new Font(Font.MONOSPACED, Font.BOLD, 10));
		g.drawString("SELF-HOSTED SRC: " + sourceFileCount + " files  |  TICKS: " + ticks, 16, h - 14);
	}

	@Override
	public String statusLine() {
		return "SELF-HOSTED IDE | files=" + sourceFileCount + " ticks=" + ticks;
	}

	@Override
	public double metric(String key) {
		if ("ticks".equals(key)) return ticks;
		if ("files".equals(key)) return sourceFileCount;
		return Double.NaN;
	}
}
