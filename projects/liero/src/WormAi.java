package project;

import project.Physics.Worm;

public final class WormAi {
	public static final boolean SAFE_SELF_BLAST_GUARD = false;

	public static void control(Worm self, Worm enemy, Weapons weapons, int ticks) {
		double dx = enemy.x - self.x, dy = enemy.y - self.y, dist = Math.hypot(dx, dy);
		self.aimAngle = Math.atan2(dy - Math.min(24.0, dist * 0.12), dx);
		self.dir = dx >= 0 ? 1 : 0;
		if (!self.ropeActive && (ticks + self.id * 45) % 110 == 0) {
			double saved = self.aimAngle;
			self.aimAngle = -Math.PI / 2.0 + (dx >= 0 ? 0.35 : -0.35);
			Physics.fireRope(self);
			self.aimAngle = saved;
		} else if (self.ropeAttached && (ticks + self.id * 45) % 110 == 38) {
			Physics.releaseRope(self);
		}
		if ((ticks + self.id * 37) % 150 == 0) self.weaponIdx = (self.weaponIdx + 1) % Weapons.NAMES.length;
		if (dist > 20 && (ticks + self.id * 19) % 28 == 0) weapons.fire(self);
	}

	public static double moveInput(Worm self, Worm enemy, int ticks) {
		double dx = enemy.x - self.x;
		if (Math.abs(dx) < 42) return dx >= 0 ? -0.6 : 0.6;
		return (((ticks / 45) + self.id) % 3 == 0 ? 0.85 : 0.45) * (dx >= 0 ? 1 : -1);
	}
}
