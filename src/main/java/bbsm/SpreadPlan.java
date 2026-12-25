package bbsm;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * Picks the block to mine next in a vein so that Mining Spread is not wasted.
 *
 * <p>Every 100 Mining Spread breaks one more block of the vein: untouched ones next to the mined one first, then the ones next
 * to those. Blocks the player started come last, so they are not counted on.
 */
public final class SpreadPlan {
	/** A hit is worth it when it breaks at least this share of what the spread allows. */
	private static final double WORTH = 0.75;
	private static final int MAX_BLOCKS = 30;
	/** The marker stays on its block until that is mined, or until the player is this far away. */
	private static final double KEEP_RANGE = 6;

	/** @param yield how many blocks mining this one breaks */
	public record Break(BlockPos pos, int yield) {}

	private SpreadPlan() {}

	public static int blocksPerHit(int spread) {
		return Math.min(MAX_BLOCKS, 1 + Math.max(0, spread) / 100);
	}

	/**
	 * @param ore every block left in the vein
	 * @param reachable the ones that may be suggested
	 * @param started the ones the player hit without breaking them
	 * @param previous the marked block, or null
	 * @return null if no block is worth it
	 */
	public static Break best(Collection<BlockPos> ore, Collection<BlockPos> reachable, Set<BlockPos> started, int spread, Vec3 from,
			BlockPos previous) {
		return bestOf(ore, reachable, started, blocksPerHit(spread), from, previous);
	}

	/** The same with the number of blocks one hit breaks, which for logs comes from Sweep. */
	static Break bestOf(Collection<BlockPos> ore, Collection<BlockPos> reachable, Set<BlockPos> started, int full, Vec3 from, BlockPos previous) {
		Set<BlockPos> fresh = new HashSet<>(ore);
		fresh.removeAll(started);
		int worth = (int) Math.ceil(full * WORTH);
		if (previous != null && reachable.contains(previous) && previous.closerToCenterThan(from, KEEP_RANGE)) {
			return new Break(previous, take(fresh, previous, full));
		}
		Break best = null;
		double bestCost = Double.MAX_VALUE;
		for (BlockPos pos : reachable) {
			int taken = take(fresh, pos, full);
			if (taken < worth) continue;
			int touching = touching(fresh, pos).size();
			// Close blocks with enough neighbours. Among those, edges first, so the rest stays in one piece.
			double cost = Vec3.atCenterOf(pos).distanceTo(from) + 2 * (full - taken) + Math.max(0, full - 1 - touching) + 0.15 * touching;
			if (cost < bestCost) {
				bestCost = cost;
				best = new Break(pos.immutable(), taken);
			}
		}
		return best;
	}

	/** How many blocks one hit breaks: the mined one, then whichever touching block is closest to it. */
	private static int take(Set<BlockPos> ore, BlockPos start, int full) {
		Set<BlockPos> taken = new HashSet<>();
		Set<BlockPos> edge = new HashSet<>();
		BlockPos next = start;
		while (next != null) {
			taken.add(next);
			edge.remove(next);
			if (taken.size() == full) break;
			for (BlockPos pos : touching(ore, next)) if (!taken.contains(pos)) edge.add(pos);
			next = null;
			for (BlockPos pos : edge) if (next == null || pos.distSqr(start) < next.distSqr(start)) next = pos;
		}
		return taken.size();
	}
	private static List<BlockPos> touching(Set<BlockPos> ore, BlockPos pos) {
		List<BlockPos> result = new ArrayList<>();
		for (int dx = -1; dx <= 1; dx++) {
			for (int dy = -1; dy <= 1; dy++) {
				for (int dz = -1; dz <= 1; dz++) {
					if (dx == 0 && dy == 0 && dz == 0) continue;
					BlockPos next = pos.offset(dx, dy, dz);
					if (ore.contains(next)) result.add(next);
				}
			}
		}
		return result;
	}
}
