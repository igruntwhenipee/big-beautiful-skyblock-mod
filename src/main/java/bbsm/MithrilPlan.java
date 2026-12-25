package bbsm;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * Picks the one block of a mithril vein that earns the most for the time it takes, with what Mining Spread breaks along
 * with it. Titanium in view always goes first.
 *
 * <p>Spread breaks touching blocks first, then the ones touching those. It is not published which of them it takes,
 * so they count with their average instead of betting on the good ones. Blocks the player started come last, so they don't count.
 */
final class MithrilPlan {
	/** Strength and drops are from the SkyBlock wiki's Mithril and Titanium pages. */
	enum Ore {
		GRAY(500, 1), GREEN(800, 2), BLUE(1500, 5), TITANIUM(2000, 2);

		final int strength, drops;

		Ore(int strength, int drops) {
			this.strength = strength;
			this.drops = drops;
		}

		/** What a block is, by its name in the game, or null. */
		static Ore of(String block) {
			return switch (block) {
				case "gray_wool", "cyan_terracotta" -> GRAY;
				case "prismarine", "prismarine_bricks", "dark_prismarine" -> GREEN;
				case "light_blue_wool" -> BLUE;
				case "polished_diorite" -> TITANIUM;
				default -> null;
			};
		}
	}

	/** @param blocks about how many blocks one hit breaks */
	record Pick(BlockPos pos, Ore ore, int blocks, double score) {}

	/** What the player has. A speed of 0 or less means that it is not known. */
	record Miner(int spread, double speed, Vec3 eye, Vec3 look, double reach) {}

	private static final double FASTEST_TICKS = 4;
	/** Used while the tab list does not show Mining Speed. */
	private static final double USUAL_SPEED = 8000;
	/** Walking takes about this many ticks per block, and turning around one tick for this many degrees. */
	private static final double WALK_TICKS = 5, DEGREES_PER_TICK = 30;
	/** Another block must be this much better, so the marker does not jump around. */
	private static final double KEEP = 1.2;

	private MithrilPlan() {}

	/**
	 * @param vein every ore left in the vein
	 * @param visible the ones the player can see. Only these are suggested, and titanium only counts if it is one of them.
	 * @param started the ones the player hit without breaking them
	 * @return null if nothing is visible
	 */
	static Pick best(Map<BlockPos, Ore> vein, Set<BlockPos> visible, Set<BlockPos> started, Miner miner, double mithrilPrice, double titaniumPrice,
			BlockPos previous) {
		Pick best = null;
		for (BlockPos pos : visible) {
			Ore ore = vein.get(pos);
			if (ore == null) continue;
			double[] hit = hit(vein, visible, started, pos, miner.spread / 100.0, mithrilPrice, titaniumPrice);
			Vec3 way = Vec3.atCenterOf(pos).subtract(miner.eye);
			double distance = way.length();
			double angle = distance < 0.01 ? 0 : Math.toDegrees(Math.acos(Math.clamp(way.dot(miner.look) / distance, -1, 1)));
			double ticks = Math.max(FASTEST_TICKS, ore.strength * 30 / (miner.speed > 0 ? miner.speed : USUAL_SPEED))
					+ Math.max(0, distance - miner.reach) * WALK_TICKS + angle / DEGREES_PER_TICK;
			double score = hit[0] / ticks * (pos.equals(previous) ? KEEP : 1);
			// Titanium is rare and worth far more, so it is never left to chance.
			boolean titanium = ore == Ore.TITANIUM, rarer = best != null && titanium != (best.ore == Ore.TITANIUM);
			if (best == null || (rarer ? titanium : score > best.score || score == best.score && pos.compareTo(best.pos) < 0)) {
				best = new Pick(pos.immutable(), ore, (int) Math.round(hit[1]), score);
			}
		}
		return best;
	}

	private static double worth(Map<BlockPos, Ore> vein, Set<BlockPos> visible, BlockPos pos, double mithril, double titanium) {
		Ore ore = vein.get(pos);
		if (ore != Ore.TITANIUM) return ore.drops * mithril;
		// Pointing at titanium the player can't see would be X-ray, so it counts as plain mithril.
		return visible.contains(pos) ? ore.drops * titanium : Ore.GRAY.drops * mithril;
	}

	/** The coins and the number of blocks that mining one block gives on average. */
	private static double[] hit(Map<BlockPos, Ore> vein, Set<BlockPos> visible, Set<BlockPos> started, BlockPos start, double extra,
			double mithril, double titanium) {
		double coins = worth(vein, visible, start, mithril, titanium), blocks = 1;
		Set<BlockPos> taken = new HashSet<>(started), edge = new HashSet<>();
		taken.add(start);
		addTouching(vein, start, taken, edge);
		while (extra > 0 && !edge.isEmpty()) {
			Set<BlockPos> ring = edge;
			double sum = 0;
			for (BlockPos pos : ring) sum += worth(vein, visible, pos, mithril, titanium);
			double count = Math.min(extra, ring.size());
			coins += sum * count / ring.size();
			blocks += count;
			extra -= count;
			taken.addAll(ring);
			edge = new HashSet<>();
			for (BlockPos pos : ring) addTouching(vein, pos, taken, edge);
		}
		return new double[] {coins, blocks};
	}

	private static void addTouching(Map<BlockPos, Ore> vein, BlockPos pos, Set<BlockPos> taken, Set<BlockPos> edge) {
		for (BlockPos next : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
			if (vein.containsKey(next) && !taken.contains(next)) edge.add(next.immutable());
		}
	}
}
