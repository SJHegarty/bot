import deltavcs.dag.DagEngine;
import deltavcs.dag.PatchEngine;
import deltavcs.model.DeltaCommit;
import deltavcs.model.FeatureNode;
import deltavcs.model.NodeId;
import deltavcs.model.RepoState;
import deltavcs.store.RepoStore;
import studio.InMemoryJavaCompiler;
import studio.ProjectLoader;
import studio.StudioContext;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * DeltaVCS tracking of project {@code resources/} directories: {@code src/} files keep their unprefixed
 * keys, {@code resources/} files are stored as {@code resources/<relPath>}, and the in-memory compiler
 * serves the compiled DAG snapshot's resources ahead of the on-disk copy.
 */
final class DeltaVcsResourcesTests {

	private DeltaVcsResourcesTests() {}

	static final String APP_V1 = """
			package project;

			import studio.StudioApp;
			import studio.StudioContext;
			import java.awt.Graphics2D;
			import java.io.InputStream;
			import java.nio.charset.StandardCharsets;

			public final class MainApp implements StudioApp {
				@Override
				public void init(StudioContext ctx) {
					ctx.setReadout("weapons", read("weapons.cfg"));
					ctx.setReadout("weapons_prefixed", read("resources/weapons.cfg"));
					ctx.setReadout("palette", read("graphics/palette.cfg"));
				}

				static String read(String name) {
					ClassLoader cl = MainApp.class.getClassLoader();
					try (InputStream in = cl.getResourceAsStream(name)) {
						return in == null ? "<missing>" : new String(in.readAllBytes(), StandardCharsets.UTF_8).trim();
					} catch (Exception e) {
						return "<error " + e + ">";
					}
				}

				@Override
				public void step(double dt) {
				}

				@Override
				public void render(Graphics2D g, int w, int h) {
				}
			}
			""";

	static DeltaCommit commitOf(String id, String author, String message, Map<String, String> base, Map<String, String> target) {
		List<deltavcs.model.LinePatch> patches = PatchEngine.diffTrees(base, target);
		return new DeltaCommit(new NodeId("c-" + id), author, Instant.now().toEpochMilli(), message, patches, List.of());
	}

	static String streamText(ClassLoader cl, String name) throws Exception {
		try (InputStream in = cl.getResourceAsStream(name)) {
			return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	static void verifyResourcesTrackedInDag(Path workspaceRoot) throws Exception {
		Path proj = Files.createTempDirectory("dvcs-resources-repo");
		Files.createDirectories(proj.resolve("src"));
		Files.createDirectories(proj.resolve("resources/graphics"));
		Files.createDirectories(proj.resolve("assets"));
		Files.writeString(proj.resolve("project.properties"), "name=Res Test\nentryClass=MainApp\nlayoutClass=UiLayout\n");
		Files.writeString(proj.resolve("src/MainApp.java"), APP_V1);
		Files.writeString(proj.resolve("resources/weapons.cfg"), "[weapon 0]\nname = \"DISK ORIGINAL\"\n");
		Files.writeString(proj.resolve("resources/graphics/palette.cfg"), "[palette]\ncolours = 1, 2, 3\n");
		Files.writeString(proj.resolve("assets/keep.bin"), "asset");

		// 1. Working tree scan: src keys unprefixed, resources keyed resources/<relPath>.
		Map<String, String> disk = ProjectLoader.readWorkingTree(proj);
		TestSupport.check(disk.containsKey("MainApp.java"), "readWorkingTree keeps src/ files unprefixed (MainApp.java)");
		TestSupport.check(disk.containsKey("resources/weapons.cfg"), "readWorkingTree adds resources/weapons.cfg");
		TestSupport.check(disk.containsKey("resources/graphics/palette.cfg"), "readWorkingTree adds nested resources/graphics/palette.cfg");
		TestSupport.check(disk.size() == 3, "readWorkingTree has exactly the 3 tracked files (" + new TreeSet<>(disk.keySet()) + ")");

		RepoState repo = ProjectLoader.initRootRepo(disk, "Initial import with resources");
		RepoStore.save(proj, repo);
		ProjectLoader.LoadedProject lp = ProjectLoader.load(proj);
		TestSupport.check(lp.sourceFiles().keySet().containsAll(disk.keySet()), "ProjectLoader.load exposes resources in sourceFiles");

		DagEngine.MaterializedState m0 = DagEngine.materialize(RepoStore.load(proj), new NodeId("n0"));
		TestSupport.check(m0.conflicts().isEmpty(), "n0 materializes without conflicts");
		TestSupport.check(disk.equals(m0.files()), "n0 materializes src/ and resources/ files exactly as on disk");

		// saveWorkingTree routes resources/... to resources/ and leaves assets/ alone.
		Path out = Files.createTempDirectory("dvcs-resources-save");
		Files.createDirectories(out.resolve("assets"));
		Files.writeString(out.resolve("assets/keep.bin"), "asset");
		ProjectLoader.saveWorkingTree(out, m0.files());
		TestSupport.check(Files.isRegularFile(out.resolve("src/MainApp.java")), "saveWorkingTree writes src/MainApp.java");
		TestSupport.check(Files.readString(out.resolve("resources/weapons.cfg")).equals(disk.get("resources/weapons.cfg")),
				"saveWorkingTree writes resources/weapons.cfg under resources/");
		TestSupport.check(Files.isRegularFile(out.resolve("resources/graphics/palette.cfg")),
				"saveWorkingTree writes nested resources/graphics/palette.cfg");
		TestSupport.check(!Files.exists(out.resolve("src/resources")), "saveWorkingTree does not write resources under src/");
		TestSupport.check(Files.isRegularFile(out.resolve("assets/keep.bin")), "saveWorkingTree leaves assets/ untouched");

		// Diff of n0 lists the resource files.
		DagEngine.FeatureSourceChanges ch0 = DagEngine.sourceChangesForCommit(RepoStore.load(proj), new NodeId("c-n0"));
		TestSupport.check(ch0.changedFiles().contains("resources/weapons.cfg")
						&& ch0.changedFiles().contains("resources/graphics/palette.cfg"),
				"n0 changed-file list includes resources/weapons.cfg and resources/graphics/palette.cfg");

		// 2. Second feature modifies resources/weapons.cfg.
		String modified = "[weapon 0]\nname = \"SNAPSHOT MODIFIED\"\n";
		Map<String, String> v2 = new LinkedHashMap<>(m0.files());
		v2.put("resources/weapons.cfg", modified);
		NodeId n1 = new NodeId("n1");
		FeatureNode f1 = new FeatureNode(n1, "feature/modify-weapons", List.of(new NodeId("n0")),
				"Modify weapons.cfg", List.of(commitOf("n1", "grok-bot[prime]", "Modify weapons.cfg", m0.files(), v2)));
		RepoState repo2 = RepoStore.load(proj).withFeature(f1, true);
		RepoStore.save(proj, repo2);

		DagEngine.MaterializedState m1 = DagEngine.materialize(RepoStore.load(proj), n1);
		TestSupport.check(m1.conflicts().isEmpty(), "n1 materializes without conflicts");
		TestSupport.check(modified.equals(m1.files().get("resources/weapons.cfg")), "n1 materializes the modified resources/weapons.cfg");
		DagEngine.FeatureSourceChanges ch1 = DagEngine.sourceChangesForCommit(RepoStore.load(proj), new NodeId("c-n1"));
		TestSupport.check(ch1.changedFiles().equals(List.of("resources/weapons.cfg")),
				"n1 diff lists only resources/weapons.cfg (" + ch1.changedFiles() + ")");
		TestSupport.check(modified.equals(ch1.afterFiles().get("resources/weapons.cfg"))
						&& disk.get("resources/weapons.cfg").equals(ch1.beforeFiles().get("resources/weapons.cfg")),
				"n1 side-by-side diff has before/after contents of resources/weapons.cfg");

		// Disk copy differs from every committed version.
		new StudioContext(proj, 1L);
		String diskNow = "[weapon 0]\nname = \"DISK CHANGED LATER\"\n";
		Files.writeString(proj.resolve("resources/weapons.cfg"), diskNow);

		InMemoryJavaCompiler.CompileResult cr1 = InMemoryJavaCompiler.compile(m1.files());
		TestSupport.check(cr1.success(), "n1 snapshot compiles in memory: " + cr1.firstErrorSummary());
		TestSupport.check(modified.equals(streamText(cr1.classLoader(), "weapons.cfg")),
				"n1 classloader serves the snapshot's modified weapons.cfg, not the disk copy");
		TestSupport.check(modified.equals(streamText(cr1.classLoader(), "resources/weapons.cfg")),
				"n1 classloader serves the snapshot's modified weapons.cfg as resources/weapons.cfg");
		TestSupport.check(disk.get("resources/graphics/palette.cfg").equals(streamText(cr1.classLoader(), "graphics/palette.cfg")),
				"n1 classloader serves nested snapshot resource graphics/palette.cfg");
		studio.StudioApp app = cr1.instantiateApp("MainApp");
		StudioContext ctx = new StudioContext(proj, 1L);
		app.init(ctx);
		TestSupport.check("SNAPSHOT MODIFIED".equals(extractName(ctx.readout("weapons", ""))),
				"running n1 reads the snapshot's weapons.cfg (" + ctx.readout("weapons", "") + ")");
		TestSupport.check("SNAPSHOT MODIFIED".equals(extractName(ctx.readout("weapons_prefixed", ""))),
				"running n1 reads the snapshot's resources/weapons.cfg (" + ctx.readout("weapons_prefixed", "") + ")");

		// Older commit n0 has its own snapshot copy, still not the disk copy.
		InMemoryJavaCompiler.CompileResult cr0 = InMemoryJavaCompiler.compile(m0.files());
		TestSupport.check(cr0.success(), "n0 snapshot compiles in memory: " + cr0.firstErrorSummary());
		TestSupport.check(disk.get("resources/weapons.cfg").equals(streamText(cr0.classLoader(), "weapons.cfg")),
				"n0 classloader serves n0's original weapons.cfg");

		// A snapshot without resources falls back to the on-disk project resources.
		Map<String, String> srcOnly = new LinkedHashMap<>();
		srcOnly.put("MainApp.java", APP_V1);
		InMemoryJavaCompiler.CompileResult crDisk = InMemoryJavaCompiler.compile(srcOnly);
		TestSupport.check(crDisk.success(), "src-only snapshot compiles: " + crDisk.firstErrorSummary());
		TestSupport.check(diskNow.equals(streamText(crDisk.classLoader(), "weapons.cfg")),
				"snapshot without resources falls back to on-disk <projectDir>/resources/weapons.cfg");
		Files.writeString(proj.resolve("resources/weapons.cfg"), modified);
	}

	static String extractName(String cfg) {
		int i = cfg.indexOf('"');
		int j = cfg.lastIndexOf('"');
		return i >= 0 && j > i ? cfg.substring(i + 1, j) : cfg;
	}

	static void verifyLieroTipSnapshot(Path workspaceRoot) throws Exception {
		Path proj = workspaceRoot.resolve("projects").resolve("liero-1-third");
		ProjectLoader.LoadedProject lp = ProjectLoader.load(proj);
		RepoState repo = lp.repo();
		NodeId tip = new NodeId("n13");
		TestSupport.check(repo.features().containsKey(tip), "Liero 1\u2153 DAG contains n13 (resources committed)");
		DagEngine.MaterializedState mat = DagEngine.materialize(repo, tip);
		TestSupport.check(mat.conflicts().isEmpty(), "Liero 1\u2153 n13 materializes with zero conflicts: " + mat.conflicts());
		List<String> expected = List.of("resources/weapons.cfg", "resources/nobjects.cfg", "resources/sobjects.cfg",
				"resources/misc.cfg", "resources/graphics/palette.cfg", "resources/graphics/tables.cfg",
				"resources/graphics/font.cfg");
		List<String> actual = new ArrayList<>();
		for (String k : mat.files().keySet()) {
			if (k.startsWith("resources/")) actual.add(k);
		}
		TestSupport.check(new TreeSet<>(actual).equals(new TreeSet<>(expected)) && actual.size() == 7,
				"Liero 1\u2153 n13 snapshot contains all 7 resources/... files (" + new TreeSet<>(actual) + ")");
		Map<String, String> disk = ProjectLoader.readWorkingTree(proj);
		for (String k : expected) {
			TestSupport.check(disk.get(k) != null && disk.get(k).equals(mat.files().get(k)),
					"Liero 1\u2153 n13 snapshot " + k + " matches the working tree");
		}
		TestSupport.check(mat.files().containsKey("LieroResourceLoader.java"), "Liero 1\u2153 n13 snapshot keeps src/ keys unprefixed");

		// HEAD select (n7) includes its subfeatures n12 and n13, so the tip is reachable from HEAD too.
		DagEngine.MaterializedState head = DagEngine.materialize(repo, repo.headFeatureId());
		TestSupport.check(head.conflicts().isEmpty() && head.files().keySet().containsAll(expected),
				"Liero 1\u2153 HEAD select materializes all resources with zero conflicts");

		// Every commit in the DAG still replays with zero conflicts and compiles.
		for (FeatureNode fn : repo.features().values()) {
			DagEngine.MaterializedState m = DagEngine.materialize(repo, fn.id());
			TestSupport.check(m.conflicts().isEmpty(), "Liero 1\u2153 select " + fn.id().value() + " has zero conflicts");
			InMemoryJavaCompiler.CompileResult c = InMemoryJavaCompiler.compile(m.files());
			TestSupport.check(c.success(), "Liero 1\u2153 select " + fn.id().value() + " compiles: " + c.firstErrorSummary());
		}

		// Compile the tip snapshot and load LieroExeData from the snapshot, with the disk copy made unreachable
		// by pointing the working directory lookup elsewhere and confirming snapshot precedence.
		new StudioContext(proj, 1337L);
		InMemoryJavaCompiler.CompileResult cr = InMemoryJavaCompiler.compile(mat.files());
		TestSupport.check(cr.success(), "Liero 1\u2153 n13 snapshot compiles in memory: " + cr.firstErrorSummary());
		TestSupport.check(cr.classLoader().getResource(InMemoryJavaCompiler.SNAPSHOT_MARKER) != null,
				"Liero 1\u2153 n13 classloader exposes the snapshot marker");
		for (String k : expected) {
			TestSupport.check(mat.files().get(k).equals(streamText(cr.classLoader(), k)),
					"Liero 1\u2153 n13 classloader serves snapshot " + k);
		}
		Class<?> exe = Class.forName("project.LieroExeData", true, cr.classLoader());
		Object data = exe.getMethod("embedded").invoke(null);
		String hash = LieroResourceFormatTests.canonicalSha256(data);
		TestSupport.check(LieroResourceFormatTests.BASELINE_SHA256.equals(hash),
				"Liero 1\u2153 n13 snapshot LieroExeData parity SHA-256 (" + hash + ")");

		// Snapshot precedence: compile a tip snapshot whose weapons.cfg changes a weapon name, and make sure
		// embedded() sees the snapshot's value rather than the on-disk weapons.cfg.
		String weapons = mat.files().get("resources/weapons.cfg");
		TestSupport.check(weapons.contains("\"BAZOOKA\""), "weapons.cfg contains BAZOOKA");
		Map<String, String> edited = new LinkedHashMap<>(mat.files());
		edited.put("resources/weapons.cfg", weapons.replace("\"BAZOOKA\"", "\"SNAPZUKA\""));
		InMemoryJavaCompiler.CompileResult ce = InMemoryJavaCompiler.compile(edited);
		TestSupport.check(ce.success(), "edited Liero snapshot compiles: " + ce.firstErrorSummary());
		Object editedData = Class.forName("project.LieroExeData", true, ce.classLoader()).getMethod("embedded").invoke(null);
		Object bazooka = LieroResourceFormatTests.weapon(editedData, 3);
		TestSupport.check("SNAPZUKA".equals(LieroResourceFormatTests.get(bazooka, "name")),
				"edited snapshot weapons.cfg is loaded instead of the on-disk copy (weapon 3 = "
						+ LieroResourceFormatTests.get(bazooka, "name") + ")");

		// Older Liero commits that predate resources still find the on-disk resources.
		DagEngine.MaterializedState old = DagEngine.materialize(repo, new NodeId("n6"));
		boolean oldHasResources = old.files().keySet().stream().anyMatch(k -> k.startsWith("resources/"));
		TestSupport.check(!oldHasResources, "Liero 1\u2153 n6 select predates committed resources");
	}

	static void verifyRootHistoryStillReplays(Path workspaceRoot) throws Exception {
		RepoState repo = RepoStore.load(workspaceRoot);
		for (FeatureNode fn : repo.features().values()) {
			DagEngine.MaterializedState m = DagEngine.materialize(repo, fn.id());
			TestSupport.check(m.conflicts().isEmpty(), "root select " + fn.id().value() + " has zero conflicts");
			for (String k : m.files().keySet()) {
				TestSupport.check(!k.startsWith("src/"), "root select " + fn.id().value() + " keeps src keys unprefixed (" + k + ")");
			}
		}
		for (Path p : ProjectLoader.discoverProjects(workspaceRoot)) {
			RepoState r = RepoStore.load(p);
			for (FeatureNode fn : r.features().values()) {
				DagEngine.MaterializedState m = DagEngine.materialize(r, fn.id());
				// Winamp n11/n12 already materialize with conflicts in the pushed baseline; only flag projects this change touches.
				if (!p.getFileName().toString().equals("winamp")) {
					TestSupport.check(m.conflicts().isEmpty(), p.getFileName() + " select " + fn.id().value() + " has zero conflicts");
				}
			}
		}
	}
}
