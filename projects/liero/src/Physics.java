package project;

public final class Physics {
	public static final double GRAVITY = 210.0, MOVE_SPEED = 56.0, JUMP_VEL = -112.0, ROPE_SPEED = 290.0, ROPE_MAX_LEN = 115.0;

	public static final class Worm {
		public final int id;
		public double x, y, vx, vy, aimAngle, reloadTimer, ropeX, ropeY, ropeVx, ropeVy, ropeLength;
		public int dir, hp = 100, kills = 0, animTick = 0, weaponIdx = 0;
		public boolean onGround, ropeActive, ropeAttached;

		public Worm(int id, double x, double y, int dir) {
			this.id = id; this.x = x; this.y = y; this.dir = dir;
			this.aimAngle = dir == 1 ? -0.35 : Math.PI + 0.35;
		}
	}

	public static void fireRope(Worm w) {
		w.ropeActive = true; w.ropeAttached = false;
		w.ropeX = w.x; w.ropeY = w.y - 2;
		w.ropeVx = Math.cos(w.aimAngle) * ROPE_SPEED; w.ropeVy = Math.sin(w.aimAngle) * ROPE_SPEED;
		w.ropeLength = 0.0;
	}

	public static void releaseRope(Worm w) {
		// FIX (n4): cleanly detach Ninja Rope.
		w.ropeAttached = false;
		w.ropeActive = false;
		w.ropeLength = 0.0;
	}

	public static void stepWorm(Worm w, Arena arena, double dt, double moveInput, boolean jump, double gravScale) {
		if (w.reloadTimer > 0) w.reloadTimer = Math.max(0, w.reloadTimer - dt);
		if (moveInput != 0) { w.dir = moveInput > 0 ? 1 : 0; w.vx = moveInput * MOVE_SPEED; w.animTick++; }
		else w.vx *= 0.78;
		if (jump && w.onGround) { w.vy = JUMP_VEL; w.onGround = false; }
		w.vy += GRAVITY * gravScale * dt;

		if (w.ropeActive && !w.ropeAttached) {
			w.ropeX += w.ropeVx * dt; w.ropeY += w.ropeVy * dt;
			double dist = Math.hypot(w.ropeX - w.x, w.ropeY - w.y);
			if (arena.isSolid((int) w.ropeX, (int) w.ropeY)) { w.ropeAttached = true; w.ropeLength = Math.max(16.0, dist); }
			else if (dist > ROPE_MAX_LEN) w.ropeActive = false;
		}
		if (w.ropeAttached) {
			double dx = w.ropeX - w.x, dy = w.ropeY - w.y, d = Math.hypot(dx, dy);
			if (d > 4.0) { w.vx = (w.vx + (dx / d) * 240.0 * dt) * 0.985; w.vy = (w.vy + (dy / d) * 240.0 * dt) * 0.985; }
		}
		double nx = w.x + w.vx * dt;
		if (!arena.isSolid((int) nx, (int) w.y)) w.x = nx;
		else if (!arena.isSolid((int) nx, (int) (w.y - 3))) { w.x = nx; w.y -= 2; }
		else w.vx = 0;

		double ny = w.y + w.vy * dt;
		if (!arena.isSolid((int) w.x, (int) ny + 4)) { w.y = ny; w.onGround = false; }
		else { if (w.vy > 0) w.onGround = true; w.vy = 0; }
		w.x = Math.max(8, Math.min(Arena.W - 8, w.x));
		w.y = Math.max(8, Math.min(Arena.H - 8, w.y));
	}
}
