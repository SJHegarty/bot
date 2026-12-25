package deltavcs.dag;

import deltavcs.model.LinePatch;
import deltavcs.model.LinePatch.Hunk;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Line-based LCS diff and context-aware patch application engine.
 */
public final class PatchEngine {

	private static final int CONTEXT_LINES = 2;

	private PatchEngine() {}

	public record PatchResult(String text, List<String> conflicts) {
		public boolean hasConflicts() {
			return !conflicts.isEmpty();
		}
	}

	public record TreePatchResult(Map<String, String> files, List<String> conflicts) {}

	public static List<String> splitLines(String text) {
		if (text == null || text.isEmpty()) {
			return List.of();
		}
		return List.of(text.split("\n", -1));
	}

	public static String joinLines(List<String> lines) {
		if (lines.isEmpty()) {
			return "";
		}
		return String.join("\n", lines);
	}

	/**
	 * Computes a minimal context-aware LinePatch transforming oldText into newText.
	 */
	public static LinePatch diff(String file, String oldText, String newText) {
		List<String> a = splitLines(oldText);
		List<String> b = splitLines(newText);
		if (a.equals(b)) {
			return new LinePatch(file, List.of());
		}

		int n = a.size();
		int m = b.size();
		int[][] lcs = new int[n + 1][m + 1];
		for (int i = n - 1; i >= 0; i--) {
			for (int j = m - 1; j >= 0; j--) {
				if (a.get(i).equals(b.get(j))) {
					lcs[i][j] = lcs[i + 1][j + 1] + 1;
				} else {
					lcs[i][j] = Math.max(lcs[i + 1][j], lcs[i][j + 1]);
				}
			}
		}

		record EditOp(char kind, int oldIdx, int newIdx, String line) {}
		List<EditOp> ops = new ArrayList<>();
		int i = 0;
		int j = 0;
		while (i < n && j < m) {
			if (a.get(i).equals(b.get(j))) {
				ops.add(new EditOp('=', i, j, a.get(i)));
				i++;
				j++;
			} else if (lcs[i + 1][j] >= lcs[i][j + 1]) {
				ops.add(new EditOp('-', i, j, a.get(i)));
				i++;
			} else {
				ops.add(new EditOp('+', i, j, b.get(j)));
				j++;
			}
		}
		while (i < n) {
			ops.add(new EditOp('-', i, j, a.get(i)));
			i++;
		}
		while (j < m) {
			ops.add(new EditOp('+', i, j, b.get(j)));
			j++;
		}

		// Group contiguous change regions into hunks with surrounding context.
		List<Hunk> hunks = new ArrayList<>();
		int idx = 0;
		while (idx < ops.size()) {
			if (ops.get(idx).kind() == '=') {
				idx++;
				continue;
			}
			int changeStart = idx;
			int changeEnd = idx;
			while (changeEnd < ops.size()) {
				if (ops.get(changeEnd).kind() != '=') {
					changeEnd++;
				} else {
					// Merge nearby changes separated by <= 1 unchanged line.
					int nextChange = changeEnd;
					while (nextChange < ops.size() && ops.get(nextChange).kind() == '=') {
						nextChange++;
					}
					if (nextChange < ops.size() && (nextChange - changeEnd) <= 1) {
						changeEnd = nextChange;
					} else {
						break;
					}
				}
			}

			int ctxBeforeStart = Math.max(0, changeStart - CONTEXT_LINES);
			List<String> ctxBefore = new ArrayList<>();
			for (int k = ctxBeforeStart; k < changeStart; k++) {
				if (ops.get(k).kind() == '=') {
					ctxBefore.add(ops.get(k).line());
				}
			}

			List<String> removed = new ArrayList<>();
			List<String> added = new ArrayList<>();
			int oldStart = ops.get(changeStart).oldIdx();
			int newStart = ops.get(changeStart).newIdx();
			for (int k = changeStart; k < changeEnd; k++) {
				EditOp op = ops.get(k);
				if (op.kind() == '=') {
					removed.add(op.line());
					added.add(op.line());
				} else if (op.kind() == '-') {
					removed.add(op.line());
				} else {
					added.add(op.line());
				}
			}

			int ctxAfterEnd = Math.min(ops.size(), changeEnd + CONTEXT_LINES);
			List<String> ctxAfter = new ArrayList<>();
			for (int k = changeEnd; k < ctxAfterEnd; k++) {
				if (ops.get(k).kind() == '=') {
					ctxAfter.add(ops.get(k).line());
				} else {
					break;
				}
			}

			hunks.add(new Hunk(
					oldStart,
					removed.size(),
					newStart,
					added.size(),
					ctxBefore,
					removed,
					added,
					ctxAfter
			));
			idx = changeEnd;
		}

		return new LinePatch(file, hunks);
	}

	/**
	 * Applies a LinePatch to originalText using exact position first, then context-aware search.
	 */
	public static PatchResult apply(String originalText, LinePatch patch) {
		List<String> lines = new ArrayList<>(splitLines(originalText));
		List<String> conflicts = new ArrayList<>();
		int cumulativeShift = 0;

		for (Hunk hunk : patch.hunks()) {
			int expectedPos = Math.max(0, Math.min(lines.size(), hunk.oldStart() + cumulativeShift));
			int matchPos = findMatchPosition(lines, hunk, expectedPos);
			if (matchPos < 0) {
				conflicts.add("Conflict in " + patch.file() + " at " + hunk.header());
				continue;
			}
			for (int r = 0; r < hunk.removed().size(); r++) {
				lines.remove(matchPos);
			}
			lines.addAll(matchPos, hunk.added());
			cumulativeShift += (hunk.added().size() - hunk.removed().size());
		}

		return new PatchResult(joinLines(lines), conflicts);
	}

	private static int findMatchPosition(List<String> lines, Hunk hunk, int expectedPos) {
		// 1. Try exact match with full context at expectedPos.
		if (matchesAt(lines, hunk, expectedPos, true, true)) {
			return expectedPos;
		}
		// 2. Search outward with full context.
		int maxDist = lines.size();
		for (int dist = 1; dist <= maxDist; dist++) {
			int before = expectedPos - dist;
			if (before >= 0 && matchesAt(lines, hunk, before, true, true)) {
				return before;
			}
			int after = expectedPos + dist;
			if (after <= lines.size() && matchesAt(lines, hunk, after, true, true)) {
				return after;
			}
		}
		// 3. Fallback: match removed lines + before-context only (or after-context only).
		if (!hunk.removed().isEmpty()) {
			for (int dist = 0; dist <= maxDist; dist++) {
				int before = expectedPos - dist;
				if (before >= 0 && matchesAt(lines, hunk, before, false, false)) {
					return before;
				}
				int after = expectedPos + dist;
				if (dist > 0 && after <= lines.size() && matchesAt(lines, hunk, after, false, false)) {
					return after;
				}
			}
		}
		// 4. Pure insertion into an empty file.
		if (lines.isEmpty() && hunk.removed().isEmpty()) {
			return 0;
		}
		return -1;
	}

	private static boolean matchesAt(
			List<String> lines,
			Hunk hunk,
			int pos,
			boolean checkBefore,
			boolean checkAfter
	) {
		if (pos < 0 || pos + hunk.removed().size() > lines.size()) {
			return false;
		}
		for (int i = 0; i < hunk.removed().size(); i++) {
			if (!lines.get(pos + i).equals(hunk.removed().get(i))) {
				return false;
			}
		}
		if (checkBefore) {
			int cbSize = hunk.contextBefore().size();
			if (pos - cbSize < 0) {
				return false;
			}
			for (int i = 0; i < cbSize; i++) {
				if (!lines.get(pos - cbSize + i).equals(hunk.contextBefore().get(i))) {
					return false;
				}
			}
		}
		if (checkAfter) {
			int afterStart = pos + hunk.removed().size();
			int caSize = hunk.contextAfter().size();
			if (afterStart + caSize > lines.size()) {
				return false;
			}
			for (int i = 0; i < caSize; i++) {
				if (!lines.get(afterStart + i).equals(hunk.contextAfter().get(i))) {
					return false;
				}
			}
		}
		return true;
	}

	public static List<LinePatch> diffTrees(Map<String, String> baseFiles, Map<String, String> targetFiles) {
		Set<String> allFiles = new TreeSet<>();
		allFiles.addAll(baseFiles.keySet());
		allFiles.addAll(targetFiles.keySet());
		List<LinePatch> patches = new ArrayList<>();
		for (String file : allFiles) {
			String before = baseFiles.getOrDefault(file, "");
			String after = targetFiles.getOrDefault(file, "");
			LinePatch patch = diff(file, before, after);
			if (!patch.isEmpty()) {
				patches.add(patch);
			}
		}
		return patches;
	}

	public static TreePatchResult applyPatches(Map<String, String> baseFiles, List<LinePatch> patches) {
		Map<String, String> working = new LinkedHashMap<>(baseFiles);
		List<String> conflicts = new ArrayList<>();
		for (LinePatch patch : patches) {
			String current = working.getOrDefault(patch.file(), "");
			PatchResult res = apply(current, patch);
			if (res.text().isEmpty()) {
				working.remove(patch.file());
			} else {
				working.put(patch.file(), res.text());
			}
			conflicts.addAll(res.conflicts());
		}
		return new TreePatchResult(working, conflicts);
	}

	/**
	 * Describes an overlapping line range modified by two independent patch sets in the same file.
	 */
	public record PatchOverlap(
			String file,
			String leftLabel,
			String rightLabel,
			int leftStartLine,
			int leftEndLine,
			int rightStartLine,
			int rightEndLine,
			String detail
	) {}

	/**
	 * Detects overlapping line-range modifications between two patch lists (e.g. two independent features).
	 */
	public static List<PatchOverlap> detectOverlaps(
			String leftLabel,
			List<LinePatch> leftPatches,
			String rightLabel,
			List<LinePatch> rightPatches
	) {
		Map<String, List<Hunk>> leftByFile = new LinkedHashMap<>();
		for (LinePatch p : leftPatches) {
			leftByFile.computeIfAbsent(p.file(), k -> new ArrayList<>()).addAll(p.hunks());
		}
		List<PatchOverlap> overlaps = new ArrayList<>();
		for (LinePatch rp : rightPatches) {
			List<Hunk> leftHunks = leftByFile.get(rp.file());
			if (leftHunks == null || leftHunks.isEmpty()) {
				continue;
			}
			for (Hunk lh : leftHunks) {
				for (Hunk rh : rp.hunks()) {
					if (hunksOverlap(lh, rh)) {
						int lStart = lh.oldStart() + 1;
						int lEnd = lh.oldStart() + Math.max(1, lh.oldCount());
						int rStart = rh.oldStart() + 1;
						int rEnd = rh.oldStart() + Math.max(1, rh.oldCount());
						String detail = "Overlap in " + rp.file() + ": " + leftLabel
								+ " (lines " + lStart + "-" + lEnd + ") vs " + rightLabel
								+ " (lines " + rStart + "-" + rEnd + ")";
						overlaps.add(new PatchOverlap(
								rp.file(), leftLabel, rightLabel, lStart, lEnd, rStart, rEnd, detail));
					}
				}
			}
		}
		return List.copyOf(overlaps);
	}

	public static boolean hasOverlappingDeltas(List<LinePatch> a, List<LinePatch> b) {
		return !detectOverlaps("A", a, "B", b).isEmpty();
	}

	private static boolean hunksOverlap(Hunk a, Hunk b) {
		int aStart = a.oldStart();
		int aCount = a.oldCount();
		int bStart = b.oldStart();
		int bCount = b.oldCount();
		if (aCount == 0 && bCount == 0) {
			return aStart == bStart;
		}
		if (aCount == 0) {
			return aStart >= bStart && aStart <= bStart + bCount;
		}
		if (bCount == 0) {
			return bStart >= aStart && bStart <= aStart + aCount;
		}
		return aStart < bStart + bCount && bStart < aStart + aCount;
	}
}
