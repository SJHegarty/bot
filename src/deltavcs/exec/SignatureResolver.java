package deltavcs.exec;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Named-argument dispatch that preserves signatures across parallel feature extensions.
 *
 * <p>A method signature has a frozen, ordered core of required parameters that callers may pass
 * positionally, plus optional named parameters (with defaults) that features may add later without
 * shifting positions or breaking existing call sites. Names may be omitted when all required
 * parameters are provided in order; optional or feature-added parameters are passed by name.
 *
 * <p>When a feature changes a parameter's type, a method-defined cast registered in the
 * {@link CastRegistry} converts arguments from the old type, so older callers keep working.
 */
public final class SignatureResolver {

	/** A parameter declaration. {@code defaultValue} is only used for optional parameters. */
	public record Param(String name, Class<?> type, boolean required, Object defaultValue) {
		public Param {
			Objects.requireNonNull(name, "name");
			Objects.requireNonNull(type, "type");
		}

		public static Param required(String name, Class<?> type) {
			return new Param(name, type, true, null);
		}

		public static Param optional(String name, Class<?> type, Object defaultValue) {
			return new Param(name, type, false, defaultValue);
		}
	}

	/** One positional or named argument at a call site. */
	public record Arg(String name, Object value) {
		public static Arg positional(Object value) {
			return new Arg(null, value);
		}

		public static Arg named(String name, Object value) {
			return new Arg(Objects.requireNonNull(name, "name"), value);
		}
	}

	private static final class Signature {
		final List<Param> required = new ArrayList<>();
		final Map<String, Param> optional = new LinkedHashMap<>();
	}

	private final Map<String, Signature> signatures = new LinkedHashMap<>();
	private final CastRegistry casts;

	public SignatureResolver() {
		this(new CastRegistry());
	}

	public SignatureResolver(CastRegistry casts) {
		this.casts = Objects.requireNonNull(casts, "casts");
	}

	public CastRegistry casts() {
		return casts;
	}

	/** Declares a method with its required positional core (in order) and optional named parameters. */
	public void define(String method, List<Param> params) {
		if (signatures.containsKey(method)) throw new IllegalArgumentException("Method already defined: " + method);
		signatures.put(method, new Signature());
		boolean seenOptional = false;
		for (Param p : params) {
			if (p.required()) {
				if (seenOptional) throw new IllegalArgumentException("Required parameter " + p.name() + " after an optional parameter in " + method);
				addRequired(method, p);
			} else {
				seenOptional = true;
				addOptional(method, p.name(), p.type(), p.defaultValue());
			}
		}
	}

	private Signature signature(String method) {
		Signature s = signatures.get(method);
		if (s == null) throw new IllegalArgumentException("Unknown method: " + method);
		return s;
	}

	private void checkNewName(Signature s, String method, String name) {
		for (Param p : s.required) if (p.name().equals(name)) throw new IllegalArgumentException("Duplicate parameter " + name + " in " + method);
		if (s.optional.containsKey(name)) throw new IllegalArgumentException("Duplicate parameter " + name + " in " + method);
	}

	/** Appends a required parameter to the positional core (append-only, so existing positions never shift). */
	public void addRequired(String method, Param param) {
		if (!param.required()) throw new IllegalArgumentException("Not a required parameter: " + param.name());
		Signature s = signature(method);
		checkNewName(s, method, param.name());
		s.required.add(param);
	}

	/** Adds an optional named parameter, as a feature extension does; existing callers are unaffected. */
	public void addOptional(String method, String name, Class<?> type, Object defaultValue) {
		Signature s = signature(method);
		checkNewName(s, method, name);
		s.optional.put(name, Param.optional(name, type, defaultValue));
	}

	/** Evolves a parameter's declared type; older callers are bridged by a registered cast. */
	public void changeParameterType(String method, String name, Class<?> newType) {
		Signature s = signature(method);
		for (int i = 0; i < s.required.size(); i++) {
			if (s.required.get(i).name().equals(name)) {
				s.required.set(i, Param.required(name, newType));
				return;
			}
		}
		Param opt = s.optional.get(name);
		if (opt == null) throw new IllegalArgumentException("Unknown parameter " + name + " in " + method);
		s.optional.put(name, Param.optional(name, newType, opt.defaultValue()));
	}

	/** Current parameters of a method: required core in order, then optional parameters in addition order. */
	public List<Param> parameters(String method) {
		Signature s = signature(method);
		List<Param> all = new ArrayList<>(s.required);
		all.addAll(s.optional.values());
		return Collections.unmodifiableList(all);
	}

	/** Binds a purely positional call: the required core in order. */
	public Map<String, Object> bind(String method, List<?> positional) {
		List<Arg> args = new ArrayList<>();
		for (Object v : positional) args.add(Arg.positional(v));
		return bindArgs(method, args);
	}

	/** Binds a purely named call. */
	public Map<String, Object> bindNamed(String method, Map<String, ?> named) {
		List<Arg> args = new ArrayList<>();
		for (Map.Entry<String, ?> e : named.entrySet()) args.add(Arg.named(e.getKey(), e.getValue()));
		return bindArgs(method, args);
	}

	/**
	 * Binds a call with positional arguments followed by named arguments. Positional arguments fill
	 * the required core in order; named arguments fill any parameter by name. Missing optional
	 * parameters take their defaults. Returns every parameter's bound value, converted to its type.
	 */
	public Map<String, Object> bindArgs(String method, List<Arg> args) {
		Signature s = signature(method);
		Map<String, Object> bound = new LinkedHashMap<>();
		int position = 0;
		boolean seenNamed = false;
		for (Arg arg : args) {
			if (arg.name() == null) {
				if (seenNamed) throw new IllegalArgumentException("Positional argument after a named argument in call to " + method);
				if (position >= s.required.size()) {
					throw new IllegalArgumentException("Too many positional arguments in call to " + method + ": optional parameters must be passed by name");
				}
				Param p = s.required.get(position++);
				bound.put(p.name(), arg.value());
			} else {
				seenNamed = true;
				if (find(s, arg.name()) == null) throw new IllegalArgumentException("Unknown parameter " + arg.name() + " in call to " + method);
				if (bound.containsKey(arg.name())) throw new IllegalArgumentException("Parameter " + arg.name() + " passed twice in call to " + method);
				bound.put(arg.name(), arg.value());
			}
		}
		Map<String, Object> result = new LinkedHashMap<>();
		for (Param p : s.required) {
			if (!bound.containsKey(p.name())) throw new IllegalArgumentException("Missing required parameter " + p.name() + " in call to " + method);
			result.put(p.name(), convert(method, p, bound.get(p.name())));
		}
		for (Param p : s.optional.values()) {
			Object v = bound.containsKey(p.name()) ? bound.get(p.name()) : p.defaultValue();
			result.put(p.name(), convert(method, p, v));
		}
		return Collections.unmodifiableMap(result);
	}

	private Object convert(String method, Param p, Object value) {
		try {
			return casts.convert(value, p.type());
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("Parameter " + p.name() + " of " + method + ": " + e.getMessage());
		}
	}

	private static Param find(Signature s, String name) {
		for (Param p : s.required) if (p.name().equals(name)) return p;
		return s.optional.get(name);
	}
}
