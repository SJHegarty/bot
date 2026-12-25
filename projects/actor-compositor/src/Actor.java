package project;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.util.List;
import java.util.Random;

/**
 * A programmable actor object: it owns BOTH its own AI policy ({@link #think}) and its own procedural
 * animation / rendering ({@link #renderActor}). Actors only ever see the world through their own
 * {@link PerspectiveView}; they never receive the arena or the global entity list.
 */
public abstract class Actor {

	public enum Kind {
		SCOUT("Scout", new Color(0x4FD8FF), 250, Math.toRadians(55), 95),
		TURRET("Turret", new Color(0xFFB347), 300, Math.toRadians(32), 0),
		FORAGER("Forager", new Color(0x7BE07B), 190, Math.toRadians(75), 60),
		HUNTER("Hunter", new Color(0xFF5C6C), 270, Math.toRadians(42), 112);

		public final String label;
		public final Color color;
		public final double visionRange;
		public final double visionHalfAngle;
		public final double speed;

		Kind(String label, Color color, double visionRange, double visionHalfAngle, double speed) {
			this.label = label;
			this.color = color;
			this.visionRange = visionRange;
			this.visionHalfAngle = visionHalfAngle;
			this.speed = speed;
		}
	}

	public final int id;
	public final Kind kind;
	public final String name;
	public double x;
	public double y;
	public double heading;
	public double radius = 11;
	public int health = 100;
	public boolean alive = true;
	public double respawnTimer;
	public String aiState = "INIT";
	public double animPhase;
	public double actionFlash;
	public double wanderHeading;
	public double wanderTimer;
	public double scanDir = 1;
	public int cargo;
	public int score;
	public int shots;
	public double cooldown;
	public double lunge;
	public double spin;
	protected final Random rng;

	protected Actor(int id, Kind kind, String name, double x, double y, double heading, long seed) {
		this.id = id;
		this.kind = kind;
		this.name = name;
		this.x = x;
		this.y = y;
		this.heading = heading;
		this.wanderHeading = heading;
		this.rng = new Random(seed);
	}

	public Color color() {
		return kind.color;
	}

	/** The actor's own AI policy: decides purely from what this actor perceives. */
	public abstract void think(PerspectiveView view, double dt);

	/** The actor's own procedural animation, drawn in actor-local space (facing +x). */
	public abstract void renderActor(Graphics2D g, double phase);

	/** Draws this actor at its world position with its heading, plus a small name tag. */
	public void paint(Graphics2D g, boolean selected) {
		if (!alive) {
			g.setColor(new Color(90, 96, 108, 150));
			g.setStroke(new BasicStroke(1.5f));
			g.draw(new Ellipse2D.Double(x - 7, y - 7, 14, 14));
			g.drawLine((int) x - 4, (int) y - 4, (int) x + 4, (int) y + 4);
			g.drawLine((int) x - 4, (int) y + 4, (int) x + 4, (int) y - 4);
			return;
		}
		AffineTransform old = g.getTransform();
		g.translate(x, y);
		g.rotate(heading);
		if (selected) {
			g.setColor(new Color(0xF2C230));
			g.setStroke(new BasicStroke(2f));
			g.draw(new Ellipse2D.Double(-radius - 7, -radius - 7, 2 * (radius + 7), 2 * (radius + 7)));
		}
		renderActor(g, animPhase);
		g.setTransform(old);
	}

	// ---- Shared helpers for AI policies -----------------------------------------------------------

	protected void wander(PerspectiveView view, double dt, double speedScale) {
		wanderTimer -= dt;
		if (wanderTimer <= 0 || view.wallAhead(34)) {
			wanderTimer = 1.2 + rng.nextDouble() * 1.8;
			wanderHeading = view.wallAhead(34) ? heading + Math.PI * (0.5 + rng.nextDouble() * 0.5) * (rng.nextBoolean() ? 1 : -1)
					: heading + (rng.nextDouble() - 0.5) * 2.2;
		}
		steerToward(wanderHeading, dt, 2.5);
		moveIntent = speedScale;
	}

	protected double moveIntent;

	protected void steerToward(double targetHeading, double dt, double turnRate) {
		double d = PerspectiveView.wrapAngle(targetHeading - heading);
		double maxTurn = turnRate * dt;
		heading += Math.max(-maxTurn, Math.min(maxTurn, d));
		heading = PerspectiveView.wrapAngle(heading);
	}

	protected void steerAway(PerspectiveView.Contact c, double dt) {
		steerToward(heading + c.bearing() + Math.PI, dt, 5.0);
	}

	// ---- Radiance-driven decisions (local cascaded light only, via PerspectiveView) ----------------

	/** Minimum sensed cascaded luminance for a glow cue to be trusted. */
	protected static final double GLOW_LUMINANCE_MIN = 1.0;
	/** Minimum directionality for a glow bearing to be trusted. */
	protected static final double GLOW_DIRECTIONALITY_MIN = 0.05;

	/** Non-red ambient glow (green forager / cyan scout / yellow energy) leaking in from one direction. */
	protected static boolean sensesPreyGlow(PerspectiveView view) {
		return (view.glowGreen() + view.glowBlue()) > view.glowRed() * 1.1
				&& view.glowLuminance() > GLOW_LUMINANCE_MIN
				&& view.glowDirectionality() > GLOW_DIRECTIONALITY_MIN;
	}

	/** Strong red-dominant cascaded light (hunter beacon or crimson laser glow) from one direction. */
	protected static boolean sensesHunterGlow(PerspectiveView view) {
		return view.glowRed() > view.glowGreen() * 1.35
				&& view.glowRed() > view.glowBlue() * 1.35
				&& view.glowLuminance() > GLOW_LUMINANCE_MIN
				&& view.glowDirectionality() > GLOW_DIRECTIONALITY_MIN;
	}

	/** True when a wall (obstacle sample or arena edge) is close to the actor. */
	protected static boolean nearWall(PerspectiveView view, double distance) {
		if (view.wallAhead(distance)) return true;
		for (PerspectiveView.WallPoint w : view.walls()) {
			if (w.distance() <= distance) return true;
		}
		return false;
	}

	/**
	 * World heading away from the sensed glow, preferring to tuck behind a nearby visible wall:
	 * among wall samples within {@code reach} whose bearing is within 75 degrees of straight away
	 * from the glow, the closest one is chosen.
	 */
	protected double shadowHeading(PerspectiveView view, double reach) {
		double away = heading + view.glowBearing() + Math.PI;
		double best = away;
		double bestDist = Double.POSITIVE_INFINITY;
		for (PerspectiveView.WallPoint w : view.walls()) {
			if (w.distance() > reach || w.distance() >= bestDist) continue;
			double worldBearing = heading + Math.atan2(w.localY(), w.localX());
			if (Math.abs(PerspectiveView.wrapAngle(worldBearing - away)) < Math.toRadians(75)) {
				bestDist = w.distance();
				best = worldBearing;
			}
		}
		return PerspectiveView.wrapAngle(best);
	}

	protected static PerspectiveView.Contact nearest(List<PerspectiveView.Contact> list) {
		PerspectiveView.Contact best = null;
		for (PerspectiveView.Contact c : list) {
			if (best == null || c.distance() < best.distance()) best = c;
		}
		return best;
	}

	protected static void glow(Graphics2D g, Color c, double r, float alpha) {
		g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, (int) (alpha * 255)))));
		g.fill(new Ellipse2D.Double(-r, -r, 2 * r, 2 * r));
	}

	protected static Path2D poly(double... xy) {
		Path2D p = new Path2D.Double();
		p.moveTo(xy[0], xy[1]);
		for (int i = 2; i < xy.length; i += 2) p.lineTo(xy[i], xy[i + 1]);
		p.closePath();
		return p;
	}

	// ---- Concrete actor kinds ---------------------------------------------------------------------

	/** Fast explorer: sweeps the arena, flees visible hunters, tags visible foragers. */
	public static final class Scout extends Actor {
		public Scout(int id, String name, double x, double y, double heading, long seed) {
			super(id, Kind.SCOUT, name, x, y, heading, seed);
			radius = 9;
		}

		@Override
		public void think(PerspectiveView view, double dt) {
			PerspectiveView.Contact hunter = nearest(view.contactsOfKind(Kind.HUNTER));
			PerspectiveView.Contact prey = nearest(view.contactsOfKind(Kind.FORAGER));
			if (hunter != null) {
				aiState = "EVADE";
				steerAway(hunter, dt);
				moveIntent = 1.0;
			} else if (sensesHunterGlow(view)) {
				// No hunter in sight, but red cascaded light leaks around a corner: duck into shadow.
				aiState = "SHADOW_DUCK";
				steerToward(shadowHeading(view, 110), dt, 4.5);
				moveIntent = 1.0;
			} else if (prey != null) {
				aiState = "TRACK";
				steerToward(heading + prey.bearing(), dt, 4.0);
				moveIntent = 0.85;
				if (prey.distance() < 26 && cooldown <= 0) {
					view.requestTag(prey.id());
					cooldown = 1.5;
					actionFlash = 1;
				}
			} else {
				aiState = "EXPLORE";
				wander(view, dt, 0.7);
			}
			if (view.wallAhead(26)) steerToward(heading + Math.PI * 0.6 * scanDir, dt, 4);
		}

		@Override
		public void renderActor(Graphics2D g, double phase) {
			double pulse = 0.5 + 0.5 * Math.sin(phase * 14);
			// Pulsing thruster plume.
			g.setColor(new Color(120, 220, 255, (int) (90 + 120 * pulse)));
			g.fill(poly(-6, -3.5, -6 - 8 - 7 * pulse, 0, -6, 3.5));
			glow(g, kind.color, 15, 0.12f);
			g.setColor(new Color(0x1B3A4A));
			g.fill(poly(11, 0, -2, 8, -6, 4, -6, -4, -2, -8));
			g.setColor(kind.color);
			g.setStroke(new BasicStroke(1.6f));
			g.draw(poly(11, 0, -2, 8, -6, 4, -6, -4, -2, -8));
			// Side fins flap.
			double flap = Math.sin(phase * 9) * 2.5;
			g.drawLine(-2, 7, -7, (int) Math.round(10 + flap));
			g.drawLine(-2, -7, -7, (int) Math.round(-10 - flap));
			g.setColor(Color.WHITE);
			g.fill(new Ellipse2D.Double(2, -2, 4, 4));
			if (actionFlash > 0) {
				g.setColor(new Color(1f, 1f, 1f, (float) Math.min(1, actionFlash)));
				g.setStroke(new BasicStroke(1.5f));
				g.draw(new Ellipse2D.Double(-16, -16, 32, 32));
			}
		}
	}

	/** Stationary sentry: scans, tracks and fires at the nearest hostile it can actually see. */
	public static final class Turret extends Actor {
		public double barrelAngle;

		public Turret(int id, String name, double x, double y, double heading, long seed) {
			super(id, Kind.TURRET, name, x, y, heading, seed);
			radius = 13;
			barrelAngle = heading;
		}

		@Override
		public void think(PerspectiveView view, double dt) {
			moveIntent = 0;
			PerspectiveView.Contact target = null;
			for (PerspectiveView.Contact c : view.contacts()) {
				if (c.kind() == PerspectiveView.TargetKind.RESOURCE || c.kind() == PerspectiveView.TargetKind.TURRET) continue;
				if (target == null || c.distance() < target.distance()) target = c;
			}
			if (target != null) {
				double want = heading + target.bearing();
				double d = PerspectiveView.wrapAngle(want - barrelAngle);
				barrelAngle = PerspectiveView.wrapAngle(barrelAngle + Math.max(-3.5 * dt, Math.min(3.5 * dt, d)));
				boolean aimed = Math.abs(PerspectiveView.wrapAngle(want - barrelAngle)) < 0.08;
				aiState = aimed && target.distance() < 230 ? "FIRE" : "TRACK";
				if (aimed && target.distance() < 230 && cooldown <= 0) {
					view.requestFire(target.id());
					cooldown = 0.9;
					shots++;
					actionFlash = 1;
				}
			} else {
				aiState = "SCAN";
				barrelAngle = PerspectiveView.wrapAngle(barrelAngle + scanDir * 0.9 * dt);
				if (rng.nextDouble() < dt * 0.25) scanDir = -scanDir;
			}
			// The vision cone follows the barrel.
			heading = barrelAngle;
		}

		@Override
		public void renderActor(Graphics2D g, double phase) {
			AffineTransform old = g.getTransform();
			g.rotate(-heading); // base stays axis aligned; barrel rotates
			g.setColor(new Color(0x3A3024));
			g.fillRect(-12, -12, 24, 24);
			g.setColor(kind.color);
			g.setStroke(new BasicStroke(1.8f));
			g.drawRect(-12, -12, 24, 24);
			for (int i = -1; i <= 1; i += 2) {
				g.drawLine(-12, i * 8, -16, i * 12);
				g.drawLine(12, i * 8, 16, i * 12);
			}
			g.rotate(barrelAngle);
			double recoil = actionFlash > 0 ? -4 * actionFlash : 0;
			g.setColor(new Color(0xD9DDE3));
			g.fillRect((int) Math.round(2 + recoil), -3, 20, 6);
			g.setColor(kind.color.darker());
			g.drawRect((int) Math.round(2 + recoil), -3, 20, 6);
			if (actionFlash > 0.4) {
				g.setColor(new Color(1f, 0.95f, 0.6f, (float) actionFlash));
				g.fill(poly(22, 0, 32, -6, 29, 0, 32, 6));
			}
			g.setTransform(old);
			double p = 0.5 + 0.5 * Math.sin(phase * 4);
			g.setColor(kind.color);
			g.fill(new Ellipse2D.Double(-5, -5, 10, 10));
			glow(g, "FIRE".equals(aiState) ? Color.RED : kind.color, 8 + 2 * p, 0.35f);
		}
	}

	/** Harvester: seeks visible resources, carries them home to its depot, flees visible threats. */
	public static final class Forager extends Actor {
		public final double depotX;
		public final double depotY;
		public static final int CAPACITY = 3;

		public Forager(int id, String name, double x, double y, double heading, double depotX, double depotY, long seed) {
			super(id, Kind.FORAGER, name, x, y, heading, seed);
			this.depotX = depotX;
			this.depotY = depotY;
			radius = 10;
		}

		@Override
		public void think(PerspectiveView view, double dt) {
			PerspectiveView.Contact threat = nearest(view.contactsOfKind(Kind.HUNTER));
			PerspectiveView.Contact turret = nearest(view.contactsOfKind(Kind.TURRET));
			if (threat == null || (turret != null && turret.distance() < threat.distance())) threat = turret != null ? turret : threat;
			PerspectiveView.Contact res = null;
			for (PerspectiveView.Contact c : view.contacts()) {
				if (c.kind() == PerspectiveView.TargetKind.RESOURCE && (res == null || c.distance() < res.distance())) res = c;
			}
			PerspectiveView.Contact seenHunter = nearest(view.contactsOfKind(Kind.HUNTER));
			if (threat != null && threat.distance() < 170) {
				aiState = "FLEE";
				steerAway(threat, dt);
				moveIntent = 1.0;
			} else if (seenHunter == null && sensesHunterGlow(view)) {
				// No hunter in sight, but red cascaded light leaks around a corner: duck into shadow.
				aiState = "SHADOW_DUCK";
				steerToward(shadowHeading(view, 110), dt, 4.0);
				moveIntent = 1.0;
			} else if (cargo >= CAPACITY) {
				aiState = "RETURN";
				double dx = depotX - x, dy = depotY - y;
				if (Math.hypot(dx, dy) < 24) {
					score += cargo;
					cargo = 0;
					actionFlash = 1;
				} else {
					steerToward(Math.atan2(dy, dx), dt, 3.0);
					moveIntent = 0.9;
				}
			} else if (res != null) {
				aiState = "COLLECT";
				steerToward(heading + res.bearing(), dt, 4.0);
				moveIntent = 0.8;
				if (res.distance() < 22 && cooldown <= 0) {
					view.requestCollect(res.id());
					cooldown = 0.4;
				}
			} else if (cargo > 0 && rng.nextDouble() < 0.002) {
				aiState = "RETURN";
				steerToward(Math.atan2(depotY - y, depotX - x), dt, 3.0);
				moveIntent = 0.8;
			} else {
				aiState = "EXPLORE";
				wander(view, dt, 0.65);
			}
			if (view.wallAhead(24) && !"RETURN".equals(aiState)) steerToward(heading + Math.PI * 0.55 * scanDir, dt, 4);
		}

		@Override
		public void renderActor(Graphics2D g, double phase) {
			// Six procedural legs.
			g.setColor(kind.color.darker());
			g.setStroke(new BasicStroke(1.6f));
			for (int i = 0; i < 3; i++) {
				double lx = -6 + i * 6;
				double sw = Math.sin(phase * 11 + i * 2.1) * 3;
				g.drawLine((int) lx, 4, (int) (lx + sw - 2), 12);
				g.drawLine((int) lx, -4, (int) (lx - sw - 2), -12);
			}
			if (cargo > 0) glow(g, new Color(0xFFE066), 12 + cargo * 3 + 2 * Math.sin(phase * 6), 0.18f + 0.08f * cargo);
			g.setColor(new Color(0x23402A));
			g.fill(new Ellipse2D.Double(-9, -6, 18, 12));
			g.setColor(kind.color);
			g.setStroke(new BasicStroke(1.6f));
			g.draw(new Ellipse2D.Double(-9, -6, 18, 12));
			g.drawLine(0, -6, 0, 6);
			// Cargo pods on the back.
			for (int i = 0; i < cargo; i++) {
				g.setColor(new Color(0xFFE066));
				g.fill(new Ellipse2D.Double(-8 + i * 4.5, -2.5, 4, 4));
			}
			g.setColor(kind.color);
			g.fill(new Ellipse2D.Double(6, -3.5, 7, 7));
			double mand = Math.sin(phase * 8) * 1.5;
			g.drawLine(12, -2, Math.round(16), (int) Math.round(-4 - mand));
			g.drawLine(12, 2, Math.round(16), (int) Math.round(4 + mand));
		}
	}

	/** Predator: patrols, chases prey it sees, and lunges to strike when close. */
	public static final class Hunter extends Actor {
		/** World heading toward the last seen prey (for pursuit bank shots after losing sight). */
		public double lastPreyHeading;
		public int lastPreyId = -1;
		/** Seconds of pursuit memory left after the prey left the vision cone. */
		public double preyMemory;
		public int lasersFired;
		public int laserHits;
		/**
		 * Last laser request of this tick (-2 = none, -1 = probing bank shot, otherwise target id).
		 * Diagnostic only: the laser itself is resolved from the LASER intent on the PerspectiveView by the
		 * gated {@code combat:resolve} listener, which now runs after thinking and before the next sweep.
		 */
		public int pendingLaser = -2;
		public static final int NO_LASER = -2;

		public Hunter(int id, String name, double x, double y, double heading, long seed) {
			super(id, Kind.HUNTER, name, x, y, heading, seed);
			radius = 12;
		}

		@Override
		public void think(PerspectiveView view, double dt) {
			PerspectiveView.Contact prey = null;
			for (PerspectiveView.Contact c : view.contacts()) {
				if (c.kind() != PerspectiveView.TargetKind.SCOUT && c.kind() != PerspectiveView.TargetKind.FORAGER) continue;
				if (prey == null || c.distance() < prey.distance()) prey = c;
			}
			pendingLaser = NO_LASER;
			preyMemory = Math.max(0, preyMemory - dt);
			if (prey != null) {
				lastPreyHeading = PerspectiveView.wrapAngle(heading + prey.bearing());
				lastPreyId = prey.id();
				preyMemory = 3.0;
				steerToward(heading + prey.bearing(), dt, 5.0);
				boolean locked = Math.abs(prey.bearing()) < 0.10;
				if (prey.distance() < 48) {
					aiState = "LUNGE";
					moveIntent = 1.35;
					if (prey.distance() < 24 && cooldown <= 0) {
						view.requestStrike(prey.id());
						cooldown = 1.2;
						lunge = 1;
						actionFlash = 1;
					}
				} else {
					aiState = locked ? "LASER LOCK" : "CHASE";
					moveIntent = 1.0;
				}
				// Locked on a visible target: fire the bouncing laser (claws stay a close-range backup).
				if (locked && cooldown <= 0) {
					view.requestLaser(prey.id());
					pendingLaser = prey.id();
					cooldown = 0.9;
					shots++;
					actionFlash = 1;
				}
			} else if (sensesPreyGlow(view)) {
				// No prey in sight, but non-red cascaded glow leaks around a corner: stalk the glow.
				aiState = "GLOW_STALK";
				double glowHeading = PerspectiveView.wrapAngle(heading + view.glowBearing());
				steerToward(glowHeading, dt, 3.5);
				moveIntent = 0.8;
				// Close to a wall with strong corner glow: probe around it with a bouncing bank shot.
				if (cooldown <= 0 && nearWall(view, 60) && Math.abs(view.glowBearing()) < 0.35) {
					view.requestLaser(-1);
					pendingLaser = -1;
					cooldown = 1.1;
					shots++;
					actionFlash = 1;
				}
			} else if (preyMemory > 0) {
				// Lost sight around a corner: pursue the last known heading and fire probing bank shots.
				aiState = "BANK SHOT";
				steerToward(lastPreyHeading, dt, 4.0);
				moveIntent = 0.9;
				if (cooldown <= 0 && Math.abs(PerspectiveView.wrapAngle(lastPreyHeading - heading)) < 0.3) {
					view.requestLaser(-1);
					pendingLaser = -1;
					cooldown = 1.1;
					shots++;
					actionFlash = 1;
				}
			} else {
				aiState = "PATROL";
				wander(view, dt, 0.6);
			}
			if (view.wallAhead(28) && prey == null && preyMemory <= 0 && !"GLOW_STALK".equals(aiState)) steerToward(heading + Math.PI * 0.6 * scanDir, dt, 4);
		}

		@Override
		public void renderActor(Graphics2D g, double phase) {
			double l = Math.max(0, lunge);
			double stretch = 1 + 0.45 * l;
			// Trailing tail sway.
			g.setColor(kind.color.darker());
			g.setStroke(new BasicStroke(2.2f));
			Path2D tail = new Path2D.Double();
			tail.moveTo(-8, 0);
			for (int i = 1; i <= 6; i++) tail.lineTo(-8 - i * 2.2, Math.sin(phase * 10 - i * 0.8) * 3.0);
			g.draw(tail);
			glow(g, kind.color, 16, 0.12f + 0.2f * (float) l);
			// Laser muzzle: twin emitter prongs that flare white-hot right after a shot.
			double flash = Math.max(0, actionFlash);
			g.setColor(kind.color.brighter());
			g.setStroke(new BasicStroke(1.8f));
			g.drawLine(12, 3, 19, 3);
			g.drawLine(12, -3, 19, -3);
			if (flash > 0.3) {
				g.setColor(new Color(1f, 0.85f, 1f, (float) Math.min(1, flash)));
				g.fill(new Ellipse2D.Double(17, -3.5, 7, 7));
			}
			AffineTransform old = g.getTransform();
			g.scale(stretch, 1 / Math.sqrt(stretch));
			Path2D body = poly(14, 0, 2, 8, -8, 6, -8, -6, 2, -8);
			g.setColor(new Color(0x4A1E26));
			g.fill(body);
			g.setColor(kind.color);
			g.setStroke(new BasicStroke(1.7f));
			g.draw(body);
			// Claws open during a lunge.
			double open = 3 + 5 * l;
			g.drawLine(10, 4, 18, (int) Math.round(open + 3));
			g.drawLine(10, -4, 18, (int) Math.round(-open - 3));
			g.setColor(new Color(0xFFE0E0));
			g.fill(new Ellipse2D.Double(4, -4.5, 3, 3));
			g.fill(new Ellipse2D.Double(4, 1.5, 3, 3));
			g.setTransform(old);
		}
	}
}
