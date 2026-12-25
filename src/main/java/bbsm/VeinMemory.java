package bbsm;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;

/** Ore blocks the player has had in view, grouped into veins. */
public final class VeinMemory {
	// Blocks in touching cells count as one vein, which bridges the gaps between sampled blocks.
	private static final int CELL = 2;

	private static final class Entry {
		OreKind kind;
		long minedUntil;
	}

	public record Vein(OreKind kind, List<BlockPos> blocks) {
		public int size() {
			return blocks.size();
		}

		public BlockPos nearestTo(double x, double y, double z) {
			BlockPos best = null;
			double bestDistance = Double.MAX_VALUE;
			for (BlockPos pos : blocks) {
				double distance = distanceSquared(pos, x, y, z);
				if (distance < bestDistance) {
					bestDistance = distance;
					best = pos;
				}
			}
			return best;
		}

		/** The seen block closest to the middle, where an area ability hits the most. */
		public BlockPos middle() {
			double x = 0, y = 0, z = 0;
			for (BlockPos pos : blocks) {
				x += pos.getX() + 0.5;
				y += pos.getY() + 0.5;
				z += pos.getZ() + 0.5;
			}
			return nearestTo(x / size(), y / size(), z / size());
		}
	}

	private final Map<BlockPos, Entry> entries = new HashMap<>();

	public void saw(BlockPos pos, OreKind kind) {
		Entry entry = entries.computeIfAbsent(pos.immutable(), p -> new Entry());
		entry.kind = kind;
		entry.minedUntil = 0;
	}

	/** Call when a remembered position turns out not to hold ore right now. */
	public void sawMined(BlockPos pos, long now) {
		Entry entry = entries.get(pos);
		if (entry != null) entry.minedUntil = now + entry.kind.regrowMillis;
	}

	public boolean knows(BlockPos pos) {
		return entries.containsKey(pos);
	}

	/** What a remembered position holds, or null. */
	public OreKind kind(BlockPos pos) {
		Entry entry = entries.get(pos);
		return entry == null ? null : entry.kind;
	}

	/** Known, and not seen to be mined. */
	public boolean available(BlockPos pos, long now) {
		Entry entry = entries.get(pos);
		return entry != null && entry.minedUntil <= now;
	}

	public List<BlockPos> within(double x, double y, double z, double range) {
		List<BlockPos> result = new ArrayList<>();
		for (BlockPos pos : entries.keySet()) {
			if (distanceSquared(pos, x, y, z) <= range * range) result.add(pos);
		}
		return result;
	}

	/** The closest available block of a kind around a position, or null. */
	public BlockPos nearest(OreKind kind, BlockPos around, double range, long now) {
		BlockPos best = null;
		double bestDistance = range * range;
		for (Map.Entry<BlockPos, Entry> entry : entries.entrySet()) {
			if (entry.getValue().kind != kind || entry.getValue().minedUntil > now) continue;
			double distance = entry.getKey().distSqr(around);
			if (distance <= bestDistance) {
				bestDistance = distance;
				best = entry.getKey();
			}
		}
		return best;
	}

	public int count(OreKind kind) {
		int count = 0;
		for (Entry entry : entries.values()) if (entry.kind == kind) count++;
		return count;
	}

	public void clear() {
		entries.clear();
	}

	public Map<BlockPos, OreKind> all() {
		Map<BlockPos, OreKind> result = new HashMap<>();
		entries.forEach((pos, entry) -> result.put(pos, entry.kind));
		return result;
	}

	public List<Vein> veins(OreKind kind, long now) {
		Map<BlockPos, List<BlockPos>> cells = new HashMap<>();
		entries.forEach((pos, entry) -> {
			if (entry.kind != kind || entry.minedUntil > now) return;
			BlockPos cell = new BlockPos(Math.floorDiv(pos.getX(), CELL), Math.floorDiv(pos.getY(), CELL),
					Math.floorDiv(pos.getZ(), CELL));
			cells.computeIfAbsent(cell, c -> new ArrayList<>()).add(pos);
		});

		List<Vein> veins = new ArrayList<>();
		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		while (!cells.isEmpty()) {
			BlockPos start = cells.keySet().iterator().next();
			List<BlockPos> blocks = new ArrayList<>(cells.remove(start));
			queue.add(start);
			while (!queue.isEmpty()) {
				BlockPos cell = queue.remove();
				for (int dx = -1; dx <= 1; dx++) {
					for (int dy = -1; dy <= 1; dy++) {
						for (int dz = -1; dz <= 1; dz++) {
							BlockPos next = cell.offset(dx, dy, dz);
							List<BlockPos> found = cells.remove(next);
							if (found == null) continue;
							blocks.addAll(found);
							queue.add(next);
						}
					}
				}
			}
			if (blocks.size() >= kind.minSize) veins.add(new Vein(kind, blocks));
		}
		return veins;
	}

	static double distanceSquared(BlockPos pos, double x, double y, double z) {
		double dx = pos.getX() + 0.5 - x, dy = pos.getY() + 0.5 - y, dz = pos.getZ() + 0.5 - z;
		return dx * dx + dy * dy + dz * dz;
	}
}
