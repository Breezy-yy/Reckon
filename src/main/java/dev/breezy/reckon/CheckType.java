package dev.breezy.reckon;

public enum CheckType {
	SPEED("Speed", false),
	HOVER("Hover", false),
	WATER_WALK("Jesus", false),
	CLIP("Clip", false),
	REACH("Reach", true),
	MULTI_TARGET("Multi-target", true);

	private final String label;
	private final boolean experimental;

	CheckType(String label, boolean experimental) {
		this.label = label;
		this.experimental = experimental;
	}

	public String label() {
		return label;
	}

	public boolean experimental() {
		return experimental;
	}

	public String tag() {
		return experimental ? "EXPERIMENTAL" : "SUSPICIOUS";
	}
}
