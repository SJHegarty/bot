import deltavcs.dag.IndentTree;
import deltavcs.exec.CastRegistry;
import deltavcs.exec.ConstraintMapping;
import deltavcs.exec.ExecutionDag;
import deltavcs.exec.SignatureResolver;
import deltavcs.exec.SignatureResolver.Arg;
import deltavcs.exec.SignatureResolver.Param;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Verifies the execution / event-dispatch DAG prototype (lifecycle-gated handlers, daemon scopes,
 * constraint mappings, named-argument and method-defined cast signature preservation) and the
 * indent-tree structural delta engine (parsing, smart-tabs rejection, lossless round-trip, diff/apply,
 * conflict-free 3-way merge of parallel sibling edits and conflict detection on overlapping edits).
 */
final class ExecutionDagAndIndentTreeTests {

	private ExecutionDagAndIndentTreeTests() {}

	static void verifyExecutionDagAndIndentTree(Path workspaceRoot) throws Exception {
		verifyLifecycleGates();
		verifyDaemonScopes();
		verifyConstraintMappings();
		verifySignaturePreservation();
		verifyIndentTreeParsing(workspaceRoot);
		verifyIndentTreeDiffAndMerge();
		System.out.println("[PASS] Execution DAG & indent-tree structural delta prototype verified");
	}

	// ---- Execution DAG ----------------------------------------------------------------------------

	private static void verifyLifecycleGates() {
		ExecutionDag dag = new ExecutionDag();
		List<String> log = new ArrayList<>();
		dag.on("move", "level:constructed", "level:disposed", e -> log.add("horizontal-loop:" + e.payload()));
		dag.on("move", e -> log.add("plain:" + e.payload()));

		dag.fire("move", "before");
		TestSupport.check(log.equals(List.of("plain:before")), "Gated handler must not run before level:constructed, got " + log);

		dag.fire("level:constructed");
		TestSupport.check(dag.isLifecycleOpen("level:constructed"), "level:constructed opens the lifecycle gate");
		dag.fire("move", "during");
		TestSupport.check(log.equals(List.of("plain:before", "horizontal-loop:during", "plain:during")),
				"Gated handler active between level:constructed and level:disposed, got " + log);

		dag.fire("level:disposed");
		TestSupport.check(!dag.isLifecycleOpen("level:constructed"), "level:disposed closes the lifecycle gate");
		dag.fire("move", "after");
		TestSupport.check(log.equals(List.of("plain:before", "horizontal-loop:during", "plain:during", "plain:after")),
				"Gated handler inactive after level:disposed, got " + log);

		// A new level re-opens the gate.
		dag.fire("level:constructed");
		dag.fire("move", "again");
		TestSupport.check(log.get(log.size() - 2).equals("horizontal-loop:again"), "Re-constructing the level re-activates gated handlers, got " + log);

		// Handler registered while the gate is open starts active; registered after close starts inactive.
		List<String> late = new ArrayList<>();
		dag.on("move", "level:constructed", "level:disposed", e -> late.add("late"));
		dag.fire("move", "x");
		TestSupport.check(late.size() == 1, "Handler registered while its gate is open starts active");
		dag.fire("level:disposed");
		List<String> afterClose = new ArrayList<>();
		dag.on("move", "level:constructed", "level:disposed", e -> afterClose.add("closed"));
		dag.fire("move", "y");
		TestSupport.check(afterClose.isEmpty(), "Handler registered after its gate closed starts inactive");

		// Handlers of the closing event itself still observe the gate as open.
		ExecutionDag dag2 = new ExecutionDag();
		List<String> closing = new ArrayList<>();
		dag2.on("level:disposed", "level:constructed", "level:disposed", e -> closing.add("cleanup"));
		dag2.fire("level:constructed");
		dag2.fire("level:disposed");
		dag2.fire("level:disposed");
		TestSupport.check(closing.equals(List.of("cleanup")), "Gated handler of the closing event runs once on close, got " + closing);

		// Cancelled subscriptions stop receiving events.
		ExecutionDag dag3 = new ExecutionDag();
		int[] calls = {0};
		ExecutionDag.Subscription sub = dag3.on("tick", e -> calls[0]++);
		dag3.fire("tick");
		sub.cancel();
		dag3.fire("tick");
		TestSupport.check(calls[0] == 1 && !sub.isActive(), "Cancelled subscription receives no further events");
	}

	private static void verifyDaemonScopes() {
		ExecutionDag dag = new ExecutionDag();
		List<Object> work = new ArrayList<>();
		ExecutionDag.Daemon daemon = dag.startDaemon("audio:daemon");
		daemon.on("audio:tick", e -> work.add(e.payload()));
		TestSupport.check(daemon.isRunning(), "Daemon opened without a closing bound is running");
		TestSupport.check(daemon.tick("audio:tick", 1) && daemon.tick("audio:tick", 2) && daemon.tick("audio:tick", 3),
				"Running daemon accepts recurring tick events");
		TestSupport.check(work.equals(List.of(1, 2, 3)), "Daemon received its ticks in order, got " + work);
		TestSupport.check(daemon.ticks() == 3, "Daemon counts delivered ticks");

		// Unrelated lifecycle closing events do not stop an unbounded daemon.
		dag.fire("level:constructed");
		dag.fire("level:disposed");
		TestSupport.check(daemon.isRunning() && daemon.tick("audio:tick", 4), "Daemon keeps running across unrelated lifecycle events");

		daemon.stop();
		TestSupport.check(!daemon.isRunning(), "Explicitly stopped daemon is no longer running");
		TestSupport.check(!daemon.tick("audio:tick", 5), "Stopped daemon ignores ticks");
		dag.fire("audio:tick", 6);
		TestSupport.check(work.equals(List.of(1, 2, 3, 4)), "Daemon handlers inactive after stop, got " + work);

		// Restarting the daemon scope re-activates its handlers.
		ExecutionDag.Daemon restarted = dag.startDaemon("audio:daemon");
		TestSupport.check(restarted.isRunning(), "Daemon can be restarted");
		restarted.tick("audio:tick", 7);
		TestSupport.check(work.equals(List.of(1, 2, 3, 4, 7)), "Restarted daemon handlers active again, got " + work);
	}

	/** Base feature-set position, bounded to the level. */
	static final class Position {
		int x;
		int y;
		Position(int x, int y) {
			this.x = x;
			this.y = y;
		}
		@Override
		public String toString() {
			return "(" + x + "," + y + ")";
		}
	}

	record WrappedPosition(int x, int y, int width) {}

	static class Entity {
		final String name;
		int health;
		Entity(String name, int health) {
			this.name = name;
			this.health = health;
		}
	}

	static final class Soldier extends Entity {
		Soldier(String name, int health) {
			super(name, health);
		}
	}

	record ExtendedEntity(String name, int health, String featureView) {}

	private static void verifyConstraintMappings() {
		ExecutionDag dag = new ExecutionDag();
		int width = 504;
		dag.registerMapping(Position.class, WrappedPosition.class, ConstraintMapping.checked(
				p -> new WrappedPosition(Math.floorMod(p.x, width), p.y, width),
				w -> w.x() >= 0 && w.x() < w.width(),
				"wrapped x within [0, width)"));
		dag.registerMapping(Entity.class, ExtendedEntity.class, ConstraintMapping.checked(
				e -> new ExtendedEntity(e.name, e.health, "extended"),
				v -> v.health() >= 0,
				"health is non-negative"));

		Position p = new Position(-3, 40);
		WrappedPosition w = dag.project(p, WrappedPosition.class);
		TestSupport.check(w.equals(new WrappedPosition(501, 40, 504)), "Bounded position projected into wrapped level coordinate, got " + w);
		p.x = 510;
		w = dag.project(p, WrappedPosition.class);
		TestSupport.check(w.x() == 6, "Projection reads the live source object, got " + w);
		p.x = 1008;
		TestSupport.check(dag.project(p, WrappedPosition.class).x() == 0, "Wrap invariant holds at exact multiple of width");

		// Subclass instances project through the base entity mapping into the extended feature view.
		Soldier s = new Soldier("rifle", 50);
		ExtendedEntity view = dag.project(s, ExtendedEntity.class);
		TestSupport.check(view.equals(new ExtendedEntity("rifle", 50, "extended")), "Base entity projected into extended feature view, got " + view);
		s.health = 20;
		TestSupport.check(dag.project(s, ExtendedEntity.class).health() == 20, "Extended view follows live entity state");
		s.health = -1;
		boolean violated = false;
		try {
			dag.project(s, ExtendedEntity.class);
		} catch (ConstraintMapping.InvariantViolationException e) {
			violated = true;
		}
		TestSupport.check(violated, "Constraint mapping rejects projections that break an invariant");

		boolean missing = false;
		try {
			dag.project("text", WrappedPosition.class);
		} catch (IllegalArgumentException e) {
			missing = true;
		}
		TestSupport.check(missing && dag.hasMapping(Position.class, WrappedPosition.class), "Missing mapping is reported");
	}

	record RgbColor(int rgb) {}

	private static void verifySignaturePreservation() {
		CastRegistry casts = new CastRegistry();
		SignatureResolver sig = new SignatureResolver(casts);
		sig.define("draw", List.of(Param.required("x", int.class), Param.required("y", int.class), Param.required("paletteIdx", int.class)));

		Map<String, Object> base = sig.bind("draw", List.of(3, 4, 7));
		TestSupport.check(base.equals(ordered("x", 3, "y", 4, "paletteIdx", 7)), "Positional call binds required core in order, got " + base);

		// Parallel feature extensions add optional named parameters independently.
		sig.addOptional("draw", "wrap", boolean.class, false);
		sig.addOptional("draw", "flash", RgbColor.class, null);
		Map<String, Object> stillPositional = sig.bind("draw", List.of(3, 4, 7));
		TestSupport.check(stillPositional.get("x").equals(3) && stillPositional.get("wrap").equals(false) && stillPositional.containsKey("flash")
				&& stillPositional.get("flash") == null, "Existing positional callers unaffected by feature-added optional parameters, got " + stillPositional);

		Map<String, Object> mixed = sig.bindArgs("draw", List.of(Arg.positional(3), Arg.positional(4), Arg.positional(7),
				Arg.named("flash", new RgbColor(0xff0000)), Arg.named("wrap", true)));
		TestSupport.check(mixed.get("wrap").equals(true) && mixed.get("flash").equals(new RgbColor(0xff0000)),
				"Optional parameters passed by name in any order, got " + mixed);

		Map<String, Object> named = sig.bindNamed("draw", ordered("paletteIdx", 2, "y", 9, "x", 1, "wrap", true));
		TestSupport.check(named.get("x").equals(1) && named.get("y").equals(9) && named.get("paletteIdx").equals(2) && named.get("wrap").equals(true),
				"Fully named call binds by name regardless of order, got " + named);

		// Feature order does not matter: the other addition order yields the same binding.
		SignatureResolver other = new SignatureResolver();
		other.define("draw", List.of(Param.required("x", int.class), Param.required("y", int.class), Param.required("paletteIdx", int.class)));
		other.addOptional("draw", "flash", RgbColor.class, null);
		other.addOptional("draw", "wrap", boolean.class, false);
		TestSupport.check(other.bindArgs("draw", List.of(Arg.positional(3), Arg.positional(4), Arg.positional(7), Arg.named("wrap", true))).equals(
				sig.bindArgs("draw", List.of(Arg.positional(3), Arg.positional(4), Arg.positional(7), Arg.named("wrap", true)))),
				"Parallel optional-parameter extensions commute");

		// Signature evolution: paletteIdx changes from int to RgbColor; a method-defined cast bridges old callers.
		sig.changeParameterType("draw", "paletteIdx", RgbColor.class);
		casts.register(Integer.class, RgbColor.class, idx -> new RgbColor(idx * 0x010101));
		Map<String, Object> evolved = sig.bind("draw", List.of(3, 4, 7));
		TestSupport.check(evolved.get("paletteIdx").equals(new RgbColor(0x070707)), "Old positional int caller bridged by method-defined cast, got " + evolved);
		Map<String, Object> direct = sig.bind("draw", List.of(3, 4, new RgbColor(0x123456)));
		TestSupport.check(direct.get("paletteIdx").equals(new RgbColor(0x123456)), "New callers pass the evolved type directly");

		expectFailure(() -> sig.bind("draw", List.of(3, 4)), "missing required parameter");
		expectFailure(() -> sig.bind("draw", List.of(3, 4, 7, true)), "optional passed positionally");
		expectFailure(() -> sig.bindNamed("draw", ordered("x", 1, "y", 2, "paletteIdx", 3, "unknown", 4)), "unknown named parameter");
		expectFailure(() -> sig.bindArgs("draw", List.of(Arg.positional(1), Arg.named("y", 2), Arg.named("paletteIdx", 3), Arg.positional(4))), "positional after named");
		expectFailure(() -> sig.addOptional("draw", "wrap", boolean.class, true), "duplicate optional parameter");
		expectFailure(() -> sig.bind("draw", List.of(3, 4, "blue")), "no cast from String");
	}

	private static Map<String, Object> ordered(Object... kv) {
		Map<String, Object> m = new LinkedHashMap<>();
		for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
		return m;
	}

	private static void expectFailure(Runnable r, String what) {
		boolean failed = false;
		try {
			r.run();
		} catch (IllegalArgumentException e) {
			failed = true;
		}
		TestSupport.check(failed, "Expected rejection: " + what);
	}

	// ---- Indent tree ------------------------------------------------------------------------------

	private static final String BASE = "class C {\n"
			+ "\tvoid a() {\n"
			+ "\t\tx();\n"
			+ "\t}\n"
			+ "\n"
			+ "\tvoid b() {\n"
			+ "\t\ty();\n"
			+ "\t}\n"
			+ "}\n";

	private static void verifyIndentTreeParsing(Path workspaceRoot) throws Exception {
		IndentTree.Tree tabs = IndentTree.parse(BASE);
		TestSupport.check(tabs.render().equals(BASE), "Tab-indented source round-trips exactly");
		TestSupport.check(tabs.style() == IndentTree.IndentStyle.TABS, "Tab indentation detected, got " + tabs.style());
		// class { owns: a, }, blank, b, }; each method owns its body line.
		TestSupport.check(tabs.root().children().size() == 2, "Root children are the class header and its closing brace");
		IndentTree.Node cls = tabs.root().children().get(0);
		TestSupport.check(cls.children().size() == 5 && cls.children().get(0).children().size() == 1,
				"Indent tree nests method bodies under their method headers");

		String spaces = "def f():\n    if x:\n        a()\n    b()\n\ndef g():\n    c()\n";
		IndentTree.Tree sp = IndentTree.parse(spaces);
		TestSupport.check(sp.render().equals(spaces) && sp.style() == IndentTree.IndentStyle.SPACES, "Space-indented source round-trips exactly");
		TestSupport.check(sp.root().children().get(0).children().size() == 2, "Space indentation nests blocks");

		String noNewline = "a\n\tb";
		TestSupport.check(IndentTree.parse(noNewline).render().equals(noNewline), "Missing trailing newline preserved");
		TestSupport.check(IndentTree.parse("").render().isEmpty(), "Empty source round-trips");
		String crlf = "a\r\n\tb\r\n";
		TestSupport.check(IndentTree.parse(crlf).render().equals(crlf), "CRLF line endings preserved");

		boolean mixedLine = false;
		String diag = "";
		try {
			IndentTree.parse("class C {\n\tvoid a() {\n\t    x();\n\t}\n}\n");
		} catch (IndentTree.SmartTabsException e) {
			mixedLine = true;
			diag = e.getMessage();
			TestSupport.check(e.line() == 3, "Smart-tabs diagnostic names the offending line, got " + e.line());
		}
		TestSupport.check(mixedLine && diag.toLowerCase().contains("smart tabs"), "Mixed tabs+spaces indentation rejected with smart-tabs diagnostic, got " + diag);

		boolean mixedFile = false;
		try {
			IndentTree.parse("a\n\tb\nc\n    d\n");
		} catch (IndentTree.SmartTabsException e) {
			mixedFile = e.getMessage().toLowerCase().contains("smart tabs");
		}
		TestSupport.check(mixedFile, "File mixing tab-indented and space-indented lines rejected");

		// Real repository sources (Javadoc continuation spaces after tabs are not smart tabs).
		for (String rel : List.of("src/compactui/CompactUi.java", "src/deltavcs/dag/DagEngine.java")) {
			String src = Files.readString(workspaceRoot.resolve(rel));
			IndentTree.Tree tree = IndentTree.parse(src);
			TestSupport.check(tree.render().equals(src), "Lossless indent-tree round-trip of " + rel);
			TestSupport.check(tree.style() == IndentTree.IndentStyle.TABS, rel + " detected as tab-indented");
			TestSupport.check(tree.root().descendantCount() > 100, rel + " parsed into a structural tree");
		}
	}

	private static void verifyIndentTreeDiffAndMerge() {
		String leftEdit = BASE.replace("\t\tx();\n", "\t\tx();\n\t\tx2();\n");
		String rightEdit = BASE.replace("\t\ty();\n", "\t\ty();\n\t\ty2();\n");

		IndentTree.Delta d = IndentTree.diff(BASE, leftEdit);
		TestSupport.check(!d.isEmpty() && IndentTree.apply(BASE, d).equals(leftEdit), "Structural diff applied to base reproduces the target");
		TestSupport.check(IndentTree.diff(BASE, BASE).isEmpty(), "Diff of identical sources is empty");
		String renamed = BASE.replace("void b()", "void bRenamed()");
		TestSupport.check(IndentTree.apply(BASE, IndentTree.diff(BASE, renamed)).equals(renamed), "Diff/apply handles a changed line");
		TestSupport.check(IndentTree.apply(leftEdit, IndentTree.diff(leftEdit, BASE)).equals(BASE), "Diff/apply handles removals");

		// Parallel features editing different sibling method blocks merge cleanly.
		IndentTree.MergeResult siblings = IndentTree.merge(BASE, leftEdit, rightEdit);
		TestSupport.check(siblings.isClean(), "Parallel edits to different sibling blocks merge cleanly: " + siblings.conflicts());
		String expected = BASE.replace("\t\tx();\n", "\t\tx();\n\t\tx2();\n").replace("\t\ty();\n", "\t\ty();\n\t\ty2();\n");
		TestSupport.check(siblings.render().equals(expected), "Merged sibling edits contain both changes, got:\n" + siblings.render());
		TestSupport.check(IndentTree.merge(BASE, rightEdit, leftEdit).render().equals(expected), "Sibling-block merge is independent of side order");

		// Parallel features adding sibling blocks at different places.
		String leftAdd = BASE.replace("\tvoid b() {", "\tvoid m1() {\n\t}\n\n\tvoid b() {");
		String rightAdd = BASE.substring(0, BASE.length() - 2) + "\n\tvoid m2() {\n\t}\n}\n";
		IndentTree.MergeResult added = IndentTree.merge(BASE, leftAdd, rightAdd);
		TestSupport.check(added.isClean(), "Parallel sibling block additions merge cleanly: " + added.conflicts());
		TestSupport.check(added.render().contains("\tvoid m1() {\n\t}\n") && added.render().contains("\tvoid m2() {\n\t}\n")
				&& added.render().indexOf("m1") < added.render().indexOf("void b()") && added.render().indexOf("m2") > added.render().indexOf("void b()"),
				"Both added sibling blocks appear in place, got:\n" + added.render());

		// Parallel features adding sibling blocks at the same position.
		String leftEnd = BASE.substring(0, BASE.length() - 2) + "\n\tvoid m1() {\n\t}\n}\n";
		IndentTree.MergeResult samePlace = IndentTree.merge(BASE, leftEnd, rightAdd);
		TestSupport.check(samePlace.isClean(), "Sibling blocks added at the same position merge cleanly: " + samePlace.conflicts());
		TestSupport.check(samePlace.render().contains("\tvoid m1() {\n\t}\n") && samePlace.render().contains("\tvoid m2() {\n\t}\n"),
				"Both blocks added at the same position are kept intact, got:\n" + samePlace.render());

		// One side edits a header, the other edits that method's body: merges.
		String headerLeft = BASE.replace("void a()", "void a1()");
		IndentTree.MergeResult headerBody = IndentTree.merge(BASE, headerLeft, leftEdit);
		TestSupport.check(headerBody.isClean() && headerBody.render().equals(leftEdit.replace("void a()", "void a1()")),
				"Header change on one side and body change on the other merge: " + headerBody.conflicts());

		// Space-indented sources merge structurally too.
		String sb = "def f():\n    a()\n\ndef g():\n    b()\n";
		IndentTree.MergeResult spaceMerge = IndentTree.merge(sb, sb.replace("    a()\n", "    a()\n    a2()\n"), sb.replace("    b()\n", "    b()\n    b2()\n"));
		TestSupport.check(spaceMerge.isClean() && spaceMerge.render().equals("def f():\n    a()\n    a2()\n\ndef g():\n    b()\n    b2()\n"),
				"Space-indented sibling edits merge cleanly");

		// Conflicting edits to the same structural node.
		IndentTree.MergeResult sameBlock = IndentTree.merge(BASE, BASE.replace("\t\tx();\n", "\t\tx();\n\t\tl();\n"),
				BASE.replace("\t\tx();\n", "\t\tx();\n\t\tr();\n"));
		TestSupport.check(!sameBlock.isClean() && sameBlock.conflicts().get(0).path().contains("void a()"),
				"Different insertions into the same block are reported as a conflict, got " + sameBlock.conflicts());

		IndentTree.MergeResult sameLine = IndentTree.merge(BASE, BASE.replace("\t\tx();", "\t\tleft();"), BASE.replace("\t\tx();", "\t\tright();"));
		TestSupport.check(!sameLine.isClean() && sameLine.conflicts().get(0).reason().contains("both sides changed"),
				"Different edits of the same line conflict, got " + sameLine.conflicts());

		IndentTree.MergeResult headers = IndentTree.merge(BASE, headerLeft, BASE.replace("void a()", "void a2()"));
		TestSupport.check(!headers.isClean(), "Different renames of the same method conflict");

		IndentTree.MergeResult deleteModify = IndentTree.merge(BASE, BASE.replace("\t\tx();\n", ""), BASE.replace("\t\tx();", "\t\tz();"));
		TestSupport.check(!deleteModify.isClean() && deleteModify.conflicts().get(0).reason().contains("deleted"),
				"Delete on one side and edit on the other conflict, got " + deleteModify.conflicts());

		// Identical edits on both sides are not conflicts.
		IndentTree.MergeResult same = IndentTree.merge(BASE, leftEdit, leftEdit);
		TestSupport.check(same.isClean() && same.render().equals(leftEdit), "Identical edits on both sides merge cleanly");
	}
}
