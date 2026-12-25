package deltavcs.model;

/**
 * Classification of a feature or subfeature in the DeltaVCS DAG and project Feature DAG.
 */
public enum FeatureType {
	FOUNDATION("Foundation"),
	FEATURE("Feature"),
	UI("UI"),
	ENGINE("Engine"),
	TOOLING("Tooling"),
	REFACTOR("Refactor"),
	BUG_FIX("Bug Fix");

	private final String label;

	FeatureType(String label) {
		this.label = label;
	}

	public String label() {
		return label;
	}
}
