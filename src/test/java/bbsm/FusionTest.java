package bbsm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bbsm.Fusion.Plan;
import bbsm.Fusion.Recipe;
import bbsm.Fusion.Shard;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FusionTest {
	private static final Fusion FUSION = Fusion.LOADED.join();

	private static Shard shard(String name) {
		return FUSION.shards.stream().filter(shard -> shard.name().equals(name)).findFirst().orElseThrow();
	}

	/** Only these are for sale, as many as one likes. */
	private static Plan best(String name, int amount, int pureReptile, Map<String, Double> prices) {
		return FUSION.best(shard(name), amount, id -> prices.entrySet().stream().filter(price -> shard(price.getKey()).item().equals(id))
				.map(price -> new double[] {1e9, price.getValue()}).toArray(double[][]::new), pureReptile);
	}

	/** Plays the steps and looks if everything needed is there. */
	private static void check(Plan plan, int amount) {
		Map<Shard, Integer> have = new HashMap<>(plan.bought());
		plan.fused().forEach((shard, times) -> {
			Recipe recipe = plan.recipes().get(shard);
			for (Shard part : new Shard[] {recipe.first(), recipe.second()}) {
				assertTrue(have.merge(part, -times * part.amount(), Integer::sum) >= 0, part.name() + " is missing for " + plan.target().name());
			}
			have.merge(shard, times * recipe.result(), Integer::sum);
		});
		assertTrue(have.get(plan.target()) >= amount, plan.target().name());
	}

	@Test
	void knowsAllShards() {
		assertEquals(325, FUSION.shards.size());
		assertEquals(48, shard("Bambloom").needed(0, Fusion.TOP));
		assertEquals(3, shard("Chameleon").needed(4, 5) + shard("Chameleon").needed(0, 1));
		assertTrue(FUSION.shards.stream().allMatch(shard -> shard.rarity() >= 0 && !shard.attribute().isEmpty() && shard.item().startsWith("SHARD_")));
		assertTrue(shard("Crocodile").reptile() && shard("Crocodile").attribute().equals("Pure Reptile"));
		assertTrue(FUSION.shards.stream().allMatch(shard -> shard.head().matches("[0-9a-f]{55,64}|minecraft:[a-z_]+")));
		assertTrue(shard("Vulture").matches(" vult") && shard("Crocodile").matches("PURE rep"));
	}

	@Test
	void fusesOnlyIfItPays() {
		Map<String, Double> prices = Map.of("Bambloom", 180_000.0, "Mochibear", 46_000.0, "Solar", 3_000.0);
		Plan plan = best("Bambloom", 48, 0, prices);
		assertEquals(Map.of(shard("Mochibear"), 120, shard("Solar"), 120), plan.bought());
		assertEquals(Map.of(shard("Bambloom"), 24), plan.fused());
		assertEquals(120 * 49_000, plan.coins(), 1);
		check(plan, 48);
		// Saves less than a tenth.
		assertTrue(best("Bambloom", 48, 0, Map.of("Bambloom", 130_000.0, "Mochibear", 46_000.0, "Solar", 3_000.0)).fused().isEmpty());
		// There is no half fusion.
		assertEquals(3, best("Bambloom", 5, 0, prices).fusions());
	}

	@Test
	void usesAllOffers() {
		double[][] offers = {{10, 100}, {5, 200}};
		assertEquals(1400, Fusion.cost(offers, 12), 1e-6);
		assertEquals(Double.POSITIVE_INFINITY, Fusion.cost(offers, 16));
		assertEquals(Double.POSITIVE_INFINITY, Fusion.cost(new double[0][], 1));
		// The first Mochibear is cheap, but 120 of them are not.
		Plan plan = FUSION.best(shard("Bambloom"), 48, id -> id.equals(shard("Mochibear").item()) ? new double[][] {{1, 100}, {1e6, 500_000}}
				: id.equals(shard("Solar").item()) || id.equals(shard("Bambloom").item()) ? new double[][] {{1e6, 180_000}} : new double[0][], 0);
		assertTrue(plan.fused().isEmpty());
		assertEquals(48 * 180_000, plan.coins(), 1);
	}

	@Test
	void doublesReptiles() {
		Map<String, Double> prices = Map.of("Treefrog", 13_000.0, "Field Mouse", 5_000.0, "Shellwise", 35_000.0, "Chameleon", 630_000.0);
		Plan without = best("Rabbit Godfather", 24, 0, prices), with = best("Rabbit Godfather", 24, 10, prices);
		check(without, 24);
		assertEquals(4, without.fused().size());
		assertTrue(with.coins() < without.coins() * 0.85);
	}

	@Test
	void everyShardHasAPlanThatWorks() {
		java.util.Random random = new java.util.Random(1);
		Map<String, double[][]> offers = new HashMap<>();
		for (Shard shard : FUSION.shards) offers.put(shard.item(), new double[][] {{1000, random.nextInt(1000, 500_000)}, {50_000, random.nextInt(500_000, 900_000)}});
		int fused = 0;
		for (Shard shard : FUSION.shards) {
			int amount = shard.needed(0, Fusion.TOP);
			Plan plan = FUSION.best(shard, amount, offers::get, 0);
			check(plan, amount);
			assertTrue(plan.coins() <= Fusion.cost(offers.get(shard.item()), amount));
			if (!plan.fused().isEmpty()) fused++;
			// Must not get stuck where doubled reptiles could make a circle.
			assertTrue(FUSION.best(shard, amount, offers::get, 10).coins() < Double.POSITIVE_INFINITY);
		}
		assertTrue(fused > 50, "Only " + fused);
	}

	@Test
	void readsOffersAndUsualPrices() {
		Prices prices = new Prices();
		prices.readBazaar("{\"success\":true,\"products\":{\"SHARD_SOLAR\":{\"buy_summary\":[{\"amount\":7,\"pricePerUnit\":2500.5,\"orders\":1},"
				+ "{\"amount\":9,\"pricePerUnit\":2600,\"orders\":2}],\"quick_status\":{\"sellPrice\":1,\"buyPrice\":2}}}}");
		assertEquals(7 * 2500.5 + 2600, Fusion.cost(prices.offers("SHARD_SOLAR"), 8), 1e-6);
		assertEquals(0, prices.offers("SHARD_VULTURE").length);
		assertNull(prices.usual("SHARD_SOLAR"));
		prices.readUsual("SHARD_SOLAR", "[]");
		assertNull(prices.usual("SHARD_SOLAR"));
		prices.readUsual("SHARD_SOLAR", "[{\"buy\":10,\"sell\":4},{\"buy\":900,\"sell\":0},{\"buy\":12,\"sell\":6},{\"timestamp\":\"x\"}]");
		assertEquals(12, prices.usual("SHARD_SOLAR").buy());
		assertEquals(6, prices.usual("SHARD_SOLAR").order());
	}
}