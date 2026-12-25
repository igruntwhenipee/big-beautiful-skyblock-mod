package bbsm;

import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** A fixed lap of jade veins and glacite spots, followed in order. */
public final class JadeRoute {
	private static final double REACHED = 5;
	private static final double LEFT = 16;

	/** @param aim the block to use Pickobulus on, or null for a jade or travel point */
	public record Stop(BlockPos stand, BlockPos aim) {
		boolean isGlacite() {
			return aim != null;
		}
	}

	private final List<Stop> stops;
	private int index = -1;
	/** Whether the player was at the next stop already. */
	private boolean reached;

	public JadeRoute(List<String> lines) {
		stops = read(lines);
	}

	/** Lines are "x y z" or "x y z aimX aimY aimZ". */
	public static List<Stop> read(List<String> lines) {
		return lines.stream().map(line -> {
			String[] parts = line.split(" ");
			return new Stop(pos(parts, 0), parts.length < 6 ? null : pos(parts, 3));
		}).toList();
	}

	private static BlockPos pos(String[] parts, int at) {
		return new BlockPos(Integer.parseInt(parts[at]), Integer.parseInt(parts[at + 1]), Integer.parseInt(parts[at + 2]));
	}

	public List<Stop> stops() {
		return stops;
	}

	/** The number of the next stop, or 0 before the route was joined. */
	public int position() {
		return index + 1;
	}

	/** Leaves out the next stop. */
	public void skip() {
		if (index >= 0) advance();
	}

	/** Joins the route again at the closest stop. */
	public void restart() {
		index = -1;
		reached = false;
	}

	/**
	 * Where to go now. Jade stops are done when their jade is mined or the player has moved on. Glacite stops only
	 * count when the ability is ready as their turn comes.
	 *
	 * @param usedUp glacite spots to skip
	 * @param hasJade whether jade is known to be left at a stop
	 */
	public Stop next(Vec3 player, boolean ready, Predicate<Stop> usedUp, Predicate<Stop> hasJade) {
		if (index < 0) {
			index = 0;
			for (int i = 1; i < stops.size(); i++) {
				if (distance(i, player) < distance(index, player)) index = i;
			}
		}
		for (int tries = 0; tries < stops.size(); tries++) {
			Stop stop = stops.get(index);
			boolean done;
			if (stop.isGlacite()) done = !ready || usedUp.test(stop);
			else {
				double distance = distance(index, player);
				reached |= distance < REACHED;
				done = reached && (distance > LEFT || !hasJade.test(stop));
			}
			if (!done) return stop;
			advance();
		}
		return stops.get(index);
	}

	private void advance() {
		index = after(index);
		reached = false;
	}
	private int after(int i) {
		return (i + 1) % stops.size();
	}

	private double distance(int i, Vec3 player) {
		return Vec3.atCenterOf(stops.get(i).stand).distanceTo(player);
	}
}
