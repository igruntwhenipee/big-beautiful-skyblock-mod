package bbsm;

/** The trees of Galatea. */
enum TreeKind {
	FIG("Fig"), MANGROVE("Mangrove"), HELIX("Helix");

	final String label;

	TreeKind(String label) {
		this.label = label;
	}

	/** The tree a block belongs to by its name, or null. */
	static TreeKind of(String block) {
		return switch (block) {
			case "stripped_spruce_wood", "stripped_spruce_log" -> FIG;
			case "mangrove_wood", "mangrove_log", "mangrove_roots", "muddy_mangrove_roots" -> MANGROVE;
			case "stripped_birch_wood", "stripped_birch_log", "stripped_mangrove_wood", "stripped_mangrove_log" -> HELIX;
			default -> null;
		};
	}
}