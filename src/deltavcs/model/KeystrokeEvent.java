package deltavcs.model;

import java.util.Objects;

/**
 * Single timestamped edit operation captured while authoring a commit or fix.
 * Timestamps are relative milliseconds from the start of the editing session.
 */
public record KeystrokeEvent(
		long timestampMs,
		String file,
		Kind kind,
		int offset,
		String text
) {
	public enum Kind {
		INSERT,
		DELETE
	}

	public KeystrokeEvent {
		if (timestampMs < 0) {
			throw new IllegalArgumentException("timestampMs must be >= 0");
		}
		Objects.requireNonNull(file, "file cannot be null");
		Objects.requireNonNull(kind, "kind cannot be null");
		Objects.requireNonNull(text, "text cannot be null");
		if (offset < 0) {
			throw new IllegalArgumentException("offset must be >= 0");
		}
	}

	/**
	 * Applies this keystroke event to the given mutable buffer.
	 */
	public void applyTo(StringBuilder buffer) {
		int clampedOffset = Math.min(offset, buffer.length());
		if (kind == Kind.INSERT) {
			buffer.insert(clampedOffset, text);
		} else {
			int end = Math.min(clampedOffset + text.length(), buffer.length());
			buffer.delete(clampedOffset, end);
		}
	}

	/**
	 * Compact human-readable description for replay UI and CLI.
	 */
	public String describe() {
		String preview = text
				.replace("\n", "\\n")
				.replace("\t", "\\t");
		if (preview.length() > 24) {
			preview = preview.substring(0, 21) + "...";
		}
		return (kind == Kind.INSERT ? "INS" : "DEL")
				+ " @" + offset + " \"" + preview + "\"";
	}
}
