package bbsm;

import bbsm.Prices.Method;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The tab Best Drops: what each floor earns, and which drops are worth the most right now. */
final class DungeonDrops {
	private static final int SHOWN = 10;

	/**
	 * Something in a reward chest.
	 *
	 * @param floor F7, or M7 for Master Mode
	 * @param cost the price of the chest when this is in it
	 * @param chance in percent, without any bonus for better chests
	 */
	record Loot(String floor, String chest, String name, String item, double cost, double chance) {}

	/** @param kept what is left of its price after paying for the chest */
	record Drop(Loot loot, double kept) {
		double perRun() {
			return kept * loot.chance / 100;
		}
	}

	static final List<Loot> LOOT = read();

	private static List<Loot> read() {
		try (BufferedReader file = new BufferedReader(new InputStreamReader(
				DungeonDrops.class.getResourceAsStream("/glacite/dungeon-loot.txt"), StandardCharsets.UTF_8))) {
			return file.lines().map(line -> line.split("\\|"))
					.map(part -> new Loot(part[0], part[1], part[2], part[3], Double.parseDouble(part[4]), Double.parseDouble(part[5]))).toList();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Every drop once, from the chest where it brings the most, the best first. What does not pay for its chest is left out. */
	static List<Drop> best(Prices prices, boolean master) {
		Map<String, Drop> best = new HashMap<>();
		for (Loot loot : LOOT) {
			if (loot.floor.startsWith("M") != master) continue;
			Drop drop = new Drop(loot, prices.sold(loot.item) - loot.cost);
			if (drop.kept > 0) best.merge(loot.name, drop, (one, other) -> other.perRun() > one.perRun() ? other : one);
		}
		return best.values().stream().sorted(Comparator.comparingDouble(Drop::perRun).reversed()).toList();
	}

	/** Written like a note. */
	static String page(Prices prices) {
		List<Method> floors = prices.dungeons();
		if (!prices.hasBazaar() || prices.time("methods") == 0) return "Waiting for today's prices...";
		StringBuilder text = new StringBuilder();
		if (!floors.isEmpty()) {
			Method top = floors.getFirst();
			text.append("> [!tip] Best floor right now: ").append(top.name()).append(", ").append(MoneyTracker.coins(top.coinsPerHour()))
					.append(" an hour\n> Pick the highest floor in this list that your party clears every time.\n\n## Coins an hour\n\n")
					.append("| Floor | An hour | You need | Counted from |\n| --- | --- | --- | --- |\n");
			for (Method floor : floors) {
				text.append("| **").append(floor.name()).append("** | ").append(MoneyTracker.coins(floor.coinsPerHour())).append(" | ")
						.append(LiveNote.clean(floor.need("Catacombs"))).append(" | ").append(floor.contributors()).append(" players |\n");
			}
			text.append("\nM means Master Mode. SkyCofl counted what real players made, after they paid for the chests. A slow party makes less.\n\n");
		}
		table(text, "Best drops, normal floors", best(prices, false));
		table(text, "Best drops, Master Mode", best(prices, true));
		return text.append("""
				## How to read this

				- **You keep:** the coins you have left after you sell it and pay for the chest.
				- **Chance:** "1 in 900" means you get it about once in 900 runs. It can also take 2,000 runs. That is luck.
				- **A run:** the coins of the drop, shared out over all those runs. The best one is on top.
				- Pick the drop you want in your RNG meter. When the meter is full, you get it for sure.
				- An S+ score, Treasure accessories and the Boss Luck perk give you better chances.
				- You can open one chest a run. For a second one you need a Dungeon Chest Key.
				""").toString();
	}

	private static void table(StringBuilder text, String title, List<Drop> drops) {
		text.append("## ").append(title).append("\n\n| Drop | Chest | You keep | Chance | A run |\n| --- | --- | --- | --- | --- |\n");
		for (Drop drop : drops.subList(0, Math.min(SHOWN, drops.size()))) {
			Loot loot = drop.loot;
			text.append("| **").append(loot.name).append("** | ").append(loot.floor).append(' ').append(loot.chest).append(" | ")
					.append(MoneyTracker.coins(drop.kept)).append(" | ").append(loot.chance >= 100 ? "always" : "1 in " + Math.round(100 / loot.chance))
					.append(" | ").append(MoneyTracker.coins(drop.perRun())).append(" |\n");
		}
		text.append('\n');
	}
}