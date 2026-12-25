package deltavcs.exec;

import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * A projector that maps a live object of one feature set's type ({@code A}) into another feature
 * set's view ({@code B}) while enforcing the target's invariants, for example projecting a bounded
 * 2D position into a horizontally wrapped level coordinate, or a base entity into an extended
 * feature view.
 */
@FunctionalInterface
public interface ConstraintMapping<A, B> {

	/** Projects {@code source}; implementations should enforce the target invariants. */
	B project(A source);

	/** Builds a mapping from a projection function and an invariant check run on every result. */
	static <A, B> ConstraintMapping<A, B> of(Function<A, B> projection, Consumer<B> invariantCheck) {
		Objects.requireNonNull(projection, "projection");
		return source -> {
			B result = projection.apply(source);
			if (invariantCheck != null) invariantCheck.accept(result);
			return result;
		};
	}

	/** Builds a mapping that checks {@code invariant} on every result and fails with {@code description}. */
	static <A, B> ConstraintMapping<A, B> checked(Function<A, B> projection, java.util.function.Predicate<B> invariant, String description) {
		return of(projection, result -> {
			if (!invariant.test(result)) {
				throw new InvariantViolationException("Constraint mapping invariant violated: " + description + " (got " + result + ")");
			}
		});
	}

	/** Thrown when a projection result breaks a declared invariant. */
	final class InvariantViolationException extends IllegalStateException {
		private static final long serialVersionUID = 1L;

		public InvariantViolationException(String message) {
			super(message);
		}
	}
}
