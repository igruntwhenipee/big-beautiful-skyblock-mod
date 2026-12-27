package bbsm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MoneyTest {
	private static String product(String id, double sell, double buy) {
		return "\"" + id + "\":{\"quick_status\":{\"sellPrice\":" + sell + ",\"buyPrice\":" + buy + "}}";
	}

	private static String item(String id, String name, double npc) {
		return "{\"id\":\"" + id + "\",\"name\":\"" + name + "\"" + (npc > 0 ? ",\"npc_sell_price\":" + npc : "") + "}";
	}

	private static Prices prices() {
		Prices prices = new Prices();
		prices.readBazaar("{\"success\":true,\"products\":{" + String.join(",", product("TUNGSTEN", 70, 200),
				product("ENCHANTED_TUNGSTEN", 16_000, 17_000), product("FINE_ONYX_GEM", 32_000, 40_000),
				product("TUNGSTEN_KEY", 3_000_000, 3_200_000), product("SUSPICIOUS_SCRAP", 100_000, 120_000)) + "}}");
		prices.readItems("{\"success\":true,\"items\":[" + String.join(",", item("TUNGSTEN", "Tungsten", 10),
				item("ENCHANTED_TUNGSTEN", "Enchanted Tungsten", 1600), item("FINE_ONYX_GEM", "Fine Onyx Gemstone", 38_400),
				item("ROUGH_ONYX_GEM", "Rough Onyx Gemstone", 6), item("GOBLIN_EGG_YELLOW", "Yellow Goblin Egg", 10_000),
				item("SUSPICIOUS_SCRAP", "Suspicious Scrap", 0)) + "]}");
		return prices;
	}

	@Test
	void takesTheFormThatPaysMost() {
		Prices prices = prices();
		assertEquals(98.75, prices.raw(Material.TUNGSTEN, false), 1e-6);
		assertEquals(10, prices.raw(Material.TUNGSTEN, true), 1e-6);
		assertEquals(5 * 0.9875, prices.raw(Material.ONYX, false), 1e-6);
		assertEquals(6, prices.raw(Material.ONYX, true), 1e-6);
		// Not sold to that buyer, so the other one counts.
		assertEquals(10_000, prices.sell("GOBLIN_EGG_YELLOW", false), 1e-6);
		assertEquals(98_750, prices.sell("SUSPICIOUS_SCRAP", true), 1e-6);
		assertEquals("ROUGH_ONYX_GEM", prices.id("\u00a7f\u2727 Rough Onyx Gemstone"));
	}

	@Test
	void compactingInTheSacksIsNotLost() {
		Earnings earnings = new Earnings(prices());
		earnings.spend(Material.TUNGSTEN, 60_000);
		String added = "\u00a7aAdded items:\n  \u00a7a+738 \u00a7fTungsten \u00a77(Dwarven Sack)\n  \u00a7a+5 \u00a79Enchanted Tungsten \u00a77(Dwarven Sack)";
		String removed = "Removed items:\n  -800 Tungsten (Dwarven Sack)";
		earnings.onSacks(List.of(added, added, removed, removed), 0, 0);
		assertEquals(738 * 98.75, earnings.sessionCoins(false), 1e-3);
		assertEquals(738 * 98.75 * 60, earnings.rate(Material.TUNGSTEN, false), 1e-3);
		// The other price applies to what was already mined.
		assertEquals(7380, earnings.sessionCoins(true), 1e-6);
		// Taking items out by hand is not a loss.
		earnings.onSacks(List.of("  -5,000 Enchanted Tungsten (Dwarven Sack)"), 0, 0);
		assertEquals(7380, earnings.sessionCoins(true), 1e-6);
	}

	@Test
	void onlyTheTimeSpentOnAnOreCounts() {
		Earnings earnings = new Earnings(prices());
		assertEquals(Double.NaN, earnings.totalRate(false));
		earnings.spend(Material.TUNGSTEN, 10_000);
		earnings.onSacks(List.of("+100 Tungsten (Dwarven Sack)"), 0, 0);
		assertEquals(Double.NaN, earnings.rate(Material.TUNGSTEN, true));
		earnings.spend(Material.TUNGSTEN, 50_000);
		earnings.spend(Material.ONYX, 60_000);
		assertEquals(60_000, earnings.rate(Material.TUNGSTEN, true), 1e-3);
		assertEquals(30_000, earnings.totalRate(true), 1e-3);
		assertEquals(Double.NaN, earnings.rate(Material.ONYX, true));
	}

	@Test
	void corpseLootCountsOnceAndKeysCost() {
		Earnings earnings = new Earnings(prices());
		earnings.spend(null, 3_600_000);
		for (String line : List.of("  LAPIS CORPSE LOOT!  (4)", "", "  REWARDS (4)", "    Yellow Goblin Egg",
				"     Fine Onyx Gemstone x2", "    Glacite Powder x5,690", "\u25ac\u25ac\u25ac\u25ac", "    Yellow Goblin Egg")) {
			earnings.onChat(line, 1000);
		}
		assertEquals(10_000 + 2 * 38_400, earnings.sessionCoins(true), 1e-6);
		assertEquals(86_800, earnings.corpseLoot(true), 1e-3);
		assertEquals(0, earnings.keyCost());
		// The same gemstones arriving in the sack, with one more that was mined.
		earnings.onSacks(List.of("+3 Fine Onyx Gemstone (Gemstone Sack)"), 5000, 0);
		assertEquals(10_000 + 3 * 38_400, earnings.sessionCoins(true), 1e-6);
		earnings.onChat("  TUNGSTEN CORPSE LOOT! ", 9000);
		assertEquals(10_000 + 3 * 38_400 - 3_200_000, earnings.sessionCoins(true), 1e-6);
		// The key has its own number, and the loot stays what it was.
		assertEquals(3_200_000, earnings.keyCost(), 1e-6);
		assertEquals(86_800, earnings.corpseLoot(true), 1e-3);
		assertEquals(10_000 + 3 * 38_400 - 3_200_000, earnings.totalRate(true), 1e-3);
		earnings.reset();
		assertEquals(0, earnings.sessionCoins(true));
		assertFalse(earnings.hasCorpses());
	}

	@Test
	void remembersMineshafts(@TempDir Path folder) throws IOException {
		Prices prices = prices();
		Earnings earnings = new Earnings(prices);
		ShaftLog log = earnings.shafts;
		assertTrue(log.page(true, false).contains("Nothing is counted") && log.page(true, true).startsWith("You were in no mineshaft yet."));
		log.enter("ONYX_1", 100_000);
		log.enter("ONYX_1", 110_000);
		earnings.spend(Material.ONYX, 120_000);
		for (String line : List.of("TUNGSTEN CORPSE LOOT!", "REWARDS", "Yellow Goblin Egg x2")) earnings.onChat(line, 150_000);
		log.leave(200_000);
		// About the 30 seconds before, so most of it is from the mineshaft.
		earnings.onSacks(List.of("+100 Fine Onyx Gemstone (Gemstone Sack)"), 210_000, 30_000);
		// This one is from the tunnels.
		earnings.onSacks(List.of("+100 Tungsten (Dwarven Sack)"), 230_000, 30_000);
		// Only looked into.
		log.enter("JASP_1", 300_000);
		log.leave(301_000);
		double worth = 100 * 38_400 + 20_000 - 3_200_000;
		assertEquals(worth, log.coins(log.shafts.getFirst(), true), 1e-3);
		Path file = folder.resolve("log.txt");
		log.save(file);
		Files.writeString(file, Files.readString(file) + "{broken\n\n");
		ShaftLog loaded = new ShaftLog(prices);
		loaded.load(file);
		assertEquals(1, loaded.shafts.size());
		assertEquals(worth, loaded.coins(loaded.shafts.getFirst(), true), 1e-3);
		String page = loaded.page(true, true);
		assertTrue(page.contains("| Onyx | 1, 1 corpse | 660k | 19.8M |") && page.contains("Keep going") && page.contains("| 2m, 1 corpse | 660k |"), page);
		for (int visit = 0; visit < 2; visit++) {
			loaded.enter("ONYX_2", 400_000 + visit * 100_000);
			loaded.spend(60_000);
			loaded.leave(450_000 + visit * 100_000);
		}
		assertTrue(loaded.page(true, true).contains("Best for you: Onyx\n> About **9.9M** an hour, from 3 visits."), loaded.page(true, true));
		assertEquals("Tungsten Fairy TEST_1", Mineshafts.name("TUNG_1") + " " + Mineshafts.name("FAIR_1") + " " + Mineshafts.name("TEST_1"));
	}

	@Test
	void readsStatsAndPet() {
		MiningStats stats = new MiningStats();
		stats.onTabList(List.of("Stats:", " Mining Speed: \u2e158,012", " Mining Fortune: \u26181,500", "Pet:", " [Lvl 100] Glacite Golem"));
		assertEquals("8,012", stats.text("Mining Speed"));
		assertEquals("Glacite Golem", stats.pet());
		assertEquals(-1, stats.mostPerHour(Material.RUBY));
		stats.onTabList(List.of(" Mining Speed: \u2e158,000 (+20)", " Mining Fortune: \u26181,500", " Pristine: \u272715", " Gemstone Fortune: 500",
				" Mining Spread: \ue016310", "Mining Speed: +1,800"));
		assertEquals("8,000", stats.text("Mining Speed"));
		assertEquals(15, stats.get("Pristine"));
		stats.onTabList(List.of(" Mining Speed: \u2e158,000", " Mining Fortune: 1,500", " Pristine: 15", " Gemstone Fortune: 500"));		assertEquals(72_000 / 9.375 * 21 * (4 * 0.85 + 80 * 0.15), stats.mostPerHour(Material.RUBY), 1);
		assertEquals(-1, stats.mostPerHour(Material.TUNGSTEN));
		stats.onChat("\u00a7cAutopet \u00a7eequipped your \u00a77[Lvl 100] \u00a76Crow\u00a7e! \u00a7a\u00a7lVIEW RULE (2)");
		assertEquals("Crow", stats.pet());
		// Without the drill in hand: only what is shown now counts.
		stats.onTabList(List.of(" Mining Speed: \u2e15310"));
		assertEquals("310", stats.text("Mining Speed"));
		assertFalse(stats.has("Pristine"));
		stats.onTabList(List.of("Players"));
		assertFalse(stats.known());
	}

	@Test
	void knowsWhatBlocksGive() {
		assertEquals(Material.JASPER, Material.ofBlock("magenta_stained_glass_pane", true));
		assertEquals(Material.UMBER, Material.ofBlock("red_sandstone", true));
		assertNull(Material.ofBlock("red_sandstone", false));
		assertEquals(Material.TITANIUM, Material.ofBlock("polished_diorite", false));
		assertNull(Material.ofBlock("glass", true));
	}

	@Test
	void remembersMoneySettings(@TempDir Path folder) throws Exception {
		Settings settings = new Settings(folder.resolve("s.properties"));
		settings.npcPrices = true;
		settings.money = false;
		settings.moneyX = 77;
		settings.save();
		Settings again = new Settings(folder.resolve("s.properties"));
		again.load();
		assertTrue(again.npcPrices);
		assertFalse(again.money);
		assertEquals(77, again.moneyX);
	}
}