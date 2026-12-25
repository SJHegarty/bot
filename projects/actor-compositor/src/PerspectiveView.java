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

	public enum IntentKind { FIRE, STRIKE, COLLECT, TAG }

	public record Intent(IntentKind kind, int targetId) {}

	public final int observerId;
	public final Actor.Kind observerKind;
	public final double observerX;
	public final double observerY;
	public final double heading;
	public final double visionRange;
	public final double visionHalfAngle;
	public final boolean wallAhead;
	private final List<Contact> contacts;
	private final List<WallPoint> walls;
	private final List<Intent> intents = new ArrayList<>();

	public PerspectiveView(Actor observer, List<Contact> contacts, List<WallPoint> walls, boolean wallAhead) {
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

	public static double wrapAngle(double a) {
		while (a > Math.PI) a -= 2 * Math.PI;
		while (a < -Math.PI) a += 2 * Math.PI;
		return a;
	}
}
