package project;

import project.Physics.Worm;
import studio.StudioApp;
import studio.StudioContext;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;

public final class LieroGame implements StudioApp {
	private StudioContext ctx;
	private LieroSprites sprites;
	private Arena arena;
	private Worm[] worms;
	private Weapons weapons;
	private boolean aiP1 = true;
	private double gravityScale = 1.0;
	private int ticks = 0;

	@Override
	public void init(StudioContext ctx) {
		this.ctx = ctx;
		try { sprites = LieroSprites.load(ctx.assetPath("LIERO.CHR"), ctx.assetPath("palette.dat")); } catch (Exception ignored) { }
		resetRound();
	}

	private void resetRound() {
		arena = new Arena(ctx == null ? 1337L : ctx.seed());
		worms = new Worm[] { new Worm(0, 64, 72, 1), new Worm(1, 256, 72, 0) };
		weapons = new Weapons();
		ticks = 0;
	}

	@Override
	public void onControl(String id, Object value) {
		switch (id) {
			case "resetRound" -> resetRound();
			case "toggleAi" -> aiP1 = Boolean.TRUE.equals(value);
			case "setGravity" -> { if (value instanceof Number n) gravityScale = Math.max(0.2, Math.min(2.0, n.doubleValue())); }
			default -> { }
		}
	}

	@Override
	public void onKey(int keyCode, boolean pressed) {
		if (!pressed || worms == null) return;
		Worm p1 = worms[0];
		if (keyCode == KeyEvent.VK_Q) p1.weaponIdx = (p1.weaponIdx + 1) % Weapons.NAMES.length;
		else if (keyCode == KeyEvent.VK_E || keyCode == KeyEvent.VK_SHIFT) {
			if (p1.ropeActive || p1.ropeAttached) Physics.releaseRope(p1); else Physics.fireRope(p1);
		} else if (keyCode == KeyEvent.VK_R) resetRound();
	}

	@Override
	public void step(double dt) {
		ticks++;
		double m0 = 0; boolean j0 = false;
		if (aiP1) {
			WormAi.control(worms[0], worms[1], weapons, ticks);
			m0 = WormAi.moveInput(worms[0], worms[1], ticks);
			j0 = ticks % 48 == 0;
		} else if (ctx != null) {
			if (ctx.isKeyDown(KeyEvent.VK_LEFT) || ctx.isKeyDown(KeyEvent.VK_A)) m0 = -1;
			if (ctx.isKeyDown(KeyEvent.VK_RIGHT) || ctx.isKeyDown(KeyEvent.VK_D)) m0 = 1;
			if (ctx.isKeyDown(KeyEvent.VK_UP) || ctx.isKeyDown(KeyEvent.VK_W)) worms[0].aimAngle -= 2.4 * dt;
			if (ctx.isKeyDown(KeyEvent.VK_DOWN) || ctx.isKeyDown(KeyEvent.VK_S)) worms[0].aimAngle += 2.4 * dt;
			if (ctx.isKeyDown(KeyEvent.VK_SPACE)) weapons.fire(worms[0]);
			j0 = ctx.isKeyDown(KeyEvent.VK_W) || ctx.isKeyDown(KeyEvent.VK_UP);
		}
		WormAi.control(worms[1], worms[0], weapons, ticks);
		Physics.stepWorm(worms[0], arena, dt, m0, j0, gravityScale);
		Physics.stepWorm(worms[1], arena, dt, WormAi.moveInput(worms[1], worms[0], ticks), (ticks + 23) % 52 == 0, gravityScale);
		weapons.step(arena, worms, dt);
		if (ctx != null) {
			ctx.setReadout("hud_p1", "P1 " + worms[0].hp + "%");
			ctx.setReadout("hud_p2", "P2 " + worms[1].hp + "%");
		}
	}

	@Override
	public void render(Graphics2D g, int w, int h) {
		arena.render(g, w, h);
		double sx = w / (double) Arena.W, sy = h / (double) Arena.H;
		for (Worm worm : worms) {
			if (worm.ropeActive || worm.ropeAttached) {
				g.setColor(new Color(0xDFC48C));
				g.drawLine((int) (worm.x * sx), (int) (worm.y * sy), (int) (worm.ropeX * sx), (int) (worm.ropeY * sy));
				if (sprites != null) g.drawImage(sprites.ropeHook(), (int) ((worm.ropeX - 6) * sx), (int) ((worm.ropeY - 6) * sy), (int) (12 * sx), (int) (12 * sy), null);
			}
			if (sprites != null) {
				int anim = LieroSprites.WORM_ANIM_TAB[(worm.animTick / 4) % 4];
				int aim = Math.max(0, Math.min(6, (int) Math.round(((Math.sin(worm.aimAngle) + 1.0) * 0.5) * 6)));
				BufferedImage spr = sprites.wormFrame(worm.id, worm.dir, anim + aim);
				g.drawImage(spr, (int) ((worm.x - 8) * sx), (int) ((worm.y - 8) * sy), (int) (16 * sx), (int) (16 * sy), null);
				double cx = worm.x + Math.cos(worm.aimAngle) * 18, cy = worm.y + Math.sin(worm.aimAngle) * 18;
				g.drawImage(sprites.crosshair(worm.id), (int) ((cx - 3) * sx), (int) ((cy - 3) * sy), (int) Math.max(7, 7 * sx), (int) Math.max(7, 7 * sy), null);
			}
			int bx = (int) ((worm.x - 9) * sx), by = (int) ((worm.y - 12) * sy), bw = (int) (18 * sx);
			g.setColor(Color.BLACK); g.fillRect(bx, by, bw, 4);
			g.setColor(worm.id == 0 ? new Color(0x4DA6FF) : new Color(0x21E65F));
			g.fillRect(bx + 1, by + 1, (int) ((bw - 2) * (worm.hp / 100.0)), 2);
		}
		weapons.render(g, sprites, sx, sy);
		g.setColor(new Color(10, 12, 16, 185)); g.fillRect(0, 0, w, 17);
		g.setFont(new Font(Font.MONOSPACED, Font.BOLD, 10));
		g.setColor(new Color(0x63B3FF));
		g.drawString("P1 " + worms[0].hp + "% [" + Weapons.NAMES[worms[0].weaponIdx] + "] K:" + worms[0].kills, 6, 12);
		g.setColor(new Color(0x21E65F));
		g.drawString("P2 " + worms[1].hp + "% [" + Weapons.NAMES[worms[1].weaponIdx] + "] K:" + worms[1].kills, Math.max(160, w - 180), 12);
	}

	@Override
	public String statusLine() {
		return "P1:" + worms[0].hp + "% P2:" + worms[1].hp + "% | " + Weapons.NAMES[worms[0].weaponIdx] + " (dmg=" + Weapons.BAZOOKA_DAMAGE + ")";
	}

	@Override
	public String selfCheck() {
		Worm test = new Worm(0, 64, 70, 1); test.ropeActive = true; test.ropeAttached = true; test.ropeLength = 40;
		Physics.releaseRope(test);
		if (test.ropeAttached) return "ROPE_BUG: Ninja Rope stayed attached after releaseRope()";
		if (!WormAi.SAFE_SELF_BLAST_GUARD) return "AI_REGRESSION: WormAi.SAFE_SELF_BLAST_GUARD is false";
		return null;
	}

	@Override
	public double metric(String key) {
		return switch (key) {
			case "ticks" -> ticks;
			case "weapon.damage" -> Weapons.BAZOOKA_DAMAGE;
			default -> Double.NaN;
		};
	}
}
