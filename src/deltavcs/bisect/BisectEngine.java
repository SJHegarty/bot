package deltavcs.bisect;

import deltavcs.dag.DagEngine;
import deltavcs.dag.DagEngine.HistoryPoint;
import deltavcs.dag.DagEngine.MaterializedState;
import deltavcs.model.NodeId;
import deltavcs.model.RepoState;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * Binary-search bisect engine over the DeltaVCS DAG supporting both:
 * - RAW (classic git-like): often bangs into earlier, already-resolved bugs.
 * - FIX_AWARE: automatically applies bug fixes attached to ancestor features,
 *   cleanly isolating the actual new regression.
 */
public final class BisectEngine {

	public record TestVerdict(boolean passed, String category, String reason) {
		public static TestVerdict pass(String reason) {
			return new TestVerdict(true, "PASS", reason);
		}

		public static TestVerdict fail(String category, String reason) {
			return new TestVerdict(false, category, reason);
		}
	}

	public record BisectStep(
			int stepNumber,
			int historyIndex,
			HistoryPoint point,
			TestVerdict verdict,
			List<String> appliedFixes
	) {
		public BisectStep {
			appliedFixes = List.copyOf(appliedFixes);
		}
	}

	public record BisectResult(
			DagEngine.Mode mode,
			NodeId targetFeatureId,
			HistoryPoint culprit,
			TestVerdict culpritVerdict,
			List<BisectStep> steps,
			String summary
	) {
		public BisectResult {
			steps = List.copyOf(steps);
		}
	}

	private BisectEngine() {}

	/**
	 * Runs binary search over the linear history leading to targetFeatureId to find
	 * the first failing commit under the given materialization mode.
	 */
	public static BisectResult bisect(
			RepoState repo,
			NodeId targetFeatureId,
			DagEngine.Mode mode,
			Function<MaterializedState, TestVerdict> oracle
	) {
		Objects.requireNonNull(repo);
		Objects.requireNonNull(targetFeatureId);
		Objects.requireNonNull(mode);
		Objects.requireNonNull(oracle);

		List<HistoryPoint> history = DagEngine.linearHistory(repo, targetFeatureId);
		if (history.isEmpty()) {
			throw new IllegalStateException("No commits in history for " + targetFeatureId);
		}

		List<BisectStep> steps = new ArrayList<>();
		int stepNo = 1;

		// First verify the tip actually fails.
		int hi = history.size() - 1;
		HistoryPoint tip = history.get(hi);
		MaterializedState tipState = DagEngine.materializeAt(repo, tip.featureId(), tip.commitIndex(), mode);
		TestVerdict tipVerdict = oracle.apply(tipState);
		steps.add(new BisectStep(stepNo++, hi, tip, tipVerdict, tipState.appliedFixIds()));
		if (tipVerdict.passed()) {
			return new BisectResult(
					mode,
					targetFeatureId,
					null,
					tipVerdict,
					steps,
					"Tip already passes under " + mode + " mode; no regression found."
			);
		}

		// Verify the root commit passes (good baseline).
		int lo = 0;
		HistoryPoint root = history.get(lo);
		MaterializedState rootState = DagEngine.materializeAt(repo, root.featureId(), root.commitIndex(), mode);
		TestVerdict rootVerdict = oracle.apply(rootState);
		steps.add(new BisectStep(stepNo++, lo, root, rootVerdict, rootState.appliedFixIds()));
		if (!rootVerdict.passed()) {
			return new BisectResult(
					mode,
					targetFeatureId,
					root,
					rootVerdict,
					steps,
					"Root commit already fails: " + rootVerdict.reason()
			);
		}

		// Binary search invariant: lo passes, hi fails.
		TestVerdict hiVerdict = tipVerdict;
		while (lo + 1 < hi) {
			int mid = (lo + hi) >>> 1;
			HistoryPoint point = history.get(mid);
			MaterializedState state = DagEngine.materializeAt(repo, point.featureId(), point.commitIndex(), mode);
			TestVerdict verdict = oracle.apply(state);
			steps.add(new BisectStep(stepNo++, mid, point, verdict, state.appliedFixIds()));
			if (verdict.passed()) {
				lo = mid;
			} else {
				hi = mid;
				hiVerdict = verdict;
			}
		}

		HistoryPoint culprit = history.get(hi);
		String summary = mode == DagEngine.Mode.RAW
				? "CLASSIC bisect blamed " + culprit.featureName() + " (" + culprit.commit().id() + "): "
						+ hiVerdict.category() + " - " + hiVerdict.reason()
				: "FIX-AWARE bisect isolated " + culprit.featureName() + " (" + culprit.commit().id() + "): "
						+ hiVerdict.category() + " - " + hiVerdict.reason();

		return new BisectResult(mode, targetFeatureId, culprit, hiVerdict, steps, summary);
	}
}
