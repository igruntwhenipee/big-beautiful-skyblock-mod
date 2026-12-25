package bbsm;

import bbsm.VeinMemory.Vein;
import java.util.List;
import net.minecraft.core.BlockPos;

/** Chooses the vein to point at: the nearest tungsten, or the biggest glacite in range. */
public final class TargetPicker {
	// A new vein must be clearly better, so the line does not flicker between two similar ones.
	private static final double CLOSER_BY = 3;
	private static final double BIGGER_BY = 1.25;
	private static final double SAME_VEIN_RANGE = 4;

	public record Target(OreKind kind, BlockPos pos, int size) {}

	private TargetPicker() {}

	public static Target pick(OreKind kind, List<Vein> veins, double x, double y, double z, double range,
			Target previous) {
		Vein best = null;
		Vein kept = null;
		double bestDistance = 0, keptDistance = 0;
		for (Vein vein : veins) {
			double distance = distance(vein, x, y, z);
			if (distance > range) continue;
			if (best == null || better(kind, vein, distance, best, bestDistance)) {
				best = vein;
				bestDistance = distance;
			}
			if (previous != null && previous.kind == kind) {
				BlockPos p = previous.pos;
				if (distance(vein, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5) <= SAME_VEIN_RANGE
						&& (kept == null || better(kind, vein, distance, kept, keptDistance))) {
					kept = vein;
					keptDistance = distance;
				}
			}
		}
		if (best == null) return null;
		if (kept != null) {
			boolean switchVein = kind == OreKind.TUNGSTEN
					? bestDistance + CLOSER_BY < keptDistance
					: best.size() > kept.size() * BIGGER_BY;
			if (!switchVein) best = kept;
		}
		BlockPos pos = kind == OreKind.TUNGSTEN ? best.nearestTo(x, y, z) : best.middle();
		return new Target(kind, pos, best.size());
	}

	private static boolean better(OreKind kind, Vein a, double aDistance, Vein b, double bDistance) {
		if (kind == OreKind.GLACITE && a.size() != b.size()) return a.size() > b.size();
		return aDistance < bDistance;
	}

	private static double distance(Vein vein, double x, double y, double z) {
		return Math.sqrt(VeinMemory.distanceSquared(vein.nearestTo(x, y, z), x, y, z));
	}
}
