package studio;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * Generic runtime context passed to any live-compiled {@link StudioApp}.
 * Provides project-owned asset paths, dynamic UI widget state, keyboard state, and logging.
 */
public final class StudioContext {

	private final Path projectDir;
	private final Path assetsDir;
	private final long seed;
	private final Map<String, String> readouts = new ConcurrentHashMap<>();
	private final Map<String, Double> sliders = new ConcurrentHashMap<>();
	private final Map<String, Boolean> toggles = new ConcurrentHashMap<>();
	private final Set<Integer> keysDown = ConcurrentHashMap.newKeySet();
	private final List<String> logs = Collections.synchronizedList(new ArrayList<>());
	private BiConsumer<String, Object> uiSyncListener;

	public StudioContext(Path projectDir, long seed) {
		this.projectDir = projectDir;
		this.assetsDir = projectDir.resolve("assets");
		this.seed = seed;
		if (projectDir != null) {
			registerProjectResources(projectDir);
		}
	}

	// ---- generic project resources -------------------------------------------------------------
	// Any project may ship a <projectDir>/resources/ directory. Every StudioContext registers its
	// project's resources directory (most recently used first), and the in-memory compiler's class
	// loader serves files from those directories as classpath resources, so live Studio runs and
	// DeltaVCS replay runs can load project resources with ClassLoader.getResourceAsStream(name).

	private static final List<Path> RESOURCE_ROOTS = Collections.synchronizedList(new ArrayList<>());

	/** Registers {@code <projectDir>/resources} if it exists, moving it to the front of the search order. */
	public static void registerProjectResources(Path projectDir) {
		Path root = projectDir.toAbsolutePath().normalize().resolve("resources");
		if (!java.nio.file.Files.isDirectory(root)) {
			return;
		}
		synchronized (RESOURCE_ROOTS) {
			RESOURCE_ROOTS.remove(root);
			RESOURCE_ROOTS.add(0, root);
		}
	}

	/** Registered project {@code resources/} directories, most recently used first. */
	public static List<Path> projectResourceRoots() {
		synchronized (RESOURCE_ROOTS) {
			return List.copyOf(RESOURCE_ROOTS);
		}
	}

	/** This project's {@code resources/} directory (which may or may not exist). */
	public Path resourcesDir() {
		return projectDir.resolve("resources");
	}

	/** Resolves a file inside this project's {@code resources/} directory. */
	public Path resourcePath(String relative) {
		return resourcesDir().resolve(relative);
	}

	/**
	 * Opens a project resource by its path relative to {@code resources/}: first from this project's
	 * own resources directory, then from any other registered project resources directory.
	 * Returns {@code null} when no such resource exists.
	 */
	public InputStream openResource(String relative) throws IOException {
		Path own = resourcePath(relative);
		if (Files.isRegularFile(own)) {
			return Files.newInputStream(own);
		}
		for (Path root : projectResourceRoots()) {
			Path p = root.resolve(relative).normalize();
			if (p.startsWith(root) && Files.isRegularFile(p)) {
				return Files.newInputStream(p);
			}
		}
		return null;
	}

	public Path projectDir() {
		return projectDir;
	}

	public Path assetsDir() {
		return assetsDir;
	}

	public Path assetPath(String relative) {
		return assetsDir.resolve(relative);
	}

	public long seed() {
		return seed;
	}

	public void setUiSyncListener(BiConsumer<String, Object> listener) {
		this.uiSyncListener = listener;
	}

	public void setReadout(String id, String text) {
		if (id == null) return;
		String val = text == null ? "" : text;
		readouts.put(id, val);
		if (uiSyncListener != null) uiSyncListener.accept("readout:" + id, val);
	}

	public String readout(String id, String defaultText) {
		return readouts.getOrDefault(id, defaultText);
	}

	public Map<String, String> readoutsSnapshot() {
		return new LinkedHashMap<>(readouts);
	}

	public void setSlider(String id, double value) {
		if (id == null) return;
		sliders.put(id, value);
		if (uiSyncListener != null) uiSyncListener.accept("slider:" + id, value);
	}

	public double slider(String id, double defaultValue) {
		return sliders.getOrDefault(id, defaultValue);
	}

	public Map<String, Double> slidersSnapshot() {
		return new LinkedHashMap<>(sliders);
	}

	public void setToggle(String id, boolean on) {
		if (id == null) return;
		toggles.put(id, on);
		if (uiSyncListener != null) uiSyncListener.accept("toggle:" + id, on);
	}

	public boolean toggle(String id, boolean defaultValue) {
		return toggles.getOrDefault(id, defaultValue);
	}

	public Map<String, Boolean> togglesSnapshot() {
		return new LinkedHashMap<>(toggles);
	}

	public void setKeyDown(int keyCode, boolean down) {
		if (down) {
			keysDown.add(keyCode);
		} else {
			keysDown.remove(keyCode);
		}
	}

	public boolean isKeyDown(int keyCode) {
		return keysDown.contains(keyCode);
	}

	public void log(String message) {
		if (logs.size() > 200) {
			logs.remove(0);
		}
		logs.add(message);
	}

	public List<String> logs() {
		synchronized (logs) {
			return List.copyOf(logs);
		}
	}
}
