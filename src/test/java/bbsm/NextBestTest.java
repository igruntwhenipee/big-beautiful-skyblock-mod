package bbsm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bbsm.NextBest.Goal;
import bbsm.NextBest.Skill;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.function.ToIntFunction;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class NextBestTest {
	private static final int BERSERK = 0, ARCHER = 1, MAGE = 2, TANK = 3;
	private static final ToIntFunction<String> UNKNOWN = name -> -1;
	private final Gear gear = new Gear();

	private void own(String... names) {
		gear.readThings("Inventory", Stream.of(names).map(name -> new Gear.Thing(name, List.of("x"))).toList());
	}

	private List<String> missing(Skill skill, int playedClass, ToIntFunction<String> slayer) {
		return NextBest.missing(skill, gear.anyProfile(false), playedClass, slayer).stream().map(Goal::name).toList();
	}

	private List<String> combat(Fight fight) {
		return missing(Skill.COMBAT, fight.ordinal(), UNKNOWN);
	}

	/** Every fight without a step has its own note, and dungeons no longer send Tanks after a pet that lost its shield. */
	@Test
	void everyFightHasItsNote() {
		for (Fight fight : Fight.values()) {
			assertEquals(fight.note == null, fight.goals(false).getFirst().step() > 0, fight.title);
			if (fight.note != null) assertTrue(Files.exists(Path.of("src/main/resources/combat", fight.note + ".md")), fight.note);
		}
		List<String> tank = missing(Skill.MASTER, TANK, UNKNOWN);
		assertTrue(tank.contains("Ankylosaurus pet") && !tank.toString().contains("Yeti"), tank.toString());
		String page = NextBest.page(Skill.COMBAT, gear.anyProfile(false), Fight.DIANA.ordinal(), UNKNOWN, new Prices(), step -> "Step " + step);
		assertTrue(page.contains("**From the guide:** Extra - Diana") && page.contains("Taming level"), page);
	}

	@Test
	void everyListFollowsItsGuide() throws IOException {
		for (Skill skill : Skill.values()) for (boolean ironman : new boolean[] {false, true}) for (int i = 0; i < (skill == Skill.COMBAT ? Fight.values() : NextBest.CLASSES.toArray()).length; i++) {
			Path folder = Path.of("src/main/resources", Config.GUIDES.get(skill.guide));
			List<String> steps;
			try (Stream<Path> files = Files.walk(folder)) {
				steps = files.filter(file -> !file.toString().contains(ironman ? "Normal" : "Ironman")).map(file -> file.getFileName().toString().replaceFirst(" - .*", "")).toList();
			}
			List<Goal> goals = NextBest.goals(skill, ironman, i);
			assertEquals(goals.size(), new HashSet<>(goals.stream().map(Goal::name).toList()).size(), "Twice in " + skill);
			int last = 0;
			for (Goal goal : goals) {
				assertTrue(steps.contains(goal.step() == 0 ? "Extra" : "Step " + goal.step()), skill + ": " + goal.name() + ", step " + goal.step());
				assertTrue(goal.step() >= last, goal.name() + " is out of order");
				last = goal.step();
				assertFalse(ironman && goal.hasPrice(), goal.name() + " can't be bought on Ironman");
				assertFalse((goal.name() + goal.needs() + goal.cost() + goal.gives()).contains("|"), goal.name());
			}
		}
	}

	@Test
	void neverAsksForSomethingWorseThanWhatYouHave() {
		assertEquals("Undead Sword", combat(Fight.ZOMBIE).getFirst());
		own("Heroic Reaper Falchion", "Atomsplit Katana \u272a", "Wand of Atonement", "Pyrochaos Dagger", "Mawdredge Dagger", "Mastiff Crown", "Mastiff Chestplate", "Mastiff Leggings",
				"Ancient Fiery Crimson Chestplate", "Ancient Burning Crimson Leggings", "Ancient Infernal Crimson Boots");
		assertEquals(List.of("Ankylosaurus pet", "Halberd of the Shredded", "Warden Helmet"), combat(Fight.ZOMBIE));
		List<String> enderman = combat(Fight.ENDERMAN), blaze = combat(Fight.BLAZE);
		for (String done : List.of("Voidwalker Katana", "Vorpal Katana", "Final Destination Armor", "Wand of Healing", "Burning Crimson Armor")) assertFalse(enderman.contains(done), done);
		for (String done : List.of("Firedust and Twilight Dagger", "Kindlebane and Mawdredge Dagger", "Crimson Armor", "Burning Crimson Armor")) assertFalse(blaze.contains(done), done);
		assertTrue(blaze.contains("Pyrochaos and Deathripper Dagger") && blaze.contains("Fiery Crimson Armor"), blaze.toString());
		assertTrue(combat(Fight.WOLF).contains("Mastiff Armor"));

		own("Withered Hyperion \u272a\u272a\u272a\u272a\u272a", "Storm's Helmet", "Storm's Chestplate", "Storm's Leggings", "Storm's Boots");
		List<String> mage = missing(Skill.DUNGEONS, MAGE, UNKNOWN);
		for (String done : List.of("Dreadlord Sword", "Spirit Sceptre", "Dark Goggles", "Wither Goggles", "Wise Dragon Armor", "Necromancer Lord Armor", "Storm's Chestplate, Leggings and Boots", "Hyperion"))
			assertFalse(mage.contains(done), done);
		assertTrue(mage.contains("Bonzo's Mask"));
	}

	/** A player with 10 star Storm's armor was told to get Shadow Assassin Armor. */
	@Test
	void theBestArmorOfAnotherClassIsStillBetter() {
		own("Necrotic Wither Goggles", "Loving Storm's Chestplate \u272a\u272a\u272a\u272a\u272a\u278d", "Necrotic Storm's Leggings", "Necrotic Storm's Boots",
				"Ancient Diamond Necron Head", "Heroic Hyperion", "Blended Implosion Belt");
		for (int i = 0; i < NextBest.CLASSES.size(); i++) {
			List<String> left = missing(Skill.DUNGEONS, i, UNKNOWN);
			for (String done : List.of("Shadow Assassin Armor", "Old Dragon Armor", "Unstable Dragon Armor", "Necromancer Lord Armor", "Tarantula Helmet", "Zombie's Heart"))
				assertFalse(left.contains(done), NextBest.CLASSES.get(i) + ": " + done);
			assertEquals(i != MAGE, left.contains("Adaptive Belt"));
		}
		List<String> small = Stream.of(Fight.SPIDER, Fight.WOLF).flatMap(fight -> combat(fight).stream()).toList();
		for (String done : List.of("Recluse Fang", "Tarantula Fang", "Edible Mace", "Shaman Sword", "Mastiff Armor", "Tarantula Helmet")) assertFalse(small.contains(done), done);
		assertTrue(small.containsAll(List.of("Scorpion Foil", "Pooch Sword")) && combat(Fight.ENDERMAN).contains("Voidwalker Katana"));
	}

	/** The menu scrolls, and the core is not on the first screen. */
	@Test
	void doesNotAskForACoreItHasNotSeen() {
		List<Gear.Thing> tiers = java.util.stream.IntStream.rangeClosed(6, 10).mapToObj(i -> new Gear.Thing("\u00a7aTier " + i, List.of())).toList();
		gear.readThings("Heart of the Mountain", tiers);
		assertFalse(mining().contains("Core of the Mountain"), mining());
		assertTrue(gear.toOpen().toString().contains("Heart of the Mountain"));
		gear.readThings("Heart of the Mountain", List.of(new Gear.Thing("\u00a7aCore of the Mountain", List.of("\u00a77Level 7"))));
		assertFalse(gear.toOpen().toString().contains("Heart of the Mountain"));
		assertTrue(mining().contains("Core of the Mountain 10") && !mining().contains("Core of the Mountain 7") && !mining().contains("Core of the Mountain 3"), mining());
		gear.readThings("Heart of the Mountain", List.of(new Gear.Thing("\u00a7cCore of the Mountain", List.of("\u00a77Level 1"))));
		assertTrue(mining().contains("Core of the Mountain 3"), mining());
	}

	private String mining() {
		return Upgrades.missing(gear.profile(false), new Prices()).stream().map(Upgrades.Upgrade::name).toList().toString();
	}

	@Test
	void everyClassHasItsOwnGear() {
		assertTrue(missing(Skill.DUNGEONS, BERSERK, UNKNOWN).contains("Giant Cleaver"));
		assertTrue(missing(Skill.DUNGEONS, ARCHER, UNKNOWN).contains("Juju Shortbow") && !missing(Skill.DUNGEONS, ARCHER, UNKNOWN).contains("Giant Cleaver"));
		// Players don't buy Goldor's Armor any more. Who has it may keep it on the regular floors.
		String necron = "Necron's Chestplate and Leggings";
		for (int i = 0; i < NextBest.CLASSES.size(); i++) for (Skill skill : List.of(Skill.DUNGEONS, Skill.MASTER)) {
			List<String> all = missing(skill, i, UNKNOWN);
			assertFalse(all.toString().contains("Goldor"), all.toString());
			assertEquals(i != MAGE, all.contains(necron) && all.contains("Maxor's Boots"));
			assertEquals(i == MAGE, all.contains("Storm's Chestplate, Leggings and Boots"));
		}
		own("Goldor's Helmet", "Goldor's Chestplate", "Goldor's Leggings", "Goldor's Boots");
		assertFalse(missing(Skill.DUNGEONS, TANK, UNKNOWN).contains(necron));
		assertTrue(missing(Skill.MASTER, TANK, UNKNOWN).contains(necron));
	}

	@Test
	void masterModeKnowsTheSetPlayersWear() {
		own("Ancient Diamond Sadan Head", "Skeleton Master Chestplate", "Ancient Necron's Leggings", "Necrotic Maxor's Boots", "Juju Shortbow");
		String necron = "Necron's Chestplate and Leggings";
		assertTrue(missing(Skill.MASTER, ARCHER, UNKNOWN).contains(necron), "A bad chestplate is not enough");
		own("Ancient Diamond Sadan Head", "Skeleton Master Chestplate \u272a\u272a\u272a\u272a\u272a", "Ancient Necron's Leggings", "Necrotic Maxor's Boots", "Juju Shortbow");
		List<String> left = missing(Skill.MASTER, ARCHER, UNKNOWN);
		for (String done : List.of(necron, "Maxor's Boots", "Necron's Helmet", "Golden Boss Head", "Skeleton Master Chestplate", "Juju Shortbow")) assertFalse(left.contains(done), done);
		assertTrue(left.containsAll(List.of("Terminator", "Spirit Mask", "Gyrokinetic Wand")) && !left.contains("Dark Claymore"), left.toString());
		assertFalse(missing(Skill.DUNGEONS, ARCHER, UNKNOWN).contains("Gyrokinetic Wand"));
		assertTrue(missing(Skill.MASTER, MAGE, UNKNOWN).containsAll(List.of("Dark Claymore", "Implosion Belt")));
	}

	@Test
	void putsWhatIsLockedBehindTheRest() {
		own("Undead Sword");
		assertEquals("Wand of Healing", combat(Fight.ZOMBIE).getFirst());
		List<String> locked = missing(Skill.COMBAT, Fight.ZOMBIE.ordinal(), name -> name.equals("Zombie") ? 0 : 9);
		assertEquals("Strong Dragon Armor", locked.getFirst());
		assertEquals(List.of("Wand of Healing", "Revenant Falchion"), locked.subList(locked.indexOf("Wand of Healing"), locked.indexOf("Wand of Healing") + 2));
	}

	@Test
	void readsTheAxeTheArmorAndTheShards() {
		// Without an axe or armor, nothing on it is missing yet.
		List<String> start = missing(Skill.FORAGING, 0, UNKNOWN);
		assertEquals("Treecapitator", start.getFirst());
		assertFalse(start.contains("Karma V on the axe") || start.contains("Forest Pledge V on all armor"));
		List<String> lore = List.of("\u00a79First Impression V, Karma IV", "\u00a79Absorb III");
		gear.readThings("Inventory", List.of(new Gear.Thing("Moonglade Helix Chopper \u272a\u272a\u272a\u272a\u272a", lore), new Gear.Thing("Fig Cap", List.of("Forest Pledge V")),
				new Gear.Thing("Figmail", List.of("Forest Pledge V")), new Gear.Thing("Fig Trousers", List.of("Forest Pledge V")), new Gear.Thing("Helix Boots", List.of("Forest Pledge V"))));
		gear.readThings("Attribute Menu", List.of(new Gear.Thing("Chop X", List.of()), new Gear.Thing("Strong Legs IX", List.of())));
		List<String> later = missing(Skill.FORAGING, 0, UNKNOWN);
		for (String done : List.of("Treecapitator", "Canopy Armor", "Fig Armor", "Helix Chopper", "First Impression V on the axe", "Moonglade reforge on the axe",
				"Absorb on the axe", "Forest Pledge V on all armor", "48 Hummingbird shards")) assertFalse(later.contains(done), done);
		assertTrue(later.containsAll(List.of("Helix Armor", "Karma V on the axe", "64 Mochibear shards", "Five stars on axe and armor")), later.toString());
	}

	@Test
	void writesAPage() {
		Prices prices = new Prices();
		prices.readAuctions("{\"UNDEAD_SWORD\":70,\"WAND_OF_HEALING\":69000}");
		String page = new LiveNote(NextBest.page(Skill.COMBAT, gear.anyProfile(false), BERSERK, UNKNOWN, prices, step -> "Step " + step), prices).text;
		assertTrue(page.contains("## Next upgrade: Undead Sword") && page.contains("**From the guide:** Step 1") && page.contains("| Wand of Healing | Zombie Slayer 1 | 69k |"), page);
		assertFalse(page.contains("%%"), page);
		assertEquals(List.of("Stats & Equipment", "Pets"), gear.toOpen(Skill.COMBAT.menus).stream().map(line -> line.replaceAll("\\*\\*(.*)\\*\\*.*", "$1")).toList());
		assertFalse(gear.toOpen(Skill.FORAGING.menus).toString().contains("Heart of the Mountain"));
	}
}
