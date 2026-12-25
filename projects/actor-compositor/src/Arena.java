package project;

import deltavcs.exec.ExecutionDag;

import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * The compositor: owns the world, builds each actor's {@link PerspectiveView}, lets every actor think
 * on its own perspective, then resolves the interactions actors requested.
 *
 * <p>Lifecycle is driven by a {@link ExecutionDag}: {@code arena:constructed} opens the match scope that
 * gates the sensor and combat listeners, the unbounded {@code compositor:daemon} scope receives every
 * {@code compositor:tick}, and {@code arena:disposed} closes the match scope. World entities are
 * projected into actor-local coordinates through a registered {@code ConstraintMapping}.
 */
public final class Arena {

	public static final double WIDTH = 960;
	public static final double HEIGHT = 720;

	/** A world entity as the compositor knows it (actors never see this type). */
	public record WorldEntity(int id, PerspectiveView.TargetKind kind, double x, double y, String label, boolean active) {}

	/** Pair of an observer and a world entity, projected into the observer's local frame. */
	public record Sighting(Actor observer, WorldEntity entity) {}

	/** Actor-local projection of a world entity. */
	public record LocalPoint(int id, double localX, double localY, double distance, double bearing) {}

	public static final class Resource {
		public final int id;
		public double x;
		public double y;
		public boolean available = true;
		public double regrow;

		Resource(int id, double x, double y) {
			this.id = id;
			this.x = x;
			this.y = y;
		}
	}

	/** Short-lived visual effect (shot tracer, strike, pickup). */
	public static final class Effect {
		public final double x0, y0, x1, y1;
		public final java.awt.Color color;
		public double life;
		public final double maxLife;

		Effect(double x0, double y0, double x1, double y1, java.awt.Color color, double life) {
			this.x0 = x0;
			this.y0 = y0;
			this.x1 = x1;
			this.y1 = y1;
			this.color = color;
			this.life = life;
			this.maxLife = life;
		}
	}

	public final List<Actor> actors = new ArrayList<>();
	public final List<Rectangle2D.Double> obstacles = new ArrayList<>();
	public final List<Resource> resources = new ArrayList<>();
	public final List<Effect> effects = new ArrayList<>();
	public final ExecutionDag dag = new ExecutionDag();
	/** 2D Radiance Cascades GI / visibility layer over a 160x96 world grid. */
	public final RadianceCascades radiance = new RadianceCascades(WIDTH, HEIGHT, 160, 96);
	public double radianceMillis;
	public final Map<Integer, PerspectiveView> perspectives = new LinkedHashMap<>();
	public ExecutionDag.Daemon daemon;
	public ExecutionDag.Subscription sensorSub;
	public ExecutionDag.Subscription combatSub;
	public long ticks;
	public int sensorPasses;
	public int combatPasses;
	public boolean disposed;
	private long seed;
	private Random rng;

	public Arena(long seed) {
		construct(seed);
	}

	public void construct(long seed) {
		this.seed = seed;
		rng = new Random(seed);
		actors.clear();
		obstacles.clear();
		resources.clear();
		effects.clear();
		perspectives.clear();
		ticks = 0;
		disposed = false;

		obstacles.add(new Rectangle2D.Double(250, 120, 40, 220));
		obstacles.add(new Rectangle2D.Double(420, 420, 220, 36));
		obstacles.add(new Rectangle2D.Double(640, 140, 36, 200));
		obstacles.add(new Rectangle2D.Double(120, 470, 180, 34));
		obstacles.add(new Rectangle2D.Double(760, 470, 40, 160));
		obstacles.add(new Rectangle2D.Double(440, 200, 90, 34));

		int id = 1;
		addActor(new Actor.Scout(id++, "Scout A", 0, 0, 0, seed + 1));
		addActor(new Actor.Scout(id++, "Scout B", 0, 0, 0, seed + 2));
		addActor(new Actor.Turret(id++, "Turret A", 0, 0, 0, seed + 3));
		addActor(new Actor.Turret(id++, "Turret B", 0, 0, 0, seed + 4));
		addActor(new Actor.Forager(id++, "Forager A", 0, 0, 0, 60, 60, seed + 5));
		addActor(new Actor.Forager(id++, "Forager B", 0, 0, 0, WIDTH - 60, HEIGHT - 60, seed + 6));
		addActor(new Actor.Hunter(id++, "Hunter A", 0, 0, 0, seed + 7));
		addActor(new Actor.Hunter(id++, "Hunter B", 0, 0, 0, seed + 8));
		for (Actor a : actors) placeFree(a);

		for (int i = 0; i < 14; i++) {
			Resource r = new Resource(1000 + i, 0, 0);
			placeFreeResource(r);
			resources.add(r);
		}

		// Constraint mapping: world entity -> observer-local coordinates, with invariants.
		dag.registerMapping(Sighting.class, LocalPoint.class, s -> {
			double dx = s.entity.x() - s.observer.x;
			double dy = s.entity.y() - s.observer.y;
			double c = Math.cos(-s.observer.heading), sn = Math.sin(-s.observer.heading);
			double lx = dx * c - dy * sn;
			double ly = dx * sn + dy * c;
			return new LocalPoint(s.entity.id(), lx, ly, Math.hypot(dx, dy), PerspectiveView.wrapAngle(Math.atan2(dy, dx) - s.observer.heading));
		}, lp -> {
			if (Math.abs(Math.hypot(lp.localX(), lp.localY()) - lp.distance()) > 1e-6) {
				throw new IllegalStateException("local projection changed distance");
			}
		});

		sensorSub = dag.on("sensor:sweep", "arena:constructed", "arena:disposed", e -> {
			sensorPasses++;
			buildPerspectives();
		});
		combatSub = dag.on("combat:resolve", "arena:constructed", "arena:disposed", e -> {
			combatPasses++;
			resolveIntents();
		});
		dag.fire("arena:constructed");
		daemon = dag.startDaemon("compositor:daemon");
		daemon.on("compositor:tick", e -> {
			double dt = e.payload() instanceof Double d ? d : 1.0 / 60.0;
			simulate(dt);
		});
		updateRadiance();
		dag.fire("sensor:sweep");
	}

	private void addActor(Actor a) {
		actors.add(a);
	}

	private boolean free(double x, double y, double r) {
		if (x < r + 8 || y < r + 8 || x > WIDTH - r - 8 || y > HEIGHT - r - 8) return false;
		for (Rectangle2D.Double o : obstacles) {
			if (o.x - r - 4 < x && x < o.x + o.width + r + 4 && o.y - r - 4 < y && y < o.y + o.height + r + 4) return false;
		}
		return true;
	}

	private void placeFree(Actor a) {
		for (int tries = 0; tries < 500; tries++) {
			double x = 30 + rng.nextDouble() * (WIDTH - 60);
			double y = 30 + rng.nextDouble() * (HEIGHT - 60);
			boolean ok = free(x, y, a.radius + 10);
			for (Actor b : actors) {
				if (b != a && b.x != 0 && Math.hypot(b.x - x, b.y - y) < 70) ok = false;
			}
			if (ok) {
				a.x = x;
				a.y = y;
				a.heading = rng.nextDouble() * 2 * Math.PI - Math.PI;
				a.wanderHeading = a.heading;
				if (a instanceof Actor.Turret t) t.barrelAngle = a.heading;
				return;
			}
		}
		a.x = WIDTH / 2;
		a.y = HEIGHT / 2;
	}

	private void placeFreeResource(Resource r) {
		for (int tries = 0; tries < 500; tries++) {
			double x = 30 + rng.nextDouble() * (WIDTH - 60);
			double y = 30 + rng.nextDouble() * (HEIGHT - 60);
			if (free(x, y, 8)) {
				r.x = x;
				r.y = y;
				return;
			}
		}
	}

	public void dispose() {
		if (disposed) return;
		dag.fire("arena:disposed");
		if (daemon != null) daemon.stop();
		disposed = true;
	}

	/** Advances the compositor by one frame through the daemon tick scope. */
	public void step(double dt) {
		if (disposed || daemon == null) return;
		if (daemon.tick("compositor:tick", dt)) ticks++;
	}

	private void simulate(double dt) {
		dag.fire("sensor:sweep");
		for (Actor a : actors) {
			if (!a.alive) continue;
			PerspectiveView view = perspectives.get(a.id);
			a.moveIntent = 0;
			a.think(view, dt);
		}
		dag.fire("combat:resolve");
		for (Actor a : actors) {
			a.animPhase += dt;
			a.cooldown = Math.max(0, a.cooldown - dt);
			a.actionFlash = Math.max(0, a.actionFlash - dt * 3);
			a.lunge = Math.max(0, a.lunge - dt * 3);
			if (!a.alive) {
				a.respawnTimer -= dt;
				if (a.respawnTimer <= 0) {
					a.alive = true;
					a.health = 100;
					placeFree(a);
				}
				continue;
			}
			double speed = a.kind.speed * Math.max(0, Math.min(1.4, a.moveIntent));
			if (speed > 0) move(a, Math.cos(a.heading) * speed * dt, Math.sin(a.heading) * speed * dt);
		}
		for (Resource r : resources) {
			if (!r.available) {
				r.regrow -= dt;
				if (r.regrow <= 0) {
					r.available = true;
					placeFreeResource(r);
				}
			}
		}
		effects.removeIf(fx -> (fx.life -= dt) <= 0);
		updateRadiance();
	}

	/** Beacon colour of an actor class: warm/cool hues chosen so coloured shadows and mixing read clearly. */
	public static java.awt.Color beaconColor(Actor.Kind k) {
		return switch (k) {
			case SCOUT -> new java.awt.Color(0x3CC8FF);
			case TURRET -> new java.awt.Color(0xFFA030);
			case FORAGER -> new java.awt.Color(0x5CFF7A);
			case HUNTER -> new java.awt.Color(0xFF3B5C);
		};
	}

	/** Rebuilds the obstacle + emissive fields from live entities and solves the radiance cascades. */
	public void updateRadiance() {
		radiance.clearScene();
		for (Rectangle2D.Double o : obstacles) radiance.addObstacle(o.x, o.y, o.width, o.height);
		double pulse = 0.85 + 0.15 * Math.sin(ticks * 0.11);
		for (Actor a : actors) {
			if (!a.alive) continue;
			java.awt.Color c = beaconColor(a.kind);
			double intensity = (2.6 + 2.2 * a.actionFlash) * pulse;
			radiance.addEmitter(a.x, a.y, 34, c.getRed() / 255.0, c.getGreen() / 255.0, c.getBlue() / 255.0, intensity);
		}
		for (Resource r : resources) {
			if (r.available) radiance.addEmitter(r.x, r.y, 22, 1.0, 0.86, 0.35, 1.6);
		}
		for (Effect fx : effects) {
			double fade = Math.max(0, fx.life / fx.maxLife);
			radiance.addEmitterSegment(fx.x0, fx.y0, fx.x1, fx.y1, 16,
					fx.color.getRed() / 255.0, fx.color.getGreen() / 255.0, fx.color.getBlue() / 255.0, 3.0 * fade);
		}
		radiance.solve();
		radianceMillis = radiance.lastSolveMillis();
	}

	private void move(Actor a, double dx, double dy) {
		double step = Math.hypot(dx, dy);
		double nx = a.x + dx;
		boolean bx = free(nx, a.y, a.radius) && !hitsActor(a, nx, a.y);
		if (bx) a.x = nx;
		double ny = a.y + dy;
		boolean by = free(a.x, ny, a.radius) && !hitsActor(a, a.x, ny);
		if (by) a.y = ny;
		if (!bx || !by) {
			// Blocked: slide along the obstacle instead of freezing against it.
			double side = a.scanDir >= 0 ? 1 : -1;
			double sx = a.x + Math.cos(a.heading + side * Math.PI / 2) * step * 1.2;
			double sy = a.y + Math.sin(a.heading + side * Math.PI / 2) * step * 1.2;
			if (free(sx, sy, a.radius) && !hitsActor(a, sx, sy)) {
				a.x = sx;
				a.y = sy;
			} else {
				a.scanDir = -side;
			}
			a.wanderTimer = 0;
		}
	}

	private boolean hitsActor(Actor a, double x, double y) {
		for (Actor b : actors) {
			if (b != a && b.alive && Math.hypot(b.x - x, b.y - y) < a.radius + b.radius) return true;
		}
		return false;
	}

	// ---- Perspective construction -----------------------------------------------------------------

	public List<WorldEntity> worldEntities() {
		List<WorldEntity> out = new ArrayList<>();
		for (Actor a : actors) {
			out.add(new WorldEntity(a.id, PerspectiveView.TargetKind.valueOf(a.kind.name()), a.x, a.y, a.name, a.alive));
		}
		for (Resource r : resources) {
			out.add(new WorldEntity(r.id, PerspectiveView.TargetKind.RESOURCE, r.x, r.y, "Resource", r.available));
		}
		return out;
	}

	/** True when the straight line between two points is blocked by any obstacle. */
	public boolean occluded(double x0, double y0, double x1, double y1) {
		for (Rectangle2D.Double o : obstacles) {
			if (o.intersectsLine(x0, y0, x1, y1)) return true;
		}
		return false;
	}

	/** Whether {@code observer} can currently perceive the point (range + cone + occlusion). */
	public boolean canSee(Actor observer, double x, double y) {
		double dx = x - observer.x, dy = y - observer.y;
		double dist = Math.hypot(dx, dy);
		if (dist > observer.kind.visionRange) return false;
		double bearing = Math.abs(PerspectiveView.wrapAngle(Math.atan2(dy, dx) - observer.heading));
		if (bearing > observer.kind.visionHalfAngle && dist > observer.radius + 14) return false;
		return !occluded(observer.x, observer.y, x, y);
	}

	public PerspectiveView buildPerspective(Actor observer) {
		List<PerspectiveView.Contact> contacts = new ArrayList<>();
		for (WorldEntity e : worldEntities()) {
			if (e.id == observer.id || !e.active) continue;
			if (!canSee(observer, e.x, e.y)) continue;
			LocalPoint lp = dag.project(new Sighting(observer, e), LocalPoint.class);
			contacts.add(new PerspectiveView.Contact(e.id, e.kind, lp.localX(), lp.localY(), lp.distance(), lp.bearing(), e.label));
		}
		List<PerspectiveView.WallPoint> walls = new ArrayList<>();
		for (Rectangle2D.Double o : obstacles) {
			// Sample obstacle outlines; keep samples inside the cone with clear line of sight.
			double[][] corners = {{o.x, o.y}, {o.x + o.width, o.y}, {o.x + o.width, o.y + o.height}, {o.x, o.y + o.height}};
			for (int i = 0; i < 4; i++) {
				double ax = corners[i][0], ay = corners[i][1];
				double bx = corners[(i + 1) % 4][0], by = corners[(i + 1) % 4][1];
				int n = (int) Math.max(1, Math.hypot(bx - ax, by - ay) / 8);
				for (int k = 0; k <= n; k++) {
					double px = ax + (bx - ax) * k / n, py = ay + (by - ay) * k / n;
					double dx = px - observer.x, dy = py - observer.y;
					double dist = Math.hypot(dx, dy);
					if (dist > observer.kind.visionRange) continue;
					if (Math.abs(PerspectiveView.wrapAngle(Math.atan2(dy, dx) - observer.heading)) > observer.kind.visionHalfAngle) continue;
					// Pull the sample slightly toward the observer so the wall face itself does not occlude it.
					double sx = px - dx / Math.max(dist, 1e-6) * 1.5, sy = py - dy / Math.max(dist, 1e-6) * 1.5;
					if (occluded(observer.x, observer.y, sx, sy)) continue;
					double c = Math.cos(-observer.heading), sn = Math.sin(-observer.heading);
					walls.add(new PerspectiveView.WallPoint(dx * c - dy * sn, dx * sn + dy * c, dist));
				}
			}
		}
		boolean wallAhead = false;
		for (double d = observer.radius + 2; d <= observer.radius + 34; d += 4) {
			double px = observer.x + Math.cos(observer.heading) * d, py = observer.y + Math.sin(observer.heading) * d;
			if (px < 4 || py < 4 || px > WIDTH - 4 || py > HEIGHT - 4) wallAhead = true;
			for (Rectangle2D.Double o : obstacles) {
				if (o.contains(px, py)) wallAhead = true;
			}
		}
		// Local cascaded-light sensing: only the observer's own position and immediate neighbourhood.
		double[] glow = radiance.sampleIrradiance(observer.x, observer.y);
		double glowBearing = PerspectiveView.wrapAngle(radiance.sampleLightDirection(observer.x, observer.y) - observer.heading);
		double directionality = radiance.sampleDirectionality(observer.x, observer.y);
		double reach = observer.radius + 10;
		double ahead = radiance.sampleLuminance(observer.x + Math.cos(observer.heading) * reach, observer.y + Math.sin(observer.heading) * reach);
		double behind = radiance.sampleLuminance(observer.x - Math.cos(observer.heading) * reach, observer.y - Math.sin(observer.heading) * reach);
		return new PerspectiveView(observer, contacts, walls, wallAhead, glow, glowBearing, directionality, (ahead - behind) / (2 * reach));
	}

	private void buildPerspectives() {
		perspectives.clear();
		for (Actor a : actors) {
			if (a.alive) perspectives.put(a.id, buildPerspective(a));
		}
	}

	public int visibleContacts() {
		int n = 0;
		for (PerspectiveView v : perspectives.values()) n += v.contacts().size();
		return n;
	}

	private Actor actorById(int id) {
		for (Actor a : actors) {
			if (a.id == id) return a;
		}
		return null;
	}

	private void resolveIntents() {
		for (Actor a : actors) {
			PerspectiveView v = perspectives.get(a.id);
			if (!a.alive || v == null) continue;
			for (PerspectiveView.Intent in : v.intents()) {
				Actor target = actorById(in.targetId());
				switch (in.kind()) {
					case FIRE -> {
						if (target == null || !target.alive || !canSee(a, target.x, target.y)) break;
						target.health -= 20;
						effects.add(new Effect(a.x, a.y, target.x, target.y, new java.awt.Color(0xFFD27A), 0.18));
						if (target.health <= 0) kill(target, a);
					}
					case STRIKE -> {
						if (target == null || !target.alive || Math.hypot(target.x - a.x, target.y - a.y) > 30) break;
						target.health -= 35;
						effects.add(new Effect(a.x, a.y, target.x, target.y, new java.awt.Color(0xFF5C6C), 0.25));
						if (target.health <= 0) kill(target, a);
					}
					case TAG -> {
						if (target == null || !target.alive) break;
						a.score++;
						effects.add(new Effect(a.x, a.y, target.x, target.y, new java.awt.Color(0x4FD8FF), 0.3));
					}
					case COLLECT -> {
						for (Resource r : resources) {
							if (r.id == in.targetId() && r.available && Math.hypot(r.x - a.x, r.y - a.y) < 26) {
								r.available = false;
								r.regrow = 9;
								a.cargo++;
								a.actionFlash = 1;
								effects.add(new Effect(a.x, a.y, r.x, r.y, new java.awt.Color(0xFFE066), 0.3));
							}
						}
					}
				}
			}
		}
	}

	private void kill(Actor target, Actor by) {
		target.alive = false;
		target.respawnTimer = 4;
		by.score++;
	}

	public long seed() {
		return seed;
	}
}
