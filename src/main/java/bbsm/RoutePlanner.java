package bbsm;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;

/** Finds the shortest walk past a few places. Measures real ways around walls, a little per tick. */
public final class RoutePlanner {
	private static final int MAX_NODES = 60_000;
	/** Only turn around for a route that is at least this much shorter. */
	private static final double SHORTER_BY = 8;
	/** More stops than this would take too long to compare. */
	private static final int MAX_STOPS = 8;

	private record Leg(BlockPos from, BlockPos to) {}

	/** Lengths of the ways between stops, which stay the same. */
	private final Map<Leg, Double> known = new HashMap<>();
	private Map<BlockPos, Double> fromPlayer = new HashMap<>();
	private List<BlockPos> stops = List.of();
	private List<BlockPos> order = List.of();
	private final List<Leg> todo = new ArrayList<>();
	private BlockPos player;
	private PathSearch search;
	private boolean measured;

	/** The places left to visit, best first. */
	public List<BlockPos> order() {
		return order;
	}

	public boolean hasStops(List<BlockPos> wanted) {
		return stops.size() == wanted.size() && stops.containsAll(wanted);
	}

	public boolean busy() {
		return search != null || !todo.isEmpty();
	}

	/** Starts measuring. Until that is done, the order is the old one or a guess from straight distances. */
	public void plan(List<BlockPos> wanted, BlockPos from) {
		boolean onlyFewer = measured && order.containsAll(wanted);
		stops = List.copyOf(wanted);
		player = from.immutable();
		fromPlayer = new HashMap<>();
		search = null;
		todo.clear();
		for (BlockPos stop : stops) todo.add(new Leg(player, stop));
		for (int i = 0; i < stops.size(); i++) {
			for (int j = i + 1; j < stops.size(); j++) {
				if (!known.containsKey(new Leg(stops.get(i), stops.get(j)))) todo.add(new Leg(stops.get(i), stops.get(j)));
			}
		}
		if (onlyFewer) order = order.stream().filter(stops::contains).toList();
		else {
			measured = false;
			order = best(null);
		}
	}

	/** Works until the deadline. Returns true when a new order is ready. */
	public boolean run(Predicate<BlockPos> open, long deadlineNanos) {
		if (!busy()) return false;
		while (!todo.isEmpty()) {
			Leg leg = todo.getFirst();
			if (search == null) search = new PathSearch(open, leg.from, leg.to, MAX_NODES, PathSearch.ESTIMATE);
			if (!search.run(deadlineNanos)) return false;
			if (search.found()) {
				if (leg.from.equals(player)) fromPlayer.put(leg.to, search.cost());
				else {
					known.put(leg, search.cost());
					known.put(new Leg(leg.to, leg.from), search.cost());
				}
			}
			search = null;
			todo.removeFirst();
		}
		List<BlockPos> next = best(null);
		if (measured && !order.isEmpty() && !next.isEmpty() && !next.getFirst().equals(order.getFirst())) {
			List<BlockPos> same = best(order.getFirst());
			if (length(same) < length(next) + SHORTER_BY) next = same;
		}
		measured = true;
		order = next;
		return true;
	}

	/** The shortest order, optionally with a fixed first stop. */
	private List<BlockPos> best(BlockPos first) {
		List<BlockPos> some = stops;
		if (some.size() > MAX_STOPS) {
			some = some.stream().sorted((a, b) -> Double.compare(fromPlayer(a), fromPlayer(b))).limit(MAX_STOPS).toList();
		}
		List<BlockPos> best = new ArrayList<>();
		double[] shortest = {Double.MAX_VALUE};
		extend(new ArrayList<>(), some, 0, first, best, shortest);
		return best;
	}

	private void extend(List<BlockPos> route, List<BlockPos> all, double length, BlockPos first, List<BlockPos> best,
			double[] shortest) {
		if (length >= shortest[0]) return;
		if (route.size() == all.size()) {
			shortest[0] = length;
			best.clear();
			best.addAll(route);
			return;
		}
		for (BlockPos next : all) {
			if (route.contains(next) || route.isEmpty() && first != null && !first.equals(next)) continue;
			double step = route.isEmpty() ? fromPlayer(next) : between(route.getLast(), next);
			route.add(next);
			extend(route, all, length + step, first, best, shortest);
			route.removeLast();
		}
	}

	private double length(List<BlockPos> route) {
		if (route.isEmpty()) return Double.MAX_VALUE;
		double length = fromPlayer(route.getFirst());
		for (int i = 1; i < route.size(); i++) length += between(route.get(i - 1), route.get(i));
		return length;
	}

	private double fromPlayer(BlockPos stop) {
		return fromPlayer.getOrDefault(stop, guess(player, stop));
	}

	private double between(BlockPos a, BlockPos b) {
		return known.getOrDefault(new Leg(a, b), guess(a, b));
	}

	/** Tunnels wind, so a way that was not found is taken to be longer than the straight line. */
	private static double guess(BlockPos a, BlockPos b) {
		return Math.sqrt(a.distSqr(b)) * 1.6;
	}
}
