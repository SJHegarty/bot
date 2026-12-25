package deltavcs.model;

/**
 * Classification of a planned feature in the project Feature DAG.
 */
public enum FeatureType {
	FOUNDATION("Foundation"),
	FEATURE("Feature"),
	UI("UI"),
	ENGINE("Engine"),
	TOOLING("Tooling"),
	REFACTOR("Refactor");

	private final String label;

	FeatureType(String label) {
		this.label = label;
	}

	public String label() {
		return label;
	}
}
