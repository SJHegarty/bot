package project;

import studio.StudioContext;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Strict reader for the named-property resource files under the project's {@code resources/} directory
 * ({@code weapons.cfg}, {@code nobjects.cfg}, {@code sobjects.cfg}, {@code misc.cfg}, {@code graphics/*.cfg}).
 *
 * <p>File syntax (shared by every resource file):
 * <ul>
 *   <li>{@code #} starts a comment (whole line, or trailing after a section header).</li>
 *   <li>{@code [kind index]} or {@code [name]} starts a section.</li>
 *   <li>{@code key = value} assigns a property. Values are integers, {@code true}/{@code false},
 *       double-quoted strings ({@code \"}, {@code \\}, {@code \n}, {@code \t}, {@code \u005CuXXXX} escapes),
 *       or comma/space separated lists of integers.</li>
 *   <li>Any other non-blank line is a raw data row belonging to the current section (used for font glyph pixels).</li>
 * </ul>
 *
 * <p>The parser fails fast: unknown sections, unknown property names, duplicate properties, malformed values and
 * missing required properties all raise {@link IllegalStateException} naming the file and line.
 */
final class LieroResourceLoader {

	private LieroResourceLoader() {
	}

	/** One parsed section. */
	static final class Section {
		final String file;
		final String header;
		final int line;
		final Map<String, String> props = new LinkedHashMap<>();
		final Map<String, Integer> propLines = new LinkedHashMap<>();
		final List<String> rows = new ArrayList<>();

		Section(String file, String header, int line) {
			this.file = file;
			this.header = header;
			this.line = line;
		}

		IllegalStateException error(String message) {
			return new IllegalStateException(file + ":" + line + " [" + header + "]: " + message);
		}

		String require(String key) {
			String v = props.get(key);
			if (v == null) {
				throw error("missing required property '" + key + "'");
			}
			return v;
		}

		int requireInt(String key) {
			String v = require(key);
			try {
				return Integer.parseInt(v.trim());
			} catch (NumberFormatException e) {
				throw error("property '" + key + "' must be an integer, got '" + v + "'");
			}
		}

		boolean requireBool(String key) {
			String v = require(key).trim();
			if ("true".equals(v)) return true;
			if ("false".equals(v)) return false;
			throw error("property '" + key + "' must be true or false, got '" + v + "'");
		}

		String requireString(String key) {
			String v = require(key).trim();
			if (v.length() < 2 || v.charAt(0) != '"' || v.charAt(v.length() - 1) != '"') {
				throw error("property '" + key + "' must be a double-quoted string, got '" + v + "'");
			}
			return unquote(v, this, key);
		}

		/** Checks that the section contains exactly the given property names. */
		void checkKeys(String... allowed) {
			checkKeysAllowRows(allowed);
			if (!rows.isEmpty()) {
				throw error("unexpected data row '" + rows.get(0) + "'");
			}
		}

		/** Like {@link #checkKeys} but allows raw data rows (font glyph pixel rows). */
		void checkKeysAllowRows(String... allowed) {
			List<String> ok = List.of(allowed);
			for (String k : props.keySet()) {
				if (!ok.contains(k)) {
					throw new IllegalStateException(file + ":" + propLines.get(k) + " [" + header + "]: unknown property '" + k + "'");
				}
			}
			for (String k : allowed) {
				if (!props.containsKey(k)) {
					throw error("missing required property '" + k + "'");
				}
			}
		}
	}

	private static String unquote(String v, Section s, String key) {
		StringBuilder sb = new StringBuilder();
		for (int i = 1; i < v.length() - 1; i++) {
			char c = v.charAt(i);
			if (c != '\\') {
				if (c == '"') {
					throw s.error("property '" + key + "' has an unescaped quote inside the string");
				}
				sb.append(c);
				continue;
			}
			if (++i >= v.length() - 1) {
				throw s.error("property '" + key + "' ends with a dangling escape");
			}
			char e = v.charAt(i);
			switch (e) {
				case '"' -> sb.append('"');
				case '\\' -> sb.append('\\');
				case 'n' -> sb.append('\n');
				case 't' -> sb.append('\t');
				case 'u' -> {
					if (i + 4 >= v.length() - 1 + 1) {
						throw s.error("property '" + key + "' has a truncated \\u escape");
					}
					String hex = v.substring(i + 1, i + 5);
					try {
						sb.append((char) Integer.parseInt(hex, 16));
					} catch (NumberFormatException ex) {
						throw s.error("property '" + key + "' has an invalid \\u escape '" + hex + "'");
					}
					i += 4;
				}
				default -> throw s.error("property '" + key + "' has an unknown escape '\\" + e + "'");
			}
		}
		return sb.toString();
	}

	/** Parses a whole resource file into sections, in file order. */
	static List<Section> parse(String file, String text) {
		List<Section> sections = new ArrayList<>();
		Section current = null;
		String[] lines = text.split("\n", -1);
		for (int i = 0; i < lines.length; i++) {
			int lineNo = i + 1;
			String line = lines[i];
			if (line.endsWith("\r")) line = line.substring(0, line.length() - 1);
			String t = line.trim();
			if (t.isEmpty() || t.startsWith("#")) continue;
			if (t.startsWith("[")) {
				int close = t.indexOf(']');
				if (close < 0) {
					throw new IllegalStateException(file + ":" + lineNo + ": unterminated section header '" + t + "'");
				}
				String rest = t.substring(close + 1).trim();
				if (!rest.isEmpty() && !rest.startsWith("#")) {
					throw new IllegalStateException(file + ":" + lineNo + ": unexpected text after section header: '" + rest + "'");
				}
				String header = t.substring(1, close).trim().replaceAll("\\s+", " ");
				if (header.isEmpty()) {
					throw new IllegalStateException(file + ":" + lineNo + ": empty section header");
				}
				for (Section s : sections) {
					if (s.header.equals(header)) {
						throw new IllegalStateException(file + ":" + lineNo + ": duplicate section [" + header + "]");
					}
				}
				current = new Section(file, header, lineNo);
				sections.add(current);
				continue;
			}
			if (current == null) {
				throw new IllegalStateException(file + ":" + lineNo + ": content before the first section header: '" + t + "'");
			}
			int eq = topLevelEquals(t);
			if (eq < 0) {
				current.rows.add(t);
				continue;
			}
			String key = t.substring(0, eq).trim();
			String value = t.substring(eq + 1).trim();
			if (key.isEmpty()) {
				throw new IllegalStateException(file + ":" + lineNo + ": empty property name");
			}
			if (current.props.containsKey(key)) {
				throw new IllegalStateException(file + ":" + lineNo + " [" + current.header + "]: duplicate property '" + key + "'");
			}
			current.props.put(key, value);
			current.propLines.put(key, lineNo);
		}
		return sections;
	}

	/** Index of the '=' separating key and value, ignoring '=' inside quoted strings; -1 if none. */
	private static int topLevelEquals(String t) {
		boolean inQuote = false;
		for (int i = 0; i < t.length(); i++) {
			char c = t.charAt(i);
			if (c == '"') inQuote = !inQuote;
			else if (c == '\\' && inQuote) i++;
			else if (c == '=' && !inQuote) return i;
		}
		return -1;
	}

	/** Parses a list of integers separated by commas and/or whitespace. */
	static int[] parseIntList(Section s, String key) {
		String v = s.require(key).trim();
		if (v.isEmpty()) return new int[0];
		String[] parts = v.split("[,\\s]+");
		int[] out = new int[parts.length];
		for (int i = 0; i < parts.length; i++) {
			try {
				out[i] = Integer.parseInt(parts[i]);
			} catch (NumberFormatException e) {
				throw s.error("property '" + key + "' must be a list of integers, got '" + parts[i] + "'");
			}
		}
		return out;
	}

	// ---- locating the resources directory -------------------------------------------------------

	static final String[] REQUIRED_FILES = {
		"weapons.cfg", "nobjects.cfg", "sobjects.cfg", "misc.cfg",
		"graphics/palette.cfg", "graphics/tables.cfg", "graphics/font.cfg"
	};

	private static volatile Path explicitDir;

	/** Pins the resources directory explicitly (e.g. for tools or tests). Pass {@code null} to clear. */
	static void useResourcesDir(Path dir) {
		explicitDir = dir;
	}

	private static boolean isResourcesDir(Path dir) {
		if (dir == null || !Files.isDirectory(dir)) return false;
		for (String f : REQUIRED_FILES) {
			if (!Files.isRegularFile(dir.resolve(f))) return false;
		}
		return true;
	}

	/**
	 * Finds the project's {@code resources/} directory:
	 * explicit override, system property {@code liero.resources}, the compiled DeltaVCS snapshot's resources
	 * (when run from a Studio in-memory compile whose snapshot carries {@code resources/...} entries), directories registered by
	 * {@link StudioContext} (the live Studio project and replay runs), the classpath
	 * (when {@code resources/} is on it), then {@code resources/} or {@code projects/<name>/resources/}
	 * relative to the working directory and its parents.
	 */
	static Path findResourcesDir() {
		List<String> tried = new ArrayList<>();
		Path explicit = explicitDir;
		if (explicit != null) {
			if (isResourcesDir(explicit)) return explicit;
			tried.add(explicit.toString());
		}
		String prop = System.getProperty("liero.resources");
		if (prop != null && !prop.isBlank()) {
			Path p = Path.of(prop);
			if (isResourcesDir(p)) return p;
			tried.add(p.toString());
		}
		// A DeltaVCS snapshot compiled in Studio that carries resources/... entries is served by its class
		// loader and is authoritative, so it is checked before any on-disk <projectDir>/resources/ directory.
		if (snapshotResourcesAvailable()) return SNAPSHOT_DIR;
		for (Path root : StudioContext.projectResourceRoots()) {
			if (isResourcesDir(root)) return root;
			tried.add(root.toString());
		}
		Path fromClasspath = classpathResourcesDir();
		if (fromClasspath != null) return fromClasspath;
		tried.add("<classpath>/weapons.cfg");

		Path cwd = Path.of(System.getProperty("user.dir", ".")).toAbsolutePath().normalize();
		for (Path base = cwd; base != null; base = base.getParent()) {
			Path direct = base.resolve("resources");
			if (isResourcesDir(direct)) return direct;
			tried.add(direct.toString());
			Path projects = base.resolve("projects");
			if (Files.isDirectory(projects)) {
				List<Path> subs = new ArrayList<>();
				try (DirectoryStream<Path> ds = Files.newDirectoryStream(projects)) {
					for (Path p : ds) subs.add(p);
				} catch (IOException ignored) {
					// Unreadable directory: skip it.
				}
				subs.sort(null);
				for (Path p : subs) {
					Path r = p.resolve("resources");
					if (isResourcesDir(r)) return r;
					tried.add(r.toString());
				}
			}
		}
		throw new IllegalStateException("Liero 1\u2153 resources directory not found; tried " + tried);
	}

	private static Path classpathResourcesDir() {
		ClassLoader cl = LieroResourceLoader.class.getClassLoader();
		java.net.URL url = cl == null ? ClassLoader.getSystemResource("weapons.cfg") : cl.getResource("weapons.cfg");
		if (url == null || !"file".equals(url.getProtocol())) return null;
		try {
			Path dir = Path.of(url.toURI()).getParent();
			return isResourcesDir(dir) ? dir : null;
		} catch (Exception e) {
			return null;
		}
	}

	/** Sentinel directory meaning "read from the compiled DeltaVCS snapshot's class loader". */
	static final Path SNAPSHOT_DIR = Path.of("deltavcs-snapshot-resources");

	/** Marker resource exposed by Studio's in-memory class loader when the snapshot carries resources. */
	static final String SNAPSHOT_MARKER = "resources/.deltavcs-snapshot";

	static boolean snapshotResourcesAvailable() {
		ClassLoader cl = LieroResourceLoader.class.getClassLoader();
		try {
			return cl != null && cl.getResource(SNAPSHOT_MARKER) != null;
		} catch (RuntimeException e) {
			return false;
		}
	}

	/** Reads {@code relative} (or {@code resources/<relative>}) from the class loader; {@code null} if absent. */
	static String readFromClassLoader(String relative) {
		ClassLoader cl = LieroResourceLoader.class.getClassLoader();
		if (cl == null) return null;
		for (String name : new String[] {relative, "resources/" + relative}) {
			try (InputStream in = cl.getResourceAsStream(name)) {
				if (in != null) return new String(in.readAllBytes(), StandardCharsets.UTF_8);
			} catch (IOException ignored) {
				// Try the next name.
			}
		}
		return null;
	}

	static String read(Path dir, String relative) {
		if (SNAPSHOT_DIR.equals(dir)) {
			String text = readFromClassLoader(relative);
			if (text == null) {
				throw new IllegalStateException("Liero resource " + relative
						+ " is missing from the DeltaVCS snapshot being run");
			}
			return text;
		}
		Path p = dir.resolve(relative);
		try {
			return Files.readString(p, StandardCharsets.UTF_8);
		} catch (IOException e) {
			// Fall back to the classpath (resources/<relative> copied next to classes).
			ClassLoader cl = LieroResourceLoader.class.getClassLoader();
			try (InputStream in = cl == null ? null : cl.getResourceAsStream(relative)) {
				if (in != null) return new String(in.readAllBytes(), StandardCharsets.UTF_8);
			} catch (IOException ignored) {
				// Reported below.
			}
			throw new IllegalStateException("Cannot read Liero resource " + p + ": " + e.getMessage(), e);
		}
	}
}
