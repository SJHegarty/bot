package deltavcs.model;

import java.util.List;
import java.util.Objects;

/**
 * Context-aware line patch for a single file.
 * Carrying surrounding context lines allows bug-fix patches attached to an earlier
 * feature to apply cleanly even when later features shifted lines elsewhere.
 */
public record LinePatch(
		String file,
		List<Hunk> hunks
) {
	public LinePatch {
		Objects.requireNonNull(file, "file cannot be null");
		hunks = List.copyOf(Objects.requireNonNull(hunks, "hunks cannot be null"));
	}

	public boolean isEmpty() {
		return hunks.isEmpty();
	}

	public record Hunk(
			int oldStart,
			int oldCount,
			int newStart,
			int newCount,
			List<String> contextBefore,
			List<String> removed,
			List<String> added,
			List<String> contextAfter
	) {
		public Hunk {
			contextBefore = List.copyOf(Objects.requireNonNull(contextBefore));
			removed = List.copyOf(Objects.requireNonNull(removed));
			added = List.copyOf(Objects.requireNonNull(added));
			contextAfter = List.copyOf(Objects.requireNonNull(contextAfter));
		}

		public String header() {
			return String.format("@@ -%d,%d +%d,%d @@",
					oldStart + 1, oldCount, newStart + 1, newCount);
		}
	}
}
