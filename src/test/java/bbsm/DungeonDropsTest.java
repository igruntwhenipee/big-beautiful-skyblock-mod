package bbsm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bbsm.DungeonDrops.Drop;
import bbsm.DungeonDrops.Loot;
import java.util.List;
import org.junit.jupiter.api.Test;

class DungeonDropsTest {
	private static Prices prices() {
		Prices prices = new Prices();
		prices.readBazaar("{\"success\":true,\"products\":{\"RECOMBOBULATOR_3000\":{\"quick_status\":{\"sellPrice\":10000000,\"buyPrice\":11000000}}}}");
		prices.readAuctions("{\"NECRON_HANDLE\":400000000,\"AUTO_RECOMBOBULATOR\":99000000,\"BONZO_MASK\":50000000}");
		prices.readMethods("""
				[{"name":"F7","category":"Dungeon","coinsPerHour":8000000,"communityTrackedHours":600,"contributors":400,
				"requirements":[{"label":"Combat 15"},{"label":"Catacombs 24"},{"label":"Clear Floor 6"}],
				"drops":[{"itemTag":"NECRON_HANDLE","itemName":"Necron's Handle","priceEach":500000000,"contributionPerHour":4000000},
				{"itemTag":"BONZO_MASK","itemName":"Bonzo's Mask","priceEach":900000,"contributionPerHour":1}]},
				{"name":"M7","category":"Dungeon","coinsPerHour":19000000,"communityTrackedHours":300,"contributors":100,
				"requirements":[{"label":"Catacombs 36"}],"drops":[{"itemTag":"NECRON_HANDLE","priceEach":420000000,"contributionPerHour":1}]},
				{"name":"Kuudra","category":"Kuudra","coinsPerHour":90000000,"communityTrackedHours":300,"contributors":100}]""");
		return prices;
	}

	@Test
	void everyChestIsThere() {
		for (String mode : List.of("F", "M")) for (int floor = 1; floor <= 7; floor++) {
			String name = mode + floor;
			assertEquals(floor < 5 ? 5 : 6, DungeonDrops.LOOT.stream().filter(loot -> loot.floor().equals(name)).map(Loot::chest).distinct().count(), name);
		}
		for (Loot loot : DungeonDrops.LOOT) {
			assertTrue(loot.chance() >= 0 && loot.chance() <= 100 && loot.cost() >= 0, loot.toString());
			// Those are the ones upgraded with fragments. They never drop, and are worth far more.
			assertFalse(loot.item().startsWith("STARRED_"), loot.toString());
		}
	}

	@Test
	void ranksWhatIsLeftAfterTheChest() {
		List<Drop> normal = DungeonDrops.best(prices(), false);
		assertEquals("Necron's Handle", normal.getFirst().loot().name());
		// The cheapest auction is below the last sales here: 400M, 3% less, and 100M for the chest. The wiki says 1 in 937.
		assertEquals(288e6, normal.getFirst().kept(), 1);
		assertEquals(288e6 * 0.001067, normal.getFirst().perRun(), 1000);
		assertTrue(normal.stream().allMatch(drop -> drop.kept() > 0 && drop.loot().floor().startsWith("F")));
		assertEquals(normal.size(), normal.stream().map(drop -> drop.loot().name()).distinct().count());
		// 99M is what somebody asks for, but nobody was seen paying it.
		assertTrue(normal.stream().noneMatch(drop -> drop.loot().name().startsWith("Auto")));
		// Asked for 50M, sold for 900k: not worth a chest that costs more.
		assertTrue(normal.stream().noneMatch(drop -> drop.loot().name().equals("Bonzo's Mask") && drop.kept() > 900_000));
		assertTrue(DungeonDrops.best(prices(), true).stream().allMatch(drop -> drop.loot().floor().startsWith("M")));
	}

	@Test
	void showsTheFloorsInOrder() {
		String page = DungeonDrops.page(prices());
		assertTrue(page.contains("Best floor right now: M7, 19.0M an hour"), page);
		assertTrue(page.contains("| **F7** | 8.0M | Catacombs 24 | 400 players |"), page);
		assertTrue(page.indexOf("| **M7**") < page.indexOf("| **F7**"));
		assertTrue(page.contains("| **Necron's Handle** | F7 Bedrock | 288.0M | 1 in 937 |"), page);
		assertFalse(page.contains("Kuudra"));
		assertTrue(prices().methods().isEmpty());
		assertTrue(DungeonDrops.page(new Prices()).startsWith("Waiting"));
	}
}