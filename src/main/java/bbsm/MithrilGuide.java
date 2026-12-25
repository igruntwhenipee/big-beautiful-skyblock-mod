package bbsm;

import bbsm.MithrilPlan.Miner;
import bbsm.MithrilPlan.Ore;
import bbsm.MithrilPlan.Pick;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Finds the vein the player stands at in the Dwarven Mines, and its best block. */
final class MithrilGuide {
	/** Veins farther away than this are not the one the player stands at. */
	private static final int RANGE = 7;
	private static final int LOOK_TICKS = 4;
	/** Prices to go by until the real ones are there. Only how they compare matters. */
	private static final double MITHRIL_PRICE = 11, TITANIUM_PRICE = 108;

	private Pick best;

	Pick best() {
		return best;
	}

	void clear() {
		best = null;
	}

	void tick(ClientLevel level, LocalPlayer player, Set<BlockPos> started, int spread, double speed, Prices prices, boolean npc, int ticks) {
		// As soon as the marked block is gone, the next one is marked.
		boolean gone = best != null && oreAt(level, best.pos()) == null;
		if (!gone && ticks % LOOK_TICKS != 0) return;
		Map<BlockPos, Ore> around = new HashMap<>();
		BlockPos center = BlockPos.containing(player.getEyePosition());
		for (BlockPos pos : BlockPos.betweenClosed(center.offset(-RANGE, -RANGE, -RANGE), center.offset(RANGE, RANGE, RANGE))) {
			Ore ore = oreAt(level, pos);
			if (ore != null) around.put(pos.immutable(), ore);
		}
		Set<BlockPos> visible = new HashSet<>();
		BlockPos nearest = null;
		Vec3 eye = player.getEyePosition();
		for (BlockPos pos : around.keySet()) {
			if (!pos.closerToCenterThan(eye, RANGE) || !canSee(level, player, pos)) continue;
			visible.add(pos);
			if (nearest == null || pos.distToCenterSqr(eye) < nearest.distToCenterSqr(eye)) nearest = pos;
		}
		// Stay with the vein being mined while any of it is left in view.
		BlockPos start = best != null && visible.contains(best.pos()) ? best.pos() : nearest;
		if (start == null) {
			best = null;
			return;
		}
		Map<BlockPos, Ore> vein = vein(around, start);
		if (!isVein(level, vein)) {
			best = null;
			return;
		}
		double mithril = prices.raw(Material.MITHRIL, npc), titanium = prices.raw(Material.TITANIUM, npc);
		boolean known = mithril > 0 && titanium > 0;
		best = MithrilPlan.best(vein, visible, started, new Miner(spread, speed, eye, player.getViewVector(1), player.blockInteractionRange()),
				known ? mithril : MITHRIL_PRICE, known ? titanium : TITANIUM_PRICE, best == null ? null : best.pos());
	}

	private static Ore oreAt(ClientLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.isAir() ? null : Ore.of(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath());
	}

	/** Everything connected to a block. */
	private static Map<BlockPos, Ore> vein(Map<BlockPos, Ore> around, BlockPos start) {
		Map<BlockPos, Ore> vein = new HashMap<>();
		Deque<BlockPos> open = new ArrayDeque<>();
		vein.put(start, around.get(start));
		open.add(start);
		while (!open.isEmpty()) {
			BlockPos pos = open.poll();
			for (BlockPos next : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
				Ore ore = around.get(next);
				if (ore == null || vein.containsKey(next)) continue;
				BlockPos found = next.immutable();
				vein.put(found, ore);
				open.add(found);
			}
		}
		return vein;
	}

	/** Buildings use polished diorite too. Real titanium has mithril around it, or the bedrock that mined blocks leave. */
	private static boolean isVein(ClientLevel level, Map<BlockPos, Ore> vein) {
		if (vein.values().stream().anyMatch(ore -> ore != Ore.TITANIUM)) return true;
		for (BlockPos pos : vein.keySet()) {
			for (Direction side : Direction.values()) if (level.getBlockState(pos.relative(side)).is(Blocks.BEDROCK)) return true;
		}
		return false;
	}

	/** Whether any side of a block is in plain view. */
	private static boolean canSee(ClientLevel level, LocalPlayer player, BlockPos pos) {
		Vec3 eye = player.getEyePosition(), center = Vec3.atCenterOf(pos);
		for (Direction side : Direction.values()) {
			Vec3 normal = new Vec3(side.getStepX(), side.getStepY(), side.getStepZ());
			Vec3 face = center.add(normal.scale(0.49));
			// Sides that point away can't be seen.
			if (eye.subtract(face).dot(normal) <= 0) continue;
			BlockPos next = pos.relative(side);
			if (level.getBlockState(next).isSolidRender()) continue;
			BlockHitResult hit = level.clip(new ClipContext(eye, face, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
			if (hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos)) return true;
		}
		return false;
	}
}
