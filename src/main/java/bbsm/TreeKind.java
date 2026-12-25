package bbsm;

import java.util.List;

/** The trees of Galatea, and in which order their parts have to be cut. Any other order only gives half the logs. */
enum TreeKind {
	FIG("Fig", List.of("trunk", "branches"), 7, 9, 11, 16, 21, 26, 34, 42, 50, 62, 74, 86, 102, 118, 134, 154, 174, 194, 214, 234),
	MANGROVE("Mangrove", List.of("branches", "trunk", "roots"), 50, 55, 60, 75, 90, 105, 130, 155, 180, 230, 280, 330, 405, 480, 555, 655,
			755, 855, 955, 1055),
	HELIX("Helix", List.of("light logs", "red logs"), 150, 160, 170, 200, 230, 260, 320, 380, 440, 540, 640, 740, 890, 1040, 1190, 1390,
			1590, 1790, 1990, 2190);

	final String label;
	final List<String> steps;
	/** The Sweep it takes to cut one log at once, two logs, and so on. */
	private final int[] sweeps;

	TreeKind(String label, List<String> steps, int... sweeps) {
		this.label = label;
		this.steps = steps;
		this.sweeps = sweeps;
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

	/** Which of the {@link #steps} a block belongs to. */
	int step(String block, boolean upright) {
		return switch (this) {
			case FIG -> upright ? 0 : 1;
			case MANGROVE -> block.endsWith("roots") ? 2 : upright ? 1 : 0;
			case HELIX -> block.startsWith("stripped_birch") ? 0 : 1;
		};
	}

	int logsPerCut(int sweep) {
		int logs = 0;
		while (logs < sweeps.length && sweep >= sweeps[logs]) logs++;
		return Math.max(1, logs);
	}
}