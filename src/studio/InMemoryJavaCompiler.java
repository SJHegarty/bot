package studio;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.FileObject;
import javax.tools.ForwardingJavaFileManager;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileManager;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Zero-dependency in-memory Java compiler and hot-reloader powered by {@link javax.tools.JavaCompiler}.
 */
public final class InMemoryJavaCompiler {

	private static final Pattern PACKAGE_PATTERN =
			Pattern.compile("(?m)^\\s*package\\s+([a-zA-Z0-9_.]+)\\s*;");

	public record DiagnosticEntry(
			String file,
			long line,
			long column,
			String kind,
			String message
	) {
		public String format() {
			if (line > 0) {
				return file + ":" + line + ":" + column + " [" + kind + "] " + message;
			}
			return file + " [" + kind + "] " + message;
		}
	}

	public record CompileResult(
			boolean success,
			List<DiagnosticEntry> diagnostics,
			ClassLoader classLoader,
			List<String> classNames,
			long elapsedMs
	) {
		public String firstErrorSummary() {
			for (DiagnosticEntry d : diagnostics) {
				if ("ERROR".equals(d.kind())) {
					return d.format();
				}
			}
			return success ? "OK (" + elapsedMs + " ms)" : "Compilation failed";
		}

		public StudioApp instantiateApp(String preferredEntryClass) throws Exception {
			if (!success || classLoader == null) {
				throw new IllegalStateException("Cannot instantiate app from failed compilation: " + firstErrorSummary());
			}
			Class<? extends StudioApp> chosen = null;
			for (String name : classNames) {
				if (name.contains("$")) {
					continue;
				}
				Class<?> cls = classLoader.loadClass(name);
				if (StudioApp.class.isAssignableFrom(cls) && !cls.isInterface()) {
					Class<? extends StudioApp> sub = cls.asSubclass(StudioApp.class);
					if (preferredEntryClass != null && !preferredEntryClass.isBlank()
							&& (name.equals(preferredEntryClass) || name.endsWith("." + preferredEntryClass))) {
						chosen = sub;
						break;
					}
					if (chosen == null) {
						chosen = sub;
					}
				}
			}
			if (chosen == null) {
				throw new IllegalStateException("No public class implementing studio.StudioApp found in " + classNames);
			}
			return chosen.getDeclaredConstructor().newInstance();
		}
	}

	private InMemoryJavaCompiler() {}

	public static CompileResult compile(Map<String, String> sourceFiles) {
		long t0 = System.nanoTime();
		JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
		if (compiler == null) {
			return new CompileResult(
					false,
					List.of(new DiagnosticEntry("<compiler>", 0, 0, "ERROR",
							"System JavaCompiler unavailable (run with a JDK 21+ runtime)")),
					null,
					List.of(),
					0L
			);
		}

		List<JavaFileObject> units = new ArrayList<>();
		for (Map.Entry<String, String> entry : sourceFiles.entrySet()) {
			String fileName = entry.getKey();
			if (!fileName.endsWith(".java")) {
				continue;
			}
			String code = entry.getValue();
			String pkg = extractPackage(code);
			String baseName = fileName.contains("/")
					? fileName.substring(fileName.lastIndexOf('/') + 1)
					: fileName;
			String uriPath = pkg.isEmpty()
					? "/" + baseName
					: "/" + pkg.replace('.', '/') + "/" + baseName;
			units.add(new MemoryJavaSource(uriPath, code));
		}

		DiagnosticCollector<JavaFileObject> diagCollector = new DiagnosticCollector<>();
		Map<String, byte[]> compiledBytes = new LinkedHashMap<>();

		try (StandardJavaFileManager stdFm = compiler.getStandardFileManager(diagCollector, Locale.ROOT, StandardCharsets.UTF_8);
				MemoryFileManager memFm = new MemoryFileManager(stdFm, compiledBytes)) {

			String cp = System.getProperty("java.class.path", ".");
			List<String> options = List.of("-classpath", cp, "-proc:none");
			JavaCompiler.CompilationTask task = compiler.getTask(
					null, memFm, diagCollector, options, null, units
			);
			boolean ok = Boolean.TRUE.equals(task.call());

			List<DiagnosticEntry> entries = new ArrayList<>();
			for (Diagnostic<? extends JavaFileObject> d : diagCollector.getDiagnostics()) {
				String srcName = "<source>";
				if (d.getSource() != null) {
					String n = d.getSource().getName();
					srcName = n.contains("/") ? n.substring(n.lastIndexOf('/') + 1) : n;
				}
				entries.add(new DiagnosticEntry(
						srcName,
						d.getLineNumber(),
						d.getColumnNumber(),
						d.getKind().name(),
						d.getMessage(Locale.ROOT)
				));
			}

			long elapsedMs = Math.max(1L, (System.nanoTime() - t0) / 1_000_000L);
			if (!ok) {
				return new CompileResult(false, List.copyOf(entries), null, List.of(), elapsedMs);
			}

			MemoryClassLoader loader = new MemoryClassLoader(
					InMemoryJavaCompiler.class.getClassLoader(),
					compiledBytes
			);
			return new CompileResult(
					true,
					List.copyOf(entries),
					loader,
					List.copyOf(compiledBytes.keySet()),
					elapsedMs
			);
		} catch (IOException ex) {
			long elapsedMs = Math.max(1L, (System.nanoTime() - t0) / 1_000_000L);
			return new CompileResult(
					false,
					List.of(new DiagnosticEntry("<io>", 0, 0, "ERROR", ex.getMessage())),
					null,
					List.of(),
					elapsedMs
			);
		}
	}

	private static String extractPackage(String source) {
		Matcher m = PACKAGE_PATTERN.matcher(source);
		return m.find() ? m.group(1) : "";
	}

	private static final class MemoryJavaSource extends SimpleJavaFileObject {
		private final String code;

		MemoryJavaSource(String uriPath, String code) {
			super(URI.create("string://" + uriPath), Kind.SOURCE);
			this.code = code;
		}

		@Override
		public CharSequence getCharContent(boolean ignoreEncodingErrors) {
			return code;
		}
	}

	private static final class MemoryClassFile extends SimpleJavaFileObject {
		private final String className;
		private final Map<String, byte[]> store;

		MemoryClassFile(String className, Map<String, byte[]> store) {
			super(URI.create("mem:///" + className.replace('.', '/') + Kind.CLASS.extension), Kind.CLASS);
			this.className = className;
			this.store = store;
		}

		@Override
		public OutputStream openOutputStream() {
			return new ByteArrayOutputStream() {
				@Override
				public void close() throws IOException {
					super.close();
					store.put(className, toByteArray());
				}
			};
		}
	}

	private static final class MemoryFileManager extends ForwardingJavaFileManager<JavaFileManager> {
		private final Map<String, byte[]> store;

		MemoryFileManager(JavaFileManager delegate, Map<String, byte[]> store) {
			super(delegate);
			this.store = store;
		}

		@Override
		public JavaFileObject getJavaFileForOutput(
				Location location,
				String className,
				JavaFileObject.Kind kind,
				FileObject sibling
		) throws IOException {
			if (kind == JavaFileObject.Kind.CLASS) {
				return new MemoryClassFile(className, store);
			}
			return super.getJavaFileForOutput(location, className, kind, sibling);
		}
	}

	private static final class MemoryClassLoader extends ClassLoader {
		private final Map<String, byte[]> classes;

		MemoryClassLoader(ClassLoader parent, Map<String, byte[]> classes) {
			super(parent);
			this.classes = Collections.unmodifiableMap(new LinkedHashMap<>(classes));
		}

		@Override
		public URL getResource(String name) {
			URL found = findProjectResource(name);
			return found != null ? found : super.getResource(name);
		}

		@Override
		public InputStream getResourceAsStream(String name) {
			URL found = findProjectResource(name);
			if (found != null) {
				try {
					return found.openStream();
				} catch (IOException e) {
					return null;
				}
			}
			return super.getResourceAsStream(name);
		}

		@Override
		public java.util.Enumeration<URL> getResources(String name) throws IOException {
			List<URL> all = new ArrayList<>();
			URL found = findProjectResource(name);
			if (found != null) all.add(found);
			java.util.Enumeration<URL> parent = super.getResources(name);
			while (parent.hasMoreElements()) all.add(parent.nextElement());
			return Collections.enumeration(all);
		}

		/** Looks up {@code name} in the registered project resources/ directories (generic, any project). */
		private static URL findProjectResource(String name) {
			if (name == null) return null;
			String rel = name.startsWith("/") ? name.substring(1) : name;
			if (rel.isEmpty()) return null;
			for (Path root : StudioContext.projectResourceRoots()) {
				Path p = root.resolve(rel).normalize();
				if (p.startsWith(root) && java.nio.file.Files.isRegularFile(p)) {
					try {
						return p.toUri().toURL();
					} catch (java.net.MalformedURLException e) {
						return null;
					}
				}
			}
			return null;
		}

		@Override
		protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
			if (!name.equals("studio.StudioApp") && !name.equals("studio.StudioContext") && classes.containsKey(name)) {
				Class<?> loaded = findLoadedClass(name);
				if (loaded == null) {
					byte[] bytes = classes.get(name);
					loaded = defineClass(name, bytes, 0, bytes.length);
				}
				if (resolve) resolveClass(loaded);
				return loaded;
			}
			return super.loadClass(name, resolve);
		}
	}
}
