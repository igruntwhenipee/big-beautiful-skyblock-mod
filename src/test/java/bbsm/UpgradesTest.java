package bbsm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UpgradesTest {
	private static final String EMPTY = "{\"skills\":{\"mining\":{\"level\":{\"level\":%d}}}}";

	private static String sample(String part) throws IOException {
		return Files.readString(Path.of("src/gametest/resources/skycrypt-" + part + ".json"));
	}

	private static List<String> names(Profile profile, Prices prices) {
		return Upgrades.missing(profile, prices).stream().map(Upgrades.Upgrade::name).toList();
	}

	@Test
	void readsAProfile() throws IOException {
		Profile profile = new Profile(sample("stats"), sample("combined"));
		assertFalse(profile.ironman);
		assertEquals(8, profile.hotm);
		assertEquals(200e6, profile.coins);
		assertEquals(4, profile.pieces(Profile.ARMOR, "divan"));
		assertEquals(8, profile.gems(Profile.JADE, Profile.FLAWLESS, "divan"));
		assertEquals(4, profile.gems(Profile.TOPAZ, 0, "divan"));
		assertEquals(0, profile.gems(Profile.TOPAZ, Profile.PERFECT, "divan"));
		// An open slot and a locked one are not gemstones.
		assertEquals(1, new Profile.Item("x", List.of("\u00a78[\u00a77x\u00a78] \u00a78[x] \u00a76[\u00a7ax\u00a76]")).gems(Profile.JADE, 0));
		assertEquals(4, profile.pieces(Profile.EQUIPMENT, "titanium"));
		assertTrue(profile.has("dr-x655") && profile.has("haste artifact") && profile.mentioned("amber-polished drill engine"));
		assertTrue(profile.pet("Scatha", "common") && !profile.pet("Scatha", "epic"));
		assertTrue(profile.maxed("Great Explorer") && !profile.maxed("Powder Buff"));
	}

	@Test
	void saysTheNextUpgrade() throws IOException {
		Profile profile = new Profile(sample("stats"), sample("combined"));
		Prices prices = new Prices();
		assertEquals(6, Upgrades.step(profile));
		List<String> names = names(profile, prices);
		// Cheap and forgotten comes first, even though that step is long over.
		assertEquals(List.of("Lapidary V on the drill", "Powder Buff to the maximum"), names.subList(0, 2));
		assertTrue(names.containsAll(List.of("Prismatic V on the drill", "Efficiency X on the drill", "Quick Claw on a level 100 pet",
				"Recombobulator on each Divan piece")));
		assertFalse(names.contains("Bejeweled Collar on your pet") || names.contains("Recombobulator on the drill") || names.contains("Haste Artifact")
				|| names.contains("Stellar on the drill") || names.contains("Glacial on the drill, in place of Stellar"));
		// The drill, its engine and the golem are there already. The Pendant has to wait for HOTM 10.
		assertFalse(names.contains("Titanium Drill DR-X655") || names.contains("Amber-Polished Drill Engine")
				|| names.contains("Legendary Glacite Golem, level 100") || names.contains("Flawless gems in Divan"));
		assertTrue(names.contains("Flitter shards, 96 for level 10") && !names.contains("Miner Zombie shards, 96 for level 10"));
		assertEquals("Pendant of Divan with Perfect gems", names.getLast());
		// The end game goes by what 1% more costs today.
		prices.readBazaar("{\"success\":true,\"products\":{\"PERFECT_TOPAZ_GEM\":{\"quick_status\":{\"sellPrice\":1,\"buyPrice\":100000000}},"
				+ "\"DIVAN_POWDER_COATING\":{\"quick_status\":{\"sellPrice\":1,\"buyPrice\":50000000}}}}");
		names = names(profile, prices);
		assertTrue(names.indexOf("Divan's Powder Coating on the drill") < names.indexOf("4 Perfect Topaz in Divan"));
		String page = Upgrades.page(profile, prices, step -> "Step " + step);
		assertTrue(page.contains("You are on Step 6\n> **Goal:** HOTM 10. You are HOTM 8."), page);
		String filled = new LiveNote(page, prices).text;
		assertTrue(filled.contains("| 400.0M |") && filled.contains("| unknown |") && !filled.contains("%%"), filled);
		assertTrue(page.contains("- **Forge:** 2 of 7 slots in use"), page);
	}

	@Test
	void startsAtTheRightStep() {
		for (boolean ironman : new boolean[] {false, true}) {
			String stats = "{\"game_mode\":\"" + (ironman ? "ironman" : "") + "\"}";
			assertEquals(1, Upgrades.step(new Profile(stats, EMPTY.formatted(0))));
			assertEquals(2, Upgrades.step(new Profile(stats, EMPTY.formatted(3))));
			assertEquals(3, Upgrades.step(new Profile(stats, EMPTY.formatted(4))));
			assertEquals(4, Upgrades.step(new Profile(stats, EMPTY.formatted(6))));
			assertEquals(8, Upgrades.step(new Profile(stats, EMPTY.formatted(10))));
		}
		assertEquals("Jungle Pickaxe", names(new Profile("{\"game_mode\":\"ironman\"}", EMPTY.formatted(4)), new Prices()).stream()
				.filter(name -> !name.equals("Mithril equipment") && !name.equals("Haste Artifact")).findFirst().orElse(""));
		// What Ironman players need is never a price.
		assertFalse(Upgrades.page(new Profile("{\"game_mode\":\"ironman\"}", EMPTY.formatted(10)), new Prices(), step -> "").contains("%%="));
	}

	@Test
	void checksTheDrill() {
		Prices prices = new Prices();
		Profile.Item drill = new Profile.Item("stellar titanium drill dr-x655", List.of("\u00a77Mining Fortune: \u00a7a+300", "\u00a79Efficiency X, Fortune III,",
				"\u00a7d\u00a7lFlowstate III", "\u00a76\u00a7lLEGENDARY DRILL"));
		assertEquals(10, drill.enchantment("efficiency"));
		assertEquals(0, drill.enchantment("lapidary"));
		assertTrue(drill.isDrill() && !new Profile.Item("amber-polished drill engine", List.of()).isDrill());
		String page = Upgrades.drillPage(drill, "Stellar Titanium Drill DR-X655", false, prices);
		assertTrue(page.contains("| Fortune IV |") && page.contains("| Recombobulator |") && page.contains("| Glacial, in place of Stellar |"), page);
		assertFalse(page.contains("Efficiency") || page.contains("Flowstate") || page.contains("| Stellar") || page.contains("Haste"), page);
		// A small drill is soon replaced.
		page = Upgrades.drillPage(new Profile.Item("mithril drill sx-r226", List.of("x")), "Mithril Drill SX-R226", false, prices);
		assertTrue(page.contains("| Lapidary V |") && !page.contains("Engine") && page.contains("Don't buy the expensive"), page);
		assertFalse(Upgrades.drillPage(drill, "x", true, prices).contains("%%"));
		assertTrue(Upgrades.drillPage(null, "", false, prices).contains("no drill with you"));
	}

	private static Gear.Thing thing(String name, String... lore) {
		return new Gear.Thing(name, List.of(lore));
	}

	@Test
	void remembersTheMenus(@TempDir Path folder) throws IOException {
		Gear gear = new Gear();
		gear.onText("\u00a7aYou are playing on profile: \u00a7ePear\u00a7b (Co-op)");
		assertEquals(5, gear.toOpen().size());
		gear.readThings("Large Chest", List.of(thing("\u00a76Divan's Drill", "x")));
		gear.readThings("Heart of the Mountain", List.of());
		assertTrue(gear.profile(false) == null && !gear.asksForHotm());

		// Only reached tiers in view: it may be higher.
		gear.readThings("Heart of the Mountain", List.of(thing("\u00a7aTier 6"), thing("\u00a7aTier 7"),
				thing("\u00a7aCore of the Mountain", "\u00a77Level 3\u00a78/10"), thing("\u00a7aGreat Explorer", "\u00a77Level 20"),
				thing("\u00a7cPowder Buff", "\u00a77Level 1")));
		assertTrue(gear.profile(false) == null && gear.asksForHotm());
		gear.nextOwnHotm();
		assertEquals(1, gear.profile(false).hotm);
		gear.readThings("Heart of the Mountain", List.of(thing("\u00a7aTier 7"), thing("\u00a7eTier 8"), thing("\u00a7cTier 9")));
		assertFalse(gear.asksForHotm());

		gear.readThings("(1/2) Pets", List.of(thing("\u00a7e\u2b50 \u00a77[Lvl 100] \u00a76Scatha\u00a75 \u2726", "\u00a76Held Item: \u00a79Quick Claw")));
		assertTrue(gear.toOpen().stream().anyMatch(line -> line.contains("Look at all 2 pages, 1 done")), gear.toOpen().toString());
		gear.readThings("(2/2) Pets", List.of(thing("\u00a77[Lvl 1] \u00a7fMithril Golem")));
		gear.readThings("Stats & Equipment", List.of(thing("\u00a76Chestplate of Divan",
				"\u00a77Gemstones: \u00a76[\u00a7a\u2618\u00a76] \u00a76[\u2e15] \u00a78[\u00a78\u2726]"), thing("\u00a75Titanium Cloak")));
		gear.readThings("Accessory Bag (1/1)", List.of(thing("\u00a75Haste Artifact", "\u00a75\u00a7lEPIC ACCESSORY")));
		assertEquals(null, gear.ownedAttributes());
		gear.readThings("Attribute Menu", List.of(thing("\u00a7aFortunate Miner X"), thing("\u00a7aSearch Attributes")));
		assertEquals(java.util.Set.of("Fortunate Miner"), gear.ownedAttributes());
		assertEquals(List.of(), gear.toOpen());

		gear.save(folder.resolve("gear.json"));
		Gear again = new Gear();
		again.load(folder.resolve("gear.json"));
		Profile profile = again.profile(true);
		assertTrue(profile.ironman && profile.hotm == 7 && profile.coreOfTheMountain == 3);
		assertTrue(profile.maxed("Great Explorer") && !profile.maxed("Powder Buff"));
		assertTrue(profile.pet("Scatha", "legendary") && profile.petHolds("quick claw") && !profile.pet("Mithril Golem", "uncommon"));
		// The game may write the color once if the gemstone has the color of its tier.
		assertEquals(1, profile.gems(Profile.AMBER, Profile.PERFECT, "divan"));
		assertEquals(1, profile.gems(Profile.JADE, Profile.PERFECT, "divan"));
		assertTrue(profile.has("haste artifact") && profile.pieces(Profile.EQUIPMENT, "titanium") == 1 && !profile.has("divan's drill"));
		assertEquals(10, profile.attribute("Fortunate Miner"));
		assertFalse(Upgrades.page(profile, new Prices(), step -> "").contains("Powder in all"));

		// Another profile has other things, and the first one keeps its own.
		again.onText("Profile: Zucchini");
		assertEquals(5, again.toOpen().size());
		again.onText("Profile: Pear");
		assertEquals(0, again.toOpen().size());
		// Fewer pages than before: the old ones are gone.
		again.readThings("Pets", new ArrayList<>(List.of(thing("\u00a77[Lvl 1] \u00a7fMithril Golem"))));
		assertFalse(again.profile(false).pet("Scatha", "common"));
	}

	@Test
	void doesNotAskForChestsAtTheTop() {
		Gear gear = new Gear();
		for (int tier : new int[] {9, 10}) {
			gear.readThings("Heart of the Mountain", List.of(thing("\u00a7aTier " + tier), thing("\u00a7eTier " + (tier + 1)),
					thing("\u00a7cGreat Explorer", "\u00a77Level 1\u00a78/20")));
			assertEquals(tier == 9, names(gear.profile(false), new Prices()).contains("Great Explorer to the maximum"));
		}
	}

	@Test
	void keepsTheColorsOfAnItem() {
		assertEquals("\u00a76[\u00a7ax\u00a76]", Gear.coded(Component.literal("[").withStyle(ChatFormatting.GOLD)
				.append(Component.literal("x").withStyle(ChatFormatting.GREEN)).append("]")));
	}

	@Test
	void doesNotTrustSkyCryptOrTheClipboard() {
		assertThrows(RuntimeException.class, () -> new Profile("{}", "{\"skills\":null}"));
		assertTrue(Upgrades.page(new Profile("{\"apiSettings\":{\"inventory\":false}}", EMPTY.formatted(5)), new Prices(), step -> "")
				.contains("can't see your items"));
		assertTrue(SkyCrypt.isKey("skycrypt_abcDEF123456"));
		assertFalse(SkyCrypt.isKey("") || SkyCrypt.isKey("hello") || SkyCrypt.isKey("skycrypt_abc\r\nHost: x"));
	}
}