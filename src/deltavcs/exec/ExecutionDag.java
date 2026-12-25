package deltavcs.exec;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Prototype execution / event-dispatch DAG.
 *
 * <p>Events are dispatched to handlers in registration order. A handler may declare a
 * <em>lifecycle gate</em>: it is only active after its opening lifecycle event has fired
 * (for example {@code level:constructed}) and until its closing lifecycle event fires
 * (for example {@code level:disposed}). Firing the handler's event before the gate opens,
 * or after it closes, does not invoke the handler.
 *
 * <p>A lifecycle event opened without a closing bound starts a long-lived <em>daemon</em>
 * scope that stays active until it is explicitly stopped, and keeps receiving recurring
 * work / tick events while it is open.
 *
 * <p>Constraint mappings ({@link ConstraintMapping}) project live objects between feature
 * sets while enforcing invariants; see {@link #registerMapping} and {@link #project}.
 */
public final class ExecutionDag {

	/** Receives a dispatched event and its payload. */
	@FunctionalInterface
	public interface Handler {
		void handle(Event event);
	}

	/** A dispatched event: its name, payload and monotonically increasing sequence number. */
	public record Event(String name, Object payload, long sequence) {}

	/** Registration of a handler; can be removed again. */
	public static final class Subscription {
		private final ExecutionDag dag;
		private final String event;
		private final Registration registration;
		private boolean cancelled;

		private Subscription(ExecutionDag dag, String event, Registration registration) {
			this.dag = dag;
			this.event = event;
			this.registration = registration;
		}

		public String event() {
			return event;
		}

		/** True when the subscription is not cancelled and its lifecycle gate (if any) is open. */
		public boolean isActive() {
			return !cancelled && registration.active();
		}

		public void cancel() {
			if (cancelled) return;
			cancelled = true;
			List<Registration> list = dag.handlers.get(event);
			if (list != null) list.remove(registration);
		}
	}

	private static final class Gate {
		final String opensOn;
		final String closesOn; // null: unbounded (daemon scope)
		boolean open;
		long openedCount;
		long closedCount;

		Gate(String opensOn, String closesOn) {
			this.opensOn = opensOn;
			this.closesOn = closesOn;
		}
	}

	private static final class Registration {
		final Handler handler;
		final Gate gate; // null: always active

		Registration(Handler handler, Gate gate) {
			this.handler = handler;
			this.gate = gate;
		}

		boolean active() {
			return gate == null || gate.open;
		}
	}

	private final Map<String, List<Registration>> handlers = new LinkedHashMap<>();
	private final Map<String, Gate> gatesByOpener = new LinkedHashMap<>();
	private final Map<String, List<Gate>> gatesByCloser = new LinkedHashMap<>();
	private final Set<String> openLifecycles = new LinkedHashSet<>();
	private final List<String> trace = new ArrayList<>();
	private final Map<Class<?>, Map<Class<?>, ConstraintMapping<?, ?>>> mappings = new LinkedHashMap<>();
	private final Deque<Event> queue = new ArrayDeque<>();
	private boolean dispatching;
	private long sequence;

	// ---- Handlers ---------------------------------------------------------------------------------

	/** Registers an always-active handler for {@code event}. */
	public Subscription on(String event, Handler handler) {
		return add(event, new Registration(Objects.requireNonNull(handler, "handler"), null));
	}

	/**
	 * Registers a lifecycle-gated handler for {@code event}: it becomes active when {@code opensOn}
	 * fires and inactive again when {@code closesOn} fires. A {@code null} {@code closesOn} makes the
	 * gate an unbounded daemon scope that only {@link #stopLifecycle} closes. If the opening event
	 * has already fired (and the closing one has not since), the handler starts active.
	 */
	public Subscription on(String event, String opensOn, String closesOn, Handler handler) {
		Gate gate = gate(opensOn, closesOn);
		return add(event, new Registration(Objects.requireNonNull(handler, "handler"), gate));
	}

	private Subscription add(String event, Registration registration) {
		Objects.requireNonNull(event, "event");
		handlers.computeIfAbsent(event, k -> new ArrayList<>()).add(registration);
		return new Subscription(this, event, registration);
	}

	private Gate gate(String opensOn, String closesOn) {
		Objects.requireNonNull(opensOn, "opensOn");
		String key = opensOn + "\u0000" + closesOn;
		Gate existing = gatesByOpener.get(key);
		if (existing != null) return existing;
		Gate gate = new Gate(opensOn, closesOn);
		gate.open = openLifecycles.contains(opensOn);
		gatesByOpener.put(key, gate);
		if (closesOn != null) gatesByCloser.computeIfAbsent(closesOn, k -> new ArrayList<>()).add(gate);
		return gate;
	}

	// ---- Dispatch ---------------------------------------------------------------------------------

	public void fire(String event) {
		fire(event, null);
	}

	/**
	 * Fires {@code event}: updates lifecycle gates opened or closed by it, then invokes every active
	 * handler registered for it. Events fired by a handler are queued and dispatched in order.
	 */
	public void fire(String event, Object payload) {
		Objects.requireNonNull(event, "event");
		queue.addLast(new Event(event, payload, ++sequence));
		if (dispatching) return;
		dispatching = true;
		try {
			while (!queue.isEmpty()) dispatch(queue.removeFirst());
		} finally {
			dispatching = false;
			queue.clear();
		}
	}

	private void dispatch(Event event) {
		String name = event.name();
		trace.add(name);
		// Opening happens before handlers run, so handlers of the opening event itself see the gate open.
		String prefix = name + "\u0000";
		for (Map.Entry<String, Gate> e : gatesByOpener.entrySet()) {
			if (e.getKey().startsWith(prefix)) {
				Gate g = e.getValue();
				g.open = true;
				g.openedCount++;
			}
		}
		openLifecycles.add(name);
		List<Registration> list = handlers.get(name);
		if (list != null) {
			for (Registration r : new ArrayList<>(list)) {
				if (r.active()) r.handler.handle(event);
			}
		}
		// Closing happens after handlers run, so handlers of the closing event still see the gate open.
		List<Gate> closing = gatesByCloser.get(name);
		if (closing != null) {
			for (Gate g : closing) {
				if (g.open) g.closedCount++;
				g.open = false;
				openLifecycles.remove(g.opensOn);
			}
		}
	}

	/** Names of all events dispatched so far, in dispatch order. */
	public List<String> trace() {
		return List.copyOf(trace);
	}

	/** True when lifecycle event {@code opensOn} has opened a scope that has not been closed since. */
	public boolean isLifecycleOpen(String opensOn) {
		return openLifecycles.contains(opensOn);
	}

	// ---- Daemons (unbounded open events) ----------------------------------------------------------

	/**
	 * Opens lifecycle event {@code name} without a closing bound: it fires {@code name} and starts a
	 * daemon scope that stays active until {@link Daemon#stop()} (or {@link #stopLifecycle}).
	 */
	public Daemon startDaemon(String name) {
		return startDaemon(name, null);
	}

	public Daemon startDaemon(String name, Object payload) {
		Objects.requireNonNull(name, "name");
		gate(name, null);
		fire(name, payload);
		return new Daemon(this, name);
	}

	/** Explicitly closes an unbounded lifecycle scope (and any bounded gate opened by the same event). */
	public void stopLifecycle(String opensOn) {
		String prefix = opensOn + "\u0000";
		for (Map.Entry<String, Gate> e : gatesByOpener.entrySet()) {
			if (e.getKey().startsWith(prefix)) {
				Gate g = e.getValue();
				if (g.open) g.closedCount++;
				g.open = false;
			}
		}
		openLifecycles.remove(opensOn);
	}

	/** Handle to a long-lived daemon scope started by an unbounded open event. */
	public static final class Daemon {
		private final ExecutionDag dag;
		private final String name;
		private long ticks;

		private Daemon(ExecutionDag dag, String name) {
			this.dag = dag;
			this.name = name;
		}

		public String name() {
			return name;
		}

		public boolean isRunning() {
			return dag.isLifecycleOpen(name);
		}

		/** Number of work / tick events delivered through this daemon while it was running. */
		public long ticks() {
			return ticks;
		}

		/** Registers a handler that only runs while this daemon is running. */
		public Subscription on(String event, Handler handler) {
			return dag.on(event, name, null, handler);
		}

		/** Delivers a recurring work / tick event; ignored (returns false) once the daemon is stopped. */
		public boolean tick(String event, Object payload) {
			if (!isRunning()) return false;
			ticks++;
			dag.fire(event, payload);
			return true;
		}

		public boolean tick(String event) {
			return tick(event, null);
		}

		/** Stops the daemon; its gated handlers become inactive. */
		public void stop() {
			dag.stopLifecycle(name);
		}
	}

	// ---- Constraint mappings ----------------------------------------------------------------------

	/** Registers a projector from {@code sourceType} to {@code targetType}, replacing any previous one. */
	public <A, B> void registerMapping(Class<A> sourceType, Class<B> targetType, ConstraintMapping<A, B> mapping) {
		Objects.requireNonNull(sourceType, "sourceType");
		Objects.requireNonNull(targetType, "targetType");
		mappings.computeIfAbsent(sourceType, k -> new LinkedHashMap<>()).put(targetType, Objects.requireNonNull(mapping, "mapping"));
	}

	public boolean hasMapping(Class<?> sourceType, Class<?> targetType) {
		Map<Class<?>, ConstraintMapping<?, ?>> m = mappings.get(sourceType);
		return m != null && m.containsKey(targetType);
	}

	/**
	 * Projects {@code source} to {@code targetType} through the registered mapping. The source is read
	 * live on every call, so the projection follows later changes to the source object.
	 */
	public <B> B project(Object source, Class<B> targetType) {
		Objects.requireNonNull(source, "source");
		Objects.requireNonNull(targetType, "targetType");
		ConstraintMapping<?, ?> found = null;
		Class<?> sourceType = null;
		for (Map.Entry<Class<?>, Map<Class<?>, ConstraintMapping<?, ?>>> e : mappings.entrySet()) {
			if (e.getKey().isInstance(source) && e.getValue().containsKey(targetType)) {
				if (found != null) {
					throw new IllegalStateException("Ambiguous constraint mapping from " + source.getClass().getName() + " to " + targetType.getName());
				}
				found = e.getValue().get(targetType);
				sourceType = e.getKey();
			}
		}
		if (found == null) {
			throw new IllegalArgumentException("No constraint mapping from " + source.getClass().getName() + " to " + targetType.getName());
		}
		return targetType.cast(applyMapping(found, sourceType, source));
	}

	@SuppressWarnings("unchecked")
	private static <B> B applyMapping(ConstraintMapping<?, ?> mapping, Class<?> sourceType, Object source) {
		return (B) ((ConstraintMapping<Object, ?>) mapping).project(sourceType.cast(source));
	}

	/** Convenience for registering a plain projection function. */
	public <A, B> void registerMapping(Class<A> sourceType, Class<B> targetType, java.util.function.Function<A, B> projection, Consumer<B> invariantCheck) {
		registerMapping(sourceType, targetType, ConstraintMapping.of(projection, invariantCheck));
	}
}
