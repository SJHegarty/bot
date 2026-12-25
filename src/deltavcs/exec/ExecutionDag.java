package deltavcs.exec;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.BooleanSupplier;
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
 * <p>Events fired from inside a handler are queued until that handler returns, so a handler
 * cannot rely on a follow-up event having run before its own next statement. <em>Declared
 * causal phases</em> ({@link #addPhase}, {@link #after}, {@link #runPhases}) express such
 * ordering directly: phases run once per cycle in a deterministic topological order of their
 * causal edges, and a closed gate on an upstream phase suppresses every phase that causally
 * depends on it.
 *
 * <p>Constraint mappings ({@link ConstraintMapping}) project live objects between feature
 * sets while enforcing invariants; see {@link #registerMapping} and {@link #project}.
 * Reactive propagation of named cells, derived projections and constraints is provided by
 * {@link ReactiveConstraintGraph}.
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

	/** Names of all events dispatched so far, in dispatch order (plus one entry per recorded phase outcome). */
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

	// ---- Declared causal phases -------------------------------------------------------------------

	/** Outcome of one phase in one phase cycle. */
	public enum PhaseStatus {
		/** The phase's action ran. */
		EXECUTED,
		/** The phase's own gate was closed, so its action was skipped. */
		SKIPPED,
		/** A causal parent was skipped or blocked, so this phase was suppressed without evaluating its gate. */
		BLOCKED
	}

	/**
	 * One recorded phase outcome: the cycle label, the phase id, its status and the ids of its direct
	 * causal parents (the upstream phases it was declared {@link ExecutionDag#after after}).
	 */
	public record PhaseRecord(String cycle, String phase, PhaseStatus status, List<String> causalParents) {
		public PhaseRecord {
			causalParents = List.copyOf(causalParents);
		}

		public boolean executed() {
			return status == PhaseStatus.EXECUTED;
		}
	}

	/** Result of one {@link #runPhaseCycle} call: every phase's record in execution (topological) order. */
	public record PhaseCycle(String label, List<PhaseRecord> records) {
		public PhaseCycle {
			records = List.copyOf(records);
		}

		/** Ids of phases whose action ran, in execution order. */
		public List<String> executed() {
			return ids(PhaseStatus.EXECUTED);
		}

		/** Ids of phases skipped because their own gate was closed. */
		public List<String> skipped() {
			return ids(PhaseStatus.SKIPPED);
		}

		/** Ids of phases suppressed because a causal parent was skipped or blocked. */
		public List<String> blocked() {
			return ids(PhaseStatus.BLOCKED);
		}

		private List<String> ids(PhaseStatus status) {
			List<String> out = new ArrayList<>();
			for (PhaseRecord r : records) if (r.status() == status) out.add(r.phase());
			return List.copyOf(out);
		}
	}

	private static final class Phase {
		final String id;
		final int order;
		final BooleanSupplier gate;
		final Runnable action;
		final LinkedHashSet<String> parents = new LinkedHashSet<>();
		final LinkedHashSet<String> children = new LinkedHashSet<>();

		Phase(String id, int order, BooleanSupplier gate, Runnable action) {
			this.id = id;
			this.order = order;
			this.gate = gate;
			this.action = action;
		}
	}

	private final Map<String, Phase> phases = new LinkedHashMap<>();
	private final List<PhaseRecord> phaseHistory = new ArrayList<>();
	private final List<PhaseCycle> phaseCycles = new ArrayList<>();
	private long phaseCycleCount;
	private boolean runningPhases;

	/** Declares an always-open causal phase. */
	public void addPhase(String id, Runnable action) {
		addPhase(id, null, action);
	}

	/**
	 * Declares a causal phase with an optional gate evaluated once per cycle (a {@code null} gate is
	 * always open). A phase whose gate is closed is skipped, and so is every phase that causally
	 * depends on it.
	 */
	public void addPhase(String id, BooleanSupplier gate, Runnable action) {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(action, "action");
		if (id.isEmpty()) throw new IllegalArgumentException("Phase id must not be empty");
		if (phases.containsKey(id)) throw new IllegalArgumentException("Phase already declared: " + id);
		phases.put(id, new Phase(id, phases.size(), gate, action));
	}

	public boolean hasPhase(String id) {
		return phases.containsKey(id);
	}

	/** Declared phase ids, in declaration order. */
	public List<String> phaseIds() {
		return List.copyOf(phases.keySet());
	}

	/**
	 * Declares that {@code downstreamPhase} causally depends on {@code upstreamPhase}: it runs after
	 * it in every cycle, and is suppressed when the upstream phase is skipped or blocked. Declaring
	 * the same edge twice has no further effect. Throws {@link IllegalStateException} naming the
	 * cycle if the edge would make the phase graph cyclic (the edge is not added).
	 */
	public void after(String upstreamPhase, String downstreamPhase) {
		Phase up = requirePhase(upstreamPhase);
		Phase down = requirePhase(downstreamPhase);
		if (up.children.contains(down.id)) return;
		if (up == down || reaches(down, up.id)) {
			List<String> path = pathBetween(down, up.id);
			path.add(down.id);
			throw new IllegalStateException("Causal phase cycle: " + String.join(" -> ", path));
		}
		up.children.add(down.id);
		down.parents.add(up.id);
	}

	/** Inverse spelling of {@link #after}: {@code phase} causally depends on {@code upstreamPhase}. */
	public void dependsOn(String phase, String upstreamPhase) {
		after(upstreamPhase, phase);
	}

	/** Direct causal parents of {@code phase}, in the order the edges were declared. */
	public List<String> causalParents(String phase) {
		return List.copyOf(requirePhase(phase).parents);
	}

	private Phase requirePhase(String id) {
		Phase p = phases.get(Objects.requireNonNull(id, "phase"));
		if (p == null) throw new IllegalArgumentException("Unknown phase: " + id);
		return p;
	}

	/** True when {@code target} is reachable from {@code from} by following causal edges forward. */
	private boolean reaches(Phase from, String target) {
		return pathBetween(from, target) != null;
	}

	/** Path of phase ids from {@code from} to {@code target} along causal edges, or null. */
	private List<String> pathBetween(Phase from, String target) {
		Map<String, String> cameFrom = new LinkedHashMap<>();
		Deque<String> todo = new ArrayDeque<>();
		Set<String> seen = new LinkedHashSet<>();
		todo.add(from.id);
		seen.add(from.id);
		while (!todo.isEmpty()) {
			String cur = todo.removeFirst();
			if (cur.equals(target)) {
				List<String> path = new ArrayList<>();
				for (String s = target; s != null; s = cameFrom.get(s)) path.add(0, s);
				return path;
			}
			for (String next : phases.get(cur).children) {
				if (seen.add(next)) {
					cameFrom.put(next, cur);
					todo.addLast(next);
				}
			}
		}
		return null;
	}

	/**
	 * Deterministic topological order of all phases: Kahn's algorithm, breaking ties between ready
	 * phases by declaration order.
	 */
	public List<String> phaseOrder() {
		Map<String, Integer> indegree = new LinkedHashMap<>();
		for (Phase p : phases.values()) indegree.put(p.id, p.parents.size());
		PriorityQueue<Phase> ready = new PriorityQueue<>((a, b) -> Integer.compare(a.order, b.order));
		for (Phase p : phases.values()) if (p.parents.isEmpty()) ready.add(p);
		List<String> order = new ArrayList<>();
		while (!ready.isEmpty()) {
			Phase p = ready.poll();
			order.add(p.id);
			for (String child : p.children) {
				int d = indegree.merge(child, -1, Integer::sum);
				if (d == 0) ready.add(phases.get(child));
			}
		}
		if (order.size() != phases.size()) {
			List<String> rest = new ArrayList<>(phases.keySet());
			rest.removeAll(order);
			throw new IllegalStateException("Causal phase cycle involving: " + String.join(", ", rest));
		}
		return List.copyOf(order);
	}

	/** Runs one phase cycle labelled {@code phases#N}; returns the ids of the phases that executed. */
	public List<String> runPhases() {
		return runPhaseCycle("phases#" + (phaseCycleCount + 1)).executed();
	}

	/**
	 * Runs every declared phase once, in {@link #phaseOrder}. A phase whose gate is closed is
	 * {@link PhaseStatus#SKIPPED skipped}; a phase with a skipped or blocked causal parent is
	 * {@link PhaseStatus#BLOCKED blocked} (its gate is not evaluated); every other phase executes.
	 * Independent branches are unaffected by suppression elsewhere. Each outcome is appended to
	 * {@link #phaseHistory} and to {@link #trace} as {@code phase:<label>:<id>:<status>}.
	 */
	public PhaseCycle runPhaseCycle(String label) {
		Objects.requireNonNull(label, "label");
		if (runningPhases) throw new IllegalStateException("Phase cycles cannot run re-entrantly (cycle " + label + ")");
		List<String> order = phaseOrder();
		runningPhases = true;
		phaseCycleCount++;
		try {
			Map<String, PhaseStatus> status = new LinkedHashMap<>();
			List<PhaseRecord> records = new ArrayList<>();
			for (String id : order) {
				Phase p = phases.get(id);
				boolean parentSuppressed = false;
				for (String parent : p.parents) {
					if (status.get(parent) != PhaseStatus.EXECUTED) parentSuppressed = true;
				}
				PhaseStatus s;
				if (parentSuppressed) {
					s = PhaseStatus.BLOCKED;
				} else if (p.gate != null && !p.gate.getAsBoolean()) {
					s = PhaseStatus.SKIPPED;
				} else {
					p.action.run();
					s = PhaseStatus.EXECUTED;
				}
				status.put(id, s);
				PhaseRecord record = new PhaseRecord(label, id, s, new ArrayList<>(p.parents));
				records.add(record);
				phaseHistory.add(record);
				trace.add("phase:" + label + ":" + id + ":" + s.name().toLowerCase(java.util.Locale.ROOT));
			}
			PhaseCycle cycle = new PhaseCycle(label, records);
			phaseCycles.add(cycle);
			return cycle;
		} finally {
			runningPhases = false;
		}
	}

	/** Every phase outcome recorded so far, in cycle order and then execution order. */
	public List<PhaseRecord> phaseHistory() {
		return List.copyOf(phaseHistory);
	}

	/** Every phase cycle run so far. */
	public List<PhaseCycle> phaseCycles() {
		return List.copyOf(phaseCycles);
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
