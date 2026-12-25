package project;

import project.Physics.Worm;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.*;

public final class Weapons {
	public static final int BAZOOKA_DAMAGE = 34;
	public static final int MINIGUN_DAMAGE = 9;
	public static final int SHOTGUN_DAMAGE = 14;
	public static final int CLUSTER_DAMAGE = 28;
	public static final String[] NAMES = {"BAZOOKA", "MINIGUN", "SHOTGUN", "CLUSTER"};

	public static final class Projectile {
		public final int ownerId, kind, damage, blastRadius;
		public double x, y, vx, vy, life = 2.6;
		Projectile(int o, int k, double x, double y, double vx, double vy, int d, int r) {
			this.ownerId = o; this.kind = k; this.x = x; this.y = y; this.vx = vx; this.vy = vy; this.damage = d; this.blastRadius = r;
		}
	}

	public static final class Explosion {
		public final double x, y; public int frame = 0; public double timer = 0;
		Explosion(double x, double y) { this.x = x; this.y = y; }
	}

	public final List<Projectile> projectiles = new ArrayList<>();
	public final List<Explosion> explosions = new ArrayList<>();
	public int craterCount = 0;

	public void fire(Worm w) {
		if (w.reloadTimer > 0) return;
		double cx = Math.cos(w.aimAngle), sy = Math.sin(w.aimAngle);
		switch (w.weaponIdx % 4) {
			case 0 -> { projectiles.add(new Projectile(w.id, 0, w.x + cx * 6, w.y + sy * 6, cx * 185, sy * 185, BAZOOKA_DAMAGE, 14)); w.reloadTimer = 0.65; }
			case 1 -> { projectiles.add(new Projectile(w.id, 1, w.x + cx * 6, w.y + sy * 6, cx * 255, sy * 255, MINIGUN_DAMAGE, 5)); w.reloadTimer = 0.12; }
			case 2 -> {
				for (int i = -1; i <= 1; i++) {
					double a = w.aimAngle + i * 0.11;
					projectiles.add(new Projectile(w.id, 2, w.x + Math.cos(a) * 6, w.y + Math.sin(a) * 6, Math.cos(a) * 230, Math.sin(a) * 230, SHOTGUN_DAMAGE, 6));
				}
				w.reloadTimer = 0.50;
			}
			default -> { projectiles.add(new Projectile(w.id, 3, w.x + cx * 6, w.y + sy * 6, cx * 150, sy * 150 - 30, CLUSTER_DAMAGE, 11)); w.reloadTimer = 0.85; }
		}
	}

	public void step(Arena arena, Worm[] worms, double dt) {
		List<Projectile> spawned = new ArrayList<>();
		Iterator<Projectile> it = projectiles.iterator();
		while (it.hasNext()) {
			Projectile p = it.next();
			p.life -= dt;
			if (p.kind == 0 || p.kind == 3 || p.kind == 4) p.vy += 120.0 * dt;
			p.x += p.vx * dt; p.y += p.vy * dt;
			boolean hit = p.life <= 0 || arena.isSolid((int) p.x, (int) p.y);
			if (!hit) for (Worm w : worms) if (w.id != p.ownerId && Math.hypot(w.x - p.x, w.y - p.y) < 9.0) { hit = true; break; }
			if (hit) { detonate(p, arena, worms, spawned); it.remove(); }
		}
		projectiles.addAll(spawned);
		Iterator<Explosion> eit = explosions.iterator();
		while (eit.hasNext()) {
			Explosion ex = eit.next(); ex.timer += dt;
			if (ex.timer > 0.045) { ex.timer = 0; ex.frame++; }
			if (ex.frame >= 8) eit.remove();
		}
	}

	private void detonate(Projectile p, Arena arena, Worm[] worms, List<Projectile> spawned) {
		arena.carve((int) p.x, (int) p.y, p.blastRadius);
		craterCount++;
		explosions.add(new Explosion(p.x, p.y));
		for (Worm w : worms) {
			double d = Math.hypot(w.x - p.x, w.y - p.y);
			if (d <= p.blastRadius + 10) {
				int dmg = Math.max(1, (int) Math.round(p.damage * (1.0 - d / (p.blastRadius + 14.0))));
				w.hp = Math.max(0, w.hp - dmg);
				if (w.hp == 0) { worms[1 - w.id].kills++; w.hp = 100; w.x = w.id == 0 ? 64 : 256; w.y = 66; w.vx = 0; w.vy = 0; }
			}
		}
		if (p.kind == 3) for (int i = -1; i <= 1; i++) spawned.add(new Projectile(p.ownerId, 4, p.x, p.y - 2, i * 55, -80, CLUSTER_DAMAGE / 2, 7));
	}

	public void render(Graphics2D g, LieroSprites sprites, double sx, double sy) {
		for (Projectile p : projectiles) {
			if (sprites != null) {
				BufferedImage spr = switch (p.kind) {
					case 0 -> sprites.rocketFrame((int) Math.round(((Math.atan2(p.vy, p.vx) + Math.PI) / (2 * Math.PI)) * 8));
					case 3 -> sprites.clusterBomb();
					case 4 -> sprites.clusterSub();
					default -> sprites.bullet();
				};
				g.drawImage(spr, (int) ((p.x - 3) * sx), (int) ((p.y - 3) * sy), (int) Math.max(7, 7 * sx), (int) Math.max(7, 7 * sy), null);
			} else { g.setColor(Color.YELLOW); g.fillRect((int) (p.x * sx) - 2, (int) (p.y * sy) - 2, 4, 4); }
		}
		for (Explosion ex : explosions) {
			if (sprites != null) g.drawImage(sprites.explosionFrame(ex.frame), (int) ((ex.x - 8) * sx), (int) ((ex.y - 8) * sy), (int) (16 * sx), (int) (16 * sy), null);
		}
	}
}
