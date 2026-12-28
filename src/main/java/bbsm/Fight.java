package bbsm;

import static bbsm.NextBest.pieces;
import static bbsm.NextBest.set;
import static bbsm.NextBest.whole;

import bbsm.NextBest.Goal;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * What a player wants to fight. Each one has its own list on the page of combat upgrades, in the order to get things.
 * From the game's own item data and from what players write in the forums, not only from the wiki.
 */
enum Fight {
	ZOMBIE("Zombie", 1, "Your Accessory Power. Have about 450 for tier 5, and 600 to kill it fast.",
			Loot.UNDEAD_SWORD, Loot.HEALING, Loot.REVENANT_FALCHION, Loot.STRONG, Loot.MENDING, Loot.REAPER_FALCHION, Loot.ATONEMENT, Loot.REAPER_ARMOR,
			Loot.ANKYLOSAURUS, Loot.HALBERD, Loot.WARDEN, Loot.BURNING),
	SPIDER("Spider", 2, "Your Accessory Power. Have about 750 for tier 5.",
			Loot.SPIDER_SWORD, Loot.HEALING, Loot.ARTISANAL, Loot.RECLUSE, Loot.STRONG, Loot.SPIDER_BOW, Loot.TARANTULA_HELMET, Loot.TARANTULA_FANG, Loot.TARANTULA_PET,
			Loot.ATONEMENT, Loot.FOIL, Loot.PRIMORDIAL_CHESTPLATE, Loot.ANKYLOSAURUS, Loot.BURNING, Loot.STING, Loot.PRIMORDIAL),
	WOLF("Wolf", 3, "Your Accessory Power. Health helps more than Defense here, because the boss does True Damage.",
			Loot.MACE, Loot.STRONG, Loot.RADIANT, Loot.WOLF_PET, Loot.SHAMAN, Loot.MANA_FLUX, Loot.MASTIFF, Loot.ATONEMENT, Loot.POOCH, Loot.REPELLENT, Loot.OVERFLUX,
			Loot.WOLFHOUND, Loot.MONARCH, Loot.PRIMORDIAL),
	ENDERMAN("Enderman", 5, "Your Accessory Power. Have 400 for tier 2, 550 for tier 3 and 800 for tier 4. For tier 4 your Final Destination Armor needs 10,000 kills or more.",
			Loot.VOIDWALKER, Loot.HEALING, Loot.ENDERMAN_PET, Loot.STRONG, Loot.VOIDEDGE, Loot.FINAL_DESTINATION, Loot.MANA_FLUX, Loot.VORPAL, Loot.JUJU, Loot.ATONEMENT,
			Loot.ATOMSPLIT, Loot.ENDERMAN_PET_MYTHIC, Loot.ANKYLOSAURUS, Loot.BURNING, Loot.OVERFLUX, Loot.RIFT_NECKLACE, Loot.DAVIDS_CLOAK, Loot.CLAW, Loot.TERMINATOR,
			Loot.PRIMORDIAL, Loot.GOLDEN_DRAGON, Loot.FIERY),
	BLAZE("Blaze", 6, "Your Accessory Power. Have about 1,000 for tier 4.",
			Loot.DAGGERS, Loot.CRIMSON, Loot.ATONEMENT, Loot.VANQUISHED, Loot.RAGNAROCK, Loot.DAGGERS_4, Loot.BLAZE_PET, Loot.GAUNTLET, Loot.BURNING, Loot.WARDEN, Loot.DAGGERS_6,
			Loot.OVERFLUX, Loot.RIFT_NECKLACE, Loot.DAVIDS_CLOAK, Loot.PRIMORDIAL, Loot.GOLDEN_DRAGON, Loot.FIERY),
	DIANA("Diana", "Extra - Diana", "Your Accessory Power and your Taming level. The Daedalus Blade does more damage with every Taming level.",
			Loot.ANCESTRAL_SPADE, Loot.GRIFFIN, Loot.CHALLENGER, Loot.SWORD_OF_REVELATIONS, Loot.ARCHAIC_SPADE, Loot.CHALLENGER_EXTRAS, Loot.GRIFFIN_EPIC, Loot.DAEDALUS,
			Loot.ERUDITE, Loot.MYTHOS, Loot.GRIFFIN_LEGENDARY, Loot.DEIFIC_SPADE, Loot.MYTHOS_EXTRAS, Loot.FLEECE, Loot.CLAW, Loot.GRIFFIN_MYTHIC),
	DRAGONS("Dragons", "Extra - Ender Dragons", "Your Accessory Power, and how many Summoning Eyes you place. Eyes matter more for the loot than your damage.",
			Loot.DRAGON_SHORTBOW, Loot.ENDER_ARMOR, Loot.ASPECT_OF_THE_END, Loot.STRONG, Loot.TARANTULA_HELMET, Loot.JUJU, Loot.TIGER, Loot.BLACK_CAT, Loot.TERMINATOR, Loot.ENDER_DRAGON),
	KUUDRA("Kuudra", "Extra - Kuudra", "Your Accessory Power. Have 900 for the first two tiers and 1,200 for the last one. It can't see Kuudra's Kidney, Lung and Heart either.",
			Loot.STORM, Loot.LAVA_ROD, Loot.FIRE_VEIL, Loot.SHEEP, Loot.ASPECT_OF_THE_VOID, Loot.RAGNAROCK, Loot.HYPERION, Loot.BURNING_TERROR, Loot.TERMINATOR, Loot.GOLDEN_DRAGON,
			Loot.SOS_FLARE, Loot.INFERNAL_TERROR);

	final String title;
	/** The step of the Combat Guide, or 0 if it is in an extra note. */
	private final int step;
	/** The note in the guide, or null if it is a step. */
	final String note;
	final String unseen;
	private final List<Thing> things;

	Fight(String title, int step, String unseen, Thing... things) {
		this(title, step, null, unseen, things);
	}

	Fight(String title, String note, String unseen, Thing... things) {
		this(title, 0, note, unseen, things);
	}

	Fight(String title, int step, String note, String unseen, Thing... things) {
		this.title = title;
		this.step = step;
		this.note = note;
		this.unseen = unseen;
		this.things = List.of(things);
	}

	List<Goal> goals(boolean ironman) {
		return things.stream().map(thing -> new Goal(step, "", thing.name, thing.needs, ironman ? thing.ironman : thing.price, thing.gives, thing.done)).toList();
	}

	/**
	 * @param price a formula, or words if it can't be bought
	 * @param ironman how to get it without the Auction House
	 */
	private record Thing(String name, String needs, String price, String ironman, String gives, Predicate<Profile> done) {
		/** @param owned any of these is as good, or better */
		Thing(String name, String needs, String price, String ironman, String gives, String... owned) {
			this(name, needs, price, ironman, gives, profile -> profile.has(owned));
		}
	}

	private static final class Loot {
		private static final String LEVELS = "Raise it at Kat in the Hub";

		private static Predicate<Profile> pet(String name, String rarity) {
			return profile -> profile.pet(name, rarity);
		}

		private static String three(String id) {
			return "bin:" + id + "_CHESTPLATE + bin:" + id + "_LEGGINGS + bin:" + id + "_BOOTS";
		}

		private static String kuudra(String tier) {
			return "10 stars on all pieces of the tier before, then Kuudra Teeth and Crimson Essence at Malik. Beat " + tier + " Kuudra first";
		}

		private static Predicate<Profile> daggers(String... names) {
			return profile -> Stream.of(names).anyMatch(name -> profile.has(name + " dagger"));
		}

		// ---- For more than one fight ----

		static final Predicate<Profile> IN_BURNING = pieces(3, "burning crimson", "fiery crimson", "infernal crimson"), HAS_GOLDEN_DRAGON = pet("Golden Dragon", "legendary");

		static final Thing HEALING = new Thing("Wand of Healing", "Zombie Slayer 1", "bin:WAND_OF_HEALING", "16 Revenant Flesh and a stick", "Heals you",
				"wand of healing", "wand of mending", "wand of restoration", "wand of atonement");
		static final Thing MENDING = new Thing("Wand of Mending", "Zombie Slayer 3", "bin:WAND_OF_MENDING", "Wand of Healing, 1 Revenant Viscera, 12 Enchanted Dark Oak Logs", "Heals you more",
				"wand of mending", "wand of restoration", "wand of atonement");
		static final Thing ATONEMENT = new Thing("Wand of Atonement", "Zombie Slayer 7", "bin:WAND_OF_ATONEMENT", "Wand of Restoration, 64 Revenant Viscera, 64 Enchanted Dark Oak Logs",
				"The best healing wand, for every fight", "wand of atonement");
		static final Thing STRONG = new Thing("Strong Dragon Armor", "Combat 16", set("STRONG_DRAGON"), "240 Dragon Fragments, from Lost Adventurers in the Catacombs. Any dragon armor is fine",
				"Damage and health for the first tiers", pieces(3, NextBest.GOOD_ARMOR));
		static final Thing CRIMSON = new Thing("Crimson Armor", "Combat 22, one Basic Kuudra", set("CRIMSON"), "The chests of Basic Kuudra", "Hits all mobs around you. The armor for almost every fight",
				pieces(3, "crimson", "necron"));
		static final Thing BURNING = new Thing("Burning Crimson Armor", "Combat 32, one Burning Kuudra", three("BURNING_CRIMSON"), kuudra("Burning"),
				"What most good players wear. Three pieces and your best helmet are enough", IN_BURNING);
		static final Thing FIERY = new Thing("Fiery Crimson Armor", "Combat 37, one Fiery Kuudra", three("FIERY_CRIMSON"), kuudra("Fiery"), "The same, stronger. Only if you do this fight a lot",
				pieces(3, "fiery crimson", "infernal crimson"));
		static final Thing WARDEN = new Thing("Warden Helmet", "Zombie Slayer 8", "bin:WARDEN_HELMET", "1 Warden Heart, 2 Revived Hearts, 128 Enchanted Iron Blocks",
				"The most damage of all helmets, but you are only half as fast", "warden helmet");
		static final Thing ANKYLOSAURUS = new Thing("Ankylosaurus pet", "1,000 Defense", "bin:PET-ANKYLOSAURUS-LEGENDARY", "Forge it at HOTM 7: 1 Clubbed Fossil, 1 Flawless Opal",
				"Up to 500 Strength. The strongest pet for its price", pet("Ankylosaurus", "legendary").or(HAS_GOLDEN_DRAGON).or(pet("Ender Dragon", "epic")));
		static final Thing GOLDEN_DRAGON = new Thing("Golden Dragon pet", "A lot of coins in your bank", "bin:PET-GOLDEN_DRAGON-LEGENDARY", "500M coins and 5 perfect gems, in the Crystal Hollows",
				"The strongest pet. It does more damage the more coins you have", HAS_GOLDEN_DRAGON);
		static final Thing RADIANT = new Thing("Radiant Power Orb", "Wolf Slayer 2", "bin:RADIANT_POWER_ORB", "16 Wolf Teeth, 8 Enchanted Emeralds", "Heals you",
				"radiant power orb", "mana flux", "overflux", "plasmaflux");
		static final Thing MANA_FLUX = new Thing("Mana Flux Power Orb", "Wolf Slayer 4", "bin:MANA_FLUX_POWER_ORB", "Radiant Power Orb, 16 Golden Teeth, 4 Enchanted Lapis Blocks", "Heals you, and gives Strength",
				"mana flux", "overflux", "plasmaflux");
		static final Thing OVERFLUX = new Thing("Overflux Power Orb", "Wolf Slayer 6", "bin:OVERFLUX_POWER_ORB", "Mana Flux Power Orb, 1 Overflux Capacitor, 128 Golden Teeth, 24 Enchanted Redstone Blocks",
				"Heals more, and gives more Strength", "overflux", "plasmaflux");
		static final Thing RIFT_NECKLACE = new Thing("Rift Necklace", "", "From The Rift. It gets better with every Timecharm", "From The Rift. It gets better with every Timecharm", "The best necklace for damage",
				"rift necklace", "vengeful monarch necklace");
		static final Thing DAVIDS_CLOAK = new Thing("David's Cloak", "", "From David in the Fusion House. It gets better the more you hunt", "From David in the Fusion House. It gets better the more you hunt",
				"A strong cloak that costs nothing", "david's cloak", "annihilation cloak");
		static final Thing PRIMORDIAL = new Thing("The Primordial", "Spider Slayer 8", "bin:THE_PRIMORDIAL", "1 Primordial Eye, 2 Shriveled Wasps, 192 Soul String, 128 Tarantula Silk",
				"The best belt. Sometimes you can kill a boss twice", "the primordial");
		static final Thing CLAW = new Thing("Manticore Claw", "", "bin:MANTICORE_CLAW", "1 Manti-core from a Manticore, 320 Enchanted Ancient Claws, 64 Enchanted Gold Blocks", "Gloves that copy a part of your pet's stats", "manticore claw");
		static final Thing TERMINATOR = new Thing("Terminator", "Enderman Slayer 7", "bin:TERMINATOR", "1 Judgement Core, 3 Null Blades, 128 Tarantula Silk, 8 Tessellated Ender Pearls, 4 Braided Griffin Feathers",
				"The best bow. It shoots 3 arrows at once", "terminator");
		static final Thing JUJU = new Thing("Juju Shortbow", "Enderman Slayer 5", "bin:JUJU_SHORTBOW", "32 Null Ovoids, 192 Enchanted String, 32 Enchanted Eyes of Ender, 32 Enchanted Quartz Blocks",
				"The best bow for its price, and one of the few that can hurt endermen", "juju shortbow", "terminator");
		static final Thing RAGNAROCK = new Thing("Ragnarock", "Combat 22", "bin:RAGNAROCK_AXE", "20 Hallowed Skulls and a stick", "Use it before a fight: a lot of Strength for 10 seconds", "ragnarock");
		static final Thing TARANTULA_HELMET = new Thing("Tarantula Helmet", "Spider Slayer 4", "bin:TARANTULA_HELMET", "3 Tarantula Silk, 128 Enchanted Iron", "Better than almost every other helmet for its price",
				NextBest.TARANTULA.or(profile -> profile.has("warden helmet", "burning crimson helmet", "fiery crimson helmet", "infernal crimson helmet")));

		// ---- Zombie ----

		private static final String[] ZOMBIE_SWORDS = {"revenant falchion", "reaper falchion", "halberd of the shredded"};
		static final Thing UNDEAD_SWORD = new Thing("Undead Sword", "", "bin:UNDEAD_SWORD", "Free from the Bartender in the Hub", "100% more damage to zombies. Enough for tiers 1 and 2",
				Stream.concat(Stream.of(ZOMBIE_SWORDS), Stream.of("undead sword", "aspect of the dragons", "hyper cleaver", "giant cleaver", "hyperion", "valkyrie", "dark claymore")).toArray(String[]::new));
		static final Thing REVENANT_FALCHION = new Thing("Revenant Falchion", "Zombie Slayer 3", "bin:REVENANT_SWORD", "Undead Sword, 1 Undead Catalyst, 1 Crystallized Heart", "150% more damage to zombies", ZOMBIE_SWORDS);
		static final Thing REAPER_FALCHION = new Thing("Reaper Falchion", "Zombie Slayer 6", "bin:REAPER_SWORD", "Revenant Falchion, 1 Revenant Catalyst, 1 Revived Heart", "200% more damage to zombies, and it heals you",
				"reaper falchion", "halberd of the shredded");
		static final Thing REAPER_ARMOR = new Thing("Reaper Armor", "Zombie Slayer 7", three("REAPER"), "Every piece: a Revenant piece, 64 Revenant Viscera, 1 Revenant Catalyst, 6 Enchanted Diamond Blocks",
				"Double damage to zombies for tier 5. Take it off for anything else", pieces(3, "reaper").or(IN_BURNING));
		static final Thing HALBERD = new Thing("Halberd of the Shredded", "Zombie Slayer 8", "bin:AXE_OF_THE_SHREDDED", "Reaper Falchion, 4 Shards of the Shredded, 256 Revenant Viscera", "250% more damage to zombies. The best one for tier 5",
				"halberd of the shredded");

		// ---- Spider ----

		static final Thing SPIDER_SWORD = new Thing("Spider Sword", "", "100 coins from the Weaponsmith in the Hub", "100 coins from the Weaponsmith in the Hub", "100% more damage to spiders. Enough for tier 1",
				NextBest.orTop("spider sword", "recluse fang", "tarantula fang", "scorpion foil", "sting"));
		static final Thing ARTISANAL = new Thing("Artisanal Shortbow", "Combat 4", "bin:ARTISANAL_SHORTBOW", "600 coins from the Weaponsmith", "For the egg sacs of the boss", "shortbow", "terminator");
		static final Thing RECLUSE = new Thing("Recluse Fang", "Spider Slayer 2", "bin:RECLUSE_FANG", "Spider Sword, 16 Tarantula Webs, 1 Spider Catalyst", "150% more damage to spiders, and it cuts webs",
				NextBest.orTop("recluse fang", "tarantula fang", "scorpion foil", "sting"));
		static final Thing SPIDER_BOW = new Thing("Spider Shortbow", "Spider Slayer 3", "bin:SCORPION_BOW", "3 Spider Catalysts, 3 Tarantula Webs", "Double damage to egg sacs", "spider shortbow", "juju shortbow", "terminator");
		static final Thing TARANTULA_FANG = new Thing("Tarantula Fang", "Spider Slayer 4", "bin:TARANTULA_FANG", "Recluse Fang, 16 Tarantula Silk, 1 Tarantula Catalyst", "200% more damage to spiders",
				NextBest.orTop("tarantula fang", "scorpion foil", "sting"));
		static final Thing TARANTULA_PET = new Thing("Tarantula pet, legendary", "", "bin:PET-TARANTULA-LEGENDARY", "Drops from the boss. " + LEVELS, "The boss blocks your healing. This pet makes that weaker", pet("Tarantula", "legendary"));
		static final Thing FOIL = new Thing("Scorpion Foil", "Spider Slayer 6", "bin:SCORPION_FOIL", "Tarantula Fang, 8 Tarantula Catalysts, 32 Tarantula Silk", "250% more damage to spiders", "scorpion foil", "sting");
		static final Thing PRIMORDIAL_CHESTPLATE = new Thing("Primordial Chestplate", "Spider Slayer 7", "bin:PRIMORDIAL_CHESTPLATE", "Tarantula Chestplate, 1 Tarantula Catalyst, 64 Tarantula Silk, 6 Enchanted Iron Blocks",
				"The boss only blocks half as much of your healing. Wear it with your other armor", "primordial chestplate");
		static final Thing STING = new Thing("Sting", "Spider Slayer 8", "bin:STING", "Scorpion Foil, 4 Shriveled Wasps, 256 Tarantula Silk", "300% more damage to spiders. The best one for tier 5", "sting");

		// ---- Wolf ----

		static final Thing MACE = new Thing("Edible Mace", "Wolf Slayer 2", "bin:EDIBLE_MACE", "32 Wolf Teeth, 18 Enchanted Raw Mutton", "50% more damage to wolves. Its right click stops the howl",
				NextBest.orTop("edible mace", "shaman sword", "pooch sword"));
		static final Thing WOLF_PET = new Thing("Wolf pet, legendary", "", "bin:PET-WOLF-LEGENDARY", "An Epic Wolf pet and 32 Enchanted Spruce Logs at Kat", "Wolves do less damage to you", pet("Wolf", "legendary"));
		static final Thing SHAMAN = new Thing("Shaman Sword", "Wolf Slayer 4", "bin:SHAMAN_SWORD", "Edible Mace, 2 Golden Teeth, 64 Enchanted Iron", "100% more damage to wolves", NextBest.orTop("shaman sword", "pooch sword"));
		static final Thing MASTIFF = new Thing("Mastiff Armor", "Wolf Slayer 5", set("MASTIFF"), "Armor of the Pack, 16 Golden Teeth, 256 Enchanted Fig Logs, 128 Enchanted Gold, 128 Enchanted Diamonds",
				"A lot of health. With all 4 pieces your wolf sword does more damage", whole(NextBest.MASTIFF).or(pieces(4, "wolfhound")).or(pieces(3, NextBest.WITHER)));
		static final Thing POOCH = new Thing("Pooch Sword", "Wolf Slayer 6", "bin:POOCH_SWORD", "Shaman Sword, 64 Golden Teeth, 32 Figstone, 2 Grizzly Salmon", "150% more damage to wolves, and the same again in Mastiff or Wolfhound Armor", "pooch sword");
		static final Thing REPELLENT = new Thing("Wolf Repellent", "Wolf Slayer 6", "bin:WOLF_REPELLENT", "32 Golden Teeth, 4 Figstone, 8 Enchanted Iron Blocks, 1 Red Claw Egg", "Kills a pup at once. You need it for tier 5", "wolf repellent");
		static final Thing WOLFHOUND = new Thing("Wolfhound Armor", "Wolf Slayer 7", set("WOLFHOUND"), "Every piece: a Mastiff piece, 64 Golden Teeth, 32 Enchanted Gold Blocks, 64 Figstone, 16 Mangcore, 1 Red Claw Egg",
				"Made for tier 5: it heals you when you get hit", pieces(4, "wolfhound"));
		static final Thing MONARCH = new Thing("Vengeful Monarch Necklace", "Wolf Slayer 8", "bin:VENGEFUL_MONARCH_GLOVES", "1 Soul of the Omega, 2 Ever Regenerating Hearts, 192 Golden Teeth, 128 Enchanted Gold Blocks",
				"The best necklace for all slayer bosses", "vengeful monarch necklace");

		// ---- Enderman ----

		static final Thing VOIDWALKER = new Thing("Voidwalker Katana", "", "bin:VOIDWALKER_KATANA", "At Enderman Slayer 1: 32 Null Spheres and a stick", "150% more damage to endermen", "voidwalker", "voidedge", "vorpal", "atomsplit");
		static final Thing ENDERMAN_PET = new Thing("Enderman pet, epic", "", "bin:PET-ENDERMAN-EPIC", "Drops from Endermen. " + LEVELS, "Endermen do less damage to you", pet("Enderman", "epic"));
		static final Thing VOIDEDGE = new Thing("Voidedge Katana", "Enderman Slayer 3", "bin:VOIDEDGE_KATANA", "Voidwalker, 1 Null Ovoid, 1 Refined Mithril", "200% more, and Soulcry for many fast hits", "voidedge", "vorpal", "atomsplit");
		static final Thing FINAL_DESTINATION = new Thing("Final Destination Armor", "Enderman Slayer 3", set("FINAL_DESTINATION"), "12 Null Ovoids, 768 Enchanted Redstone", "Grows with every enderman you kill, so get it early",
				pieces(4, "final destination").or(IN_BURNING));
		static final Thing VORPAL = new Thing("Vorpal Katana", "Enderman Slayer 5", "bin:VORPAL_KATANA", "Voidedge, 1 Null Edge, 8 Null Ovoids, 8 Refined Mithril", "250% more, stronger Soulcry", "vorpal", "atomsplit");
		static final Thing ATOMSPLIT = new Thing("Atomsplit Katana", "Enderman Slayer 6", "bin:ATOMSPLIT_KATANA", "Vorpal, 2 Null Blades", "300% more, strongest Soulcry", "atomsplit");
		static final Thing ENDERMAN_PET_MYTHIC = new Thing("Enderman pet, mythic", "", "bin:PET-ENDERMAN-MYTHIC", "1 Enderman Cortex Rewriter and 1M coins at Kat", "Lets you survive tier 4", pet("Enderman", "mythic"));

		// ---- Blaze ----

		static final Thing DAGGERS = new Thing("Firedust and Twilight Dagger", "Blaze Slayer 2", "bin:FIREDUST_DAGGER + bin:MAWDUST_DAGGER",
				"Firedust: 30 Silver Magmafish, 1 Molten Powder, a stick. Twilight: 5 Enchanted Sulphur, 1 Molten Powder, a stick", "You need both to get through the shield",
				daggers("firedust", "kindlebane", "pyrochaos").and(daggers("twilight", "mawdredge", "deathripper")));
		static final Thing DAGGERS_4 = new Thing("Kindlebane and Mawdredge Dagger", "Blaze Slayer 4", "bin:BURSTFIRE_DAGGER + bin:BURSTMAW_DAGGER",
				"Your two daggers, 8 Molten Powder each, 1 Gold Magmafish, 1 Enchanted Sulphur Cube", "The same, stronger", daggers("kindlebane", "pyrochaos").and(daggers("mawdredge", "deathripper")));
		static final Thing DAGGERS_6 = new Thing("Pyrochaos and Deathripper Dagger", "Blaze Slayer 6", "bin:HEARTFIRE_DAGGER + bin:HEARTMAW_DAGGER",
				"Your two daggers, 16 Inferno Vertexes and 64 Molten Powder each, 8 Gold Magmafish, 16 Enchanted Sulphur Cubes", "The strongest daggers", daggers("pyrochaos").and(daggers("deathripper")));
		static final Thing VANQUISHED = new Thing("All 4 Vanquished pieces", "Combat 22", "bin:VANQUISHED_MAGMA_NECKLACE + bin:VANQUISHED_GHAST_CLOAK + bin:VANQUISHED_BLAZE_BELT + bin:VANQUISHED_GLOWSTONE_GAUNTLET",
				"3 Corrupted Nether Stars for each piece, and the Magma, Ghast, Blaze or Glowstone piece", "Necklace, cloak, belt and gloves. Together 10% more damage, and 10% less to you",
				whole(new String[] {"vanquished magma necklace,rift necklace,vengeful monarch necklace", "vanquished ghast cloak,david's cloak,annihilation cloak", "vanquished blaze belt,the primordial",
						"vanquished glowstone gauntlet,demonslayer gauntlet"}));
		static final Thing BLAZE_PET = new Thing("Blaze pet, legendary", "", "bin:PET-BLAZE-LEGENDARY", "At Blaze Rod VI: 64 Enchanted Blaze Powder, 1 Super Enchanted Egg. " + LEVELS, "Makes all your combat stats better on the Crimson Isle",
				pet("Blaze", "legendary").or(HAS_GOLDEN_DRAGON));
		static final Thing GAUNTLET = new Thing("Demonslayer Gauntlet", "Blaze Slayer 4", "bin:DEMONLORD_GAUNTLET", "96 Molten Powder, 64 Enchanted Glowstone, 192 Enchanted Rabbit Hides", "15% more damage to blazes", "demonslayer gauntlet");

		// ---- Diana ----

		private static final String MOBS = "Then better monsters come, with better drops. ";
		private static String stone(String tier) {
			return "1 " + tier + " Griffin Upgrade Stone at Kat";
		}

		static final Thing ANCESTRAL_SPADE = new Thing("Ancestral Spade", "Diana is mayor", "5,000 coins and 32 gold ingots, from Diana", "5,000 coins and 32 gold ingots, from Diana", "Finds the burrows and digs them up",
				"ancestral spade", "archaic spade", "deific spade");
		static final Thing GRIFFIN = new Thing("Griffin pet", "Diana is mayor", "25,000 coins, from Diana", "25,000 coins, from Diana", "Nothing works without it. Keep it out all the time", pet("Griffin", "common"));
		static final Thing CHALLENGER = new Thing("Challenger's Armor", "", set("CHALLENGER"), "32 Griffin Feathers, 512 Ancient Claws and 288 Enchanted Gold for all of it", "Twice as strong in the Hub while Diana is there",
				pieces(4, "challenger", "mythos").or(IN_BURNING));
		static final Thing CHALLENGER_EXTRAS = new Thing("All 4 other Challenger's pieces", "", "bin:CHALLENGER_NECKLACE + bin:CHALLENGER_CLOAK + bin:CHALLENGER_BELT + bin:CHALLENGER_BRACELET",
				"For each one: 4 Griffin Feathers, 64 Ancient Claws, 32 Enchanted Gold", "Necklace, cloak, belt and bracelet. With all 8 pieces you do more damage",
				whole(new String[] {"challenger's necklace,mythos necklace,rift necklace", "challenger's cloak,mythos cloak,golden fleece", "challenger's belt,mythos belt,the primordial", "challenger's bracelet,mythos bracelet,manticore claw"}));
		static final Thing SWORD_OF_REVELATIONS = new Thing("Sword of Revelations", "", "bin:SWORD_OF_REVELATIONS", "1 Hilt of Revelations from Minos Hunters, 12 Griffin Feathers, 8 Enchanted Ancient Claws, 1 Enchanted Gold Block",
				"1.5 times the damage to Diana's monsters, and Magic Find", "sword of revelations", "daedalus blade");
		static final Thing ARCHAIC_SPADE = new Thing("Archaic Spade", "", "bin:ARCHAIC_SPADE", "Your spade, 1 Hilt of Revelations, 32 Griffin Feathers, 8 Enchanted Ancient Claws, 2 Enchanted Gold Blocks", "6 burrows in a row, not 4",
				"archaic spade", "deific spade");
		static final Thing GRIFFIN_EPIC = new Thing("Griffin pet, epic", "", "bin:PET-GRIFFIN-EPIC", "The Uncommon, Rare and Epic Griffin Upgrade Stones, one after the other at Kat", MOBS + "Minotaurs drop Daedalus Sticks", pet("Griffin", "epic"));
		static final Thing DAEDALUS = new Thing("Daedalus Blade", "", "bin:DAEDALUS_AXE", "Sword of Revelations, 2 Daedalus Sticks, 48 Enchanted Gold Blocks", "The best sword for Diana. It copies the stats of your pet", "daedalus blade");
		static final Thing ERUDITE = new Thing("Erudite reforge on your spade", "Mining 30", "buy:DAEDALUS_NOTES", "1 Daedalus Stick, 4 Mythos Fragments, 64 Griffin Feathers, 32 Enchanted Ancient Claws, 128 Enchanted Paper",
				"2 more burrows in a row", "erudite");
		static final Thing MYTHOS = new Thing("Mythos Armor", "", set("MYTHOS"), "4 Mythos Fragments for each Challenger's piece, and Enchanted Ancient Claws, gold or Griffin Feathers", "The better Challenger's Armor",
				pieces(4, "mythos").or(IN_BURNING));
		static final Thing GRIFFIN_LEGENDARY = new Thing("Griffin pet, legendary", "", "bin:PET-GRIFFIN-LEGENDARY", stone("Legendary"), MOBS + "The Minos Inquisitor drops Chimera books. Call your friends for it", pet("Griffin", "legendary"));
		static final Thing DEIFIC_SPADE = new Thing("Deific Spade", "", "bin:DEIFIC_SPADE", "Archaic Spade, 1 Hilt of Revelations, 1 Braided Griffin Feather, 16 Mythos Fragments, 128 Enchanted Ancient Claws, 128 Enchanted Gold Blocks",
				"8 burrows in a row, and better treasure", "deific spade");
		static final Thing MYTHOS_EXTRAS = new Thing("All 4 other Mythos pieces", "", "bin:MYTHOS_NECKLACE + bin:MYTHOS_CLOAK + bin:MYTHOS_BELT + bin:MYTHOS_BRACELET",
				"For each one: the Challenger's piece, 4 Mythos Fragments, 64 Griffin Feathers, 32 Enchanted Ancient Claws, 16 Enchanted Gold Blocks", "More damage, and more coins from the monsters",
				whole(new String[] {"mythos necklace,rift necklace", "mythos cloak,golden fleece", "mythos belt,the primordial", "mythos bracelet,manticore claw"}));
		static final Thing FLEECE = new Thing("Golden Fleece", "", "bin:GOLDEN_FLEECE", "1 Shimmering Wool from King Minos, 1 Braided Griffin Feather, 256 Enchanted Gold Blocks, 128 Enchanted Wool", "The best cloak for Diana: rarer monsters come more often", "golden fleece");
		static final Thing GRIFFIN_MYTHIC = new Thing("Griffin pet, mythic", "", "bin:PET-GRIFFIN-MYTHIC", stone("Mythic"), "Now King Minos and the Manticore can come. They are very strong", pet("Griffin", "mythic"));

		// ---- Dragons ----

		static final Thing DRAGON_SHORTBOW = new Thing("Dragon Shortbow", "", "Free. Finish the quest of the Pearl Dealer in The End", "Free. Finish the quest of the Pearl Dealer in The End", "Its arrows fly to the dragon by themselves",
				"dragon shortbow", "juju shortbow", "terminator");
		static final Thing ENDER_ARMOR = new Thing("Ender Armor", "Combat 12", "Drops from mobs in The End", "Drops from mobs in The End", "Twice as strong in The End",
				pieces(3, "ender ").or(pieces(3, NextBest.GOOD_ARMOR)));
		static final Thing ASPECT_OF_THE_END = new Thing("Aspect of the End", "", "bin:ASPECT_OF_THE_END", "32 Enchanted Eyes of Ender, 1 Enchanted Diamond", "Teleports you to the dragon, and away from it", "aspect of the end", "aspect of the void", "hyperion");
		static final Thing TIGER = new Thing("Tiger pet, legendary", "", "bin:PET-TIGER-LEGENDARY", "From Oringo, the pet seller", "Many more hits. Dragons take many small hits better than one big hit",
				pet("Tiger", "legendary").or(pet("Ender Dragon", "epic")).or(HAS_GOLDEN_DRAGON));
		static final Thing BLACK_CAT = new Thing("Black Cat pet, legendary", "", "bin:PET-BLACK_CAT-LEGENDARY", "From the Fear Mongerer at the Spooky Festival", "Better loot. Change to it before the dragon dies", pet("Black Cat", "legendary"));
		static final Thing ENDER_DRAGON = new Thing("Ender Dragon pet, epic", "", "bin:PET-ENDER_DRAGON-EPIC", "Very rare from dragons. Place as many eyes as you can", "Much more damage to everything in The End", pet("Ender Dragon", "epic"));

		// ---- Kuudra ----

		static final Thing STORM = new Thing("Storm's Chestplate, Leggings and Boots", "Floor 7", three("WISE_WITHER"), "Every piece: a Wither piece and 8 L.A.S.R.'s Eyes",
				"The first armor for Kuudra. Wear Wither Goggles with it. Aurora Armor is fine, too", pieces(3, "storm", "aurora", "terror"));
		static final Thing LAVA_ROD = new Thing("Magma Rod", "Fishing 27", "bin:MAGMA_ROD", "10 Silver Magmafish, 3 sticks", "You fish the supplies out of the lava with it", "magma rod", "inferno rod", "hellfire rod", "topaz rod", "lava rod");
		static final Thing FIRE_VEIL = new Thing("Fire Veil Wand", "Combat 22", "bin:FIRE_VEIL_WAND", "10 Spell Powder, 10 Lumino Fiber, a stick", "Kills the small mobs around you", "fire veil");
		static final Thing SHEEP = new Thing("Sheep pet, legendary", "", "bin:PET-SHEEP-LEGENDARY", "At Raw Mutton III: 256 Raw Mutton, 1 Enchanted Egg. " + LEVELS, "Your magic costs less mana and does more damage", pet("Sheep", "legendary").or(HAS_GOLDEN_DRAGON));
		static final Thing ASPECT_OF_THE_VOID = new Thing("Aspect of the Void", "Enderman Slayer 6", "bin:ASPECT_OF_THE_VOID", "32 Null Ovoids and your Aspect of the End", "Teleports you with the supplies", "aspect of the void");
		static final Thing HYPERION = new Thing("Hyperion", "Floor 7", "bin:HYPERION", "Necron's Handle, 24 Wither Catalysts, 8 L.A.S.R.'s Eyes", "Clears mobs, and many parties want it", "hyperion", "astraea", "scylla", "valkyrie");
		static final Thing BURNING_TERROR = new Thing("Burning Terror Armor", "Combat 32, one Burning Kuudra", three("BURNING_TERROR"), kuudra("Burning"), "The armor for bows. For tiers 3 and 4",
				pieces(3, "burning terror", "fiery terror", "infernal terror"));
		static final Thing SOS_FLARE = new Thing("SOS Flare", "Blaze Slayer 7", "bin:SOS_FLARE", "Alert Flare, 1 Inferno Apex, 16 Inferno Vertexes, 128 Molten Powder, Wilson's Engineering Plans", "Heals the whole party for 3 minutes", "sos flare");
		static final Thing INFERNAL_TERROR = new Thing("Infernal Terror Armor", "Combat 42, one Infernal Kuudra", three("INFERNAL_TERROR"), kuudra("Infernal"), "For tier 5", pieces(3, "infernal terror"));
	}
}
