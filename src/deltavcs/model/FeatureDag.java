package deltavcs.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Acyclic dependency graph of {@link PlannedFeature} specifications for a project.
 * Enforces referential integrity and cycle-freedom on construction and updates,
 * and computes topological orderings and transitive dependency closures for
 * arbitrary feature-subset version generation.
 */
public final class FeatureDag {

	private static final FeatureDag EMPTY = new FeatureDag(Map.of());

	private final Map<String, PlannedFeature> features;

	public FeatureDag(Map<String, PlannedFeature> features) {
		Objects.requireNonNull(features, "features cannot be null");
		Map<String, PlannedFeature> copy = new LinkedHashMap<>();
		for (Map.Entry<String, PlannedFeature> e : features.entrySet()) {
			PlannedFeature f = Objects.requireNonNull(e.getValue(), "feature cannot be null");
			if (!f.id().equals(e.getKey())) {
				throw new IllegalArgumentException("Map key " + e.getKey() + " does not match feature id " + f.id());
			}
			copy.put(f.id(), f);
		}
		validate(copy);
		this.features = Collections.unmodifiableMap(copy);
	}

	public static FeatureDag empty() {
		return EMPTY;
	}

	public static FeatureDag of(List<PlannedFeature> list) {
		Map<String, PlannedFeature> map = new LinkedHashMap<>();
		for (PlannedFeature f : list) {
			if (map.containsKey(f.id())) {
				throw new IllegalArgumentException("Duplicate planned feature id: " + f.id());
			}
			map.put(f.id(), f);
		}
		return new FeatureDag(map);
	}

	private static void validate(Map<String, PlannedFeature> map) {
		for (PlannedFeature f : map.values()) {
			for (String depId : f.dependsOn()) {
				if (!map.containsKey(depId)) {
					throw new IllegalArgumentException(
							"Planned feature '" + f.id() + "' depends on unknown feature '" + depId + "'");
				}
			}
		}
		Set<String> visited = new HashSet<>();
		Set<String> visiting = new LinkedHashSet<>();
		for (String id : map.keySet()) {
			detectCycle(map, id, visiting, visited);
		}
	}

	private static void detectCycle(
			Map<String, PlannedFeature> map,
			String id,
			Set<String> visiting,
			Set<String> visited
	) {
		if (visited.contains(id)) {
			return;
		}
		if (!visiting.add(id)) {
			throw new IllegalStateException("Cycle detected in Feature DAG involving '" + id + "' (path: " + visiting + ")");
		}
		for (String dep : map.get(id).dependsOn()) {
			detectCycle(map, dep, visiting, visited);
		}
		visiting.remove(id);
		visited.add(id);
	}

	public Map<String, PlannedFeature> features() {
		return features;
	}

	public boolean isEmpty() {
		return features.isEmpty();
	}

	public int size() {
		return features.size();
	}

	public Optional<PlannedFeature> find(String id) {
		if (id == null || id.isBlank()) {
			return Optional.empty();
		}
		return Optional.ofNullable(features.get(id));
	}

	public PlannedFeature get(String id) {
		PlannedFeature f = features.get(id);
		if (f == null) {
			throw new IllegalArgumentException("Unknown planned feature: " + id);
		}
		return f;
	}

	public FeatureDag withFeature(PlannedFeature feature) {
		Objects.requireNonNull(feature, "feature cannot be null");
		Map<String, PlannedFeature> next = new LinkedHashMap<>(features);
		next.put(feature.id(), feature);
		return new FeatureDag(next);
	}

	public FeatureDag withFeatureComment(String featureId, FeatureComment comment) {
		PlannedFeature existing = get(featureId);
		return withFeature(existing.withAddedComment(comment));
	}

	/**
	 * Returns all planned features in deterministic topological order (dependencies first).
	 */
	public List<PlannedFeature> topologicalOrder() {
		return transitiveClosure(features.keySet());
	}

	/**
	 * Computes the transitive dependency closure of the requested feature IDs in
	 * deterministic topological order (every dependency appears before its dependents).
	 */
	public List<PlannedFeature> transitiveClosure(Collection<String> selectedIds) {
		Objects.requireNonNull(selectedIds, "selectedIds cannot be null");
		List<PlannedFeature> ordered = new ArrayList<>();
		Set<String> visited = new HashSet<>();
		Set<String> visiting = new LinkedHashSet<>();
		for (String id : selectedIds) {
			if (!features.containsKey(id)) {
				throw new IllegalArgumentException("Unknown planned feature in subset: " + id);
			}
			dfsClosure(id, visiting, visited, ordered);
		}
		return List.copyOf(ordered);
	}

	private void dfsClosure(
			String id,
			Set<String> visiting,
			Set<String> visited,
			List<PlannedFeature> ordered
	) {
		if (visited.contains(id)) {
			return;
		}
		if (!visiting.add(id)) {
			throw new IllegalStateException("Cycle detected in Feature DAG at '" + id + "'");
		}
		PlannedFeature f = features.get(id);
		for (String dep : f.dependsOn()) {
			dfsClosure(dep, visiting, visited, ordered);
		}
		visiting.remove(id);
		visited.add(id);
		ordered.add(f);
	}

	/**
	 * Returns true if {@code ancestorId} is a direct or transitive dependency of {@code descendantId}.
	 */
	public boolean dependsTransitivelyOn(String descendantId, String ancestorId) {
		if (descendantId.equals(ancestorId)) {
			return false;
		}
		for (PlannedFeature f : transitiveClosure(List.of(descendantId))) {
			if (f.id().equals(ancestorId)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Returns true if neither feature depends (directly or transitively) on the other.
	 */
	public boolean areIndependent(String idA, String idB) {
		if (idA.equals(idB)) {
			return false;
		}
		return !dependsTransitivelyOn(idA, idB) && !dependsTransitivelyOn(idB, idA);
	}

	/**
	 * Returns all features that directly list {@code featureId} in their {@code dependsOn}.
	 */
	public List<PlannedFeature> dependentsOf(String featureId) {
		List<PlannedFeature> result = new ArrayList<>();
		for (PlannedFeature f : features.values()) {
			if (f.dependsOn().contains(featureId)) {
				result.add(f);
			}
		}
		return List.copyOf(result);
	}
}
