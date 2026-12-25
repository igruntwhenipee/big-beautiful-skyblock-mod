package bbsm;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Orders gemstone veins into one trip past all of them, with the big ones early where that is no detour. */
final class GemRoute {
	/** @param weight how much it matters to get there soon */
	record Stop(BlockPos pos, double weight) {}

	private static final int MAX_STOPS = 24;
	/** Climbing takes longer than walking. */
	private static final double CLIMB = 1.5;
	private static final double CLOSE = 6;
	/** Only change plans for a trip that is this much better, so the line does not flicker. */
	private static final double SWITCH = 1.1;

	private GemRoute() {}

	/** Every vein counts, a big one up to 7 times as much as a tiny one. */
	static double weight(int blocks) {
		return 10 + Math.min(60, blocks);
	}

	/** The stops in the order to visit them. Starts with the current one, if given, unless that is clearly worse. */
	static List<Stop> plan(Vec3 from, List<Stop> stops, Stop current) {
		List<Stop> near = stops.stream().sorted(Comparator.comparingDouble(stop -> distance(from, stop))).limit(MAX_STOPS).toList();
		List<Stop> best = improve(from, greedy(from, near, null), 0);
		if (current == null || best.isEmpty() || best.getFirst().equals(current) || !near.contains(current)) return best;
		List<Stop> same = improve(from, greedy(from, near, current), 1);
		return cost(from, same) <= cost(from, best) * SWITCH ? same : best;
	}

	private static List<Stop> greedy(Vec3 from, List<Stop> stops, Stop first) {
		List<Stop> left = new ArrayList<>(stops), route = new ArrayList<>();
		Vec3 at = from;
		while (!left.isEmpty()) {
			Stop next = route.isEmpty() ? first : null;
			if (next == null) {
				for (Stop stop : left) {
					if (next == null || stop.weight / (distance(at, stop) + CLOSE) > next.weight / (distance(at, next) + CLOSE)) next = stop;
				}
			}
			left.remove(next);
			route.add(next);
			at = Vec3.atCenterOf(next.pos);
		}
		return route;
	}

	/** Turns parts of the route around as long as that helps. */
	private static List<Stop> improve(Vec3 from, List<Stop> route, int fixed) {
		double cost = cost(from, route);
		for (boolean better = true; better;) {
			better = false;
			for (int i = fixed; i < route.size() - 1; i++) {
				for (int j = i + 1; j < route.size(); j++) {
					Collections.reverse(route.subList(i, j + 1));
					double changed = cost(from, route);
					if (changed < cost - 1e-6) {
						cost = changed;
						better = true;
					} else Collections.reverse(route.subList(i, j + 1));
				}
			}
		}
		return route;
	}

	/** How long everything has to wait, by weight. */
	private static double cost(Vec3 from, List<Stop> route) {
		double cost = 0, way = 0;
		Vec3 at = from;
		for (Stop stop : route) {
			way += distance(at, stop);
			cost += way * stop.weight;
			at = Vec3.atCenterOf(stop.pos);
		}
		return cost;
	}

	private static double distance(Vec3 from, Stop stop) {
		Vec3 way = Vec3.atCenterOf(stop.pos).subtract(from);
		return way.multiply(1, CLIMB, 1).length();
	}
}