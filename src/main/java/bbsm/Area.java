package bbsm;

import java.util.List;
import java.util.Set;

public enum Area {
	NONE, DWARVEN_MINES, BASE_CAMP, TUNNELS, MINESHAFT, MOONGLADE, TORRHUS;

	/** Places in the Dwarven Mines, for players whose tab list does not show the area. */
	private static final Set<String> DWARVEN_PLACES = Set.of("Dwarven Mines", "Dwarven Village", "Dwarven Tavern", "The Forge",
			"Forge Basin", "Upper Mines", "Royal Mines", "Rampart's Quarry", "Far Reserve", "Cliffside Veins", "Lava Springs",
			"Goblin Burrows", "The Mist", "Great Ice Wall", "The Great Ice Wall", "Divan's Gateway", "The Lift", "Gates to the Mines",
			"Palace Bridge", "Royal Palace", "Aristocrat Passage", "Hanging Court", "Grand Library", "Barracks of Heroes",
			"Miner's Guild", "C&C Minecarts Co.");

	/** Places on the other mining islands, for the same players. */
	private static final Set<String> MINING_PLACES = Set.of("Gold Mine", "Deep Caverns", "Gunpowder Mines", "Lapis Quarry", "Pigmen's Den",
			"Slimehill", "Diamond Reserve", "Obsidian Sanctuary", "Crystal Hollows", "Crystal Nucleus", "Jungle", "Mithril Deposits",
			"Goblin Holdout", "Precursor Remnants", "Magma Fields");

	/** Whether this is an island for mining. Elsewhere blocks that look like ore are only decoration, like the wither doors in dungeons. */
	public static boolean isMiningIsland(List<String> sidebar, List<String> tabList) {
		Area area = detect(sidebar, tabList);
		if (area != NONE) return !area.hasTrees();
		for (String line : tabList) {
			String text = AbilityTracker.clean(line);
			if (text.startsWith("Area:")) return MINING_PLACES.contains(text.substring(5).trim());
		}
		return sidebar.stream().map(AbilityTracker::clean).anyMatch(MINING_PLACES::contains);
	}

	/** Whether the guide lines lead to trees here. */
	public boolean hasTrees() {
		return this == MOONGLADE || this == TORRHUS;
	}

	/** Whether the guide lines lead to ore here. */
	public boolean hasLines() {
		return this == TUNNELS || this == MINESHAFT;
	}

	/** Reads the area from the sidebar and tab list text. */
	public static Area detect(List<String> sidebar, List<String> tabList) {
		boolean dwarven = false;
		for (String line : tabList) {
			String text = AbilityTracker.clean(line);
			if (!text.startsWith("Area:")) continue;
			if (text.contains("Mineshaft")) return MINESHAFT;
			if (text.contains("Torrhus Canyon")) return TORRHUS;
			if (text.contains("Moonglade Marsh") || text.contains("Galatea")) return MOONGLADE;
			if (text.contains("Dwarven Mines")) dwarven = true;
		}
		for (String line : sidebar) {
			String text = AbilityTracker.clean(line);
			if (text.equals("Glacite Mineshafts")) return MINESHAFT;
			if (text.equals("Glacite Tunnels") || text.equals("Great Glacite Lake")) return TUNNELS;
			if (text.equals("Dwarven Base Camp")) return BASE_CAMP;
			if (DWARVEN_PLACES.contains(text)) dwarven = true;
		}
		return dwarven ? DWARVEN_MINES : NONE;
	}
}
