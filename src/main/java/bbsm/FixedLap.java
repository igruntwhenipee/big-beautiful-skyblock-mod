package bbsm;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.IntPredicate;
import java.util.function.IntToDoubleFunction;
import java.util.stream.IntStream;

/** One fixed lap past every published tungsten vein, or past some trees. It is always the same, wherever the player starts. */
final class FixedLap {
	/** For veins the route map does not connect. */
	private static final double NO_WAY = 2000;

	private final List<Integer> order;
	private int index = -1;

	FixedLap(RouteMap map) {
		order = shortestLap(map);
	}

	/**
	 * @param way how far it is between any two places
	 * @param size how many of the places to visit, those that make the shortest lap
	 */
	FixedLap(double[][] way, int size) {
		order = shortestLap(way, Math.min(size, way.length));
	}

	/** For places that are in the right order already. */
	FixedLap(int count) {
		order = IntStream.range(0, count).boxed().toList();
	}

	/** The numbers of the places, in the order to visit them. */
	List<Integer> order() {
		return order;
	}

	/** Which stop of the lap comes next, or 0 before the lap was joined. */
	int position() {
		return index + 1;
	}

	/** Joins the route again at the closest vein. */
	void restart() {
		index = -1;
	}

	/**
	 * The next place of the lap.
	 *
	 * @param distance how far the player is from a place
	 * @param skip places that are used up or out of reach
	 * @return -1 if all are to be skipped
	 */
	int next(IntToDoubleFunction distance, IntPredicate skip) {
		if (index < 0) {
			int best = -1;
			for (int i = 0; i < order.size(); i++) {
				if (skip.test(order.get(i))) continue;
				if (best < 0 || distance.applyAsDouble(order.get(i)) < distance.applyAsDouble(order.get(best))) best = i;
			}
			if (best < 0) return -1;
			index = best;
		}
		for (int step = 0; step < order.size(); step++) {
			int at = (index + step) % order.size();
			if (skip.test(order.get(at))) continue;
			index = at;
			return order.get(at);
		}
		return -1;
	}

	// ---- Planning the lap ----

	private static List<Integer> shortestLap(RouteMap map) {
		List<Integer> veins = new ArrayList<>();
		for (int i = 0; i < map.nodes().size(); i++) if (map.nodes().get(i).tungsten()) veins.add(i);
		int count = veins.size();
		double[][] way = new double[count][count];
		for (int a = 0; a < count; a++) {
			// Only along the route map, not straight through walls.
			RouteMap.Search search = map.search(map.nodes().get(veins.get(a)).point(), (from, to) -> false);
			for (int b = 0; b < count; b++) way[a][b] = Math.min(NO_WAY, search.distanceTo(veins.get(b)));
		}
		for (int a = 0; a < count; a++) {
			for (int b = 0; b < a; b++) way[a][b] = way[b][a] = Math.min(way[a][b], way[b][a]);
		}
		return shortestLap(way, count).stream().map(veins::get).toList();
	}

	private static List<Integer> shortestLap(double[][] way, int size) {
		List<Integer> best = List.of();
		double shortest = Double.MAX_VALUE;
		for (int start = 0; start < way.length && size > 0; start++) {
			List<Integer> lap = improve(closestFirst(start, way, size), way);
			double length = length(lap, way);
			if (length < shortest - 1e-6) {
				shortest = length;
				best = lap;
			}
		}
		return best;
	}

	private static List<Integer> closestFirst(int start, double[][] way, int size) {
		List<Integer> lap = new ArrayList<>(List.of(start));
		while (lap.size() < size) {
			int best = -1;
			for (int i = 0; i < way.length; i++) {
				if (!lap.contains(i) && (best < 0 || way[lap.getLast()][i] < way[lap.getLast()][best])) best = i;
			}
			lap.add(best);
		}
		return lap;
	}

	/** Turns parts around and moves single veins, as long as that makes the lap shorter. */
	private static List<Integer> improve(List<Integer> lap, double[][] way) {
		int count = lap.size();
		for (boolean better = true; better;) {
			better = false;
			for (int i = 0; i < count - 1; i++) {
				for (int j = i + 1; j < count; j++) {
					int before = lap.get((i + count - 1) % count), first = lap.get(i), last = lap.get(j), after = lap.get((j + 1) % count);
					if (before == last) continue;
					if (way[before][last] + way[first][after] < way[before][first] + way[last][after] - 1e-6) {
						Collections.reverse(lap.subList(i, j + 1));
						better = true;
					}
				}
			}
			double length = length(lap, way);
			for (int from = 0; from < count; from++) {
				for (int to = 0; to < count; to++) {
					lap.add(to, lap.remove(from));
					double moved = length(lap, way);
					if (moved < length - 1e-6) {
						length = moved;
						better = true;
					} else lap.add(from, lap.remove(to));
				}
			}
		}
		return lap;
	}

	private static double length(List<Integer> lap, double[][] way) {
		double length = 0;
		for (int i = 0; i < lap.size(); i++) length += way[lap.get(i)][lap.get((i + 1) % lap.size())];
		return length;
	}
}