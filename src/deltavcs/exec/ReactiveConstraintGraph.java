package deltavcs.exec;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Glitch-free reactive propagation graph built on {@link ConstraintMapping} projections.
 *
 * <p>Named <em>source cells</em> hold mutable values. <em>Derived cells</em> are projections of one or
 * more upstream cells, optionally expressed as a {@link ConstraintMapping}, and <em>constraints</em>
 * validate cells. Edges point from each input to the cells derived from it.
 *
 * <p>When a source changes, every affected derived cell is recomputed exactly once, in topological
 * order, after all of its inputs have settled. In a diamond ({@code A -> B}, {@code A -> C},
 * {@code B, C -> D}) changing {@code A} therefore never evaluates {@code D} with a stale {@code B} or
 * {@code C}. {@link #batch} coalesces several source mutations into one propagation pass.
 *
 * <p>After propagation, every constraint is checked. If one rejects the new state, all sources and
 * derived cells are restored to their values before the mutation (or batch), and a
 * {@link ConstraintViolationException} naming the violated constraint is thrown.
 */
public final class ReactiveConstraintGraph {

	/** A named cell: either a mutable source or a derived projection. */
	public static final class Cell<T> {
		private final ReactiveConstraintGraph graph;
		private final String name;
		private final int order;
		private final boolean source;
		private final List<Cell<?>> inputs;
		private final Function<List<Object>, Object> compute; // null for sources
		private final Set<Cell<?>> dependents = new LinkedHashSet<>();
		private Object value;
		private long evaluations;

		private Cell(ReactiveConstraintGraph graph, String name, int order, boolean source, List<Cell<?>> inputs,
				Function<List<Object>, Object> compute, Object value) {
			this.graph = graph;
			this.name = name;
			this.order = order;
			this.source = source;
			this.inputs = inputs;
			this.compute = compute;
			this.value = value;
		}

		public String name() {
			return name;
		}

		public boolean isSource() {
			return source;
		}

		/** Current value; always consistent with the cell's inputs. */
		@SuppressWarnings("unchecked")
		public T get() {
			return (T) value;
		}

		/**
		 * Sets a source cell. Unless a {@link ReactiveConstraintGraph#batch batch} is open, this runs one
		 * propagation pass and validates constraints, rolling back on violation.
		 */
		public void set(T newValue) {
			graph.set(this, newValue);
		}

		/** Names of this cell's direct inputs, in declaration order of the inputs. */
		public List<String> inputs() {
			List<String> out = new ArrayList<>();
			for (Cell<?> c : inputs) out.add(c.name);
			return List.copyOf(out);
		}

		/** Number of times this derived cell has been recomputed (rolled-back evaluations included). */
		public long evaluations() {
			return evaluations;
		}

		@Override
		public String toString() {
			return (source ? "source " : "derived ") + name + " = " + value;
		}
	}

	/** Thrown after an atomic rollback when a constraint rejects a mutation or batch. */
	public static final class ConstraintViolationException extends IllegalStateException {
		private static final long serialVersionUID = 1L;
		private final String constraint;

		public ConstraintViolationException(String constraint, String message) {
			super(message);
			this.constraint = constraint;
		}

		/** Name of the first violated constraint. */
		public String constraint() {
			return constraint;
		}
	}

	private record Constraint(String name, Predicate<ReactiveConstraintGraph> check) {}

	private final Map<String, Cell<?>> cells = new LinkedHashMap<>();
	private final List<Constraint> constraints = new ArrayList<>();
	private int batchDepth;
	private boolean batchDirty;
	private Map<Cell<?>, Object> batchSnapshot;
	private long propagationPasses;
	private boolean propagating;

	// ---- Declaration ------------------------------------------------------------------------------

	/** Declares a mutable source cell. */
	public <T> Cell<T> source(String name, T initial) {
		checkNewName(name);
		Cell<T> cell = new Cell<>(this, name, cells.size(), true, List.of(), null, initial);
		cells.put(name, cell);
		return cell;
	}

	/** Declares a derived cell computed from {@code inputs} (which must belong to this graph). */
	public <T> Cell<T> derived(String name, List<? extends Cell<?>> inputs, Function<List<Object>, ? extends T> compute) {
		checkNewName(name);
		Objects.requireNonNull(inputs, "inputs");
		Objects.requireNonNull(compute, "compute");
		if (inputs.isEmpty()) throw new IllegalArgumentException("Derived cell " + name + " needs at least one input");
		List<Cell<?>> ins = new ArrayList<>();
		for (Cell<?> c : inputs) {
			Objects.requireNonNull(c, "input");
			if (c.graph != this) throw new IllegalArgumentException("Input " + c.name + " of " + name + " belongs to another graph");
			if (!ins.contains(c)) ins.add(c);
		}
		Cell<T> cell = new Cell<>(this, name, cells.size(), false, List.copyOf(ins), compute::apply, null);
		for (Cell<?> c : ins) c.dependents.add(cell);
		cells.put(name, cell);
		evaluate(cell);
		return cell;
	}

	/** Declares a derived cell that is the {@link ConstraintMapping} projection of one input. */
	public <A, B> Cell<B> mapped(String name, Cell<A> input, ConstraintMapping<? super A, ? extends B> mapping) {
		Objects.requireNonNull(mapping, "mapping");
		Objects.requireNonNull(input, "input");
		return derived(name, List.of(input), values -> mapping.project(input.get()));
	}

	/** Declares a derived cell computed from one input. */
	public <A, B> Cell<B> derived(String name, Cell<A> input, Function<? super A, ? extends B> projection) {
		Objects.requireNonNull(projection, "projection");
		Objects.requireNonNull(input, "input");
		return derived(name, List.of(input), values -> projection.apply(input.get()));
	}

	/** Declares a derived cell computed from two inputs. */
	public <A, B, C> Cell<C> derived(String name, Cell<A> a, Cell<B> b, BiFunction<? super A, ? super B, ? extends C> projection) {
		Objects.requireNonNull(projection, "projection");
		Objects.requireNonNull(a, "a");
		Objects.requireNonNull(b, "b");
		return derived(name, List.of(a, b), values -> projection.apply(a.get(), b.get()));
	}

	/** Adds a named constraint checked after every propagation pass. */
	public void constrain(String name, Predicate<ReactiveConstraintGraph> check) {
		Objects.requireNonNull(name, "name");
		Objects.requireNonNull(check, "check");
		for (Constraint c : constraints) {
			if (c.name().equals(name)) throw new IllegalArgumentException("Constraint already declared: " + name);
		}
		constraints.add(new Constraint(name, check));
	}

	/** Adds a named constraint on one cell's value. */
	public <T> void constrain(String name, Cell<T> cell, Predicate<? super T> check) {
		Objects.requireNonNull(cell, "cell");
		Objects.requireNonNull(check, "check");
		if (cell.graph != this) throw new IllegalArgumentException("Cell " + cell.name + " belongs to another graph");
		constrain(name, g -> check.test(cell.get()));
	}

	public Cell<?> cell(String name) {
		Cell<?> c = cells.get(Objects.requireNonNull(name, "name"));
		if (c == null) throw new IllegalArgumentException("Unknown cell: " + name);
		return c;
	}

	/** Names of all cells, in declaration order. */
	public List<String> cellNames() {
		return List.copyOf(cells.keySet());
	}

	/** Current values of all cells by name, in declaration order. */
	public Map<String, Object> values() {
		Map<String, Object> out = new LinkedHashMap<>();
		for (Cell<?> c : cells.values()) out.put(c.name, c.value);
		return out;
	}

	/** Number of propagation passes run so far (a batch counts as one pass). */
	public long propagationPasses() {
		return propagationPasses;
	}

	private void checkNewName(String name) {
		Objects.requireNonNull(name, "name");
		if (cells.containsKey(name)) throw new IllegalArgumentException("Cell already declared: " + name);
	}

	// ---- Mutation ---------------------------------------------------------------------------------

	private <T> void set(Cell<T> cell, T newValue) {
		if (!cell.source) throw new IllegalStateException("Derived cell " + cell.name + " cannot be set directly");
		if (propagating) throw new IllegalStateException("Sources cannot be mutated while propagating (cell " + cell.name + ")");
		if (batchDepth > 0) {
			if (!Objects.equals(cell.value, newValue)) {
				cell.value = newValue;
				batchDirty = true;
			}
			return;
		}
		if (Objects.equals(cell.value, newValue)) return;
		Map<Cell<?>, Object> snapshot = snapshot();
		cell.value = newValue;
		try {
			propagate(List.of(cell));
			validate();
		} catch (RuntimeException | Error e) {
			restore(snapshot);
			throw e;
		}
	}

	/**
	 * Runs {@code mutations} with propagation deferred: all source changes inside it are applied, then
	 * one topological propagation pass recomputes the affected derived cells and constraints are
	 * validated once. Nested batches join the outermost batch. If a constraint rejects the result (or
	 * the mutations throw), every source and derived cell rolls back to its value before the batch.
	 */
	public void batch(Runnable mutations) {
		Objects.requireNonNull(mutations, "mutations");
		if (propagating) throw new IllegalStateException("Cannot open a batch while propagating");
		if (batchDepth > 0) {
			batchDepth++;
			try {
				mutations.run();
			} finally {
				batchDepth--;
			}
			return;
		}
		batchSnapshot = snapshot();
		batchDirty = false;
		batchDepth = 1;
		try {
			mutations.run();
			batchDepth = 0;
			if (batchDirty) {
				List<Cell<?>> changed = new ArrayList<>();
				for (Cell<?> c : cells.values()) {
					if (c.source && !Objects.equals(c.value, batchSnapshot.get(c))) changed.add(c);
				}
				if (!changed.isEmpty()) propagate(changed);
			}
			validate();
		} catch (RuntimeException | Error e) {
			restore(batchSnapshot);
			throw e;
		} finally {
			batchDepth = 0;
			batchSnapshot = null;
			batchDirty = false;
		}
	}

	/** True while a {@link #batch} is open. */
	public boolean inBatch() {
		return batchDepth > 0;
	}

	// ---- Propagation ------------------------------------------------------------------------------

	private void propagate(List<Cell<?>> changedSources) {
		propagating = true;
		try {
			propagationPasses++;
			Set<Cell<?>> dirty = new LinkedHashSet<>();
			for (Cell<?> s : changedSources) dirty.addAll(s.dependents);
			// Transitive closure of affected derived cells.
			List<Cell<?>> frontier = new ArrayList<>(dirty);
			for (int i = 0; i < frontier.size(); i++) {
				for (Cell<?> d : frontier.get(i).dependents) {
					if (dirty.add(d)) frontier.add(d);
				}
			}
			for (Cell<?> c : topologicalOrder(dirty)) evaluate(c);
		} finally {
			propagating = false;
		}
	}

	/** Kahn topological order over {@code nodes}, counting only edges inside the set; ties by declaration order. */
	private List<Cell<?>> topologicalOrder(Set<Cell<?>> nodes) {
		Map<Cell<?>, Integer> indegree = new IdentityHashMap<>();
		for (Cell<?> c : nodes) {
			int d = 0;
			for (Cell<?> in : c.inputs) if (nodes.contains(in)) d++;
			indegree.put(c, d);
		}
		PriorityQueue<Cell<?>> ready = new PriorityQueue<>((a, b) -> Integer.compare(a.order, b.order));
		for (Cell<?> c : nodes) if (indegree.get(c) == 0) ready.add(c);
		List<Cell<?>> order = new ArrayList<>();
		while (!ready.isEmpty()) {
			Cell<?> c = ready.poll();
			order.add(c);
			for (Cell<?> d : c.dependents) {
				if (!nodes.contains(d)) continue;
				int left = indegree.merge(d, -1, Integer::sum);
				if (left == 0) ready.add(d);
			}
		}
		if (order.size() != nodes.size()) throw new IllegalStateException("Reactive constraint graph contains a cycle");
		return order;
	}

	private void evaluate(Cell<?> cell) {
		cell.value = cell.compute.apply(null);
		cell.evaluations++;
	}

	private void validate() {
		for (Constraint c : constraints) {
			if (!c.check().test(this)) {
				throw new ConstraintViolationException(c.name(), "Constraint violated: " + c.name() + "; rolled back to the previous valid state");
			}
		}
	}

	private Map<Cell<?>, Object> snapshot() {
		Map<Cell<?>, Object> snap = new IdentityHashMap<>();
		for (Cell<?> c : cells.values()) snap.put(c, c.value);
		return snap;
	}

	private void restore(Map<Cell<?>, Object> snap) {
		for (Cell<?> c : cells.values()) {
			if (snap.containsKey(c)) c.value = snap.get(c);
		}
	}

	/** Convenience for constraints that read a cell by name. */
	public <T> Supplier<T> reader(Cell<T> cell) {
		return cell::get;
	}
}
