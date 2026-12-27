package bbsm;

import static bbsm.Profile.AMBER;
import static bbsm.Profile.ARMOR;
import static bbsm.Profile.EQUIPMENT;
import static bbsm.Profile.FINE;
import static bbsm.Profile.FLAWLESS;
import static bbsm.Profile.JADE;
import static bbsm.Profile.PERFECT;
import static bbsm.Profile.TOPAZ;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Says which step of the mining guide a player is on and what to get next. The order is the guide's. */
final class Upgrades {
	private static final int SHOWN = 6, LAST_STEP = 8;
	/** The HOTM level that ends a step. */
	private static final Map<Integer, Integer> GOALS = Map.of(1, 1, 2, 4, 3, 5, 4, 7, 6, 10);

	private static final String DIVAN = "bin:DIVAN_HELMET + bin:DIVAN_CHESTPLATE + bin:DIVAN_LEGGINGS + bin:DIVAN_BOOTS";
	private static final String CHAMBERS = "2000 * buy:WORM_MEMBRANE + 20 * buy:GEMSTONE_MIXTURE + 500000";
	private static final String FLAWLESS_GEMS = "8 * buy:FLAWLESS_JADE_GEM + 8 * buy:FLAWLESS_AMBER_GEM + 4 * buy:FLAWLESS_TOPAZ_GEM";
	private static final String PENDANT = "bin:DIVAN_PENDANT + buy:PERFECT_JADE_GEM + buy:PERFECT_AMBER_GEM + 200 * buy:WORM_MEMBRANE"
			+ " + 2 * buy:GEMSTONE_MIXTURE + 50000";
	/** Breaking power 9 and more. */
	private static final String[] TUNNEL_DRILLS = {"kgr-12", "jasper drill", "dr-x555", "dr-x655", "divan's drill"};
	/** As good as the Titanium equipment, or better. */
	private static final String[] TITANIUM = {"titanium", "divan", "amber necklace", "sapphire cloak", "jade belt", "amethyst gauntlet", "handwarmers"};
	/** How many of them fit into the whole Divan set. */
	private static final int JADES = 8, AMBERS = 8, TOPAZES = 4;

	/**
	 * @param main its step is not over without it
	 * @param cost a formula like in {@link LiveNote}, or words
	 * @param percent a formula for what 1% more income costs, to sort the end game by. Null if it has a fixed place
	 * @param onDrill whether a drill has it, or null if it does not go on a drill
	 */
	record Upgrade(int step, int hotm, boolean main, String name, String cost, String why, String percent, Predicate<Profile> done,
			Predicate<Profile.Item> onDrill) {
		Upgrade(int step, int hotm, boolean main, String name, String cost, String why, String percent, Predicate<Profile> done) {
			this(step, hotm, main, name, cost, why, percent, done, null);
		}

		Upgrade(int step, int hotm, boolean main, String name, String cost, String why, Predicate<Profile> done) {
			this(step, hotm, main, name, cost, why, null, done);
		}

		boolean hasPrice() {
			return cost.contains("bin:") || cost.contains("buy:");
		}
	}

	/** Whether the Divan set is full of gemstones of at least that tier. */
	private static boolean divan(Profile profile, int tier) {
		return profile.gems(JADE, tier, "divan") >= JADES && profile.gems(AMBER, tier, "divan") >= AMBERS && profile.gems(TOPAZ, tier, "divan") >= TOPAZES;
	}

	/** Something for the best drill. Without a drill it is not missing. */
	private static Upgrade drill(int step, int hotm, boolean main, String name, String cost, String why, String percent, Predicate<Profile.Item> has) {
		return new Upgrade(step, hotm, main, name, cost, why, percent, profile -> profile.drill() == null || has.test(profile.drill()), has);
	}

	private static Upgrade enchantment(int step, boolean main, String name, int level, String cost, String why, String percent) {
		return drill(step, 1, main, name + " " + Map.of(3, "III", 4, "IV", 5, "V", 10, "X").get(level) + " on the drill", cost, why, percent,
				drill -> drill.enchantment(name.toLowerCase(Locale.ROOT)) >= level);
	}

	/** Whether the name has one of these words in it, such as the reforge. */
	private static boolean named(Profile.Item drill, String... words) {
		return Stream.of(words).anyMatch(drill.name()::contains);
	}

	private static Upgrade fourth(int step) {
		return core(step, 5, 3, "150k Mithril Powder", "A fourth commission at a time");
	}

	private static Upgrade core(int step, int hotm, int level, String cost, String why) {
		return new Upgrade(step, hotm, level == 3, "Core of the Mountain " + level, cost, why, profile -> profile.core(level));
	}

	private static Upgrade explorer(int step) {
		return new Upgrade(step, 6, true, "Great Explorer to the maximum", "Gemstone Powder", "Twice as many chests, and they open at once",
				// At the top, the tree is for mining and not for chests.
				profile -> profile.hotm >= 10 || profile.maxed("Great Explorer"));
	}

	private static Upgrade powderBuff(int step) {
		return new Upgrade(step, 7, true, "Powder Buff to the maximum", "Gemstone Powder", "More powder of every kind",
				profile -> profile.maxed("Powder Buff"));
	}

	private static final List<Upgrade> NORMAL = List.of(
			new Upgrade(2, 1, true, "Haste Artifact", "bin:HASTE_ARTIFACT", "175 speed with its Haste III", profile -> profile.has("haste artifact")),
			new Upgrade(2, 1, true, "Treasure Hoarder shards, 64 for level 10", "64 * buy:SHARD_TREASURE_HOARDER", "10% more HOTM XP for good",
					profile -> profile.hotm >= 10 || profile.attribute("Dwarven Training") >= 10),
			new Upgrade(2, 1, false, "Glacite armor with Fine gems", "bin:GLACITE_HELMET + bin:GLACITE_CHESTPLATE + bin:GLACITE_LEGGINGS + bin:GLACITE_BOOTS"
					+ " + 4 * buy:FINE_AMBER_GEM + 8 * buy:FINE_JADE_GEM + 20000", "152 speed, 80 Fortune. The best deal here",
					profile -> profile.pieces(ARMOR, "glacite", "sorrow", "yog", "divan") >= 4),
			new Upgrade(2, 2, false, "Mithril equipment", "bin:MITHRIL_NECKLACE + bin:MITHRIL_CLOAK + bin:MITHRIL_BELT + bin:MITHRIL_GAUNTLET",
					"80 speed, 20 Fortune", profile -> profile.pieces(EQUIPMENT, "mithril") >= 4 || profile.pieces(EQUIPMENT, TITANIUM) >= 4),
			new Upgrade(2, 2, false, "Mithril Drill SX-R226", "bin:MITHRIL_DRILL_1", "450 speed, 20% more Mithril Powder",
					profile -> profile.has("sx-r", "dr-x") || profile.has(TUNNEL_DRILLS)),
			new Upgrade(2, 3, false, "Mithril Drill SX-R326", "bin:MITHRIL_DRILL_2", "600 speed, 40% more Mithril Powder",
					profile -> profile.has("sx-r326", "dr-x") || profile.has(TUNNEL_DRILLS)),
			new Upgrade(2, 3, true, "Titanium equipment", "bin:TITANIUM_NECKLACE + bin:TITANIUM_CLOAK + bin:TITANIUM_BELT + bin:TITANIUM_GAUNTLET",
					"120 speed and 40 Fortune, more in the Dwarven Mines", profile -> profile.pieces(EQUIPMENT, TITANIUM) >= 4),
			new Upgrade(2, 1, false, "Legendary Mithril Golem, level 100", "bin:PET-MITHRIL_GOLEM-LEGENDARY-100",
					"200 speed on mithril, 20% more Mithril Powder", profile -> profile.pet("Mithril Golem", "legendary")),
			fourth(3),
			new Upgrade(3, 5, true, "Sorrow armor", "bin:SORROW_HELMET + bin:SORROW_CHESTPLATE + bin:SORROW_LEGGINGS + bin:SORROW_BOOTS",
					"200 speed, 80 Fortune", profile -> profile.pieces(ARMOR, "sorrow", "divan") >= 4),
			new Upgrade(3, 5, true, "Fine Amber and Jade in Sorrow", "4 * buy:FINE_AMBER_GEM + 84 * buy:FINE_JADE_GEM + 400000",
					"144 speed, 80 Fortune", profile -> profile.gems(JADE, FINE, "sorrow") >= 4 || profile.pieces(ARMOR, "divan") >= 4),
			new Upgrade(3, 5, true, "Topaz Drill KGR-12", "bin:GEMSTONE_DRILL_3", "Breaking power 9 for every gem and metal",
					profile -> profile.has(TUNNEL_DRILLS)),
			enchantment(3, true, "Fortune", 4, "buy:ENCHANTMENT_FORTUNE_4", "45 Fortune", null),
			enchantment(3, true, "Flowstate", 3, "buy:ENCHANTMENT_ULTIMATE_FLOWSTATE_3", "3 speed per block in a row, up to 600", null),
			enchantment(3, true, "Efficiency", 5, "Enchantment table", "110 speed", null),
			enchantment(3, true, "Lapidary", 5, "buy:ENCHANTMENT_LAPIDARY_5", "100 speed and 50 Fortune, only on gems", null),
			drill(4, 1, true, "Stellar on the drill", "buy:PETRIFIED_STARFALL + 250000", "40 speed, 25 Fortune", null,
					drill -> named(drill, "stellar", "glacial")),
			new Upgrade(4, 6, true, "Divan armor with all gem slots and Flawless gems", DIVAN + " + " + CHAMBERS + " + " + FLAWLESS_GEMS,
					"784 speed, 336 Fortune, 6.4 Pristine. Buy it all together", profile -> divan(profile, FINE)),
			explorer(5), powderBuff(5),
			core(6, 7, 7, "1.4M Mithril Powder", "Two tokens, more powder from gems"),
			core(8, 10, 10, "3M powder in all", "10% more mineshafts, two tokens"),
			new Upgrade(6, 7, false, "Common Scatha pet, level 100", "bin:PET-SCATHA-COMMON-100", "The pet for the tunnels",
					profile -> profile.pet("Scatha", "common")),
			new Upgrade(7, 8, false, "Legendary Glacite Golem, level 100", "bin:PET-GLACITE_GOLEM-LEGENDARY-100",
					"In mineshafts 100 Fortune and 1 Pristine per corpse", profile -> profile.pet("Glacite Golem", "legendary")),
			new Upgrade(8, 6, false, "Titanium Drill DR-X655", "bin:TITANIUM_DRILL_4", "Breaking power 9, 1,600 speed, 120 Fortune",
					profile -> profile.has("dr-x655", "divan's drill")),
			new Upgrade(8, 6, false, "Flawless gems in Divan", FLAWLESS_GEMS, "176 speed, 56 Fortune and 1.6 Pristine more than Fine",
					profile -> divan(profile, FLAWLESS)),
			enchantment(8, false, "Prismatic", 5, "buy:ENCHANTMENT_PRISTINE_5", "2.5 Pristine, so 17% more gems", "0.0571 * buy:ENCHANTMENT_PRISTINE_5"),
			enchantment(8, false, "Efficiency", 10, "5 * buy:SIL_EX", "100 speed. Five Silex after Efficiency V", "4 * buy:SIL_EX"),
			drill(8, 1, false, "Sunny Side Goblin Omelette in the drill", "bin:GOBLIN_OMELETTE_SUNNY_SIDE", "50 Fortune, but 4 times the fuel",
					"0.4 * bin:GOBLIN_OMELETTE_SUNNY_SIDE", drill -> drill.mentions("sunny side") || drill.mentions("blue cheese")),
			drill(8, 1, false, "Recombobulator on the drill", "buy:RECOMBOBULATOR_3000", "About 32 speed, 26 Fortune with Flawless gems",
					"0.5882 * buy:RECOMBOBULATOR_3000", Profile.Item::recombobulated),
			drill(8, 1, false, "Glacial on the drill, in place of Stellar", "buy:FRIGID_HUSK + 500000", "16 Fortune, and 2 more for every Cold",
					"0.4878 * buy:FRIGID_HUSK + 243900", drill -> named(drill, "glacial")),
			new Upgrade(8, 6, false, "Recombobulator on each Divan piece", "4 * buy:RECOMBOBULATOR_3000", "196 speed, 84 Fortune with Jaded and Flawless gems",
					"0.5924 * buy:RECOMBOBULATOR_3000", profile -> profile.recombobulated(ARMOR, "divan") >= 4),
			new Upgrade(8, 1, false, "Bejeweled Collar on your pet", "bin:BEJEWELED_COLLAR", "25 speed, 10 Fortune",
					"1.2308 * bin:BEJEWELED_COLLAR", profile -> profile.petHolds("bejeweled collar", "quick claw")),
			new Upgrade(8, 1, false, "Quick Claw on a level 100 pet", "bin:PET_ITEM_QUICK_CLAW", "25 speed and 40 Fortune more than the collar",
					"0.4324 * bin:PET_ITEM_QUICK_CLAW", profile -> profile.petHolds("quick claw")),
			new Upgrade(8, 1, false, "Flitter shards, 96 for level 10", "96 * buy:SHARD_FLITTER", "25 Mining Fortune",
					"76.8 * buy:SHARD_FLITTER", profile -> profile.attribute("Fortunate Miner") >= 10),
			new Upgrade(8, 1, false, "Miner Zombie shards, 96 for level 10", "96 * buy:SHARD_MINER_ZOMBIE", "30 Mining Speed",
					"256 * buy:SHARD_MINER_ZOMBIE", profile -> profile.attribute("Rotten Pickaxe") >= 10),
			new Upgrade(8, 6, false, "4 Perfect Topaz in Divan", "4 * buy:PERFECT_TOPAZ_GEM", "1.6 Pristine more than Flawless, so 11% more gems",
					"0.3566 * buy:PERFECT_TOPAZ_GEM", profile -> profile.gems(TOPAZ, PERFECT, "divan") >= TOPAZES),
			drill(8, 6, false, "Divan's Powder Coating on the drill", "buy:DIVAN_POWDER_COATING", "500 speed. Skip it if your drill has one",
					"0.16 * buy:DIVAN_POWDER_COATING", drill -> drill.mentions("powder coating")),
			new Upgrade(8, 7, false, "Epic Scatha, level 100", "bin:PET-SCATHA-EPIC-100", "100 Fortune on gems, with a drill",
					"0.2 * bin:PET-SCATHA-EPIC-100 - 0.2 * bin:PET-SCATHA-COMMON-100", profile -> profile.pet("Scatha", "epic")),
			drill(8, 6, false, "Amber-Polished Drill Engine", "bin:AMBER_POLISHED_DRILL_ENGINE", "600 speed, 100 Fortune",
					"0.0777 * bin:AMBER_POLISHED_DRILL_ENGINE", drill -> drill.mentions("amber-polished drill engine")),
			new Upgrade(8, 6, false, "8 Perfect Jade in Divan", "8 * buy:PERFECT_JADE_GEM", "104 Fortune more than Flawless",
					"1.5385 * buy:PERFECT_JADE_GEM", profile -> profile.gems(JADE, PERFECT, "divan") >= JADES),
			new Upgrade(8, 8, false, "Dwarven Handwarmers", "bin:DWARVEN_HANDWARMERS", "15 speed and 20 Fortune more than Titanium, 5 Cold Resistance",
					"0.8408 * bin:DWARVEN_HANDWARMERS", profile -> profile.has("handwarmers")),
			new Upgrade(8, 6, false, "8 Perfect Amber in Divan", "8 * buy:PERFECT_AMBER_GEM", "176 speed more than Flawless",
					"3.6364 * buy:PERFECT_AMBER_GEM", profile -> profile.gems(AMBER, PERFECT, "divan") >= AMBERS),
			new Upgrade(8, 10, false, "Pendant of Divan with Perfect gems", PENDANT, "150 speed and 55 Fortune more than Titanium",
					"0.1536 * pendant", profile -> profile.has("pendant of divan")),
			new Upgrade(8, 7, false, "Divan's Drill", "bin:DIVAN_DRILL", "200 speed and 30 Fortune more than the DR-X655",
					"0.2477 * bin:DIVAN_DRILL - 0.2477 * bin:TITANIUM_DRILL_4", profile -> profile.has("divan's drill")));

	private static final List<Upgrade> IRONMAN = List.of(
			new Upgrade(2, 1, false, "Mithril Golem pet", "256 Mithril, an Enchanted Egg", "200 speed on mithril at level 100",
					profile -> profile.pet("Mithril Golem", "common")),
			new Upgrade(2, 2, false, "Bandaged Mithril Pickaxe", "Your Fractured one, 2 Enchanted Mithril", "Good enough until the Jungle Pickaxe",
					profile -> profile.has("bandaged", "jungle pickaxe", "sx-r", "dr-x") || profile.has(TUNNEL_DRILLS)),
			new Upgrade(2, 2, true, "Mithril equipment", "4 Speckled pieces, 12 Enchanted Mithril, the forge", "80 speed, 20 Fortune",
					profile -> profile.pieces(EQUIPMENT, "mithril") >= 4 || profile.pieces(EQUIPMENT, TITANIUM) >= 4),
			new Upgrade(2, 2, false, "Quick Forge to the maximum", "94k Mithril Powder", "The forge is 30% faster", profile -> profile.maxed("Quick Forge")),
			new Upgrade(2, 2, true, "Haste Artifact", "384 Enchanted Cobblestone in all, Cobblestone VIII", "175 speed",
					profile -> profile.has("haste artifact")),
			new Upgrade(2, 2, false, "Bejeweled Collar on your pet", "A Bejeweled Handle, 4 Refined Mithril, the forge", "25 speed, 10 Fortune",
					profile -> profile.petHolds("bejeweled collar", "quick claw")),
			new Upgrade(3, 4, true, "Jungle Pickaxe", "200 Sludge Juice, then pay Odawa", "330 speed, more Sludge Juice",
					profile -> profile.has("jungle pickaxe") || profile.has(TUNNEL_DRILLS)),
			new Upgrade(3, 4, true, "Yog armor", "160 Yoggie, Flamebreaker armor, 276,480 Hard Stone in all", "The armor until Divan, up to 712 speed",
					profile -> profile.pieces(ARMOR, "yog", "divan") >= 4),
			new Upgrade(3, 4, true, "Topaz in every Yog piece", "Rough Topaz from the Yogs, Fine later", "One in each piece doubles your gems",
					profile -> profile.gems(TOPAZ, 0, "yog", "divan") >= 4),
			fourth(4), explorer(4), powderBuff(4),
			core(6, 7, 7, "1.4M Mithril Powder", "Two tokens, more powder from gems"),
			core(8, 10, 10, "3M powder in all", "10% more mineshafts, two tokens"),
			new Upgrade(4, 3, false, "Mithril Drill SX-R226", "3 Refined Mithril, 1 Refined Diamond, 5 Glacite Jewels, 10 Treasurite",
					"The first part of the big drills", profile -> profile.has("sx-r", "dr-x")),
			new Upgrade(4, 5, false, "Titanium Drill DR-X355", "8 Refined Mithril, 8 Refined Titanium, 7 Refined Diamond, 35 Glacite Jewels",
					"Breaking power 7, 700 speed", profile -> profile.has("dr-x")),
			new Upgrade(5, 5, false, "Titanium Drill DR-X455", "25 Refined Mithril, 17 Refined Titanium, 15 Refined Diamond, 25 Glacite Jewels",
					"Breaking power 8, 900 speed", profile -> profile.has("dr-x455", "dr-x555", "dr-x655")),
			new Upgrade(5, 5, true, "Titanium Drill DR-X555", "50 Refined Mithril, 26 Refined Titanium, 30 Refined Diamond, 50 Glacite Jewels, 20 Plasma",
					"Breaking power 9 opens the tunnels", profile -> profile.has(TUNNEL_DRILLS)),
			enchantment(5, true, "Efficiency", 5, "Enchantment table", "110 speed", null),
			enchantment(5, true, "Flowstate", 3, "Four Flowstate I from events in the Dwarven Mines", "3 speed per block in a row, up to 600", null),
			enchantment(5, true, "Fortune", 4, "3 books from Crystal Nucleus runs", "45 Fortune", null),
			enchantment(5, true, "Lapidary", 5, "16 books from Crystal Nucleus runs", "100 speed and 50 Fortune, only on gems", null),
			new Upgrade(5, 6, true, "Divan armor with Topaz and Jade", "24 Divan Fragments, 40 Gemstone Mixtures, 4 Flawless Ruby, Chambers for the slots",
					"Beats a finished Yog as soon as Topaz and Jade are in",
					profile -> profile.gems(TOPAZ, FINE, "divan") >= TOPAZES && profile.gems(JADE, FINE, "divan") >= JADES),
			new Upgrade(6, 7, false, "Glacite Golem pet", "64 Enchanted Glacite, a Super Enchanted Egg", "10 Cold Resistance, in mineshafts Fortune and Pristine",
					profile -> profile.pet("Glacite Golem", "common")),
			new Upgrade(6, 8, false, "Dwarven Handwarmers", "An Umber and a Tungsten Plate, a Flawless Jade and Amber",
					"45 speed, 30 Fortune, 5 Cold Resistance", profile -> profile.has("handwarmers")),
			new Upgrade(8, 6, false, "Titanium Drill DR-X655", "50 Refined Mithril, 42 Refined Titanium, 15 Refined Diamond, 50 Glacite Jewels, 16 Gemstone Mixtures",
					"1,600 speed, 120 Fortune", profile -> profile.has("dr-x655", "divan's drill")),
			new Upgrade(8, 6, false, "Flawless gems in Divan", "80 Fine gems each. Topaz, then Jade, then Amber", "More speed, Fortune and Pristine",
					profile -> divan(profile, FLAWLESS)),
			drill(8, 3, false, "Stellar on the drill", "A Petrified Starfall from the forge", "40 speed, 25 Fortune", null,
					drill -> named(drill, "stellar", "glacial")),
			enchantment(8, false, "Prismatic", 5, "16 books, each from 24 Paper and 40 Fine Topaz", "2.5 Pristine, so 17% more gems", null),
			drill(8, 7, false, "Glacial on the drill, in place of Stellar", "A Frigid Husk from the forge, Glacite V", "16 Fortune, and 2 more for every Cold",
					null, drill -> named(drill, "glacial")),
			drill(8, 1, false, "Recombobulator on the drill", "Dungeon chests", "About 32 speed, 26 Fortune with Flawless gems", null, Profile.Item::recombobulated),
			drill(8, 9, false, "Amber-Polished Drill Engine", "The Sapphire one, 5 Drill Motors, 16 Precursor Apparatus, 5 Perfect Amber, 32 Plasma",
					"600 speed, 100 Fortune", null, drill -> drill.mentions("amber-polished drill engine")),
			drill(8, 8, false, "Perfectly-Cut Fuel Tank", "The Gemstone one, 25 Gemstone Mixtures, 16 Precursor Apparatus, 32 Plasma",
					"10% shorter ability cooldown", null, drill -> drill.mentions("perfectly-cut fuel tank")),
			new Upgrade(8, 7, false, "Scatha pet", "Worms in the Crystal Hollows", "The best pet outside of mineshafts", profile -> profile.pet("Scatha", "common")),
			new Upgrade(8, 10, false, "Perfect gems in Divan", "100 Flawless gems and a Crystal for each", "176 speed, 104 Fortune, 1.6 Pristine more",
					profile -> divan(profile, PERFECT)),
			new Upgrade(8, 10, false, "Pendant of Divan", "A week in the forge", "150 speed and 55 Fortune more than Titanium",
					profile -> profile.has("pendant of divan")));

	private Upgrades() {}

	private static List<Upgrade> of(Profile profile) {
		return profile.ironman ? IRONMAN : NORMAL;
	}

	/** 0 if the step does not end with a HOTM level. Step 3 on Ironman is only about Yog armor. */
	private static int goal(Profile profile, int step) {
		return profile.ironman && step == 3 ? 0 : GOALS.getOrDefault(step, 0);
	}

	/** The first step that is not over. With a high HOTM level the early ones don't matter any more. One past the last if all is done. */
	static int step(Profile profile) {
		int hotm = profile.hotm;
		for (int step = hotm >= 8 ? 6 : hotm >= 6 ? 4 : hotm >= 4 ? 3 : hotm >= 1 ? 2 : 1; step <= LAST_STEP; step++) {
			int at = step;
			if (hotm < goal(profile, step)) return step;
			if (of(profile).stream().anyMatch(upgrade -> upgrade.step == at && (upgrade.main || at == LAST_STEP) && !upgrade.done.test(profile))) return step;
		}
		return LAST_STEP + 1;
	}

	/** What is missing, the next one first. What needs a higher HOTM level comes after the rest. */
	static List<Upgrade> missing(Profile profile, Prices prices) {
		int step = step(profile);
		Comparator<Upgrade> locked = Comparator.comparing(upgrade -> upgrade.hotm > profile.hotm);
		return of(profile).stream().filter(upgrade -> (upgrade.main || upgrade.step >= step) && !upgrade.done.test(profile))
				.sorted(locked.thenComparing(order(prices))).toList();
	}

	/** By the steps of the guide, and in the end game by what 1% more costs today. */
	private static Comparator<Upgrade> order(Prices prices) {
		LiveNote sums = new LiveNote("%%\npendant = " + PENDANT + "\n%%\n", prices);
		return Comparator.comparing(Upgrade::step).thenComparingDouble(upgrade -> {
			if (upgrade.percent == null) return 0;
			double value = sums.value(upgrade.percent);
			// Without a price it keeps its place behind those that have one.
			return Double.isNaN(value) ? Double.MAX_VALUE : value;
		});
	}

	/**
	 * What is missing on a drill, written like a note of the guide. Needs no profile.
	 *
	 * @param drill or null if the player has none with them
	 * @param name as the game shows it
	 */
	static String drillPage(Profile.Item drill, String name, boolean ironman, Prices prices) {
		if (drill == null) return "## Your drill\n\nYou have no drill with you. Put it in your inventory and open this page again, then you see what it is missing.\n\n";
		boolean big = named(drill, TUNNEL_DRILLS);
		List<Upgrade> missing = (ironman ? IRONMAN : NORMAL).stream()
				.filter(upgrade -> upgrade.onDrill != null && (big || upgrade.main) && !upgrade.onDrill.test(drill)).sorted(order(prices)).toList();
		StringBuilder page = new StringBuilder("## Your drill: ").append(LiveNote.clean(name)).append("\n\n");
		if (missing.isEmpty()) page.append(big ? "It has everything in the guide.\n" : "It has all the cheap things.\n");
		else {
			page.append("| Missing | ").append(ironman ? "Needs" : "Costs").append(" | Gives |\n| --- | --- | --- |\n");
			for (Upgrade upgrade : missing) {
				page.append("| ").append(String.join(" | ", upgrade.name.replaceFirst(" (on|in) the drill", ""), cost(upgrade), upgrade.why)).append(" |\n");
			}
		}
		return page.append(big ? "\n" : "\nDon't buy the expensive things for this drill. Wait until you have one with breaking power 9.\n\n").toString();
	}

	/**
	 * The whole page, written like a note of the guide.
	 *
	 * @param title the name of a step of the guide
	 */
	static String page(Profile profile, Prices prices, Function<Integer, String> title) {
		int step = step(profile);
		List<Upgrade> missing = missing(profile, prices);
		StringBuilder page = new StringBuilder();
		if (!profile.inventoryOpen) {
			page.append("> [!warning] SkyCrypt can't see your items\n> Turn on the inventory API in SkyBlock: menu, Settings, Personal, API Settings.\n\n");
		}
		if (step > LAST_STEP) page.append("> [!tip] Max setup\n> You have everything in the guide.\n\n");
		else {
			page.append("> [!tip] You are on ").append(title.apply(step)).append("\n");
			int goal = goal(profile, step);
			page.append(profile.hotm < goal ? "> **Goal:** HOTM " + goal + ". You are HOTM " + profile.hotm + ".\n\n"
					: "> You are HOTM " + profile.hotm + ".\n\n");
		}
		List<Upgrade> open = missing.stream().filter(upgrade -> upgrade.hotm <= profile.hotm).toList();
		if (!open.isEmpty()) {
			Upgrade next = open.getFirst();
			page.append("## Next upgrade: ").append(next.name).append("\n\n> **").append(next.hasPrice() ? "Costs" : "Needs").append(":** ")
					.append(cost(next)).append(next.hasPrice() ? money(next.cost, profile, prices) : "").append("\n> **Gives:** ").append(next.why).append("\n\n");
		} else if (step <= LAST_STEP) page.append("## Next: more HOTM XP\n\nYou have all the gear for your HOTM level. Do your commissions.\n\n");
		List<Upgrade> later = missing.stream().skip(open.isEmpty() ? 0 : 1).limit(SHOWN).toList();
		if (!later.isEmpty()) {
			page.append("## After that\n\n| Upgrade | HOTM | ").append(profile.ironman ? "Needs" : "Costs").append(" | Gives |\n| --- | --- | --- | --- |\n");
			for (Upgrade upgrade : later) {
				page.append("| ").append(String.join(" | ", upgrade.name, "" + upgrade.hotm, cost(upgrade), upgrade.why)).append(" |\n");
			}
		}
		return page.append("\n## What the mod knows about you\n\n").append(seen(profile)).toString();
	}

	private static String cost(Upgrade upgrade) {
		return upgrade.hasPrice() ? "unknown%%=" + upgrade.cost + "%%" : upgrade.cost;
	}

	/** @param cost a formula */
	static String money(String cost, Profile profile, Prices prices) {
		if (profile.coins <= 0) return "";
		double left = new LiveNote("", prices).value(cost) - profile.coins;
		return Double.isNaN(left) ? "" : left <= 0 ? ". You have enough coins" : ". You need " + MoneyTracker.coins(left) + " more";
	}

	/** So that the player can tell if something was read wrong. */
	private static String seen(Profile profile) {
		List<String> lines = new ArrayList<>();
		lines.add("**Profile:** " + (profile.ironman ? "Ironman" : "Normal") + ", HOTM " + profile.hotm + ", Core of the Mountain " + profile.coreOfTheMountain);
		// The game's own menus do not say it.
		boolean powder = profile.mithril + profile.gemstone + profile.glacite > 0;
		if (powder) lines.add("**Powder in all:** " + MoneyTracker.coins(profile.mithril) + " Mithril, " + MoneyTracker.coins(profile.gemstone) + " Gemstone, "
				+ MoneyTracker.coins(profile.glacite) + " Glacite");
		lines.add("**Armor:** " + sets(profile, ARMOR, "Divan", "Yog", "Sorrow", "Glacite", "Lapis"));
		String gems = Stream.of("Jade " + JADE, "Amber " + AMBER, "Topaz " + TOPAZ).map(gem -> {
			char icon = gem.charAt(gem.length() - 1);
			int perfect = profile.gems(icon, PERFECT, "divan"), flawless = profile.gems(icon, FLAWLESS, "divan") - perfect;
			return gem.substring(0, gem.length() - 2) + " " + perfect + " Perfect, " + flawless + " Flawless, "
					+ (profile.gems(icon, 0, "divan") - perfect - flawless) + " lower";
		}).collect(Collectors.joining(". "));
		if (profile.pieces(ARMOR, "divan") > 0) lines.add("**Gems in Divan:** " + gems);
		lines.add("**Equipment:** " + sets(profile, EQUIPMENT, "Divan", "Titanium", "Mithril"));
		lines.add("**Best drill:** " + Stream.concat(Profile.DRILLS.stream(), Stream.of("Jungle Pickaxe"))
				.filter(name -> profile.has(name.toLowerCase(Locale.ROOT))).findFirst().orElse("none"));
		String pets = profile.pets.stream().filter(Profile.Pet::isForMining).limit(5)
				.map(pet -> LiveNote.clean(pet.rarityName() + " " + pet.name()).trim() + " " + pet.level()).collect(Collectors.joining(", "));
		lines.add("**Mining pets:** " + (pets.isEmpty() ? "none" : pets));
		if (powder && profile.hotm >= 2) lines.add("**Forge:** " + profile.forging + " of " + Math.min(7, profile.hotm) + " slots in use");
		return lines.stream().map(line -> "- " + line + "\n").collect(Collectors.joining());
	}

	private static String sets(Profile profile, List<String> slots, String... names) {
		String found = Stream.of(names).filter(name -> profile.pieces(slots, name.toLowerCase(Locale.ROOT)) > 0)
				.map(name -> profile.pieces(slots, name.toLowerCase(Locale.ROOT)) + " " + name).collect(Collectors.joining(", "));
		return found.isEmpty() ? "none" : found;
	}
}
