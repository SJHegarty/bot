package studio;

import javax.swing.JComponent;
import java.awt.Graphics2D;

/**
 * Generic contract between CompactUi Studio and any live-compiled on-disk Java project.
 */
public interface StudioApp {

	void init(StudioContext ctx);

	void step(double dt);

	void render(Graphics2D g, int width, int height);

	default void onControl(String id, Object value) {
	}

	default void onKey(int keyCode, boolean pressed) {
	}

	default void onPointer(int x, int y, boolean pressed) {
	}

	default String statusLine() {
		return "RUNNING";
	}

	/**
	 * Optional numeric inspection hook for HUD readouts and generic automated tests.
	 */
	default double metric(String key) {
		return Double.NaN;
	}

	/**
	 * Optional project-defined invariant check used by generic Classic vs Fix-Aware Bisect.
	 * Return {@code null} when healthy, or {@code "CATEGORY: reason"} on failure.
	 */
	default String selfCheck() {
		return null;
	}

	/**
	 * Optional live Swing component view mounted directly in the Studio runtime viewport.
	 * Return {@code null} to render via {@link #render(Graphics2D, int, int)}.
	 */
	default JComponent createView() {
		return null;
	}

	default void dispose() {
	}

	/**
	 * Optional: whether the app is currently playing (for example audio output).
	 * The Studio pauses the app while the code-history screen is open and only sends "play" afterwards
	 * when this reported {@code true} beforehand, so an app the user had paused stays paused.
	 */
	default boolean playbackActive() {
		return true;
	}
}
