package studio;

import deltavcs.dag.PatchEngine;
import deltavcs.model.DeltaCommit;
import deltavcs.model.FeatureDag;
import deltavcs.model.FeatureNode;
import deltavcs.model.KeystrokeEvent;
import deltavcs.model.LinePatch;
import deltavcs.model.NodeId;
import deltavcs.model.PlannedFeature;
import deltavcs.model.RepoState;
import deltavcs.store.RepoStore;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * Generic on-disk project loader, discoverer, and scaffolder for CompactUi Studio.
 *
 * Project directory format:
 *   <projectDir>/project.properties  (name, entryClass, layoutClass)
 *   <projectDir>/src/ (*.java files)       (plain Java sources implementing studio.StudioApp)
 *   <projectDir>/resources/          (optional text resources, versioned as resources/<relPath>)
 *   <projectDir>/assets/             (optional project-owned assets)
 *   <projectDir>/.deltavcs/          (optional persisted Delta-DAG history)
 */
public final class ProjectLoader {

	public record LoadedProject(
			Path dir,
			String name,
			String entryClass,
			String layoutClass,
			Map<String, String> sourceFiles,
			RepoState repo
	) {}

	private ProjectLoader() {}

	/**
	 * Generically discovers all projects under {@code workspaceRoot}:
	 * checks {@code workspaceRoot} itself (if it has {@code project.properties})
	 * and all subdirectories of {@code workspaceRoot/projects/}.
	 */
	public static List<Path> discoverProjects(Path workspaceRoot) throws IOException {
		List<Path> found = new ArrayList<>();
		if (workspaceRoot == null || !Files.isDirectory(workspaceRoot)) {
			return found;
		}
		Path absRoot = workspaceRoot.toAbsolutePath().normalize();
		Path projectsSub = absRoot.resolve("projects");
		if (Files.isDirectory(projectsSub)) {
			try (Stream<Path> s = Files.list(projectsSub)) {
				s.filter(Files::isDirectory)
						.filter(p -> Files.isRegularFile(p.resolve("project.properties")))
						.sorted(Comparator.comparing(p -> p.getFileName().toString()))
						.forEach(found::add);
			}
		}
		if (Files.isRegularFile(absRoot.resolve("project.properties"))) {
			found.add(absRoot);
		}
		return found;
	}

	public static LoadedProject load(Path projectDir) throws IOException {
		Path abs = projectDir.toAbsolutePath().normalize();
		Properties props = new Properties();
		Path propsPath = abs.resolve("project.properties");
		if (Files.isRegularFile(propsPath)) {
			try (InputStream in = Files.newInputStream(propsPath)) {
				props.load(in);
			}
		}
		String name = props.getProperty("name", abs.getFileName().toString());
		String entryClass = props.getProperty("entryClass", "MainApp");
		String layoutClass = props.getProperty("layoutClass", "UiLayout");

		Map<String, String> sources = readWorkingTree(abs);

		RepoState repo;
		Path dvcsDir = abs.resolve(".deltavcs");
		if (Files.isDirectory(dvcsDir) && Files.isRegularFile(dvcsDir.resolve("HEAD"))) {
			repo = RepoStore.load(abs).withUnlinkedCommitsSurfaced();
		} else {
			repo = initRootRepo(sources, "Initial import: " + name);
		}

		return new LoadedProject(abs, name, entryClass, layoutClass, sources, repo);
	}

	/** Prefix under which {@code <projectDir>/resources/} files are stored in working trees and DAG commits. */
	public static final String RESOURCES_PREFIX = "resources/";

	/** True when {@code key} names a project resource ({@code resources/<relPath>}) rather than a {@code src/} file. */
	public static boolean isResourceKey(String key) {
		return key != null && key.startsWith(RESOURCES_PREFIX) && key.length() > RESOURCES_PREFIX.length();
	}

	/**
	 * Reads a project's working tree: every {@code .java} file under {@code <projectDir>/src/} keyed by its
	 * path relative to {@code src/} (no {@code src/} prefix, as every existing commit stores it), plus every
	 * UTF-8 text file under {@code <projectDir>/resources/} (recursively) keyed as {@code resources/<relPath>}.
	 */
	public static Map<String, String> readWorkingTree(Path projectDir) throws IOException {
		Path abs = projectDir.toAbsolutePath().normalize();
		Map<String, String> files = new LinkedHashMap<>();
		Path srcDir = abs.resolve("src");
		if (Files.isDirectory(srcDir)) {
			try (Stream<Path> s = Files.walk(srcDir)) {
				List<Path> javaFiles = s.filter(Files::isRegularFile)
						.filter(p -> p.getFileName().toString().endsWith(".java"))
						.sorted(Comparator.comparing(p -> srcDir.relativize(p).toString().replace('\\', '/')))
						.toList();
				for (Path jf : javaFiles) {
					String rel = srcDir.relativize(jf).toString().replace('\\', '/');
					files.put(rel, Files.readString(jf, StandardCharsets.UTF_8));
				}
			}
		}
		Path resDir = abs.resolve("resources");
		if (Files.isDirectory(resDir)) {
			try (Stream<Path> s = Files.walk(resDir)) {
				List<Path> resFiles = s.filter(Files::isRegularFile)
						.sorted(Comparator.comparing(p -> resDir.relativize(p).toString().replace('\\', '/')))
						.toList();
				for (Path rf : resFiles) {
					String rel = resDir.relativize(rf).toString().replace('\\', '/');
					String text = readTextResource(rf);
					if (text != null) {
						files.put(RESOURCES_PREFIX + rel, text);
					}
				}
			}
		}
		return files;
	}

	/** Prefix of CODE-tree keys that expose a project's own {@code <projectDir>/.deltavcs/} files. */
	public static final String DELTAVCS_PREFIX = ".deltavcs/";

	/** True when {@code key} names a DeltaVCS metadata file ({@code .deltavcs/<relPath>}) shown in the CODE tree. */
	public static boolean isDeltaVcsKey(String key) {
		return key != null && key.startsWith(DELTAVCS_PREFIX) && key.length() > DELTAVCS_PREFIX.length();
	}

	/**
	 * Reads a project's DeltaVCS metadata for browsing in the CODE tree: every UTF-8 text file under
	 * {@code <projectDir>/.deltavcs/} (recursively, e.g. {@code FEATURES.idx}, {@code FEATURE_DAG.dvcs},
	 * {@code features/n*.dvcs}, legacy {@code fixes/*.dvcs}) keyed as {@code .deltavcs/<relPath>}.
	 * These keys are deliberately kept out of {@link #readWorkingTree}: they are never compiled, never
	 * materialized by the DAG and never diffed into commits, so the DAG cannot record itself.
	 */
	public static Map<String, String> readDeltaVcsFiles(Path projectDir) throws IOException {
		Path abs = projectDir.toAbsolutePath().normalize();
		Map<String, String> files = new LinkedHashMap<>();
		Path metaDir = abs.resolve(".deltavcs");
		if (!Files.isDirectory(metaDir)) {
			return files;
		}
		try (Stream<Path> s = Files.walk(metaDir)) {
			List<Path> metaFiles = s.filter(Files::isRegularFile)
					.sorted(Comparator.comparing(p -> metaDir.relativize(p).toString().replace('\\', '/')))
					.toList();
			for (Path mf : metaFiles) {
				String rel = metaDir.relativize(mf).toString().replace('\\', '/');
				String text = readTextResource(mf);
				if (text != null) {
					files.put(DELTAVCS_PREFIX + rel, text);
				}
			}
		}
		return files;
	}

	/**
	 * Resolves a {@code .deltavcs/<relPath>} CODE-tree key to its on-disk location under
	 * {@code <projectDir>/.deltavcs/}. Returns {@code null} for non-DeltaVCS keys or keys that would escape.
	 */
	public static Path deltaVcsPath(Path projectDir, String key) {
		if (!isDeltaVcsKey(key)) return null;
		Path base = projectDir.resolve(".deltavcs").toAbsolutePath().normalize();
		Path target = base.resolve(key.substring(DELTAVCS_PREFIX.length())).normalize();
		return target.startsWith(base) && !target.equals(base) ? target : null;
	}

	/**
	 * Writes one edited {@code .deltavcs/<relPath>} file straight to disk (creating parent directories).
	 * DeltaVCS metadata is edited as plain files, outside the working tree and outside DAG commits.
	 */
	public static void saveDeltaVcsFile(Path projectDir, String key, String text) throws IOException {
		Path target = deltaVcsPath(projectDir, key);
		if (target == null) {
			throw new IOException("Not a .deltavcs file key: " + key);
		}
		Path parent = target.getParent();
		if (parent != null) {
			Files.createDirectories(parent);
		}
		Files.writeString(target, text == null ? "" : text, StandardCharsets.UTF_8);
	}

	/** Reads a resource as strict UTF-8 text; returns {@code null} for binary files (which contain NUL bytes or invalid UTF-8). */
	private static String readTextResource(Path file) throws IOException {
		byte[] bytes = Files.readAllBytes(file);
		for (byte b : bytes) {
			if (b == 0) return null;
		}
		try {
			return StandardCharsets.UTF_8.newDecoder()
					.onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
					.onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
					.decode(java.nio.ByteBuffer.wrap(bytes))
					.toString();
		} catch (java.nio.charset.CharacterCodingException e) {
			return null;
		}
	}

	/**
	 * Resolves a working-tree key to its on-disk location: {@code resources/<relPath>} maps to
	 * {@code <projectDir>/resources/<relPath>}, every other key to {@code <projectDir>/src/<key>}.
	 * Returns {@code null} for keys that would escape their directory.
	 */
	public static Path workingTreePath(Path projectDir, String key) {
		boolean resource = isResourceKey(key);
		Path base = projectDir.resolve(resource ? "resources" : "src").toAbsolutePath().normalize();
		String rel = resource ? key.substring(RESOURCES_PREFIX.length()) : key;
		Path target = base.resolve(rel).normalize();
		return target.startsWith(base) && !target.equals(base) ? target : null;
	}

	/**
	 * Writes a working tree to disk: {@code resources/...} keys under {@code <projectDir>/resources/},
	 * all other keys under {@code <projectDir>/src/} (creating parent directories as needed).
	 * Files absent from {@code files} are left alone, and untracked directories such as {@code assets/}
	 * are never touched.
	 */
	public static void saveWorkingTree(Path projectDir, Map<String, String> files) throws IOException {
		Files.createDirectories(projectDir.resolve("src"));
		for (Map.Entry<String, String> e : files.entrySet()) {
			Path target = workingTreePath(projectDir, e.getKey());
			if (target == null) continue;
			Path parent = target.getParent();
			if (parent != null) {
				Files.createDirectories(parent);
			}
			Files.writeString(target, e.getValue(), StandardCharsets.UTF_8);
		}
	}

	public static void saveRepo(Path projectDir, RepoState repo) throws IOException {
		RepoStore.save(projectDir, withoutTransientAutoSurfacedFeatures(repo));
	}

	/**
	 * Auto-surfaced Capabilities entries (derived in memory by {@link RepoState#withUnlinkedCommitsSurfaced()})
	 * are never written to FEATURE_DAG.dvcs, except ones the user commented on, which are kept together with any
	 * auto-surfaced features they depend on so the saved Feature DAG stays referentially intact.
	 */
	static RepoState withoutTransientAutoSurfacedFeatures(RepoState repo) {
		FeatureDag dag = repo.featureDag();
		java.util.LinkedHashSet<String> keep = new java.util.LinkedHashSet<>();
		for (PlannedFeature pf : dag.features().values()) {
			if (RepoState.isAutoSurfacedFeature(pf.id()) && !pf.comments().isEmpty()) {
				keep.add(pf.id());
			}
		}
		if (keep.isEmpty() && dag.features().keySet().stream().noneMatch(RepoState::isAutoSurfacedFeature)) {
			return repo;
		}
		boolean grew = true;
		while (grew) {
			grew = false;
			for (String id : new java.util.ArrayList<>(keep)) {
				for (String dep : dag.get(id).dependsOn()) {
					if (RepoState.isAutoSurfacedFeature(dep) && dag.features().containsKey(dep) && keep.add(dep)) {
						grew = true;
					}
				}
			}
		}
		java.util.LinkedHashMap<String, PlannedFeature> kept = new java.util.LinkedHashMap<>();
		for (PlannedFeature pf : dag.features().values()) {
			if (!RepoState.isAutoSurfacedFeature(pf.id()) || keep.contains(pf.id())) {
				kept.put(pf.id(), pf);
			}
		}
		return repo.withFeatureDag(kept.isEmpty() ? FeatureDag.empty() : new FeatureDag(kept));
	}

	public static LoadedProject createBlankProject(Path dir, String displayName) throws IOException {
		Path abs = dir.toAbsolutePath().normalize();
		Files.createDirectories(abs.resolve("src"));
		Files.createDirectories(abs.resolve("assets"));

		String safeName = (displayName == null || displayName.isBlank()) ? "Untitled Project" : displayName.trim();
		String propsText = "name=" + safeName + "\nentryClass=MainApp\nlayoutClass=UiLayout\n";
		Files.writeString(abs.resolve("project.properties"), propsText, StandardCharsets.UTF_8);

		UiBuilderModel ui = new UiBuilderModel();
		ui.loadDefaultPreset(safeName.toUpperCase());
		String uiSrc = ui.generateJavaSource();
		String appSrc = blankMainAppSource(safeName);

		Map<String, String> files = new LinkedHashMap<>();
		files.put("UiLayout.java", uiSrc);
		files.put("MainApp.java", appSrc);
		saveWorkingTree(abs, files);

		RepoState repo = initRootRepo(files, "Create blank project: " + safeName);
		RepoStore.save(abs, repo);
		return new LoadedProject(abs, safeName, "MainApp", "UiLayout", files, repo);
	}

	public static RepoState initRootRepo(Map<String, String> files, String message) {
		NodeId rootId = new NodeId("n0");
		List<LinePatch> patches = new ArrayList<>();
		List<KeystrokeEvent> events = new ArrayList<>();
		long t = 0L;
		for (String f : new TreeSet<>(files.keySet())) {
			String text = files.get(f);
			patches.add(PatchEngine.diff(f, "", text));
			t = appendKeystrokes(f, "", text, events, t);
		}
		DeltaCommit commit = new DeltaCommit(
				new NodeId("c-n0"),
				"studio",
				Instant.now().toEpochMilli(),
				message,
				patches,
				events
		);
		FeatureNode root = new FeatureNode(rootId, "root", List.of(), message, List.of(commit));
		Map<NodeId, FeatureNode> features = new LinkedHashMap<>();
		features.put(rootId, root);
		return new RepoState(features, rootId);
	}

	public static long appendKeystrokes(
			String file,
			String oldText,
			String newText,
			List<KeystrokeEvent> out,
			long startMs
	) {
		int prefix = 0;
		int minLen = Math.min(oldText.length(), newText.length());
		while (prefix < minLen && oldText.charAt(prefix) == newText.charAt(prefix)) {
			prefix++;
		}
		int suffix = 0;
		while (suffix < (minLen - prefix)
				&& oldText.charAt(oldText.length() - 1 - suffix) == newText.charAt(newText.length() - 1 - suffix)) {
			suffix++;
		}
		long t = startMs;
		String removed = oldText.substring(prefix, oldText.length() - suffix);
		String inserted = newText.substring(prefix, newText.length() - suffix);
		if (!removed.isEmpty()) {
			t += 30L;
			out.add(new KeystrokeEvent(t, file, KeystrokeEvent.Kind.DELETE, prefix, removed));
		}
		int pos = prefix;
		int chunk = 36;
		for (int i = 0; i < inserted.length(); i += chunk) {
			int end = Math.min(inserted.length(), i + chunk);
			String piece = inserted.substring(i, end);
			t += 20L;
			out.add(new KeystrokeEvent(t, file, KeystrokeEvent.Kind.INSERT, pos, piece));
			pos += piece.length();
		}
		return t;
	}

	private static String blankMainAppSource(String title) {
		return "package project;\n\n"
				+ "import studio.StudioApp;\n"
				+ "import studio.StudioContext;\n"
				+ "import java.awt.Color;\n"
				+ "import java.awt.Font;\n"
				+ "import java.awt.Graphics2D;\n\n"
				+ "public final class MainApp implements StudioApp {\n"
				+ "\tprivate StudioContext ctx;\n"
				+ "\tprivate int ticks = 0;\n"
				+ "\tprivate int pings = 0;\n\n"
				+ "\t@Override\n"
				+ "\tpublic void init(StudioContext ctx) {\n"
				+ "\t\tthis.ctx = ctx;\n"
				+ "\t\tthis.ticks = 0;\n"
				+ "\t\tthis.pings = 0;\n"
				+ "\t\tctx.setReadout(\"lcd_status\", \"READY\");\n"
				+ "\t}\n\n"
				+ "\t@Override\n"
				+ "\tpublic void step(double dt) {\n"
				+ "\t\tticks++;\n"
				+ "\t}\n\n"
				+ "\t@Override\n"
				+ "\tpublic void onControl(String id, Object value) {\n"
				+ "\t\tif (\"ping\".equals(id)) {\n"
				+ "\t\t\tpings++;\n"
				+ "\t\t\tif (ctx != null) ctx.setReadout(\"lcd_status\", \"PINGS: \" + pings);\n"
				+ "\t\t}\n"
				+ "\t}\n\n"
				+ "\t@Override\n"
				+ "\tpublic void render(Graphics2D g, int w, int h) {\n"
				+ "\t\tg.setColor(new Color(0x0B0E14));\n"
				+ "\t\tg.fillRect(0, 0, w, h);\n"
				+ "\t\tdouble t = ticks * 0.05;\n"
				+ "\t\tint cx = (int) (w * 0.5 + Math.cos(t) * (w * 0.25));\n"
				+ "\t\tint cy = (int) (h * 0.5 + Math.sin(t * 1.3) * (h * 0.25));\n"
				+ "\t\tg.setColor(new Color(0x21E65F));\n"
				+ "\t\tg.fillOval(cx - 12, cy - 12, 24, 24);\n"
				+ "\t\tg.setFont(new Font(Font.MONOSPACED, Font.BOLD, 11));\n"
				+ "\t\tg.setColor(new Color(0xCDD6DF));\n"
				+ "\t\tg.drawString(UiLayout.WINDOW_TITLE + \"  ticks=\" + ticks + \" pings=\" + pings, 10, 18);\n"
				+ "\t}\n\n"
				+ "\t@Override\n"
				+ "\tpublic String statusLine() {\n"
				+ "\t\treturn \"" + title.replace("\"", "") + " | ticks=\" + ticks + \" pings=\" + pings;\n"
				+ "\t}\n\n"
				+ "\t@Override\n"
				+ "\tpublic double metric(String key) {\n"
				+ "\t\tif (\"ticks\".equals(key)) return ticks;\n"
				+ "\t\tif (\"pings\".equals(key)) return pings;\n"
				+ "\t\treturn Double.NaN;\n"
				+ "\t}\n"
				+ "}\n";
	}
}
