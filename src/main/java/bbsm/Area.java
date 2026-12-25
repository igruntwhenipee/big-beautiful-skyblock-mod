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
