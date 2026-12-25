package project;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What one actor perceives right now: only the entities inside its own vision cone and line-of-sight
 * radius that are not occluded by obstacles, expressed in the actor's own local frame
 * (forward = +x, right = +y). Actors also use it to report intended interactions back to the
 * compositor; they never get a reference to the arena itself.
 */
public final class PerspectiveView {

	public enum TargetKind { SCOUT, TURRET, FORAGER, HUNTER, RESOURCE }

	/** A perceived entity in actor-local coordinates. */
	public record Contact(int id, TargetKind kind, double localX, double localY, double distance, double bearing, String label) {}

	/** An obstacle corner / wall sample visible to the actor, in actor-local coordinates. */
	public record WallPoint(double localX, double localY, double distance) {}

	public enum IntentKind { FIRE, STRIKE, COLLECT, TAG, LASER }

	public record Intent(IntentKind kind, int targetId) {}

	public final int observerId;
	public final Actor.Kind observerKind;
	public final double observerX;
	public final double observerY;
	public final double heading;
	public final double visionRange;
	public final double visionHalfAngle;
	public final boolean wallAhead;
	/** Locally sensed cascaded irradiance (linear RGB) at this actor's own position. */
	public final double glowR;
	public final double glowG;
	public final double glowB;
	/** Bearing (actor-local, radians) toward the dominant incoming cascaded light. */
	public final double glowBearing;
	/** How directional the sensed glow is, 0 = even from all sides, 1 = from one direction. */
	public final double glowDirectionality;
	/** Luminance change across the actor's immediate neighbourhood toward the glow (local gradient magnitude). */
	public final double glowGradient;
	private final List<Contact> contacts;
	private final List<WallPoint> walls;
	private final List<Intent> intents = new ArrayList<>();

	public PerspectiveView(Actor observer, List<Contact> contacts, List<WallPoint> walls, boolean wallAhead) {
		this(observer, contacts, walls, wallAhead, new double[] {0, 0, 0}, 0, 0, 0);
	}

	/**
	 * @param glow locally sampled cascaded irradiance RGB at the observer (no global field access)
	 * @param glowBearing actor-local bearing toward the dominant incoming light
	 */
	public PerspectiveView(Actor observer, List<Contact> contacts, List<WallPoint> walls, boolean wallAhead,
			double[] glow, double glowBearing, double glowDirectionality, double glowGradient) {
		this.observerId = observer.id;
		this.observerKind = observer.kind;
		this.observerX = observer.x;
		this.observerY = observer.y;
		this.heading = observer.heading;
		this.visionRange = observer.kind.visionRange;
		this.visionHalfAngle = observer.kind.visionHalfAngle;
		this.contacts = Collections.unmodifiableList(new ArrayList<>(contacts));
		this.walls = Collections.unmodifiableList(new ArrayList<>(walls));
		this.wallAhead = wallAhead;
		this.glowR = glow[0];
		this.glowG = glow[1];
		this.glowB = glow[2];
		this.glowBearing = glowBearing;
		this.glowDirectionality = glowDirectionality;
		this.glowGradient = glowGradient;
	}

	/** Perceived cascaded glow brightness at the actor's own position. */
	public double glowLuminance() {
		return 0.2126 * glowR + 0.7152 * glowG + 0.0722 * glowB;
	}

	public double glowRed() {
		return glowR;
	}

	public double glowGreen() {
		return glowG;
	}

	public double glowBlue() {
		return glowB;
	}

	/** Actor-local bearing (radians) toward the dominant incoming cascaded light. */
	public double glowBearing() {
		return glowBearing;
	}

	/** How directional the sensed cascaded glow is (0 = even, 1 = from one direction). */
	public double glowDirectionality() {
		return glowDirectionality;
	}

	public List<Contact> contacts() {
		return contacts;
	}

	public List<WallPoint> walls() {
		return walls;
	}

	public List<Contact> contactsOfKind(Actor.Kind kind) {
		List<Contact> out = new ArrayList<>();
		for (Contact c : contacts) {
			if (c.kind().name().equals(kind.name())) out.add(c);
		}
		return out;
	}

	public boolean sees(int id) {
		for (Contact c : contacts) {
			if (c.id() == id) return true;
		}
		return false;
	}

	public boolean wallAhead(double distance) {
		return wallAhead && distance > 0;
	}

	public List<Intent> intents() {
		return intents;
	}

	public void requestFire(int targetId) {
		intents.add(new Intent(IntentKind.FIRE, targetId));
	}

	public void requestStrike(int targetId) {
		intents.add(new Intent(IntentKind.STRIKE, targetId));
	}

	public void requestCollect(int targetId) {
		intents.add(new Intent(IntentKind.COLLECT, targetId));
	}

	public void requestTag(int targetId) {
		intents.add(new Intent(IntentKind.TAG, targetId));
	}

	/** Hunter laser: fire a wall-bouncing beam along the actor's current heading (targetId -1 = probing bank shot). */
	public void requestLaser(int targetId) {
		intents.add(new Intent(IntentKind.LASER, targetId));
	}

	public static double wrapAngle(double a) {
		while (a > Math.PI) a -= 2 * Math.PI;
		while (a < -Math.PI) a += 2 * Math.PI;
		return a;
	}
}
