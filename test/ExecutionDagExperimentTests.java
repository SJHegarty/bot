import deltavcs.exec.ConstraintMapping;
import deltavcs.exec.ExecutionDag;
import deltavcs.exec.ExecutionDag.PhaseCycle;
import deltavcs.exec.ExecutionDag.PhaseRecord;
import deltavcs.exec.ExecutionDag.PhaseStatus;
import deltavcs.exec.ReactiveConstraintGraph;
import deltavcs.exec.ReactiveConstraintGraph.Cell;
import deltavcs.exec.ReactiveConstraintGraph.ConstraintViolationException;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Verifies the two ExecutionDag experiments: declared causal phase edges (deterministic topological
 * execution, cycle detection, gate suppression cascading) and glitch-free reactive
 * {@link ReactiveConstraintGraph} propagation (diamond updates, batching, atomic constraint rollback).
 */
final class ExecutionDagExperimentTests {

	private ExecutionDagExperimentTests() {}

	static void verifyExecutionDagExperiments(Path workspaceRoot) {
		verifyCausalPhaseOrdering();
		verifyPhaseCycleDetection();
		verifyGateSuppressionCascade();
		verifyGlitchFreeDiamond();
		verifyBatchedUpdates();
		verifyConstraintRollback();
		System.out.println("[PASS] ExecutionDag experiments verified (causal phase edges, glitch-free reactive constraint propagation)");
	}

	// ---- Experiment 1: declared causal phase edges ------------------------------------------------

	private static void verifyCausalPhaseOrdering() {
		// Compositor-style pipeline declared out of order: sensor:sweep -> think -> combat:resolve.
		ExecutionDag dag = new ExecutionDag();
		List<String> log = new ArrayList<>();
		dag.addPhase("combat:resolve", () -> log.add("combat:resolve"));
		dag.addPhase("sensor:sweep", () -> log.add("sensor:sweep"));
		dag.addPhase("think", () -> log.add("think"));
		dag.after("sensor:sweep", "think");
		dag.dependsOn("combat:resolve", "think");
		TestSupport.check(dag.phaseOrder().equals(List.of("sensor:sweep", "think", "combat:resolve")),
				"Pipeline topological order, got " + dag.phaseOrder());
		List<String> ran = dag.runPhases();
		TestSupport.check(ran.equals(List.of("sensor:sweep", "think", "combat:resolve")), "Pipeline runs in causal order, got " + ran);
		TestSupport.check(log.equals(ran), "Actions ran in causal order, got " + log);
		List<PhaseRecord> history = dag.phaseHistory();
		TestSupport.check(history.size() == 3, "Three phase records");
		TestSupport.check(history.get(0).causalParents().isEmpty(), "sensor:sweep has no causal parents");
		TestSupport.check(history.get(1).causalParents().equals(List.of("sensor:sweep")), "think records sensor:sweep as causal parent");
		TestSupport.check(history.get(2).causalParents().equals(List.of("think")), "combat:resolve records think as causal parent");
		TestSupport.check(history.get(2).cycle().equals("phases#1"), "Default cycle label");
		TestSupport.check(dag.trace().contains("phase:phases#1:think:executed"), "Trace records executed phases, got " + dag.trace());

		// Diamond fan-out / fan-in, with declaration order as the tie-breaker between ready phases.
		ExecutionDag d = new ExecutionDag();
		List<String> order = new ArrayList<>();
		d.addPhase("D", () -> order.add("D"));
		d.addPhase("C", () -> order.add("C"));
		d.addPhase("B", () -> order.add("B"));
		d.addPhase("A", () -> order.add("A"));
		d.addPhase("independent", () -> order.add("independent"));
		d.after("A", "B");
		d.after("A", "C");
		d.after("B", "D");
		d.after("C", "D");
		d.after("C", "D"); // duplicate edge is harmless
		PhaseCycle cycle = d.runPhaseCycle("diamond");
		TestSupport.check(order.equals(List.of("A", "C", "B", "D", "independent")),
				"Diamond runs A, then C and B in declaration order, then D; independent keeps declaration order: " + order);
		TestSupport.check(cycle.executed().equals(order), "Cycle lists executed phases in order");
		PhaseRecord dRec = cycle.records().get(3);
		TestSupport.check(dRec.phase().equals("D") && dRec.causalParents().equals(List.of("B", "C")),
				"D records causal parents B and C, got " + dRec);
		d.runPhaseCycle("diamond-2");
		TestSupport.check(d.phaseCycles().size() == 2 && d.phaseHistory().size() == 10, "History accumulates across cycles");
		List<String> again = new ArrayList<>(order);
		TestSupport.check(again.equals(List.of("A", "C", "B", "D", "independent", "A", "C", "B", "D", "independent")), "Order is deterministic across cycles");
	}

	private static void verifyPhaseCycleDetection() {
		ExecutionDag dag = new ExecutionDag();
		dag.addPhase("a", () -> {});
		dag.addPhase("b", () -> {});
		dag.addPhase("c", () -> {});
		dag.after("a", "b");
		dag.after("b", "c");
		String msg = expectIllegalState(() -> dag.after("c", "a"));
		TestSupport.check(msg != null && msg.contains("cycle") && msg.contains("a -> b -> c -> a"), "Cycle a -> b -> c -> a is named, got " + msg);
		String self = expectIllegalState(() -> dag.dependsOn("b", "b"));
		TestSupport.check(self != null && self.contains("b -> b"), "Self-cycle is named, got " + self);
		TestSupport.check(dag.phaseOrder().equals(List.of("a", "b", "c")), "Rejected edges leave the graph unchanged");
		boolean unknown = false;
		try {
			dag.after("a", "missing");
		} catch (IllegalArgumentException e) {
			unknown = true;
		}
		TestSupport.check(unknown, "Unknown phase rejected");
		boolean duplicate = false;
		try {
			dag.addPhase("a", () -> {});
		} catch (IllegalArgumentException e) {
			duplicate = true;
		}
		TestSupport.check(duplicate, "Duplicate phase id rejected");
	}

	private static void verifyGateSuppressionCascade() {
		ExecutionDag dag = new ExecutionDag();
		List<String> log = new ArrayList<>();
		AtomicBoolean combatOpen = new AtomicBoolean(true);
		AtomicBoolean sweepOpen = new AtomicBoolean(true);
		dag.addPhase("sensor:sweep", sweepOpen::get, () -> log.add("sensor:sweep"));
		dag.addPhase("think", () -> log.add("think"));
		dag.addPhase("combat:resolve", combatOpen::get, () -> log.add("combat:resolve"));
		dag.addPhase("combat:report", () -> log.add("combat:report"));
		dag.addPhase("audio:mix", () -> log.add("audio:mix"));
		dag.addPhase("audio:output", () -> log.add("audio:output"));
		dag.after("sensor:sweep", "think");
		dag.after("think", "combat:resolve");
		dag.after("combat:resolve", "combat:report");
		dag.after("audio:mix", "audio:output");

		PhaseCycle open = dag.runPhaseCycle("open");
		TestSupport.check(open.executed().equals(List.of("sensor:sweep", "think", "combat:resolve", "combat:report", "audio:mix", "audio:output")),
				"All phases run when gates are open, got " + open.executed());

		// Close the combat gate: combat:resolve is skipped, combat:report is blocked, others still run.
		log.clear();
		combatOpen.set(false);
		PhaseCycle closed = dag.runPhaseCycle("combat-closed");
		TestSupport.check(closed.skipped().equals(List.of("combat:resolve")), "Closed gate skips its own phase, got " + closed.skipped());
		TestSupport.check(closed.blocked().equals(List.of("combat:report")), "Downstream of skipped phase is blocked, got " + closed.blocked());
		TestSupport.check(log.equals(List.of("sensor:sweep", "think", "audio:mix", "audio:output")),
				"Independent branches and upstream phases still run, got " + log);
		TestSupport.check(dag.trace().contains("phase:combat-closed:combat:report:blocked"), "Blocked outcome recorded in trace");

		// Close the sweep gate: suppression cascades through think and combat to combat:report.
		log.clear();
		sweepOpen.set(false);
		PhaseCycle cascade = dag.runPhaseCycle("sweep-closed");
		TestSupport.check(cascade.skipped().equals(List.of("sensor:sweep")), "sensor:sweep skipped, got " + cascade.skipped());
		TestSupport.check(cascade.blocked().equals(List.of("think", "combat:resolve", "combat:report")),
				"Suppression cascades to all causal descendants, got " + cascade.blocked());
		TestSupport.check(log.equals(List.of("audio:mix", "audio:output")), "Audio branch unaffected, got " + log);
		for (PhaseRecord r : cascade.records()) {
			if (r.phase().equals("combat:resolve")) TestSupport.check(r.status() == PhaseStatus.BLOCKED, "Blocked upstream gate wins over own gate");
		}

		// Reopening restores execution.
		sweepOpen.set(true);
		combatOpen.set(true);
		log.clear();
		dag.runPhaseCycle("reopened");
		TestSupport.check(log.size() == 6, "All phases run again after reopening gates, got " + log);
	}

	// ---- Experiment 2: glitch-free reactive constraint propagation --------------------------------

	private static void verifyGlitchFreeDiamond() {
		ReactiveConstraintGraph g = new ReactiveConstraintGraph();
		Cell<Integer> a = g.source("A", 1);
		int[] bEvals = {0}, cEvals = {0}, dEvals = {0};
		List<String> glitches = new ArrayList<>();
		Cell<Integer> b = g.derived("B", a, (Integer v) -> { bEvals[0]++; return v + 1; });
		Cell<Integer> c = g.mapped("C", a, ConstraintMapping.<Integer, Integer>of(v -> v * 10, null));
		Cell<Integer> d = g.derived("D", b, c, (Integer bv, Integer cv) -> {
			dEvals[0]++;
			// Consistent diamond: C is always 10 * (B - 1).
			if (cv != (bv - 1) * 10) glitches.add("D saw B=" + bv + " C=" + cv);
			return bv + cv;
		});
		// Count C evaluations through a wrapper-free check: C is a ConstraintMapping projection.
		cEvals[0] = (int) c.evaluations();
		TestSupport.check(d.get() == 12, "Initial diamond value, got " + d.get());
		long dBefore = dEvals[0];
		long cBefore = c.evaluations();
		long passesBefore = g.propagationPasses();

		a.set(3);
		TestSupport.check(b.get() == 4 && c.get() == 30 && d.get() == 34, "Diamond values after A=3: " + g.values());
		TestSupport.check(dEvals[0] - dBefore == 1, "D evaluated exactly once per A mutation, got " + (dEvals[0] - dBefore));
		TestSupport.check(c.evaluations() - cBefore == 1, "C evaluated exactly once");
		TestSupport.check(bEvals[0] == 2, "B evaluated once initially and once on mutation");
		TestSupport.check(glitches.isEmpty(), "No glitches: " + glitches);
		TestSupport.check(g.propagationPasses() - passesBefore == 1, "One propagation pass per mutation");

		a.set(3); // unchanged value: no propagation
		TestSupport.check(dEvals[0] - dBefore == 1, "Setting an equal value does not propagate");

		// Wider diamond with a derived chain: A -> B -> B2, A -> C, B2 + C -> D.
		Cell<Integer> b2 = g.derived("B2", b, (Integer v) -> v * 2);
		Cell<Integer> d2 = g.derived("D2", b2, d, (Integer x, Integer y) -> {
			if (x != (a.get() + 1) * 2 || y != (a.get() + 1) + a.get() * 10) glitches.add("D2 saw stale inputs " + x + "," + y);
			return x + y;
		});
		long d2Before = d2.evaluations();
		a.set(5);
		TestSupport.check(d2.evaluations() - d2Before == 1, "D2 evaluated exactly once, got " + (d2.evaluations() - d2Before));
		TestSupport.check(glitches.isEmpty(), "No glitches in deeper diamond: " + glitches);
		TestSupport.check(d2.get() == 12 + 56, "D2 value, got " + d2.get());
	}

	private static void verifyBatchedUpdates() {
		ReactiveConstraintGraph g = new ReactiveConstraintGraph();
		Cell<Integer> x = g.source("X", 1);
		Cell<Integer> y = g.source("Y", 2);
		int[] sumEvals = {0};
		Cell<Integer> sum = g.derived("Sum", x, y, (Integer a, Integer b) -> { sumEvals[0]++; return a + b; });
		Cell<Integer> twice = g.derived("Twice", sum, (Integer s) -> s * 2);
		long passes = g.propagationPasses();
		long evals = sumEvals[0];

		g.batch(() -> {
			x.set(10);
			y.set(20);
			x.set(11);
			TestSupport.check(g.inBatch(), "Batch is open inside mutations");
			TestSupport.check(sum.get() == 3, "Derived views hold until the batch ends, got " + sum.get());
			g.batch(() -> y.set(21)); // nested batch joins the outer one
		});
		TestSupport.check(!g.inBatch(), "Batch closed");
		TestSupport.check(g.propagationPasses() - passes == 1, "Batched multi-source update is one propagation pass, got " + (g.propagationPasses() - passes));
		TestSupport.check(sumEvals[0] - evals == 1, "Sum evaluated once for the batch, got " + (sumEvals[0] - evals));
		TestSupport.check(sum.get() == 32 && twice.get() == 64, "Batched result, got " + g.values());

		// A batch that throws rolls back its mutations.
		boolean thrown = false;
		try {
			g.batch(() -> {
				x.set(100);
				throw new IllegalArgumentException("abort");
			});
		} catch (IllegalArgumentException e) {
			thrown = true;
		}
		TestSupport.check(thrown && x.get() == 11 && sum.get() == 32, "Aborted batch rolls back, got " + g.values());
	}

	private static void verifyConstraintRollback() {
		ReactiveConstraintGraph g = new ReactiveConstraintGraph();
		Cell<Integer> width = g.source("width", 10);
		Cell<Integer> height = g.source("height", 4);
		Cell<Integer> area = g.derived("area", width, height, (Integer w, Integer h) -> w * h);
		Cell<String> label = g.mapped("label", area, ConstraintMapping.<Integer, String>checked(a -> "area=" + a, s -> !s.contains("=-"), "non-negative area"));
		g.constrain("area<=100", area, a -> a <= 100);
		g.constrain("width>0", width, w -> w > 0);

		width.set(20);
		TestSupport.check(area.get() == 80 && label.get().equals("area=80"), "Valid mutation applied");

		ConstraintViolationException violation = null;
		try {
			width.set(30); // area 120 > 100
		} catch (ConstraintViolationException e) {
			violation = e;
		}
		TestSupport.check(violation != null && violation.constraint().equals("area<=100"), "Violation reports the constraint, got " + violation);
		TestSupport.check(width.get() == 20 && area.get() == 80 && label.get().equals("area=80"),
				"Rejected mutation rolls back source and derived views, got " + g.values());

		violation = null;
		try {
			g.batch(() -> {
				width.set(5);
				height.set(30); // area 150
			});
		} catch (ConstraintViolationException e) {
			violation = e;
		}
		TestSupport.check(violation != null && violation.constraint().equals("area<=100"), "Batch violation reports the constraint");
		TestSupport.check(width.get() == 20 && height.get() == 4 && area.get() == 80 && label.get().equals("area=80"),
				"Rejected batch rolls back every mutated source and derived view, got " + g.values());

		violation = null;
		try {
			width.set(0);
		} catch (ConstraintViolationException e) {
			violation = e;
		}
		TestSupport.check(violation != null && violation.constraint().equals("width>0"), "Source constraint reported");
		TestSupport.check(width.get() == 20, "Source constraint rollback");

		// A derived ConstraintMapping invariant that throws also rolls back atomically.
		RuntimeException thrown = null;
		try {
			height.set(-1);
		} catch (RuntimeException e) {
			thrown = e;
		}
		TestSupport.check(thrown instanceof ConstraintMapping.InvariantViolationException, "Mapping invariant violation propagates, got " + thrown);
		TestSupport.check(height.get() == 4 && area.get() == 80 && label.get().equals("area=80"), "Invariant failure rolls back, got " + g.values());

		height.set(5);
		TestSupport.check(area.get() == 100 && label.get().equals("area=100"), "Graph still usable after rollbacks, got " + g.values());
	}

	private static String expectIllegalState(Runnable r) {
		try {
			r.run();
			return null;
		} catch (IllegalStateException e) {
			return e.getMessage();
		}
	}
}
