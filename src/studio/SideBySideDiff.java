package studio;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Generic, merge-ready side-by-side diff engine.
 *
 * Aligns a base (parent) text and a target (commit) text row-for-row so two panes can show them
 * next to each other, groups consecutive changes into {@link Hunk}s, and resolves those hunks with
 * per-hunk {@link MergeChoice}s so an interactive two-way / three-way merge can be layered on later.
 */
public final class SideBySideDiff {

	private SideBySideDiff() {}

	public enum Kind { EQUAL, REMOVED, ADDED, MODIFIED }

	public enum MergeChoice { UNDECIDED, USE_BASE, USE_TARGET, USE_BOTH }

	/**
	 * One aligned display row. Line numbers are 1-based, or 0 when that side is a placeholder gap.
	 * {@code hunkIndex} is -1 on unchanged rows.
	 */
	public record Row(int leftLineNo, String leftText, int rightLineNo, String rightText, Kind kind, int hunkIndex) {
		public boolean changed() { return kind != Kind.EQUAL; }
	}

	/** A contiguous run of changed rows. {@code endRow} is exclusive. */
	public static final class Hunk {
		public final int index;
		public final int startRow;
		public final int endRow;
		public final int baseStart;
		public final int baseCount;
		public final int targetStart;
		public final int targetCount;
		private MergeChoice choice = MergeChoice.UNDECIDED;

		Hunk(int index, int startRow, int endRow, int baseStart, int baseCount, int targetStart, int targetCount) {
			this.index = index;
			this.startRow = startRow;
			this.endRow = endRow;
			this.baseStart = baseStart;
			this.baseCount = baseCount;
			this.targetStart = targetStart;
			this.targetCount = targetCount;
		}

		public MergeChoice choice() { return choice; }
		public void choice(MergeChoice c) { choice = c == null ? MergeChoice.UNDECIDED : c; }
	}

	/** Aligned rows plus the hunks covering every changed row. */
	public record Result(List<Row> rows, List<Hunk> hunks) {
		public int added() {
			int n = 0;
			for (Row r : rows) if (r.kind() == Kind.ADDED || r.kind() == Kind.MODIFIED) n++;
			return n;
		}
	}

	public static List<String> splitLines(String text) {
		List<String> out = new ArrayList<>();
		if (text == null || text.isEmpty()) return out;
		String[] parts = text.split("\n", -1);
		int n = parts.length;
		if (text.endsWith("\n")) n--;
		for (int i = 0; i < n; i++) out.add(parts[i]);
		return out;
	}

	/** Aligns {@code baseText} (left / parent) with {@code targetText} (right / commit). */
	public static Result align(String baseText, String targetText) {
		List<String> a = splitLines(baseText);
		List<String> b = splitLines(targetText);
		int n = a.size(), m = b.size();

		// Longest common subsequence table (suffix form).
		int[][] lcs = new int[n + 1][m + 1];
		for (int i = n - 1; i >= 0; i--) {
			for (int j = m - 1; j >= 0; j--) {
				if (a.get(i).equals(b.get(j))) lcs[i][j] = lcs[i + 1][j + 1] + 1;
				else lcs[i][j] = Math.max(lcs[i + 1][j], lcs[i][j + 1]);
			}
		}

		// Edit script as runs of removed / added lines separated by equal lines.
		List<Row> rows = new ArrayList<>();
		List<String> removed = new ArrayList<>();
		List<Integer> removedNo = new ArrayList<>();
		List<String> added = new ArrayList<>();
		List<Integer> addedNo = new ArrayList<>();
		int i = 0, j = 0;
		while (i < n || j < m) {
			if (i < n && j < m && a.get(i).equals(b.get(j))) {
				flush(rows, removed, removedNo, added, addedNo);
				rows.add(new Row(i + 1, a.get(i), j + 1, b.get(j), Kind.EQUAL, -1));
				i++;
				j++;
			} else if (j < m && (i >= n || lcs[i][j + 1] >= lcs[i + 1][j])) {
				added.add(b.get(j));
				addedNo.add(j + 1);
				j++;
			} else {
				removed.add(a.get(i));
				removedNo.add(i + 1);
				i++;
			}
		}
		flush(rows, removed, removedNo, added, addedNo);

		// Group consecutive changed rows into hunks and stamp hunk indexes onto the rows.
		List<Hunk> hunks = new ArrayList<>();
		List<Row> stamped = new ArrayList<>(rows.size());
		int r = 0;
		while (r < rows.size()) {
			if (!rows.get(r).changed()) {
				stamped.add(rows.get(r));
				r++;
				continue;
			}
			int start = r;
			int baseCount = 0, targetCount = 0;
			int baseStart = -1, targetStart = -1;
			while (r < rows.size() && rows.get(r).changed()) {
				Row row = rows.get(r);
				if (row.leftLineNo() > 0) {
					if (baseStart < 0) baseStart = row.leftLineNo();
					baseCount++;
				}
				if (row.rightLineNo() > 0) {
					if (targetStart < 0) targetStart = row.rightLineNo();
					targetCount++;
				}
				r++;
			}
			int idx = hunks.size();
			// Pure insertion / deletion: anchor at the line before the gap (0 at the top of the file).
			if (baseStart < 0) baseStart = anchorBefore(rows, start, true);
			if (targetStart < 0) targetStart = anchorBefore(rows, start, false);
			hunks.add(new Hunk(idx, start, r, baseStart, baseCount, targetStart, targetCount));
			for (int k = start; k < r; k++) {
				Row row = rows.get(k);
				stamped.add(new Row(row.leftLineNo(), row.leftText(), row.rightLineNo(), row.rightText(), row.kind(), idx));
			}
		}
		return new Result(List.copyOf(stamped), List.copyOf(hunks));
	}

	private static int anchorBefore(List<Row> rows, int start, boolean left) {
		for (int k = start - 1; k >= 0; k--) {
			int no = left ? rows.get(k).leftLineNo() : rows.get(k).rightLineNo();
			if (no > 0) return no;
		}
		return 0;
	}

	private static void flush(List<Row> rows, List<String> removed, List<Integer> removedNo, List<String> added, List<Integer> addedNo) {
		int pairs = Math.min(removed.size(), added.size());
		for (int k = 0; k < pairs; k++) {
			rows.add(new Row(removedNo.get(k), removed.get(k), addedNo.get(k), added.get(k), Kind.MODIFIED, -1));
		}
		for (int k = pairs; k < removed.size(); k++) {
			rows.add(new Row(removedNo.get(k), removed.get(k), 0, "", Kind.REMOVED, -1));
		}
		for (int k = pairs; k < added.size(); k++) {
			rows.add(new Row(0, "", addedNo.get(k), added.get(k), Kind.ADDED, -1));
		}
		removed.clear();
		removedNo.clear();
		added.clear();
		addedNo.clear();
	}

	/**
	 * Builds merged text from aligned rows.
	 * Unchanged rows are always kept. For each hunk the choice decides the output:
	 * USE_BASE keeps the left lines, USE_TARGET keeps the right lines, USE_BOTH keeps left then right,
	 * and UNDECIDED keeps the right (target) lines, i.e. the commit as inspected.
	 * The result ends with a newline when non-empty.
	 */
	public static String resolve(List<Row> rows, Map<Integer, MergeChoice> choices) {
		StringBuilder sb = new StringBuilder();
		int r = 0;
		while (r < rows.size()) {
			Row row = rows.get(r);
			if (!row.changed()) {
				sb.append(row.leftText()).append('\n');
				r++;
				continue;
			}
			int h = row.hunkIndex();
			int end = r;
			while (end < rows.size() && rows.get(end).changed() && rows.get(end).hunkIndex() == h) end++;
			MergeChoice c = choices == null ? null : choices.get(h);
			if (c == null) c = MergeChoice.UNDECIDED;
			if (c == MergeChoice.USE_BASE || c == MergeChoice.USE_BOTH) {
				for (int k = r; k < end; k++) if (rows.get(k).leftLineNo() > 0) sb.append(rows.get(k).leftText()).append('\n');
			}
			if (c != MergeChoice.USE_BASE) {
				for (int k = r; k < end; k++) if (rows.get(k).rightLineNo() > 0) sb.append(rows.get(k).rightText()).append('\n');
			}
			r = end;
		}
		return sb.toString();
	}
}
