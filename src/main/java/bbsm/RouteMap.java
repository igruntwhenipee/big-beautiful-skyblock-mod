package bbsm;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** The walkable routes of an area, with the published tungsten veins or the protected trees marked on them. */
public final class RouteMap {
	private static final int ENTRY_POINTS = 8;

	public record Node(BlockPos pos, boolean tungsten, boolean blocked, int[] next) {
		Vec3 point() {
			return new Vec3(pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5);
		}
	}

	private final List<Node> nodes = new ArrayList<>();

	/** Lines are "id x y z TUNGSTEN|PROTECTED|- neighbour,neighbour". */
	public RouteMap(List<String> lines) {
		Map<String, Integer> index = new HashMap<>();
		for (String line : lines) index.put(line.split(" ")[0], index.size());
		for (String line : lines) {
			String[] parts = line.split(" ");
			int[] next = parts.length < 6 ? new int[0]
					: Arrays.stream(parts[5].split(",")).filter(index::containsKey).mapToInt(index::get).toArray();
			nodes.add(new Node(new BlockPos(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]),
					Integer.parseInt(parts[3])), parts[4].equals("TUNGSTEN"), parts[4].equals("PROTECTED"), next));
		}
	}

	public List<Node> nodes() {
		return nodes;
	}

	public int nearest(BlockPos pos) {
		int best = 0;
		for (int i = 1; i < nodes.size(); i++) {
			if (nodes.get(i).pos.distSqr(pos) < nodes.get(best).pos.distSqr(pos)) best = i;
		}
		return best;
	}

	/** Walking distances from a position to every node. */
	public final class Search {
		private final double[] distance = new double[nodes.size()];
		private final int[] previous = new int[nodes.size()];

		private Search(Vec3 from, BiPredicate<Vec3, Vec3> clear) {
			Arrays.fill(distance, Double.MAX_VALUE);
			Arrays.fill(previous, -1);
			record Step(int node, double distance) {}
			PriorityQueue<Step> queue = new PriorityQueue<>(Comparator.comparingDouble(Step::distance));

			List<Integer> closest = new ArrayList<>();
			for (int i = 0; i < nodes.size(); i++) closest.add(i);
			closest.sort(Comparator.comparingDouble(i -> nodes.get(i).point().distanceToSqr(from)));
			for (int node : closest.subList(0, Math.min(ENTRY_POINTS, closest.size()))) {
				Vec3 point = nodes.get(node).point();
				double direct = point.distanceTo(from);
				// Joining the route through a wall is only a last resort.
				distance[node] = clear.test(from, point) ? direct : direct * 4 + 20;
				queue.add(new Step(node, distance[node]));
			}
			while (!queue.isEmpty()) {
				Step step = queue.remove();
				if (step.distance > distance[step.node]) continue;
				for (int next : nodes.get(step.node).next) {
					double total = step.distance + nodes.get(step.node).point().distanceTo(nodes.get(next).point());
					if (total >= distance[next]) continue;
					distance[next] = total;
					previous[next] = step.node;
					queue.add(new Step(next, total));
				}
			}
		}

		public double distanceTo(int node) {
			return distance[node];
		}

		public List<Vec3> pathTo(int node) {
			ArrayDeque<Vec3> path = new ArrayDeque<>();
			if (distance[node] == Double.MAX_VALUE) return new ArrayList<>();
			for (int i = node; i >= 0; i = previous[i]) path.addFirst(nodes.get(i).point());
			return new ArrayList<>(path);
		}
	}

	public Search search(Vec3 from, BiPredicate<Vec3, Vec3> clear) {
		return new Search(from, clear);
	}
}