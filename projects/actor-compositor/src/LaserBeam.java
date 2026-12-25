package project;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A Hunter's wall-bouncing laser shot: the polyline of specularly reflected segments traced by
 * {@link Arena#traceBouncingLaser}, plus the wall bounce points and the actor it finally struck (if any).
 * The beam stays active while {@link #ttl} &gt; 0, fading out and feeding the Radiance Cascades meanwhile.
 */
public final class LaserBeam {

	/** One straight piece of the beam between the muzzle, a bounce, a wall or an actor. */
	public record Segment(double x0, double y0, double x1, double y1, double dx, double dy) {
		public double length() {
			return Math.hypot(x1 - x0, y1 - y0);
		}
	}

	/** A point where the beam reflected off a wall / obstacle, with the surface normal used. */
	public record Bounce(double x, double y, double nx, double ny) {}

	public final int shooterId;
	public final String shooterName;
	private final List<Segment> segments = new ArrayList<>();
	private final List<Bounce> bounces = new ArrayList<>();
	public int hitActorId = -1;
	public String hitActorName;
	public double hitX;
	public double hitY;
	public double totalLength;
	public double ttl;
	public final double maxLife;

	public LaserBeam(int shooterId, String shooterName, double life) {
		this.shooterId = shooterId;
		this.shooterName = shooterName;
		this.ttl = life;
		this.maxLife = life;
	}

	void addSegment(double x0, double y0, double x1, double y1, double dx, double dy) {
		segments.add(new Segment(x0, y0, x1, y1, dx, dy));
		totalLength += Math.hypot(x1 - x0, y1 - y0);
	}

	void addBounce(double x, double y, double nx, double ny) {
		bounces.add(new Bounce(x, y, nx, ny));
	}

	/** Adds a segment already projected into an observer's local frame (inspector rendering). */
	public void addLocalSegment(double x0, double y0, double x1, double y1, double dx, double dy) {
		addSegment(x0, y0, x1, y1, dx, dy);
	}

	/** Adds a bounce point already projected into an observer's local frame (inspector rendering). */
	public void addBounceLocal(double x, double y) {
		addBounce(x, y, 0, 0);
	}

	public List<Segment> segments() {
		return Collections.unmodifiableList(segments);
	}

	public List<Bounce> bounces() {
		return Collections.unmodifiableList(bounces);
	}

	public int bounceCount() {
		return bounces.size();
	}

	public boolean hitActor() {
		return hitActorId >= 0;
	}

	/** Fade factor 1 (just fired) down to 0 (expired). */
	public double alpha() {
		return maxLife <= 0 ? 0 : Math.max(0, Math.min(1, ttl / maxLife));
	}

	/** End point of the last segment. */
	public double endX() {
		return segments.isEmpty() ? 0 : segments.get(segments.size() - 1).x1();
	}

	public double endY() {
		return segments.isEmpty() ? 0 : segments.get(segments.size() - 1).y1();
	}
}
