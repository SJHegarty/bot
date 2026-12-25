package deltavcs.dag;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Indent-based structural tree for source text, with structural diff, apply and 3-way merge.
 *
 * <p>Every non-blank line becomes a node; lines indented deeper than a preceding line become its
 * children, so a method or block is one subtree. Blank lines are kept as leaves attached to the
 * block that contains them. Both tab indentation and space indentation are supported, but a file
 * that mixes them ("smart tabs": tabs for indentation and spaces for alignment, or both styles in
 * one file) is rejected with a diagnostic. The single space that separates a Javadoc continuation
 * marker ({@code " *"}) from the indentation is not treated as alignment.
 *
 * <p>Because {@link #parse} keeps every line verbatim, {@code parse(s).render()} equals {@code s}.
 * Parallel features that edit different sibling blocks merge cleanly; overlapping edits to the same
 * structural node are reported as structured {@link Conflict}s.
 */
public final class IndentTree {

	private IndentTree() {}

	/** Indentation style detected in a source file. */
	public enum IndentStyle { NONE, TABS, SPACES }

	/** Thrown when source text mixes tabs and spaces for indentation. */
	public static final class SmartTabsException extends IllegalArgumentException {
		private static final long serialVersionUID = 1L;
		private final int line;

		public SmartTabsException(int line, String message) {
			super(message);
			this.line = line;
		}

		/** 1-based line number of the offending line. */
		public int line() {
			return line;
		}
	}

	/** A structural node: one source line plus the block of lines nested under it. */
	public static final class Node {
		private final String line; // verbatim, including its line terminator (empty for the root)
		private final boolean blank;
		private final List<Node> children = new ArrayList<>();

		Node(String line, boolean blank) {
			this.line = line;
			this.blank = blank;
		}

		/** The node's source line, verbatim and including its line terminator. */
		public String line() {
			return line;
		}

		/** The node's line without indentation or line terminator, trimmed. */
		public String text() {
			return stripTerminator(line).strip();
		}

		public boolean isBlank() {
			return blank;
		}

		public List<Node> children() {
			return Collections.unmodifiableList(children);
		}

		/** Deep structural equality (verbatim lines and nested blocks). */
		public boolean sameAs(Node other) {
			if (other == null || !line.equals(other.line) || children.size() != other.children.size()) return false;
			for (int i = 0; i < children.size(); i++) {
				if (!children.get(i).sameAs(other.children.get(i))) return false;
			}
			return true;
		}

		/** Number of nodes in this subtree, excluding this node. */
		public int descendantCount() {
			int n = 0;
			for (Node c : children) n += 1 + c.descendantCount();
			return n;
		}

		Node copy() {
			Node n = new Node(line, blank);
			for (Node c : children) n.children.add(c.copy());
			return n;
		}

		void render(StringBuilder sb) {
			sb.append(line);
			for (Node c : children) c.render(sb);
		}

		@Override
		public String toString() {
			StringBuilder sb = new StringBuilder();
			render(sb);
			return sb.toString();
		}
	}

	/** A parsed source file. */
	public static final class Tree {
		private final Node root;
		private final IndentStyle style;

		Tree(Node root, IndentStyle style) {
			this.root = root;
			this.style = style;
		}

		/** Virtual root whose children are the top-level lines. */
		public Node root() {
			return root;
		}

		public IndentStyle style() {
			return style;
		}

		/** Exact source text this tree was parsed from. */
		public String render() {
			StringBuilder sb = new StringBuilder();
			root.render(sb);
			return sb.toString();
		}
	}

	// ---- Parsing ----------------------------------------------------------------------------------

	private record RawLine(String verbatim, String content, int number) {}

	private static String stripTerminator(String s) {
		int end = s.length();
		if (end > 0 && s.charAt(end - 1) == '\n') end--;
		if (end > 0 && s.charAt(end - 1) == '\r') end--;
		return s.substring(0, end);
	}

	private static List<RawLine> splitLines(String source) {
		List<RawLine> lines = new ArrayList<>();
		int start = 0;
		int n = 1;
		for (int i = 0; i < source.length(); i++) {
			if (source.charAt(i) == '\n') {
				String v = source.substring(start, i + 1);
				lines.add(new RawLine(v, stripTerminator(v), n++));
				start = i + 1;
			}
		}
		if (start < source.length()) {
			String v = source.substring(start);
			lines.add(new RawLine(v, v, n));
		}
		return lines;
	}

	/** Leading whitespace of a line, excluding the Javadoc continuation separator before {@code *}. */
	private static String indentationOf(String content) {
		int i = 0;
		while (i < content.length() && (content.charAt(i) == ' ' || content.charAt(i) == '\t')) i++;
		String ws = content.substring(0, i);
		if (i < content.length() && content.charAt(i) == '*' && ws.endsWith(" ")) ws = ws.substring(0, ws.length() - 1);
		return ws;
	}

	/** Parses source text; throws {@link SmartTabsException} on mixed tab/space indentation. */
	public static Tree parse(String source) {
		Objects.requireNonNull(source, "source");
		List<RawLine> lines = splitLines(source);
		IndentStyle style = IndentStyle.NONE;
		int[] depths = new int[lines.size()];
		boolean[] blanks = new boolean[lines.size()];
		for (int k = 0; k < lines.size(); k++) {
			RawLine rl = lines.get(k);
			if (rl.content().isBlank()) {
				blanks[k] = true;
				continue;
			}
			String ws = indentationOf(rl.content());
			boolean tabs = ws.indexOf('\t') >= 0;
			boolean spaces = ws.indexOf(' ') >= 0;
			if (tabs && spaces) {
				throw new SmartTabsException(rl.number(), "Smart tabs: line " + rl.number()
						+ " mixes tabs and spaces in its indentation (" + describe(ws) + ")");
			}
			if (tabs || spaces) {
				IndentStyle here = tabs ? IndentStyle.TABS : IndentStyle.SPACES;
				if (style != IndentStyle.NONE && style != here) {
					throw new SmartTabsException(rl.number(), "Smart tabs: line " + rl.number() + " uses "
							+ here.name().toLowerCase() + " indentation in a file indented with " + style.name().toLowerCase());
				}
				style = here;
			}
			depths[k] = ws.length();
		}
		// Blank lines take the depth of the next non-blank line so they stay inside their block.
		for (int k = 0; k < lines.size(); k++) {
			if (!blanks[k]) continue;
			int next = k + 1;
			while (next < lines.size() && blanks[next]) next++;
			depths[k] = next < lines.size() ? depths[next] : 0;
		}

		Node root = new Node("", false);
		List<Node> stack = new ArrayList<>();
		List<Integer> stackDepth = new ArrayList<>();
		stack.add(root);
		stackDepth.add(-1);
		for (int k = 0; k < lines.size(); k++) {
			Node node = new Node(lines.get(k).verbatim(), blanks[k]);
			int d = depths[k];
			while (stackDepth.get(stackDepth.size() - 1) >= d) {
				stack.remove(stack.size() - 1);
				stackDepth.remove(stackDepth.size() - 1);
			}
			stack.get(stack.size() - 1).children.add(node);
			if (!blanks[k]) {
				stack.add(node);
				stackDepth.add(d);
			}
		}
		return new Tree(root, style);
	}

	private static String describe(String ws) {
		return ws.replace("\t", "\\t").replace(" ", "\\s");
	}

	/** Renders a tree (or any node) back to source text. */
	public static String render(Tree tree) {
		return tree.render();
	}

	public static String render(Node node) {
		return node.toString();
	}

	// ---- Structural keys --------------------------------------------------------------------------

	/** Identity key of a node among its siblings: its trimmed text (blank lines share one key). */
	private static String key(Node n) {
		return n.blank ? "" : n.text();
	}

	private static boolean sameKeys(List<Node> a, List<Node> b) {
		if (a.size() != b.size()) return false;
		for (int i = 0; i < a.size(); i++) if (!key(a.get(i)).equals(key(b.get(i)))) return false;
		return true;
	}

	private static boolean sameList(List<Node> a, List<Node> b) {
		if (a.size() != b.size()) return false;
		for (int i = 0; i < a.size(); i++) if (!a.get(i).sameAs(b.get(i))) return false;
		return true;
	}

	/** Longest common subsequence matches between keys of {@code a} and {@code b}; returns a->b index map (-1 unmatched). */
	private static int[] lcsMatch(List<Node> a, List<Node> b) {
		int n = a.size();
		int m = b.size();
		// Only keys unique within both sibling lists anchor the alignment: repeated lines such as
		// closing braces or blanks would otherwise pair a block's closing line with a later sibling's.
		Map<String, Integer> countA = new HashMap<>();
		Map<String, Integer> countB = new HashMap<>();
		for (Node x : a) countA.merge(key(x), 1, Integer::sum);
		for (Node x : b) countB.merge(key(x), 1, Integer::sum);
		int[][] dp = new int[n + 1][m + 1];
		for (int i = n - 1; i >= 0; i--) {
			for (int j = m - 1; j >= 0; j--) {
				dp[i][j] = anchor(a.get(i), b.get(j), countA, countB) ? dp[i + 1][j + 1] + 1 : Math.max(dp[i + 1][j], dp[i][j + 1]);
			}
		}
		int[] map = new int[n];
		java.util.Arrays.fill(map, -1);
		// Forward backtracking; only unique keys are anchors, so repeated closing lines are paired
		// positionally inside the gaps by align().
		int i = 0;
		int j = 0;
		while (i < n && j < m) {
			if (anchor(a.get(i), b.get(j), countA, countB)) {
				map[i] = j;
				i++;
				j++;
			} else if (dp[i + 1][j] >= dp[i][j + 1]) {
				i++;
			} else {
				j++;
			}
		}
		return map;
	}

	private static boolean anchor(Node x, Node y, Map<String, Integer> countA, Map<String, Integer> countB) {
		String k = key(x);
		return k.equals(key(y)) && countA.get(k) == 1 && countB.get(k) == 1;
	}

	// ---- Diff / apply -----------------------------------------------------------------------------

	/** One structural edit operation inside a node's child list. */
	public sealed interface Op permits Keep, Edit, Delete, Insert {}

	/** Base child kept (its subtree may carry nested edits). */
	public record Keep(Delta nested) implements Op {}

	/** Base child whose own line changed (its subtree may carry nested edits). */
	public record Edit(String newLine, Delta nested) implements Op {}

	/** Base child (and its block) removed. */
	public record Delete() implements Op {}

	/** New node (and its block) inserted. */
	public record Insert(Node node) implements Op {}

	/** Structural delta for one node's children, in base order with insertions in place. */
	public record Delta(List<Op> ops) {
		public Delta {
			ops = List.copyOf(ops);
		}

		public boolean isEmpty() {
			for (Op op : ops) {
				if (op instanceof Insert || op instanceof Delete || op instanceof Edit) return false;
				if (op instanceof Keep k && !k.nested().isEmpty()) return false;
			}
			return true;
		}
	}

	/** Structural diff from {@code base} to {@code target}. */
	public static Delta diff(Tree base, Tree target) {
		return diffNode(base.root, target.root);
	}

	public static Delta diff(String base, String target) {
		return diff(parse(base), parse(target));
	}

	private static Delta diffNode(Node base, Node target) {
		if (base.sameAs(target)) return unchanged(base);
		List<Node> b = base.children;
		List<Node> t = target.children;
		int[] match = lcsMatch(b, t);
		List<Op> ops = new ArrayList<>();
		int ti = 0;
		for (int bi = 0; bi < b.size(); bi++) {
			if (match[bi] < 0) {
				ops.add(new Delete());
				continue;
			}
			while (ti < match[bi]) ops.add(new Insert(t.get(ti++).copy()));
			Node bn = b.get(bi);
			Node tn = t.get(ti++);
			Delta nested = diffNode(bn, tn);
			ops.add(bn.line.equals(tn.line) ? new Keep(nested) : new Edit(tn.line, nested));
		}
		while (ti < t.size()) ops.add(new Insert(t.get(ti++).copy()));
		return new Delta(ops);
	}

	private static Delta unchanged(Node node) {
		List<Op> ops = new ArrayList<>();
		for (Node c : node.children) ops.add(new Keep(unchanged(c)));
		return new Delta(ops);
	}

	/** Applies a structural delta to {@code base}. */
	public static Tree apply(Tree base, Delta delta) {
		Node root = new Node("", false);
		root.children.addAll(applyChildren(base.root.children, delta));
		return new Tree(root, base.style);
	}

	public static String apply(String base, Delta delta) {
		return apply(parse(base), delta).render();
	}

	private static List<Node> applyChildren(List<Node> base, Delta delta) {
		List<Node> out = new ArrayList<>();
		int bi = 0;
		for (Op op : delta.ops()) {
			if (op instanceof Insert ins) {
				out.add(ins.node().copy());
				continue;
			}
			if (bi >= base.size()) throw new IllegalArgumentException("Delta does not match base tree");
			Node bn = base.get(bi++);
			if (op instanceof Delete) continue;
			if (op instanceof Keep k) {
				Node n = new Node(bn.line, bn.blank);
				n.children.addAll(applyChildren(bn.children, k.nested()));
				out.add(n);
			} else if (op instanceof Edit e) {
				Node n = new Node(e.newLine(), stripTerminator(e.newLine()).isBlank());
				n.children.addAll(applyChildren(bn.children, e.nested()));
				out.add(n);
			}
		}
		if (bi != base.size()) throw new IllegalArgumentException("Delta does not match base tree");
		return out;
	}

	// ---- 3-way merge ------------------------------------------------------------------------------

	/** A structured conflict on one structural node or sibling region. */
	public record Conflict(String path, String reason, String base, String left, String right) {
		@Override
		public String toString() {
			return path + ": " + reason;
		}
	}

	/** Result of a 3-way merge: the merged tree when clean, otherwise the conflicts. */
	public record MergeResult(Tree merged, List<Conflict> conflicts) {
		public MergeResult {
			conflicts = List.copyOf(conflicts);
		}

		public boolean isClean() {
			return conflicts.isEmpty();
		}

		/** Merged source text; throws when the merge has conflicts. */
		public String render() {
			if (!isClean()) throw new IllegalStateException("Merge has " + conflicts.size() + " conflict(s): " + conflicts);
			return merged.render();
		}
	}

	public static MergeResult merge(Tree base, Tree left, Tree right) {
		List<Conflict> conflicts = new ArrayList<>();
		Node root = mergeNode(base.root, left.root, right.root, "", conflicts);
		return new MergeResult(new Tree(root, left.style != IndentStyle.NONE ? left.style : right.style), conflicts);
	}

	/** 3-way structural merge of source texts. */
	public static MergeResult merge(String base, String left, String right) {
		return merge(parse(base), parse(left), parse(right));
	}

	private static String childPath(String path, Node n, int index) {
		String label = n.blank ? "<blank>" : n.text();
		if (label.length() > 60) label = label.substring(0, 57) + "...";
		return (path.isEmpty() ? "" : path + " > ") + label + " [" + index + "]";
	}

	private static Node mergeNode(Node base, Node left, Node right, String path, List<Conflict> conflicts) {
		if (left.sameAs(base)) return right.copy();
		if (right.sameAs(base) || left.sameAs(right)) return left.copy();
		String line;
		if (left.line.equals(base.line)) line = right.line;
		else if (right.line.equals(base.line) || left.line.equals(right.line)) line = left.line;
		else {
			conflicts.add(new Conflict(path.isEmpty() ? "<root>" : path, "both sides changed this line differently",
					base.line, left.line, right.line));
			line = left.line;
		}
		Node out = new Node(line, stripTerminator(line).isBlank());
		out.children.addAll(mergeChildren(base.children, left.children, right.children, path, conflicts));
		return out;
	}

	private static List<Node> copyAll(List<Node> nodes) {
		List<Node> out = new ArrayList<>();
		for (Node n : nodes) out.add(n.copy());
		return out;
	}

	/** Alignment of base children to one side: for each base child, the side index it maps to (-1 deleted). */
	private static int[] align(List<Node> base, List<Node> side) {
		int[] lcs = lcsMatch(base, side);
		int[] map = new int[base.size()];
		java.util.Arrays.fill(map, -1);
		int bStart = 0;
		int sStart = 0;
		List<int[]> anchors = new ArrayList<>();
		for (int i = 0; i < base.size(); i++) if (lcs[i] >= 0) anchors.add(new int[] {i, lcs[i]});
		anchors.add(new int[] {base.size(), side.size()});
		for (int[] a : anchors) {
			// Gap [bStart, a[0]) of unmatched base children vs [sStart, a[1]) of unmatched side children.
			int bLen = a[0] - bStart;
			int sLen = a[1] - sStart;
			if (sameKeys(base.subList(bStart, a[0]), side.subList(sStart, a[1]))) {
				for (int k = 0; k < bLen; k++) map[bStart + k] = sStart + k;
			} else if (bLen == 1 && sLen >= 1) {
				map[bStart] = sStart; // header edited in place; following side nodes are insertions
			} else if (sLen == 1 && bLen >= 1) {
				map[bStart] = sStart;
			} else {
				int paired = Math.min(bLen, sLen);
				for (int k = 0; k < paired; k++) map[bStart + k] = sStart + k;
			}
			if (a[0] < base.size()) map[a[0]] = a[1];
			// Side nodes in the gap not consumed by pairing are insertions, handled by the merge walk.
			bStart = a[0] + 1;
			sStart = a[1] + 1;
		}
		return map;
	}

	private static List<Node> mergeChildren(List<Node> base, List<Node> left, List<Node> right, String path, List<Conflict> conflicts) {
		if (sameList(left, base)) return copyAll(right);
		if (sameList(right, base) || sameList(left, right)) return copyAll(left);
		int[] lm = align(base, left);
		int[] rm = align(base, right);
		List<Node> out = new ArrayList<>();
		int li = 0;
		int ri = 0;
		for (int bi = 0; bi <= base.size(); bi++) {
			int lEnd = bi < base.size() ? lm[bi] : left.size();
			int rEnd = bi < base.size() ? rm[bi] : right.size();
			if (lEnd < 0) lEnd = li;
			if (rEnd < 0) rEnd = ri;
			// Insertions before base[bi]
			List<Node> lIns = left.subList(Math.min(li, lEnd), lEnd);
			List<Node> rIns = right.subList(Math.min(ri, rEnd), rEnd);
			mergeInsertions(lIns, rIns, base, bi, path, conflicts, out);
			li = lEnd;
			ri = rEnd;
			if (bi == base.size()) break;
			Node bn = base.get(bi);
			String p = childPath(path, bn, bi);
			Node ln = lm[bi] >= 0 ? left.get(lm[bi]) : null;
			Node rn = rm[bi] >= 0 ? right.get(rm[bi]) : null;
			if (lm[bi] >= 0) li = lm[bi] + 1;
			if (rm[bi] >= 0) ri = rm[bi] + 1;
			if (ln == null && rn == null) continue;
			if (ln == null || rn == null) {
				Node kept = ln != null ? ln : rn;
				if (kept.sameAs(bn)) continue; // deleted on one side, untouched on the other
				conflicts.add(new Conflict(p, "deleted on one side but edited on the other", bn.toString(),
						ln == null ? "" : ln.toString(), rn == null ? "" : rn.toString()));
				continue;
			}
			out.add(mergeNode(bn, ln, rn, p, conflicts));
		}
		return out;
	}

	private static void mergeInsertions(List<Node> lIns, List<Node> rIns, List<Node> base, int bi, String path,
			List<Conflict> conflicts, List<Node> out) {
		if (lIns.isEmpty()) {
			out.addAll(copyAll(rIns));
			return;
		}
		if (rIns.isEmpty() || sameList(lIns, rIns)) {
			out.addAll(copyAll(lIns));
			return;
		}
		// Both sides inserted at the same position. Identical leading / trailing nodes (blank separators,
		// closing lines) are shared; the distinct middles combine when both are new sibling blocks, and
		// conflict when both sides inserted different plain lines into the same block.
		int n = lIns.size();
		int m = rIns.size();
		int pre = 0;
		while (pre < n && pre < m && lIns.get(pre).sameAs(rIns.get(pre))) pre++;
		// Trailing nodes are not shared: a trailing "}" closes the block each side inserted.
		int suf = 0;
		List<Node> lMid = lIns.subList(pre, n - suf);
		List<Node> rMid = rIns.subList(pre, m - suf);
		out.addAll(copyAll(lIns.subList(0, pre)));
		if (lMid.isEmpty() || rMid.isEmpty()) {
			out.addAll(copyAll(lMid));
			out.addAll(copyAll(rMid));
		} else if (allBlocks(lMid) && allBlocks(rMid)) {
			out.addAll(mergeInsertedBlocks(lMid, rMid, path, bi, conflicts));
		} else {
			String where = path.isEmpty() ? "<root>" : path;
			conflicts.add(new Conflict(where, "both sides inserted different lines at the same position",
					"", renderAll(lMid), renderAll(rMid)));
			out.addAll(copyAll(lMid));
		}
		out.addAll(copyAll(lIns.subList(n - suf, n)));
	}

	private static boolean allBlocks(List<Node> nodes) {
		// A closing line such as "}" belongs to the block opened above it, so it does not make an insertion a plain line.
		for (Node x : nodes) if (!x.blank && x.children.isEmpty() && !x.text().startsWith("}") && !x.text().endsWith("{")) return false;
		return true;
	}

	private static String renderAll(List<Node> nodes) {
		StringBuilder sb = new StringBuilder();
		for (Node x : nodes) x.render(sb);
		return sb.toString();
	}

	/** Combines two sets of inserted sibling blocks; blocks inserted by both sides with the same header merge structurally. */
	private static List<Node> mergeInsertedBlocks(List<Node> lMid, List<Node> rMid, String path, int bi, List<Conflict> conflicts) {
		List<Node> combined = new ArrayList<>();
		List<Node> usedRight = new ArrayList<>();
		for (Node l : lMid) {
			Node match = null;
			for (Node r : rMid) {
				if (!l.blank && !key(l).startsWith("}") && key(r).equals(key(l)) && !usedRight.contains(r)) {
					match = r;
					break;
				}
			}
			if (match == null) {
				combined.add(l.copy());
			} else {
				usedRight.add(match);
				combined.add(mergeNode(l, l, match, childPath(path, l, bi), conflicts));
			}
		}
		for (Node r : rMid) if (!usedRight.contains(r)) combined.add(r.copy());
		return combined;
	}

}
