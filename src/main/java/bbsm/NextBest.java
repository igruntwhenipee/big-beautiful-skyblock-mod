package bbsm;

import static bbsm.Profile.ARMOR;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * What to get next for foraging, combat and dungeons, in the order of their guides. Mining has {@link Upgrades}.
 * What the mod can't see on an item or in a menu is not in here, or it would tell players to get what they have.
 */
final class NextBest {
	private static final int SHOWN = 6;
	private static final Pattern SLAYER = Pattern.compile("(\\w+) Slayer (\\d+)");
	private static final String[] CLEAVERS = {"super cleaver", "hyper cleaver", "giant cleaver"},
			BIG_SWORDS = {"bouquet of lies", "giant's sword", "dark claymore", "hyperion", "valkyrie", "scylla", "astraea", "terminator"};
	private static final String[] GOOD_ARMOR = {"dragon", "shadow assassin", "final destination", "mastiff", "necron", "storm", "goldor", "maxor"};
	private static final String[] WITHER = {"necron", "storm", "goldor", "maxor"};
	/** These kill the lower slayer bosses without any help. */
	private static final String[] TOP = {"hyperion", "valkyrie", "scylla", "astraea", "dark claymore"};
	/** One name for every slot of an armor whose pieces have names of their own, with what replaces it. */
	private static final String[] CANOPY = {"canopy mask,fig cap,helix helmet", "canopy shirt,figmail,helix chestplate",
			"canopy pants,fig trousers,helix leggings", "canopy sandals,fig striders,helix boots"},
			FIG = {"fig cap,helix helmet", "figmail,helix chestplate", "fig trousers,helix leggings", "fig striders,helix boots"},
			HELIX = {"helix helmet", "helix chestplate", "helix leggings", "helix boots"},
			MASTIFF = {"mastiff crown", "mastiff chestplate", "mastiff leggings", "mastiff boots"};
	private static final String[] AXES = {"helix chopper", "figstone splitter", "fig hew", "treecapitator"};
	private static final String FORAGING_PETS = "Ocelot|Frog|Sloth|Jade Dragon";

	/** The classes of dungeons, in the order of the button. */
	static final List<String> CLASSES = List.of("Berserk", "Archer", "Mage", "Tank", "Healer");

	/** A page of upgrades. */
	enum Skill {
		FORAGING(Config.FORAGING, List.of("Stats & Equipment", "Pets", "Accessory Bag", "Attribute Menu"),
				"Agatha's Power, Miria's Power, boosters, gem slots and Rosemary's shop. They are worth it, look into the Foraging Guide."),
		COMBAT(Config.COMBAT_GUIDE, List.of("Stats & Equipment"), "Your Accessory Power. Endermen need a lot of it, look into the Combat Guide."),
		DUNGEONS(Config.DUNGEON_GUIDE, List.of("Stats & Equipment"),
				"Your Accessory Power and your Catacombs level. Get 250 Accessory Power before your first run, it matters more than any sword."),
		MASTER(Config.DUNGEON_GUIDE, List.of("Stats & Equipment", "Pets"),
				"Your Accessory Power, your Catacombs level, and the stars and gems on your gear. Have 800 Accessory Power for M1, 1,000 for M4, 1,200 for M6 and 1,400 for M7.");

		/** The tab with the guide that this follows. */
		final String guide;
		/** What has to be opened once, see {@link Gear#toOpen}. */
		final List<String> menus;
		final String unseen;

		Skill(String guide, List<String> menus, String unseen) {
			this.guide = guide;
			this.menus = menus;
			this.unseen = unseen;
		}

		/** Null for any other tab. */
		static Skill of(String tab) {
			return switch (tab) {
				case Config.NEXT_FORAGING -> FORAGING;
				case Config.NEXT_COMBAT -> COMBAT;
				case Config.NEXT_DUNGEONS -> DUNGEONS;
				default -> null;
			};
		}
	}

	/**
	 * @param step of the guide
	 * @param classes the first letters of the dungeon classes it is for, or empty for all
	 * @param needs a level like "Zombie Slayer 3", or empty
	 * @param cost a formula like in {@link LiveNote}, or words
	 */
	record Goal(int step, String classes, String name, String needs, String cost, String gives, Predicate<Profile> done) {
		boolean hasPrice() {
			return cost.contains("bin:") || cost.contains("buy:");
		}
	}

	private NextBest() {}

	// ---- What counts as done ----

	private static Goal goal(int step, String name, String needs, String cost, String gives, Predicate<Profile> done) {
		return new Goal(step, "", name, needs, cost, gives, done);
	}

	/** @param owned any of these is as good, or better */
	private static Goal item(int step, String name, String needs, String cost, String gives, String... owned) {
		return goal(step, name, needs, cost, gives, profile -> profile.has(owned));
	}

	private static Goal of(String classes, Goal goal) {
		return new Goal(goal.step, classes, goal.name, goal.needs, goal.cost, goal.gives, goal.done);
	}

	/** The same things as in another list, but for a later step. */
	private static Stream<Goal> again(List<Goal> list, int step, String... names) {
		return Stream.of(names).flatMap(name -> list.stream().filter(goal -> goal.name.equals(name)))
				.map(goal -> new Goal(step, goal.classes, goal.name, goal.needs, goal.cost, goal.gives, goal.done));
	}

	private static Predicate<Profile> starred(String name) {
		return profile -> profile.items.stream().anyMatch(item -> item.name().contains(name) && fiveStars(item));
	}

	private static Predicate<Profile> whole(String[] slots) {
		return profile -> Stream.of(slots).allMatch(slot -> profile.has(slot.split(",")));
	}

	/** Whatever class it is for, wither armor beats all armor before it. */
	private static Predicate<Profile> orWither(String... sets) {
		return pieces(3, sets).or(pieces(3, WITHER));
	}

	private static String[] orTop(String... names) {
		return Stream.concat(Stream.of(names), Stream.of(TOP)).toArray(String[]::new);
	}

	private static Predicate<Profile> pieces(int count, String... sets) {
		return profile -> profile.pieces(ARMOR, sets) >= count;
	}

	/** Something on the best axe. Without an axe it is not missing. */
	private static Predicate<Profile> onAxe(Predicate<Profile.Item> has) {
		return profile -> {
			Profile.Item axe = axe(profile);
			return axe == null || has.test(axe);
		};
	}

	private static Profile.Item axe(Profile profile) {
		for (String name : AXES) for (Profile.Item item : profile.items) if (item.name().contains(name) && !item.lore().isEmpty()) return item;
		return null;
	}

	/** Something on all four pieces of foraging armor. Without Fig or Helix Armor it is too early for it. */
	private static Predicate<Profile> onArmor(Predicate<Profile.Item> has) {
		return whole(FIG).negate().or(profile -> Stream.of(FIG).allMatch(slot -> Stream.of(slot.split(","))
				.anyMatch(name -> profile.items.stream().anyMatch(item -> item.name().contains(name) && has.test(item)))));
	}

	private static boolean fiveStars(Profile.Item item) {
		return item.name().chars().filter(letter -> letter == '\u272a').count() >= 5;
	}

	private static Goal shard(int step, int count, String shard, String attribute, String needs, String gives) {
		return goal(step, count + " " + shard + " shards", needs, count + " * buy:SHARD_" + shard.toUpperCase(Locale.ROOT), gives,
				profile -> profile.attribute(attribute) >= 10);
	}

	private static boolean heldByPet(Profile profile, String item) {
		List<Profile.Pet> pets = profile.pets.stream().filter(pet -> pet.name().matches(".*(" + FORAGING_PETS + ").*") && pet.held() != null).toList();
		return pets.isEmpty() || pets.stream().anyMatch(pet -> pet.held().contains(item));
	}

	private static String set(String id) {
		return "bin:" + id + "_HELMET + bin:" + id + "_CHESTPLATE + bin:" + id + "_LEGGINGS + bin:" + id + "_BOOTS";
	}

	// ---- Foraging ----

	private static final List<Goal> FORAGING_NORMAL = List.of(
			item(1, "Treecapitator", "", "bin:TREECAPITATOR_AXE", "25 Sweep, and 100 Fortune in The Park", AXES),
			goal(1, "Epic Ocelot pet", "", "bin:PET-OCELOT-EPIC", "Up to 30% more Foraging XP", profile -> profile.pet("Ocelot", "epic")),
			goal(2, "Canopy Armor", "Foraging 12", "500k coins, from Amaury", "24 Sweep", whole(CANOPY)),
			item(2, "Mangrove Locket", "Foraging 12", "bin:MANGROVE_LOCKET", "1 Sweep, 5 Fortune", "mangrove locket", "honeycomb necklace"),
			item(2, "Moonglade Belt", "Foraging 12", "bin:MANGROVE_VINE", "1 Sweep, 5 Fortune, more contest points", "moonglade belt", "torrhus belt", "safari belt"),
			item(2, "Fig Hew", "Foraging 12", "bin:FIG_AXE", "You need it for chapter 3", "fig hew", "figstone splitter", "helix chopper"),
			item(2, "Figstone Splitter", "Foraging 15", "bin:FIGSTONE_AXE", "25 Sweep, 35 Fortune, and more Sweep from cutting", "figstone splitter", "helix chopper"),
			goal(2, "Fig Armor", "Foraging 15", set("FIG"), "40 Sweep, 120 Fortune", whole(FIG)),
			shard(3, 64, "Ember", "Galatea Training", "Hunting 5", "10% more HotF XP"),
			goal(4, "First Impression V on the axe", "", "buy:ENCHANTMENT_ULTIMATE_FIRST_IMPRESSION_5", "5 Sweep, 10 more on the first cut",
					onAxe(axe -> axe.enchantment("first impression") >= 5)),
			shard(4, 48, "Hummingbird", "Chop", "Hunting 10", "One log more with every cut"),
			shard(4, 64, "Mochibear", "Strong Legs", "Hunting 5", "30 Sweep when you don't throw the axe"),
			shard(4, 96, "Groundhog", "Diurnal Animal", "", "10 Sweep by day"),
			shard(4, 96, "Phanpyre", "Nocturnal Animal", "", "10 Sweep at night"),
			goal(4, "Moonglade reforge on the axe", "", "buy:MOONGLADE_JEWEL + 100000", "12 Fortune, 5 Foraging Wisdom",
					onAxe(axe -> axe.name().contains("moonglade"))),
			shard(4, 96, "Phanflare", "Moonglade Mastery", "", "100 Fortune on figs and mangroves"),
			item(4, "Moonglade Artifact", "", "bin:MOONGLADE_ARTIFACT", "15 Fortune on figs and mangroves", "moonglade artifact"),
			goal(4, "Epic Frog pet", "", "bin:PET-FROG-EPIC", "Fortune when you jump, and Sweep", profile -> profile.pet("Frog", "epic") || profile.pet("Jade Dragon", "legendary")),
			item(5, "Helix Chopper", "Foraging 20", "bin:HELIX_CHOPPER", "50 Sweep, 50 Fortune, and more Sweep from cutting", "helix chopper"),
			goal(5, "Helix Armor", "Foraging 25", set("HELIX_ARMOR"), "80 Sweep, 180 Fortune", whole(HELIX)),
			shard(5, 96, "Firefox", "Torrhus Mastery", "", "100 Fortune on helix"),
			shard(5, 48, "Puck", "Forest Serendipity", "Hunting 10", "1% chance for double Tree Gifts"),
			shard(5, 48, "Pangolin", "Atomized Whispers", "Hunting 10", "10% more whispers"),
			shard(5, 64, "Solar", "Starlyn Training", "Hunting 5", "More contest points"),
			shard(5, 48, "Vulture", "Helix Sharpening", "Hunting 10", "150 Sweep on helix, the biggest boost there is"),
			goal(7, "Five stars on axe and armor", "", "7500 * buy:ESSENCE_FOREST", "10% more stats",
					onAxe(NextBest::fiveStars).and(onArmor(NextBest::fiveStars))),
			goal(7, "Forest Pledge V on all armor", "", "4 * buy:ENCHANTMENT_FOREST_PLEDGE_5", "40 Fortune", onArmor(item -> item.enchantment("forest pledge") >= 5)),
			goal(7, "Karma V on the axe", "", "buy:ENCHANTMENT_KARMA_5", "5% chance for double Tree Gifts", onAxe(axe -> axe.enchantment("karma") >= 5)),
			goal(7, "Groovy reforge on all armor", "", "4 * buy:MANGROVE_GEM + 400000", "20 Fortune", onArmor(item -> item.name().contains("groovy"))),
			goal(7, "Absorb on the axe", "", "buy:ENCHANTMENT_ABSORB_1", "Wisdom and Fortune. It grows, so put it on early", onAxe(axe -> axe.enchantment("absorb") >= 1)),
			goal(7, "Petalfall V on the axe", "", "buy:ENCHANTMENT_PETALFALL_5", "1% chance to fell a whole tree at once", onAxe(axe -> axe.enchantment("petalfall") >= 5)),
			goal(7, "Winding Ivy on your pet", "", "bin:WINDING_IVY", "10 Sweep", profile -> heldByPet(profile, "winding ivy")),
			item(7, "Torrhus Artifact", "", "bin:TORRHUS_ARTIFACT", "15 Fortune on helix", "torrhus artifact"),
			item(7, "Safari Belt", "", "Free from Andrea at the Critter Safari", "Up to 50 Fortune", "safari belt"),
			shard(7, 48, "Bambloom", "Animal Expertise", "Hunting 10", "100 Fortune on every tree"),
			goal(7, "Legendary Sloth pet", "", "bin:PET-SLOTH-LEGENDARY", "For contests: 25 Sweep, 20% more points", profile -> profile.pet("Sloth", "legendary")),
			shard(7, 64, "Hawk", "Helix Collector", "Hunting 5", "Up to 80 Fortune on helix"),
			shard(7, 64, "Woodpecker", "Helix Timber", "Hunting 5", "1% chance to fell a whole helix tree"),
			item(7, "Honeycomb Necklace", "Foraging 30", "bin:HONEYCOMB_NECKLACE", "5 Sweep, 25 Fortune", "honeycomb necklace"),
			item(7, "Veilshroom Bracelet", "Foraging 30", "bin:VEILSHROOM_BRACELET", "5 Sweep, 25 Fortune", "veilshroom bracelet"),
			goal(7, "Recombobulators on axe and armor", "", "5 * buy:RECOMBOBULATOR_3000", "About 26 Fortune",
					onAxe(Profile.Item::recombobulated).and(onArmor(Profile.Item::recombobulated))),
			goal(7, "Legendary Jade Dragon pet", "", "bin:PET-JADE_DRAGON-LEGENDARY", "The best foraging pet by far", profile -> profile.pet("Jade Dragon", "legendary")));

	private static final List<Goal> FORAGING_IRONMAN = List.of(
			item(1, "Spruce Axe", "Spruce Log II", "96 spruce logs, 2 sticks", "4 Sweep", Stream.concat(Stream.of(AXES), Stream.of("spruce axe", "damaged axe", "decent axe")).toArray(String[]::new)),
			goal(1, "Ocelot pet", "Jungle Log III", "256 jungle logs, an Enchanted Egg", "More Foraging XP. Make it Epic at Kat", profile -> profile.pet("Ocelot", "common")),
			goal(2, "Canopy Armor", "Foraging 12", "500k coins, from Amaury", "24 Sweep", whole(CANOPY)),
			item(2, "Fig Hew", "Fig Log IV", "30 Enchanted Fig Logs, 8 Stretching Sticks", "15 Sweep, 20 Fortune", "fig hew", "figstone splitter", "helix chopper"),
			item(2, "Mangrove Locket", "Mangrove Log III", "20 Enchanted Mangrove Logs, 32 Sea Lumies", "1 Sweep, 5 Fortune", "mangrove locket", "honeycomb necklace"),
			item(2, "Moonglade Belt", "Mangrove Log IV", "64 Enchanted Mangrove Logs, 64 Stretching Sticks, 160 Sea Lumies", "1 Sweep, 5 Fortune, more contest points",
					"moonglade belt", "torrhus belt", "safari belt"),
			item(4, "Figstone Splitter", "Foraging 15, Fig Log VI", "4 Figstone and your Fig Hew", "25 Sweep, 35 Fortune, and more Sweep from cutting", "figstone splitter", "helix chopper"),
			item(4, "Fig Striders", "Fig Log VIII", "4 Figstone and Canopy Sandals", "10 Sweep, 30 Fortune", "fig striders", "helix boots"),
			item(4, "Fig Cap", "Fig Log VIII", "5 Figstone and Canopy Mask", "10 Sweep, 30 Fortune", "fig cap", "helix helmet"),
			item(4, "Fig Trousers", "Fig Log VIII", "7 Figstone and Canopy Pants", "10 Sweep, 30 Fortune", "fig trousers", "helix leggings"),
			item(4, "Figmail", "Fig Log VIII", "8 Figstone and Canopy Shirt", "10 Sweep, 30 Fortune", "figmail", "helix chestplate"),
			goal(4, "Epic Frog pet", "", "140 coupons and 260,000 coins", "Fortune when you jump, and Sweep", profile -> profile.pet("Frog", "epic") || profile.pet("Jade Dragon", "legendary")),
			item(5, "Helix Chopper", "Foraging 20, Helix Log VI", "3 Helixis, 8 Flexbone, your Splitter", "50 Sweep, 50 Fortune, and more Sweep from cutting", "helix chopper"),
			item(5, "Helix Boots", "Foraging 25, Helix Log VIII", "4 Helixis and Fig Striders", "20 Sweep, 45 Fortune", "helix boots"),
			item(5, "Helix Helmet", "Foraging 25, Helix Log VIII", "5 Helixis and Fig Cap", "20 Sweep, 45 Fortune", "helix helmet"),
			item(5, "Helix Leggings", "Foraging 25, Helix Log VIII", "6 Helixis and Fig Trousers", "20 Sweep, 45 Fortune", "helix leggings"),
			item(5, "Helix Chestplate", "Foraging 25, Helix Log VIII", "7 Helixis and Figmail", "20 Sweep, 45 Fortune", "helix chestplate"),
			goal(5, "48 Vulture shards", "Miria's milestone IV", "25 of Miria's Coupons each", "150 Sweep on helix, the biggest boost there is", profile -> profile.attribute("Helix Sharpening") >= 10),
			goal(5, "Winding Ivy on your pet", "Miria's milestone IV", "250 of Miria's Coupons", "10 Sweep", profile -> heldByPet(profile, "winding ivy")),
			goal(5, "Legendary Sloth pet", "", "200 of Miria's Coupons", "For contests: 25 Sweep, 20% more points", profile -> profile.pet("Sloth", "legendary")),
			goal(7, "Five stars on axe and armor", "", "1,500 Forest Essence a piece", "10% more stats", onAxe(NextBest::fiveStars).and(onArmor(NextBest::fiveStars))),
			goal(7, "Forest Pledge V on all armor", "", "120 coupons from Agatha for each piece", "10 Fortune a piece", onArmor(item -> item.enchantment("forest pledge") >= 5)),
			goal(7, "Petalfall V on the axe", "", "320 coupons from Miria", "1% chance to fell a whole tree at once", onAxe(axe -> axe.enchantment("petalfall") >= 5)),
			goal(7, "Karma on the axe", "", "Helix Tree Gifts", "A chance for double Tree Gifts", onAxe(axe -> axe.enchantment("karma") >= 1)),
			goal(7, "Groovy reforge on all armor", "Mangrove Log V", "4 Mangrove Gems", "5 Fortune a piece", onArmor(item -> item.name().contains("groovy"))),
			goal(7, "Absorb on the axe", "A Booster Cookie", "The bits shop", "Wisdom and Fortune. It grows while you cut", onAxe(axe -> axe.enchantment("absorb") >= 1)),
			item(7, "Mangrove Grippers", "Foraging 24, Mangrove Log VIII", "6 Mangcore, 6 Enchanted Sea Lumies", "1 Sweep, 5 Fortune", "mangrove grippers", "veilshroom bracelet"),
			item(7, "Safari Belt", "", "Free from Andrea at the Critter Safari", "Up to 50 Fortune", "safari belt"),
			item(7, "Honeycomb Necklace", "Foraging 30, Honeycomb IX", "4 Helixis, 2 Enchanted Honeycomb Blocks, Vial of Spring Water, Mangrove Locket", "5 Sweep, 25 Fortune", "honeycomb necklace"),
			item(7, "Veilshroom Bracelet", "Foraging 30, Ruby Veilshroom IX", "4 Helixis, 2 Veilshroom Bunches, Vial of Spring Water, Mangrove Grippers", "5 Sweep, 25 Fortune", "veilshroom bracelet"),
			goal(7, "Legendary Jade Dragon pet", "", "500M coins, 20 of Agatha's Prizes, 64 each of Figstone, Mangcore and Helixis", "Only for the very end", profile -> profile.pet("Jade Dragon", "legendary")));

	// ---- Combat ----

	private static final String[] ALL_SWORDS = {"undead sword", "revenant falchion", "reaper falchion", "halberd of the shredded", "aspect of the dragons", "hyper cleaver", "giant cleaver",
			"hyperion", "valkyrie", "dark claymore"};
	private static final Predicate<Profile> TARANTULA = profile -> profile.has("tarantula helmet") || Stream.of(WITHER)
			.anyMatch(lord -> profile.has(lord + "'s helmet", lord + " head"));

	/** The big swords come last, because the next slayer does not need them. */
	private static final List<Goal> COMBAT_NORMAL = List.of(
			item(1, "Undead Sword", "", "bin:UNDEAD_SWORD", "100% more damage to zombies. Enough for tiers 1 and 2", ALL_SWORDS),
			item(1, "Wand of Healing", "Zombie Slayer 1", "bin:WAND_OF_HEALING", "Heals you", "wand of healing", "wand of mending", "wand of restoration", "wand of atonement"),
			item(1, "Revenant Falchion", "Zombie Slayer 3", "bin:REVENANT_SWORD", "150% more damage to zombies", Stream.of(ALL_SWORDS).skip(1).toArray(String[]::new)),
			goal(1, "Strong Dragon Armor", "Combat 16", set("STRONG_DRAGON"), "Damage and health, from tier 3 on", pieces(3, GOOD_ARMOR)),
			item(1, "Wand of Mending", "Zombie Slayer 3", "bin:WAND_OF_MENDING", "Heals you more", "wand of mending", "wand of restoration", "wand of atonement"),
			item(1, "Reaper Falchion", "Zombie Slayer 6", "bin:REAPER_SWORD", "200% more damage to zombies, 45 Combat Wisdom", "reaper falchion", "halberd of the shredded"),
			item(2, "Artisanal Shortbow", "Combat 4", "bin:ARTISANAL_SHORTBOW", "For the egg sacs of the spider boss", "shortbow", "terminator"),
			item(2, "Recluse Fang", "Spider Slayer 2", "bin:RECLUSE_FANG", "150% more damage to spiders, and it cuts webs", orTop("recluse fang", "tarantula fang", "scorpion foil", "sting")),
			item(2, "Spider Shortbow", "Spider Slayer 3", "bin:SCORPION_BOW", "Double damage to egg sacs", "spider shortbow", "juju shortbow", "terminator"),
			goal(2, "Tarantula Helmet", "Spider Slayer 4", "bin:TARANTULA_HELMET", "Better than almost every other helmet here", TARANTULA),
			item(2, "Tarantula Fang", "Spider Slayer 4", "bin:TARANTULA_FANG", "200% more damage to spiders", orTop("tarantula fang", "scorpion foil", "sting")),
			item(3, "Radiant Power Orb", "Wolf Slayer 2", "bin:RADIANT_POWER_ORB", "Heals you", "radiant power orb", "mana flux", "overflux", "plasmaflux"),
			item(3, "Edible Mace", "Wolf Slayer 2", "bin:EDIBLE_MACE", "50% more damage to wolves, 20% less damage taken", orTop("edible mace", "shaman sword", "pooch sword")),
			item(3, "Shaman Sword", "Wolf Slayer 4", "bin:SHAMAN_SWORD", "100% more damage to wolves", orTop("shaman sword", "pooch sword")),
			item(3, "Mana Flux Power Orb", "Wolf Slayer 4", "bin:MANA_FLUX_POWER_ORB", "Heals more, and gives Strength", "mana flux", "overflux", "plasmaflux"),
			goal(3, "Mastiff Armor", "Wolf Slayer 5", set("MASTIFF"), "Enough health for tier 4", whole(MASTIFF).or(pieces(3, WITHER))),
			item(4, "Wand of Atonement", "Zombie Slayer 7", "bin:WAND_OF_ATONEMENT", "The best healing wand, for every slayer", "wand of atonement"),
			item(5, "Voidwalker Katana", "", "bin:VOIDWALKER_KATANA", "150% more damage to endermen", "voidwalker", "voidedge", "vorpal", "atomsplit"),
			item(5, "Voidedge Katana", "Enderman Slayer 3", "bin:VOIDEDGE_KATANA", "200% more, and Soulcry", "voidedge", "vorpal", "atomsplit"),
			goal(5, "Final Destination Armor", "Enderman Slayer 3", set("FINAL_DESTINATION"), "Grows with every enderman you kill", pieces(4, "final destination")),
			item(5, "Vorpal Katana", "Enderman Slayer 5", "bin:VORPAL_KATANA", "250% more, stronger Soulcry", "vorpal", "atomsplit"),
			item(5, "Atomsplit Katana", "Enderman Slayer 6", "bin:ATOMSPLIT_KATANA", "300% more, strongest Soulcry", "atomsplit"),
			goal(6, "Firedust and Twilight Dagger", "Blaze Slayer 2", "bin:FIREDUST_DAGGER + bin:MAWDUST_DAGGER", "You need both for the shield",
					daggers("firedust", "kindlebane", "pyrochaos").and(daggers("twilight", "mawdredge", "deathripper"))),
			goal(6, "Kindlebane and Mawdredge Dagger", "Blaze Slayer 4", "bin:BURSTFIRE_DAGGER + bin:BURSTMAW_DAGGER", "The same, stronger",
					daggers("kindlebane", "pyrochaos").and(daggers("mawdredge", "deathripper"))),
			item(6, "Scorpion Foil", "Spider Slayer 6", "bin:SCORPION_FOIL", "250% more damage to spiders", orTop("scorpion foil", "sting")),
			item(6, "Pooch Sword", "Wolf Slayer 6", "bin:POOCH_SWORD", "200% more damage to wolves", orTop("pooch sword")),
			item(6, "Halberd of the Shredded", "Zombie Slayer 8", "bin:AXE_OF_THE_SHREDDED", "For the tier 5 zombie", "halberd of the shredded"),
			goal(6, "Pyrochaos and Deathripper Dagger", "Blaze Slayer 6", "bin:HEARTFIRE_DAGGER + bin:HEARTMAW_DAGGER", "The strongest daggers", daggers("pyrochaos").and(daggers("deathripper"))),
			item(6, "Sting", "Spider Slayer 8", "bin:STING", "For the tier 5 spider", "sting"));

	private static final List<Goal> COMBAT_IRONMAN = List.of(
			item(1, "Undead Sword", "", "Free from the Bartender in the Hub", "100% more damage to zombies. Enough for tiers 1 and 2", ALL_SWORDS),
			item(1, "Super Cleaver", "", "88,000 coins, Ophelia in the Dungeon Hub", "For everything that is no zombie", Stream.concat(Stream.of(CLEAVERS), Stream.of(BIG_SWORDS)).toArray(String[]::new)),
			goal(1, "Hardened Diamond Armor", "Diamond V", "24 Enchanted Diamonds", "Enough for tiers 1 and 2", pieces(3, Stream.concat(Stream.of(GOOD_ARMOR), Stream.of("hardened diamond")).toArray(String[]::new))),
			item(1, "Wand of Healing", "Zombie Slayer 1", "16 Revenant Flesh and a stick", "Heals you", "wand of healing", "wand of mending", "wand of restoration", "wand of atonement"),
			goal(1, "Unstable Dragon Armor", "Combat 16", "240 Unstable Dragon Fragments, from Lost Adventurers in the Catacombs", "Damage and health, from tier 3 on. Any dragon armor is fine", pieces(3, GOOD_ARMOR)),
			item(1, "Wand of Mending", "Zombie Slayer 3", "Wand of Healing, 1 Revenant Viscera, 12 Enchanted Dark Oak Logs", "Heals you more", "wand of mending", "wand of restoration", "wand of atonement"),
			item(1, "Revenant Falchion", "Zombie Slayer 3", "Undead Sword, 1 Undead Catalyst, 1 Crystallized Heart", "150% more damage to zombies", "revenant falchion", "reaper falchion", "halberd of the shredded"),
			item(1, "Reaper Falchion", "Zombie Slayer 6", "Revenant Falchion, 1 Revenant Catalyst, 1 Revived Heart", "200% more damage to zombies", "reaper falchion", "halberd of the shredded"),
			item(2, "Artisanal Shortbow", "Combat 4", "600 coins from the Weaponsmith", "For the egg sacs of the spider boss", "shortbow", "terminator"),
			item(2, "Recluse Fang", "Spider Slayer 2", "Spider Sword, 16 Tarantula Webs, 1 Spider Catalyst", "150% more damage to spiders, and it cuts webs", orTop("recluse fang", "tarantula fang", "scorpion foil", "sting")),
			goal(2, "Tarantula Helmet", "Spider Slayer 4", "3 Tarantula Silk, 128 Enchanted Iron", "Better than almost every other helmet here", TARANTULA),
			item(2, "Tarantula Fang", "Spider Slayer 4", "Recluse Fang, 16 Tarantula Silk, 1 Tarantula Catalyst", "200% more damage to spiders", orTop("tarantula fang", "scorpion foil", "sting")),
			item(3, "Radiant Power Orb", "Wolf Slayer 2", "16 Wolf Teeth, 8 Enchanted Emeralds", "Heals you", "radiant power orb", "mana flux", "overflux", "plasmaflux"),
			item(3, "Edible Mace", "Wolf Slayer 2", "32 Wolf Teeth, 18 Enchanted Raw Mutton", "50% more damage to wolves, 20% less damage taken", orTop("edible mace", "shaman sword", "pooch sword")),
			item(3, "Shaman Sword", "Wolf Slayer 4", "Edible Mace, 2 Golden Teeth, 64 Enchanted Iron", "100% more damage to wolves", orTop("shaman sword", "pooch sword")),
			goal(3, "Mastiff Armor", "Wolf Slayer 5", "Armor of the Pack, 16 Golden Teeth, 256 Enchanted Fig Logs, 128 Enchanted Gold, 128 Enchanted Diamonds", "Enough health for tier 4", whole(MASTIFF).or(pieces(3, WITHER))),
			item(3, "Mana Flux Power Orb", "Wolf Slayer 4", "Radiant Power Orb, 32 Golden Teeth, 4 Enchanted Lapis Blocks", "Heals more, and gives Strength", "mana flux", "overflux", "plasmaflux"),
			item(4, "Wand of Restoration", "Zombie Slayer 6", "Wand of Mending, 16 Revenant Viscera, 64 Enchanted Dark Oak Logs", "Heals you more", "wand of restoration", "wand of atonement"),
			item(4, "Wand of Atonement", "Zombie Slayer 7", "Wand of Restoration, 64 Revenant Viscera, 64 Enchanted Dark Oak Logs", "The best healing wand, for every slayer", "wand of atonement"),
			item(5, "Voidwalker Katana", "Enderman Slayer 1", "32 Null Spheres and a stick", "150% more damage to endermen", "voidwalker", "voidedge", "vorpal", "atomsplit"),
			item(5, "Voidedge Katana", "Enderman Slayer 3", "Voidwalker, 1 Null Ovoid, 1 Refined Mithril", "200% more, and Soulcry", "voidedge", "vorpal", "atomsplit"),
			goal(5, "Final Destination Armor", "Enderman Slayer 3", "12 Null Ovoids, 768 Enchanted Redstone", "Grows with every enderman you kill", pieces(4, "final destination")),
			item(5, "Vorpal Katana", "Enderman Slayer 5", "Voidedge, 1 Null Edge, 8 Null Ovoids, 8 Refined Mithril", "250% more, stronger Soulcry", "vorpal", "atomsplit"),
			item(5, "Juju Shortbow", "Enderman Slayer 5", "32 Null Ovoids, 192 Enchanted String, 32 Enchanted Eyes of Ender, 32 Enchanted Quartz Blocks", "The bow for dungeons, and fast hits on the shield", "juju shortbow", "terminator"),
			item(5, "Aspect of the Void", "Enderman Slayer 6", "32 Null Ovoids and your Aspect of the End", "Teleports you everywhere", "aspect of the void"),
			item(5, "Gyrokinetic Wand", "Enderman Slayer 6", "96 Null Ovoids, 30 Enchanted Eyes of Ender, 30 Enchanted Blaze Rods", "For floor 6 and Master Mode", "gyrokinetic wand"),
			item(5, "Atomsplit Katana", "Enderman Slayer 6", "Vorpal, 2 Null Blades", "300% more, strongest Soulcry", "atomsplit"),
			item(6, "Firedust Dagger", "Blaze Slayer 2", "30 Silver Magmafish, 1 Molten Powder, a stick", "For the words Ashen and Auric", "firedust", "kindlebane", "pyrochaos"),
			item(6, "Twilight Dagger", "Blaze Slayer 2", "5 Enchanted Sulphur, 1 Molten Powder, a stick", "For the words Spirit and Crystal", "twilight", "mawdredge", "deathripper"),
			item(6, "Kindlebane Dagger", "Blaze Slayer 4", "Firedust, 1 Gold Magmafish, 8 Molten Powder", "The same, stronger", "kindlebane", "pyrochaos"),
			item(6, "Mawdredge Dagger", "Blaze Slayer 4", "Twilight, 1 Enchanted Sulphur Cube, 8 Molten Powder", "The same, stronger", "mawdredge", "deathripper"));

	private static Predicate<Profile> daggers(String... names) {
		return profile -> Stream.of(names).anyMatch(name -> profile.has(name + " dagger"));
	}

	// ---- Dungeons ----

	private static final String[] MELEE = Stream.of(Stream.of(CLEAVERS), Stream.of(BIG_SWORDS), Stream.of("livid dagger", "shadow fury")).flatMap(each -> each).toArray(String[]::new);
	private static final String[] HYPER = Stream.concat(Stream.of(BIG_SWORDS), Stream.of("hyper cleaver", "giant cleaver")).toArray(String[]::new);
	private static final String[] GIANT = Stream.concat(Stream.of(BIG_SWORDS), Stream.of("giant cleaver")).toArray(String[]::new);
	private static final String[] LEAPERS = {"aspect of the end", "aspect of the void", "hyperion"};

	/** What all classes but the Mage wear, tanks too. Bad Skeleton Master Chestplates drop all the time, so only a starred one counts. */
	private static final Predicate<Profile> NECRON = profile -> profile.has("necron's leggings")
			&& (profile.has("necron's chestplate") || starred("skeleton master chestplate").test(profile));
	private static final Pattern BOSS_HEAD = Pattern.compile("(golden|diamond) (bonzo|scarf|professor|thorn|livid|sadan|necron) head");
	private static final Predicate<Profile> HEAD = profile -> profile.items.stream().anyMatch(item -> BOSS_HEAD.matcher(item.name()).find());
	private static final Predicate<Profile> STORM = profile -> profile.has("storm's chestplate") && profile.has("storm's leggings") && profile.has("storm's boots", "maxor's boots");
	private static final String BODY = "Necron's Chestplate and Leggings", BODY_GIVES = "The most damage, and it fits every class but Mage. Tanks wear it, too";
	private static final String STORM_NAME = "Storm's Chestplate, Leggings and Boots";

	private static final List<Goal> DUNGEONS_NORMAL = List.of(
			item(1, "Wand of Healing", "Zombie Slayer 1", "bin:WAND_OF_HEALING", "Heals you", "wand of healing", "wand of mending", "wand of restoration", "wand of atonement"),
			item(1, "Aspect of the End", "", "bin:ASPECT_OF_THE_END", "Gets you around, and out of trouble", LEAPERS),
			of("BTH", item(1, "Super Cleaver", "", "bin:SUPER_CLEAVER", "The first weapon", MELEE)),
			of("A", item(1, "Machine Gun Shortbow", "", "bin:MACHINE_GUN_BOW", "The first weapon", "machine gun shortbow", "dragon shortbow", "juju shortbow", "terminator")),
			of("M", item(1, "Dreadlord Sword", "", "bin:CRYPT_DREADLORD_SWORD", "The first weapon", "dreadlord sword", "bonzo's staff", "spirit sceptre", "hyperion")),
			of("BAH", goal(1, "Unstable Dragon Armor", "Combat 16", set("UNSTABLE_DRAGON"), "Cheap, and a lot of Crit Chance", pieces(3, GOOD_ARMOR))),
			of("M", goal(1, "Wise Dragon Armor", "Combat 16", "bin:WISE_DRAGON_CHESTPLATE + bin:WISE_DRAGON_LEGGINGS + bin:WISE_DRAGON_BOOTS", "More mana and ability damage",
					orWither("wise dragon", "necromancer lord"))),
			of("M", item(1, "Dark Goggles", "", "bin:DARK_GOGGLES", "The helmet for it", "dark goggles", "wither goggles", "storm's helmet", "storm head")),
			of("T", goal(1, "Old Dragon Armor", "Combat 16", set("OLD_DRAGON"), "Health for the boss", orWither("old dragon", "protector dragon", "holy dragon", "superior dragon"))),
			of("T", goal(1, "Zombie's Heart", "", "bin:ZOMBIE_HEART", "Heals you", pieces(3, WITHER).or(profile -> profile.has("zombie's heart", "crystallized heart", "revived heart", "reaper mask")))),
			item(2, "Bonzo's Mask", "", "bin:BONZO_MASK", "Saves you from one death. You need it up to floor 7", "bonzo's mask", "spirit mask"),
			of("BATH", item(2, "Adaptive Belt", "", "bin:ADAPTIVE_BELT", "The best belt for most classes", "adaptive belt")),
			of("M", item(2, "Adaptive Belt", "", "bin:ADAPTIVE_BELT", "A good belt until you have an Implosion Belt", "adaptive belt", "implosion belt")),
			item(2, "Dungeonbreaker", "Floor 3", "bin:DUNGEONBREAKER", "Breaks blocks. The biggest help for secrets", "dungeonbreaker"),
			of("BTH", item(2, "Hyper Cleaver", "Floor 3", "bin:HYPER_CLEAVER", "The next weapon", HYPER)),
			of("A", item(3, "Juju Shortbow", "Enderman Slayer 5, Catacombs 15", "bin:JUJU_SHORTBOW", "The bow up to Master Mode 3", "juju shortbow", "terminator")),
			of("M", item(3, "Spirit Sceptre", "Floor 4", "bin:BAT_WAND", "The next weapon", "spirit sceptre", "hyperion")),
			item(3, "Shadow Assassin Cloak", "Floor 5", "bin:SHADOW_ASSASSIN_CLOAK", "The best cloak here", "shadow assassin cloak"),
			of("BA", goal(3, "Tarantula Helmet", "Spider Slayer 4, Catacombs 16", "bin:TARANTULA_HELMET", "The best helmet here", TARANTULA)),
			of("BAT", goal(3, "Shadow Assassin Armor", "Floor 5", "bin:SHADOW_ASSASSIN_CHESTPLATE + bin:SHADOW_ASSASSIN_LEGGINGS + bin:SHADOW_ASSASSIN_BOOTS", "Your armor up to floor 7",
					orWither("shadow assassin"))),
			item(3, "Bone Necklace", "Floor 4", "bin:BONE_NECKLACE", "The best necklace here", "bone necklace"),
			of("BTH", item(4, "Giant Cleaver", "Floor 6", "bin:GIANT_CLEAVER", "The best weapon for its price", GIANT)),
			of("M", goal(4, "Necromancer Lord Armor", "Floor 6", "bin:NECROMANCER_LORD_CHESTPLATE + bin:NECROMANCER_LORD_LEGGINGS + bin:NECROMANCER_LORD_BOOTS", "Your armor up to floor 7",
					orWither("necromancer lord"))),
			of("M", item(4, "Wither Goggles", "Floor 6", "bin:WITHER_GOGGLES", "The helmet for it", "wither goggles", "storm's helmet", "storm head")),
			item(4, "Soulweaver Gloves", "Floor 6", "bin:SOULWEAVER_GLOVES", "The gloves for everybody", "soulweaver gloves"),
			of("B", item(4, "Bouquet of Lies", "Floor 6", "bin:BOUQUET_OF_LIES", "Clears rooms fast", "bouquet of lies", "terminator", "hyperion")),
			item(5, "Jerry-chine Gun", "", "bin:JERRY_STAFF", "Throws you up to the ledges on floor 7", "jerry-chine gun", "bonzo's staff"),
			item(5, "Wither Cloak Sword", "Floor 7", "bin:WITHER_CLOAK", "Survives lava and lightning", "wither cloak"),
			of("BATH", goal(5, BODY, "Floor 7", "bin:POWER_WITHER_CHESTPLATE + bin:POWER_WITHER_LEGGINGS", BODY_GIVES, NECRON.or(pieces(3, "goldor")))),
			of("BATH", item(5, "Maxor's Boots", "Floor 7", "bin:SPEED_WITHER_BOOTS", "Speed. Nearly everybody wears them instead of Necron's Boots", "maxor's boots")),
			of("BATH", goal(5, "Necron's Helmet", "Floor 7", "bin:POWER_WITHER_HELMET", "Your helmet until you have a Golden Boss Head",
					HEAD.or(profile -> profile.has("necron's helmet", "goldor's helmet", "reaper mask")))),
			of("M", goal(5, STORM_NAME, "Floor 7", "bin:WISE_WITHER_CHESTPLATE + bin:WISE_WITHER_LEGGINGS + bin:WISE_WITHER_BOOTS", "The best armor for Mage, with your Wither Goggles", STORM)),
			of("BA", item(5, "Terminator", "Enderman Slayer 7, Catacombs 27", "bin:TERMINATOR", "The goal for your class", "terminator")),
			of("M", item(5, "Hyperion", "Floor 7", "bin:HYPERION", "The goal for your class", "hyperion", "astraea", "scylla", "valkyrie")));

	private static final List<Goal> DUNGEONS_IRONMAN = List.of(
			item(1, "Wand of Healing", "Zombie Slayer 1", "16 Revenant Flesh and a stick", "Heals you", "wand of healing", "wand of mending", "wand of restoration", "wand of atonement"),
			of("BTH", item(1, "Super Cleaver", "", "88,000 coins, Ophelia in the Dungeon Hub", "The first weapon", MELEE)),
			of("A", item(1, "Machine Gun Shortbow", "", "1 in 40 from Scared Skeletons", "The first weapon", "machine gun shortbow", "dragon shortbow", "juju shortbow", "terminator")),
			of("M", item(1, "Dreadlord Sword", "", "1 in 40 from Crypt Dreadlords", "The first weapon", "dreadlord sword", "bonzo's staff", "spirit sceptre", "hyperion")),
			of("BAM", goal(1, "A set of dragon armor", "Combat 16", "240 fragments of one kind, from Lost Adventurers", "Unstable is the best, Superior is good for everybody",
					pieces(3, Stream.concat(Stream.of(GOOD_ARMOR), Stream.of("necromancer lord")).toArray(String[]::new)))),
			of("TH", goal(1, "A set of dragon armor", "Combat 16", "240 fragments of one kind, from Lost Adventurers", "Holy or Superior", pieces(3, GOOD_ARMOR))),
			item(2, "Bonzo's Mask", "", "Free after 50 Bonzos, in /collections", "Saves you from one death. You need it up to floor 7", "bonzo's mask", "spirit mask"),
			item(2, "Dungeonbreaker", "Floor 3", "500 Wither Essence at Ophelia", "Breaks blocks. The biggest help for secrets", "dungeonbreaker"),
			of("BTH", item(2, "Hyper Cleaver", "Floor 3", "800,000 coins and your Super Cleaver at Ophelia", "The next weapon", HYPER)),
			item(2, "Adaptive Belt", "Floor 2", "Obsidian Chest on floor 2, 500,000 coins. Set the RNG meter to it", "The best belt for most classes", "adaptive belt", "implosion belt"),
			item(2, "Bonzo's Staff", "", "Free after 150 Bonzos, in /collections", "Throws you up to the ledges on floor 7", "bonzo's staff", "jerry-chine gun"),
			of("A", item(3, "Juju Shortbow", "Enderman Slayer 5, Catacombs 15", "32 Null Ovoids, 192 Enchanted String, 32 Enchanted Eyes of Ender, 32 Enchanted Quartz Blocks", "The bow up to Master Mode 3", "juju shortbow", "terminator")),
			of("M", item(3, "Spirit Sceptre", "Floor 4", "3 Spirit Wings, 6 Enchanted Lapis Blocks", "Good up to floor 7", "spirit sceptre", "hyperion")),
			of("BA", goal(3, "Tarantula Helmet", "Spider Slayer 4, Catacombs 16", "3 Tarantula Silk, 128 Enchanted Iron", "The best helmet here", TARANTULA)),
			item(3, "Bone Necklace", "Floor 4", "2 Spirit Bones, 1 Spirit Wing, 96 Soul String", "The best necklace here", "bone necklace"),
			of("BAT", goal(3, "Shadow Assassin Armor", "Floor 5", "The chests of floor 5. The chestplate is free after 750 Livids", "Your armor up to floor 7", orWither("shadow assassin"))),
			item(3, "Shadow Assassin Cloak", "Floor 5", "Bedrock Chest on floor 5, about 1 in 50", "The best cloak here", "shadow assassin cloak"),
			of("BTH", item(4, "Giant Cleaver", "Floor 6", "5M coins and your Hyper Cleaver at Ophelia", "No luck needed, good up to floor 7", GIANT)),
			of("M", item(4, "Wither Goggles", "Floor 6", "Dark Goggles for 80,000 coins at Ophelia, then 800,000, then 5M", "The best helmet here", "wither goggles", "storm's helmet", "storm head")),
			item(4, "Soulweaver Gloves", "Floor 6", "Bedrock Chest on floor 6, about 1 in 49", "The gloves for everybody", "soulweaver gloves"),
			item(5, "Wither Cloak Sword", "Floor 7", "Bedrock Chest on floor 7, about 1 in 18", "Survives lava and lightning", "wither cloak"),
			item(5, "InfiniLeap", "", "25,000 Wither Essence at Malik", "Takes you to a teammate, and never runs out", "infinileap"),
			of("BATH", goal(5, BODY, "Floor 7", "Every piece: a Wither piece and 8 Diamante's Handles", BODY_GIVES, NECRON.or(pieces(3, "goldor")))),
			of("M", goal(5, STORM_NAME, "Floor 7", "Every piece: a Wither piece and 8 L.A.S.R.'s Eyes", "The best armor for Mage, with your Wither Goggles", STORM)),
			of("BA", item(5, "Terminator", "Enderman Slayer 7", "1 Judgement Core, 3 Null Blades, 128 Tarantula Silk, 8 Tessellated Ender Pearls, 4 Braided Griffin Feathers", "The goal for your class", "terminator")),
			of("M", item(5, "Hyperion", "Floor 7", "Necron's Handle, 24 Wither Catalysts, 8 L.A.S.R.'s Eyes", "The goal for your class", "hyperion", "astraea", "scylla", "valkyrie")));

	private static final String JUJU = "Juju Shortbow", TERM_GIVES = "All classes but Mage shoot from Master Mode 4 on. Swords do too little there";
	private static final Goal GOLDEN_HEAD = of("BATH", goal(6, "Golden Boss Head", "", "Free after 100 wins against one boss, in /collections. A master floor counts as 2",
			"The best helmet. Twice as strong on the floor of its boss", HEAD));

	/** From what players write in the forums and wear, not only from the wiki. Tanks wear Necron's, too: Goldor's has too little damage for clearing. */
	private static final List<Goal> MASTER_NORMAL = Stream.of(
			// Goldor's Armor is no longer good enough here.
			Stream.of(of("BATH", goal(6, BODY, "Floor 7", "bin:POWER_WITHER_CHESTPLATE + bin:POWER_WITHER_LEGGINGS", BODY_GIVES, NECRON))),
			again(DUNGEONS_NORMAL, 6, "Maxor's Boots", "Necron's Helmet", STORM_NAME, "Wither Goggles", "Wither Cloak Sword", "Dungeonbreaker", "Bonzo's Mask",
					"Shadow Assassin Cloak", "Bone Necklace", "Soulweaver Gloves"),
			Stream.of(of("BATH", item(6, "Adaptive Belt", "", "bin:ADAPTIVE_BELT", "The best belt for your class", "adaptive belt")),
					of("M", item(6, "Implosion Belt", "", "bin:IMPLOSION_BELT", "The best belt for Mage", "implosion belt")),
					of("BATH", item(6, JUJU, "Enderman Slayer 5, Catacombs 15", "bin:JUJU_SHORTBOW", "Good enough up to Master Mode 3", "juju shortbow", "terminator"))),
			again(DUNGEONS_NORMAL, 6, "Hyperion"),
			Stream.of(item(6, "Fire Freeze Staff", "", "bin:FIRE_FREEZE_STAFF", "Freezes the Professor on Master Mode 3", "fire freeze staff"),
					GOLDEN_HEAD,
					of("H", item(6, "Tribal Spear", "", "bin:TRIBAL_SPEAR", "Stuns Thorn on Master Mode 4. That is the Healer's job", "tribal spear", "bonemerang")),
					of("T", goal(6, "Baby Yeti pet, legendary", "", "bin:PET-BABY_YETI-LEGENDARY", "Lets you survive in Necron's Armor", profile -> profile.pet("Baby Yeti", "legendary"))),
					of("BATH", item(6, "Terminator", "Enderman Slayer 7, Catacombs 27", "bin:TERMINATOR", TERM_GIVES, "terminator")),
					of("BATM", item(6, "Gyrokinetic Wand", "Enderman Slayer 6", "bin:GYROKINETIC_WAND", "Pulls mobs together, for Master Mode 4 to 6", "gyrokinetic wand")),
					item(6, "Spirit Mask", "Master Mode 4, Catacombs 15", "bin:SPIRIT_MASK", "Saves you from one more death", "spirit mask"),
					of("BATH", item(7, "Hyperion", "Floor 7", "bin:HYPERION", "Clears rooms and heals you. Many parties want it", "hyperion", "astraea", "scylla", "valkyrie")),
					of("BAMH", goal(7, "Golden Dragon pet", "", "bin:PET-GOLDEN_DRAGON-LEGENDARY", "The strongest pet for damage", profile -> profile.pet("Golden Dragon", "legendary"))),
					of("M", item(7, "Dark Claymore", "Master Mode 7", "bin:DARK_CLAYMORE", "The sword for left-click Mages", "dark claymore")),
					of("BATH", goal(7, "Skeleton Master Chestplate", "", "Look for 50/50 quality, and put 5 stars on it", "Your special arrows never run out. A bit less damage than Necron's",
							starred("skeleton master chestplate"))))).flatMap(goals -> goals).toList();

	private static final List<Goal> MASTER_IRONMAN = Stream.of(
			Stream.of(of("BATH", goal(6, BODY, "Floor 7", "Every piece: a Wither piece and 8 Diamante's Handles", BODY_GIVES, NECRON)),
					of("BATH", item(6, "Maxor's Boots", "Floor 7", "Wither Boots and 8 Bigfoot's Bolas", "Speed. Nearly everybody wears them instead of Necron's Boots", "maxor's boots"))),
			again(DUNGEONS_IRONMAN, 6, STORM_NAME, "Wither Goggles", "Wither Cloak Sword", "Dungeonbreaker", "Bonzo's Mask", "Bone Necklace", "Shadow Assassin Cloak", "Soulweaver Gloves", "Adaptive Belt"),
			Stream.of(of("BATH", item(6, JUJU, "Enderman Slayer 5, Catacombs 15", "32 Null Ovoids, 192 Enchanted String, 32 Enchanted Eyes of Ender, 32 Enchanted Quartz Blocks",
					"Good enough up to Master Mode 3", "juju shortbow", "terminator"))),
			again(DUNGEONS_IRONMAN, 6, "Hyperion"),
			Stream.of(item(6, "Fire Freeze Staff", "", "5 Spell Powder from Mage Outlaws, 20 Wither Souls, a stick", "Freezes the Professor on Master Mode 3", "fire freeze staff"),
					GOLDEN_HEAD,
					of("H", item(6, "Bonemerang", "Floor 4", "5 Spirit Bones, 10 Enchanted Bone Blocks, 15 Enchanted String", "Stuns Thorn on Master Mode 4. That is the Healer's job", "bonemerang", "tribal spear")),
					of("T", goal(6, "Baby Yeti pet, legendary", "", "From Yetis you fish up at Jerry's Workshop", "Lets you survive in Necron's Armor", profile -> profile.pet("Baby Yeti", "legendary"))),
					of("BATH", item(6, "Terminator", "Enderman Slayer 7", "1 Judgement Core, 3 Null Blades, 128 Tarantula Silk, 8 Tessellated Ender Pearls, 4 Braided Griffin Feathers", TERM_GIVES, "terminator")),
					of("BATM", item(6, "Gyrokinetic Wand", "Enderman Slayer 6", "96 Null Ovoids, 30 Enchanted Eyes of Ender, 30 Enchanted Blaze Rods", "Pulls mobs together, for Master Mode 4 to 6", "gyrokinetic wand")),
					item(6, "Spirit Mask", "Master Mode 4, Catacombs 15", "Obsidian Chest on Master Mode 4, about 1 in 289. 15M coins to take", "Saves you from one more death", "spirit mask"),
					of("BATH", item(7, "Hyperion", "Floor 7", "Necron's Handle, 24 Wither Catalysts, 8 L.A.S.R.'s Eyes", "Clears rooms and heals you. Many parties want it", "hyperion", "astraea", "scylla", "valkyrie")),
					of("M", item(7, "Dark Claymore", "Master Mode 7", "Master Mode 7, about 1 in 1,390. 150M coins to take", "The sword for left-click Mages", "dark claymore")),
					of("BATH", goal(7, "Skeleton Master Chestplate", "", "From Skeleton Masters on Master Mode 7. Keep one with 50/50 quality, and put 5 stars on it",
							"Your special arrows never run out. A bit less damage than Necron's", starred("skeleton master chestplate"))))).flatMap(goals -> goals).toList();

	// ---- The page ----

	static List<Goal> goals(Skill skill, boolean ironman, int playedClass) {
		String letter = CLASSES.get(playedClass).substring(0, 1);
		return (switch (skill) {
			case FORAGING -> ironman ? FORAGING_IRONMAN : FORAGING_NORMAL;
			case COMBAT -> ironman ? COMBAT_IRONMAN : COMBAT_NORMAL;
			case DUNGEONS -> ironman ? DUNGEONS_IRONMAN : DUNGEONS_NORMAL;
			case MASTER -> ironman ? MASTER_IRONMAN : MASTER_NORMAL;
		}).stream().filter(goal -> goal.classes.isEmpty() || goal.classes.contains(letter)).toList();
	}

	/**
	 * What is missing, in the order of the guide. What needs a higher slayer level comes after the rest.
	 *
	 * @param slayer the level of a slayer, or -1 if it is not known
	 */
	static List<Goal> missing(Skill skill, Profile profile, int playedClass, ToIntFunction<String> slayer) {
		List<Goal> open = new ArrayList<>(), locked = new ArrayList<>();
		for (Goal goal : goals(skill, profile.ironman, playedClass)) if (!goal.done.test(profile)) (locked(goal, slayer) ? locked : open).add(goal);
		open.addAll(locked);
		return open;
	}

	private static boolean locked(Goal goal, ToIntFunction<String> slayer) {
		Matcher found = SLAYER.matcher(goal.needs);
		if (!found.find()) return false;
		int level = slayer.applyAsInt(found.group(1));
		return level >= 0 && level < Integer.parseInt(found.group(2));
	}

	/**
	 * The whole page, written like a note of the guide.
	 *
	 * @param title the name of a step of the guide
	 */
	static String page(Skill skill, Profile profile, int playedClass, ToIntFunction<String> slayer, Prices prices, Function<Integer, String> title) {
		List<Goal> missing = missing(skill, profile, playedClass, slayer);
		StringBuilder page = new StringBuilder();
		if (!profile.inventoryOpen) {
			page.append("> [!warning] SkyCrypt can't see your items\n> Turn on the inventory API in SkyBlock: menu, Settings, Personal, API Settings.\n\n");
		}
		if (missing.isEmpty()) page.append("> [!tip] Max setup\n> You have everything on this list.\n\n");
		else {
			Goal next = missing.getFirst();
			page.append("## Next upgrade: ").append(next.name).append("\n\n> **").append(next.hasPrice() ? "Costs" : "How").append(":** ").append(cost(next))
					.append(money(next, profile, prices)).append("\n");
			if (!next.needs.isEmpty()) page.append("> **You need:** ").append(next.needs).append("\n");
			page.append("> **Gives:** ").append(next.gives).append("\n> **From the guide:** ").append(title.apply(next.step)).append("\n\n");
		}
		if (missing.size() > 1) {
			page.append("## After that\n\n| Upgrade | You need | ").append(profile.ironman ? "How" : "Costs").append(" | Gives |\n| --- | --- | --- | --- |\n");
			for (Goal goal : missing.stream().skip(1).limit(SHOWN).toList()) {
				page.append("| ").append(String.join(" | ", goal.name, goal.needs.isEmpty() ? "-" : goal.needs, cost(goal), goal.gives)).append(" |\n");
			}
			page.append("\n");
		}
		int all = goals(skill, profile.ironman, playedClass).size();
		return page.append("You have **").append(all - missing.size()).append(" of ").append(all).append("** things on this list.\n\n")
				.append("> [!info] The mod can't see\n> ").append(skill.unseen).append("\n\n").toString();
	}

	private static String cost(Goal goal) {
		return goal.hasPrice() ? "unknown%%=" + goal.cost + "%%" : goal.cost;
	}

	private static String money(Goal goal, Profile profile, Prices prices) {
		return goal.hasPrice() ? Upgrades.money(goal.cost, profile, prices) : "";
	}
}
