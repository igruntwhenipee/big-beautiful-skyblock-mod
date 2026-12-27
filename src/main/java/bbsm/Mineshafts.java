package bbsm;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;

/** Published positions per mineshaft layout. The sidebar shows the layout, for example "RUBY_2". */
public final class Mineshafts {
	private static final Pattern LAYOUT = Pattern.compile("\\b([A-Z]{4}_[12CL])\\b");
	private static final int NEVER = 99;

	/**
	 * @param glass the color of its blocks
	 * @param corpses with fewer corpses than this, looking for the next mineshaft pays more than mining this one
	 */
	record Gem(String name, String glass, int corpses) {}

	enum Answer { MINE, SKIP, CHECK }

	/** Whether a mineshaft is worth mining, and why. */
	record Verdict(Answer answer, String why) {}

	/** Mineshafts without gemstones. Fairy and Littlefoot have their own texts. */
	private static final Map<String, String> METALS = Map.of("TITA", "Titanium", "TUNG", "Tungsten", "UMBE", "Umber");

	/** The corpse numbers are from the Mining Cult Discord. Where its players disagree, the higher one is used. Only changed by the in-game test. */
	static final Map<String, Gem> GEMS = new HashMap<>(Map.ofEntries(Map.entry("AMBE", new Gem("Amber", "orange", 4)),
			Map.entry("AMET", new Gem("Amethyst", "purple", 4)), Map.entry("AQUA", new Gem("Aquamarine", "blue", 3)),
			Map.entry("CITR", new Gem("Citrine", "brown", 3)), Map.entry("JADE", new Gem("Jade", "lime", 4)),
			Map.entry("JASP", new Gem("Jasper", "magenta", 2)), Map.entry("ONYX", new Gem("Onyx", "black", 3)),
			Map.entry("OPAL", new Gem("Opal", "white", NEVER)), Map.entry("PERI", new Gem("Peridot", "green", 3)),
			Map.entry("RUBY", new Gem("Ruby", "red", NEVER)), Map.entry("SAPP", new Gem("Sapphire", "light_blue", 4)),
			Map.entry("TOPA", new Gem("Topaz", "yellow", 4))));

	private final Map<String, List<BlockPos>> ores;
	private final Map<String, List<BlockPos>> corpses;

	public Mineshafts(List<String> oreLines, List<String> corpseLines) {
		ores = read(oreLines);
		corpses = read(corpseLines);
	}

	private static Map<String, List<BlockPos>> read(List<String> lines) {
		Map<String, List<BlockPos>> result = new HashMap<>();
		for (String line : lines) {
			String[] parts = line.split(" ");
			result.computeIfAbsent(parts[0], key -> new ArrayList<>()).add(new BlockPos(Integer.parseInt(parts[1]),
					Integer.parseInt(parts[2]), Integer.parseInt(parts[3])));
		}
		return result;
	}

	/** The layout named in the sidebar, or an empty string. */
	public static String layout(List<String> sidebar) {
		for (String line : sidebar) {
			Matcher matcher = LAYOUT.matcher(AbilityTracker.clean(line));
			if (matcher.find()) return matcher.group(1);
		}
		return "";
	}

	/** Gemstone veins. All crystal layouts share one map. */
	public List<BlockPos> ores(String layout) {
		return ores.getOrDefault(layout.endsWith("_C") ? "CRYSTAL" : layout, List.of());
	}

	public List<BlockPos> corpses(String layout) {
		return corpses.getOrDefault(layout, List.of());
	}

	/** The gemstone of a mineshaft, or null if it has none. */
	static Gem gem(String layout) {
		return layout.length() < 4 ? null : GEMS.get(layout.substring(0, 4));
	}

	/**
	 * Whether to mine the gemstones.
	 *
	 * @param corpses how many the player can open in this mineshaft, or -1 if unknown
	 * @param keys whether the player opens the ones that need a key. Without them, one less is enough.
	 */
	public static boolean hasGoodGems(String layout, int corpses, boolean keys) {
		Gem gem = gem(layout);
		return gem != null && gem.corpses < NEVER && (corpses < 0 || corpses >= gem.corpses - (keys ? 0 : 1));
	}

	/**
	 * What to tell the player on entering. Null if the layout is unknown.
	 *
	 * @param corpses like in {@link #hasGoodGems}
	 * @param vanguardKey what a Skeleton Key costs, or 0 or less if unknown
	 */
	static Verdict verdict(String layout, int corpses, boolean keys, double vanguardKey) {
		Gem gem = gem(layout);
		if (gem == null) {
			String metal = layout.length() < 4 ? null : METALS.get(layout.substring(0, 4));
			if (metal != null) return new Verdict(Answer.SKIP, metal + " gives less money. Open the Lapis corpses, then leave.");
			if (layout.startsWith("FAIR")) {
				return new Verdict(Answer.SKIP, "No gems, only a Vanguard corpse." + (vanguardKey > 0 ? " Its key costs " + MoneyTracker.coins(vanguardKey) + "." : ""));
			}
			return layout.startsWith("LITT") ? new Verdict(Answer.SKIP, "No gems, only Littlefoot.") : null;
		}
		if (gem.corpses == NEVER) return new Verdict(Answer.SKIP, gem.name + " gives too little money. Open the Lapis corpses, then leave.");
		String worth = gem.name + (gem.corpses <= 2 ? " is the best gem. " : gem.corpses == 3 ? " is a good gem. " : " is a weak gem. ");
		int needed = gem.corpses - (keys ? 0 : 1);
		String kind = keys ? "" : "Lapis ";
		if (corpses < 0) return new Verdict(Answer.CHECK, worth + "Mine it if you find " + count(needed, kind) + " or more.");
		return corpses >= needed ? new Verdict(Answer.MINE, worth + count(corpses, kind) + ", " + needed + (needed == 1 ? " is" : " are") + " enough.")
				: new Verdict(Answer.SKIP, worth + count(corpses, kind) + ", it needs " + needed + "." + (corpses > 0 ? " Open them, then leave." : ""));
	}

	private static String count(int corpses, String kind) {
		return corpses + " " + kind + (corpses == 1 ? "corpse" : "corpses");
	}

	/** What to call any mineshaft. */
	static String name(String layout) {
		if (gem(layout) != null) return gem(layout).name;
		String start = layout.length() < 4 ? layout : layout.substring(0, 4);
		return switch (start) {
			case "FAIR" -> "Fairy";
			case "LITT" -> "Littlefoot";
			default -> METALS.getOrDefault(start, layout);
		};
	}

	public static String gemName(String layout) {
		Gem gem = gem(layout);
		return gem == null ? "Gemstone" : gem.name;
	}
}