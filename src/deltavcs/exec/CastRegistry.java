package deltavcs.exec;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * Registry of method-defined casts between acceptable types. When a feature evolves a parameter's
 * type (for example {@code int paletteIdx} to {@code RgbColor}), it registers a cast from the old
 * type to the new one, so existing callers keep passing the old type without changes.
 */
public final class CastRegistry {

	private final Map<Class<?>, Map<Class<?>, Function<Object, Object>>> casts = new LinkedHashMap<>();

	/** Registers a cast from {@code from} to {@code to}. */
	public <A, B> void register(Class<A> from, Class<B> to, Function<? super A, ? extends B> cast) {
		Objects.requireNonNull(from, "from");
		Objects.requireNonNull(to, "to");
		Objects.requireNonNull(cast, "cast");
		casts.computeIfAbsent(box(from), k -> new LinkedHashMap<>()).put(box(to), value -> cast.apply(from.cast(value)));
	}

	public boolean hasCast(Class<?> from, Class<?> to) {
		Map<Class<?>, Function<Object, Object>> m = casts.get(box(from));
		return m != null && m.containsKey(box(to));
	}

	/** True when {@code value} can be passed where {@code target} is expected (directly or via a registered cast). */
	public boolean canConvert(Object value, Class<?> target) {
		Class<?> t = box(target);
		if (value == null) return !target.isPrimitive();
		if (t.isInstance(value)) return true;
		return hasCast(value.getClass(), t);
	}

	/**
	 * Converts {@code value} to {@code target}: returns it unchanged when already assignable,
	 * otherwise applies a registered cast (matched on the value's runtime class or a supertype).
	 */
	public Object convert(Object value, Class<?> target) {
		Class<?> t = box(target);
		if (value == null) {
			if (target.isPrimitive()) throw new IllegalArgumentException("null cannot be passed for primitive " + target.getName());
			return null;
		}
		if (t.isInstance(value)) return value;
		for (Class<?> c = value.getClass(); c != null; c = c.getSuperclass()) {
			Map<Class<?>, Function<Object, Object>> m = casts.get(c);
			if (m != null && m.containsKey(t)) return m.get(t).apply(value);
			for (Class<?> iface : c.getInterfaces()) {
				Map<Class<?>, Function<Object, Object>> mi = casts.get(iface);
				if (mi != null && mi.containsKey(t)) return mi.get(t).apply(value);
			}
		}
		throw new IllegalArgumentException("No cast from " + value.getClass().getName() + " to " + target.getName());
	}

	static Class<?> box(Class<?> c) {
		if (!c.isPrimitive()) return c;
		if (c == int.class) return Integer.class;
		if (c == long.class) return Long.class;
		if (c == double.class) return Double.class;
		if (c == float.class) return Float.class;
		if (c == boolean.class) return Boolean.class;
		if (c == short.class) return Short.class;
		if (c == byte.class) return Byte.class;
		if (c == char.class) return Character.class;
		return c;
	}
}
