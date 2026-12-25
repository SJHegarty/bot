package deltavcs.model;

import java.util.Objects;

/**
 * Strongly typed identifier for features, commits, and bug fixes in the DAG.
 */
public record NodeId(String value) implements Comparable<NodeId> {

	public NodeId {
		Objects.requireNonNull(value, "NodeId value cannot be null");
		String trimmed = value.trim();
		if (trimmed.isEmpty()) {
			throw new IllegalArgumentException("NodeId cannot be blank");
		}
		for (int i = 0; i < trimmed.length(); i++) {
			char c = trimmed.charAt(i);
			boolean ok = Character.isLetterOrDigit(c) || c == '-' || c == '_' || c == '.' || c == '/';
			if (!ok) {
				throw new IllegalArgumentException("Invalid character '" + c + "' in NodeId: " + trimmed);
			}
		}
		value = trimmed;
	}

	public static NodeId of(String raw) {
		return new NodeId(raw);
	}

	public String shortId() {
		return value.length() <= 14 ? value : value.substring(0, 14);
	}

	public String safeFileName() {
		return value.replace('/', '_');
	}

	@Override
	public int compareTo(NodeId other) {
		return this.value.compareTo(other.value);
	}

	@Override
	public String toString() {
		return value;
	}
}
