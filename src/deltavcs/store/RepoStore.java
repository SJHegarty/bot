package deltavcs.store;

import deltavcs.model.DeltaCommit;
import deltavcs.model.FeatureComment;
import deltavcs.model.FeatureDag;
import deltavcs.model.FeatureNode;
import deltavcs.model.FeatureType;
import deltavcs.model.KeystrokeEvent;
import deltavcs.model.LinePatch;
import deltavcs.model.LinePatch.Hunk;
import deltavcs.model.NodeId;
import deltavcs.model.PlannedFeature;
import deltavcs.model.RepoState;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * Zero-dependency, human-readable on-disk repository persistence under .deltavcs/.
 * Layout:
 *   .deltavcs/HEAD
 *   .deltavcs/FEATURE_DAG.dvcs
 *   .deltavcs/features/<id>.dvcs  (both top-level features and typed subfeatures, including BUG_FIX)
 *
 * <p>For backward compatibility with existing repositories, {@link #load(Path)} also reads any
 * legacy {@code .deltavcs/fixes/<id>.dvcs} files and loads them directly as {@link FeatureNode}
 * subfeatures with {@link FeatureType#BUG_FIX} and {@code parentFeatureId == TARGET}.
 */
public final class RepoStore {

	private static final String META_DIR = ".deltavcs";
	private static final String FEATURES_DIR = "features";
	private static final String LEGACY_FIXES_DIR = "fixes";
	private static final String FEATURE_DAG_FILE = "FEATURE_DAG.dvcs";
	/** Explicitly disabled node / planned-feature IDs, one per line (sorted, UTF-8). Absent or empty when none. */
	public static final String DISABLED_FILE = "DISABLED";

	private RepoStore() {}

	public static void save(Path repoRoot, RepoState state) throws IOException {
		Path meta = repoRoot.resolve(META_DIR);
		Path featuresDir = meta.resolve(FEATURES_DIR);
		Files.createDirectories(featuresDir);

		Files.writeString(meta.resolve("HEAD"), state.headFeatureId().value() + "\n", StandardCharsets.UTF_8);

		// Write feature order index so topological/creation order stays deterministic.
		StringBuilder index = new StringBuilder();
		for (FeatureNode f : state.features().values()) {
			index.append(f.id().safeFileName()).append("\n");
			Path file = featuresDir.resolve(f.id().safeFileName() + ".dvcs");
			Files.writeString(file, serializeFeature(f), StandardCharsets.UTF_8);
		}
		Files.writeString(meta.resolve("FEATURES.idx"), index.toString(), StandardCharsets.UTF_8);

		// Clean up legacy fixes/ files that are now persisted uniformly under features/.
		Path legacyFixIndex = meta.resolve("FIXES.idx");
		if (Files.exists(legacyFixIndex)) {
			Files.delete(legacyFixIndex);
		}
		Path legacyFixesDir = meta.resolve(LEGACY_FIXES_DIR);
		if (Files.isDirectory(legacyFixesDir)) {
			for (FeatureNode f : state.features().values()) {
				Path legacyFile = legacyFixesDir.resolve(f.id().safeFileName() + ".dvcs");
				if (Files.exists(legacyFile)) {
					Files.delete(legacyFile);
				}
			}
			try (Stream<Path> remaining = Files.list(legacyFixesDir)) {
				if (remaining.findAny().isEmpty()) {
					Files.delete(legacyFixesDir);
				}
			}
		}

		Path dagFile = meta.resolve(FEATURE_DAG_FILE);
		if (!state.featureDag().isEmpty()) {
			Files.writeString(dagFile, serializeFeatureDag(state.featureDag()), StandardCharsets.UTF_8);
		} else if (Files.exists(dagFile)) {
			Files.delete(dagFile);
		}
	}

	public static RepoState load(Path repoRoot) throws IOException {
		Path meta = repoRoot.resolve(META_DIR);
		Path featuresDir = meta.resolve(FEATURES_DIR);
		Path legacyFixesDir = meta.resolve(LEGACY_FIXES_DIR);

		NodeId head = NodeId.of(Files.readString(meta.resolve("HEAD"), StandardCharsets.UTF_8).trim());

		Map<NodeId, FeatureNode> features = new LinkedHashMap<>();
		for (Path p : orderedFiles(meta.resolve("FEATURES.idx"), featuresDir)) {
			FeatureNode f = parseFeature(Files.readAllLines(p, StandardCharsets.UTF_8));
			features.put(f.id(), f);
		}

		// Backward compatibility: load legacy .deltavcs/fixes/*.dvcs as BUG_FIX subfeatures.
		for (Path p : orderedFiles(meta.resolve("FIXES.idx"), legacyFixesDir)) {
			FeatureNode sub = parseLegacyFix(Files.readAllLines(p, StandardCharsets.UTF_8));
			features.putIfAbsent(sub.id(), sub);
		}

		FeatureDag featureDag = FeatureDag.empty();
		Path dagFile = meta.resolve(FEATURE_DAG_FILE);
		if (Files.exists(dagFile)) {
			featureDag = parseFeatureDag(Files.readAllLines(dagFile, StandardCharsets.UTF_8));
		}

		return new RepoState(features, head, featureDag);
	}

	/** Path of {@code <repoRoot>/.deltavcs/DISABLED}. */
	public static Path disabledFile(Path repoRoot) {
		return repoRoot.resolve(META_DIR).resolve(DISABLED_FILE);
	}

	/**
	 * Reads the explicitly disabled node / planned-feature IDs from {@code .deltavcs/DISABLED}
	 * (one ID per line; blank lines ignored). Returns an empty sorted set when the file is absent.
	 */
	public static Set<String> loadDisabled(Path repoRoot) throws IOException {
		Set<String> ids = new TreeSet<>();
		Path file = disabledFile(repoRoot);
		if (!Files.isRegularFile(file)) {
			return ids;
		}
		for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
			String trimmed = line.trim();
			if (!trimmed.isEmpty()) {
				ids.add(trimmed);
			}
		}
		return ids;
	}

	/**
	 * Writes the explicitly disabled IDs to {@code .deltavcs/DISABLED}, one per line, sorted, UTF-8.
	 * When {@code ids} is empty the file is removed so repositories without disabled features stay unchanged.
	 */
	public static void saveDisabled(Path repoRoot, java.util.Collection<String> ids) throws IOException {
		Set<String> sorted = new TreeSet<>();
		for (String id : ids) {
			if (id != null && !id.trim().isEmpty()) {
				sorted.add(id.trim());
			}
		}
		Path file = disabledFile(repoRoot);
		if (sorted.isEmpty()) {
			Files.deleteIfExists(file);
			return;
		}
		Files.createDirectories(file.getParent());
		StringBuilder sb = new StringBuilder();
		for (String id : sorted) {
			sb.append(id).append('\n');
		}
		Files.writeString(file, sb.toString(), StandardCharsets.UTF_8);
	}

	public static void exportWorkspace(Path targetDir, Map<String, String> files) throws IOException {
		Files.createDirectories(targetDir);
		for (Map.Entry<String, String> e : files.entrySet()) {
			Path file = targetDir.resolve(e.getKey());
			Path parent = file.getParent();
			if (parent != null) {
				Files.createDirectories(parent);
			}
			Files.writeString(file, e.getValue(), StandardCharsets.UTF_8);
		}
	}

	private static List<Path> orderedFiles(Path indexFile, Path dir) throws IOException {
		List<Path> paths = new ArrayList<>();
		if (Files.exists(indexFile)) {
			for (String line : Files.readAllLines(indexFile, StandardCharsets.UTF_8)) {
				String trimmed = line.trim();
				if (!trimmed.isEmpty()) {
					Path p = dir.resolve(trimmed + ".dvcs");
					if (Files.exists(p)) {
						paths.add(p);
					}
				}
			}
			return paths;
		}
		if (!Files.exists(dir)) {
			return paths;
		}
		try (Stream<Path> s = Files.list(dir)) {
			s.filter(p -> p.toString().endsWith(".dvcs"))
					.sorted(Comparator.comparing(Path::getFileName))
					.forEach(paths::add);
		}
		return paths;
	}

	private static String serializeFeatureDag(FeatureDag dag) {
		StringBuilder sb = new StringBuilder();
		sb.append("FORMAT 1\n");
		for (PlannedFeature pf : dag.features().values()) {
			sb.append("PLANNED_BEGIN ").append(escape(pf.id())).append("\n");
			sb.append("TITLE ").append(escape(pf.title())).append("\n");
			sb.append("TYPE ").append(pf.type().name()).append("\n");
			sb.append("DESC ").append(escape(pf.description())).append("\n");
			sb.append("REASON ").append(escape(pf.reason())).append("\n");
			for (String dep : pf.dependsOn()) {
				sb.append("DEP ").append(escape(dep)).append("\n");
			}
			if (pf.priority() != 0) {
				sb.append("PRIORITY ").append(pf.priority()).append("\n");
			}
			if (pf.createdAtEpochMs() > 0L) {
				sb.append("CREATED_AT ").append(pf.createdAtEpochMs()).append("\n");
			}
			for (FeatureComment cm : pf.comments()) {
				sb.append("COMMENT ")
						.append(cm.createdAtMs()).append(" ")
						.append(escape(cm.author())).append(" ")
						.append(escape(cm.text())).append("\n");
			}
			sb.append("PLANNED_END\n");
		}
		return sb.toString();
	}

	private static FeatureDag parseFeatureDag(List<String> lines) {
		List<PlannedFeature> parsed = new ArrayList<>();
		int i = 0;
		while (i < lines.size()) {
			String line = lines.get(i);
			if (line.startsWith("PLANNED_BEGIN ")) {
				String id = unescape(line.substring(14));
				String title = id;
				FeatureType type = FeatureType.FEATURE;
				String desc = "";
				String reason = "";
				List<String> deps = new ArrayList<>();
				List<FeatureComment> comments = new ArrayList<>();
				int priority = 0;
				long createdAt = 0L;
				i++;
				while (i < lines.size() && !lines.get(i).equals("PLANNED_END")) {
					String pl = lines.get(i);
					if (pl.startsWith("TITLE ")) {
						title = unescape(pl.substring(6));
					} else if (pl.startsWith("TYPE ")) {
						type = FeatureType.valueOf(pl.substring(5).trim());
					} else if (pl.startsWith("DESC ")) {
						desc = unescape(pl.substring(5));
					} else if (pl.startsWith("REASON ")) {
						reason = unescape(pl.substring(7));
					} else if (pl.startsWith("DEP ")) {
						deps.add(unescape(pl.substring(4)));
					} else if (pl.startsWith("PRIORITY ")) {
						priority = Integer.parseInt(pl.substring(9).trim());
					} else if (pl.startsWith("CREATED_AT ")) {
						createdAt = Long.parseLong(pl.substring(11).trim());
					} else if (pl.startsWith("COMMENT ")) {
						String[] cp = pl.split(" ", 4);
						if (cp.length == 4) {
							long ts = Long.parseLong(cp[1]);
							String author = unescape(cp[2]);
							String text = unescape(cp[3]);
							comments.add(new FeatureComment(author, ts, text));
						}
					}
					i++;
				}
				parsed.add(new PlannedFeature(id, title, type, desc, reason, deps, comments, priority, createdAt));
			}
			i++;
		}
		return FeatureDag.of(parsed);
	}

	private static String serializeFeature(FeatureNode f) {
		StringBuilder sb = new StringBuilder();
		sb.append("FORMAT 1\n");
		sb.append("FEATURE ").append(escape(f.id().value())).append("\n");
		sb.append("NAME ").append(escape(f.name())).append("\n");
		sb.append("TYPE ").append(f.type().name()).append("\n");
		if (f.parentFeatureId() != null) {
			sb.append("PARENT ").append(escape(f.parentFeatureId().value())).append("\n");
		}
		sb.append("DESC ").append(escape(f.description())).append("\n");
		for (NodeId base : f.bases()) {
			sb.append("BASE ").append(escape(base.value())).append("\n");
		}
		for (DeltaCommit commit : f.commits()) {
			appendCommit(sb, commit);
		}
		return sb.toString();
	}

	private static void appendCommit(StringBuilder sb, DeltaCommit c) {
		sb.append("COMMIT_BEGIN ")
				.append(escape(c.id().value())).append(" ")
				.append(c.createdAtMs()).append(" ")
				.append(escape(c.author())).append(" ")
				.append(escape(c.message())).append("\n");
		if (c.hasFeatureLink()) {
			sb.append("FEATURE_ID ").append(escape(c.featureId())).append("\n");
		}
		for (LinePatch patch : c.patches()) {
			sb.append("PATCH_BEGIN ").append(escape(patch.file())).append("\n");
			for (Hunk h : patch.hunks()) {
				sb.append("HUNK_BEGIN ")
						.append(h.oldStart()).append(" ")
						.append(h.oldCount()).append(" ")
						.append(h.newStart()).append(" ")
						.append(h.newCount()).append("\n");
				for (String s : h.contextBefore()) {
					sb.append("CB ").append(escape(s)).append("\n");
				}
				for (String s : h.removed()) {
					sb.append("RM ").append(escape(s)).append("\n");
				}
				for (String s : h.added()) {
					sb.append("AD ").append(escape(s)).append("\n");
				}
				for (String s : h.contextAfter()) {
					sb.append("CA ").append(escape(s)).append("\n");
				}
				sb.append("HUNK_END\n");
			}
			sb.append("PATCH_END\n");
		}
		for (KeystrokeEvent k : c.keystrokes()) {
			sb.append("KEY ")
					.append(k.timestampMs()).append(" ")
					.append(k.kind().name()).append(" ")
					.append(k.offset()).append(" ")
					.append(escape(k.file())).append(" ")
					.append(escape(k.text())).append("\n");
		}
		sb.append("COMMIT_END\n");
	}

	private static FeatureNode parseFeature(List<String> lines) {
		NodeId id = null;
		String name = "";
		FeatureType type = FeatureType.FEATURE;
		NodeId parentFeatureId = null;
		String desc = "";
		List<NodeId> bases = new ArrayList<>();
		List<DeltaCommit> commits = new ArrayList<>();

		int i = 0;
		while (i < lines.size()) {
			String line = lines.get(i);
			if (line.startsWith("FEATURE ")) {
				id = NodeId.of(unescape(line.substring(8)));
			} else if (line.startsWith("NAME ")) {
				name = unescape(line.substring(5));
			} else if (line.startsWith("TYPE ")) {
				type = FeatureType.valueOf(line.substring(5).trim());
			} else if (line.startsWith("PARENT ")) {
				parentFeatureId = NodeId.of(unescape(line.substring(7)));
			} else if (line.startsWith("DESC ")) {
				desc = unescape(line.substring(5));
			} else if (line.startsWith("BASE ")) {
				bases.add(NodeId.of(unescape(line.substring(5))));
			} else if (line.startsWith("COMMIT_BEGIN ")) {
				CommitParse parsed = parseCommit(lines, i);
				commits.add(parsed.commit());
				i = parsed.nextIndex();
				continue;
			}
			i++;
		}
		return new FeatureNode(id, name, bases, desc, commits, type, parentFeatureId);
	}

	private static FeatureNode parseLegacyFix(List<String> lines) {
		NodeId id = null;
		NodeId target = null;
		String summary = "";
		DeltaCommit commit = null;

		int i = 0;
		while (i < lines.size()) {
			String line = lines.get(i);
			if (line.startsWith("FIX ")) {
				id = NodeId.of(unescape(line.substring(4)));
			} else if (line.startsWith("TARGET ")) {
				target = NodeId.of(unescape(line.substring(7)));
			} else if (line.startsWith("SUMMARY ")) {
				summary = unescape(line.substring(8));
			} else if (line.startsWith("COMMIT_BEGIN ")) {
				CommitParse parsed = parseCommit(lines, i);
				commit = parsed.commit();
				i = parsed.nextIndex();
				continue;
			}
			i++;
		}
		return new FeatureNode(
				id,
				summary,
				List.of(),
				summary,
				commit == null ? List.of() : List.of(commit),
				FeatureType.BUG_FIX,
				target
		);
	}

	private record CommitParse(DeltaCommit commit, int nextIndex) {}

	private static CommitParse parseCommit(List<String> lines, int start) {
		String[] parts = lines.get(start).split(" ", 5);
		NodeId commitId = NodeId.of(unescape(parts[1]));
		long createdAt = Long.parseLong(parts[2]);
		String author = unescape(parts[3]);
		String message = unescape(parts[4]);
		String featureId = "";

		List<LinePatch> patches = new ArrayList<>();
		List<KeystrokeEvent> keystrokes = new ArrayList<>();

		int i = start + 1;
		while (i < lines.size() && !lines.get(i).equals("COMMIT_END")) {
			String line = lines.get(i);
			if (line.startsWith("FEATURE_ID ")) {
				featureId = unescape(line.substring(11));
			} else if (line.startsWith("PATCH_BEGIN ")) {
				String file = unescape(line.substring(12));
				List<Hunk> hunks = new ArrayList<>();
				i++;
				while (i < lines.size() && !lines.get(i).equals("PATCH_END")) {
					String pl = lines.get(i);
					if (pl.startsWith("HUNK_BEGIN ")) {
						String[] hp = pl.split(" ");
						int oldStart = Integer.parseInt(hp[1]);
						int oldCount = Integer.parseInt(hp[2]);
						int newStart = Integer.parseInt(hp[3]);
						int newCount = Integer.parseInt(hp[4]);
						List<String> cb = new ArrayList<>();
						List<String> rm = new ArrayList<>();
						List<String> ad = new ArrayList<>();
						List<String> ca = new ArrayList<>();
						i++;
						while (i < lines.size() && !lines.get(i).equals("HUNK_END")) {
							String hl = lines.get(i);
							if (hl.startsWith("CB ")) cb.add(unescape(hl.substring(3)));
							else if (hl.startsWith("RM ")) rm.add(unescape(hl.substring(3)));
							else if (hl.startsWith("AD ")) ad.add(unescape(hl.substring(3)));
							else if (hl.startsWith("CA ")) ca.add(unescape(hl.substring(3)));
							i++;
						}
						hunks.add(new Hunk(oldStart, oldCount, newStart, newCount, cb, rm, ad, ca));
					}
					i++;
				}
				patches.add(new LinePatch(file, hunks));
			} else if (line.startsWith("KEY ")) {
				String[] kp = line.split(" ", 6);
				long ts = Long.parseLong(kp[1]);
				KeystrokeEvent.Kind kind = KeystrokeEvent.Kind.valueOf(kp[2]);
				int offset = Integer.parseInt(kp[3]);
				String file = unescape(kp[4]);
				String text = unescape(kp[5]);
				keystrokes.add(new KeystrokeEvent(ts, file, kind, offset, text));
			}
			i++;
		}

		return new CommitParse(
				new DeltaCommit(commitId, author, createdAt, message, patches, keystrokes, featureId),
				i
		);
	}

	/**
	 * Percent-encodes whitespace, control characters, and '%' so every token stays single-word and lossless.
	 */
	private static String escape(String s) {
		if (s.isEmpty()) {
			return "~";
		}
		StringBuilder sb = new StringBuilder(s.length() + 8);
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c == '%' || c == '~' || c <= ' ' || c > 126) {
				sb.append(String.format("%%%04X", (int) c));
			} else {
				sb.append(c);
			}
		}
		return sb.toString();
	}

	private static String unescape(String s) {
		if ("~".equals(s)) {
			return "";
		}
		StringBuilder sb = new StringBuilder(s.length());
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c == '%' && i + 4 < s.length()) {
				int code = Integer.parseInt(s.substring(i + 1, i + 5), 16);
				sb.append((char) code);
				i += 4;
			} else {
				sb.append(c);
			}
		}
		return sb.toString();
	}
}
