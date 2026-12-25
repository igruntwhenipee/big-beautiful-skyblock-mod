package bbsm;

import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.PriorityQueue;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Finds a way around walls through open space, a little per tick so the game does not stutter. */
public final class PathSearch {
	private static final double REACH = 3.2;
	/** Close to the shortest way, but slow over long distances. */
	public static final double EXACT = 1.2;
	/** Good enough to compare distances. */
	public static final double ESTIMATE = 1.6;
	/** Heads straight for the goal. Finds a good way many times faster. */
	public static final double QUICK = 2.5;

	private static final class Node implements Comparable<Node> {
		final BlockPos pos;
		Node previous;
		double cost = Double.MAX_VALUE;
		double estimate;
		boolean done;

		Node(BlockPos pos) {
			this.pos = pos;
		}

		@Override
		public int compareTo(Node other) {
			return Double.compare(estimate, other.estimate);
		}
	}

	private record Entry(Node node, double estimate) implements Comparable<Entry> {
		@Override
		public int compareTo(Entry other) {
			return Double.compare(estimate, other.estimate);
		}
	}

	public final BlockPos goal;
	private final Predicate<BlockPos> open;
	private final int maxNodes;
	private final double greed;
	private final Long2ObjectOpenHashMap<Node> nodes = new Long2ObjectOpenHashMap<>();
	private final Long2ByteOpenHashMap openCache = new Long2ByteOpenHashMap();
	private final PriorityQueue<Entry> queue = new PriorityQueue<>();
	private Node end;
	/** The place nearest to the goal so far. */
	private Node closest;
	private boolean finished;
	private int visited;

	/** @param open whether a block can be moved through */
	public PathSearch(Predicate<BlockPos> open, BlockPos start, BlockPos goal, int maxNodes, double greed) {
		this.greed = greed;
		this.open = open;
		this.goal = goal;
		this.maxNodes = maxNodes;
		BlockPos from = start;
		for (BlockPos candidate : BlockPos.betweenClosed(start.offset(-1, 0, -1), start.offset(1, 1, 1))) {
			if (fits(start)) break;
			if (fits(candidate)) {
				from = candidate.immutable();
				break;
			}
		}
		Node first = node(from);
		first.cost = 0;
		queue.add(new Entry(first, 0));
	}

	/** Works until the deadline. Returns true once there is an answer. */
	public boolean run(long deadlineNanos) {
		while (!finished) {
			if ((visited & 15) == 15 && System.nanoTime() > deadlineNanos) {
				visited++;
				return false;
			}
			Entry entry = queue.poll();
			if (entry == null || visited++ > maxNodes) {
				finished = true;
				break;
			}
			Node node = entry.node;
			if (node.done) continue;
			node.done = true;
			if (closest == null || node.pos.distSqr(goal) < closest.pos.distSqr(goal)) closest = node;
			if (reaches(node.pos)) {
				end = node;
				finished = true;
				break;
			}
			expand(node);
		}
		return true;
	}

	public boolean found() {
		return end != null;
	}

	/** About how long the way is, with some extra for climbing. */
	public double cost() {
		return end.cost;
	}

	/** The route as a smooth line, ending beside the goal. If it was not found, as close as the search came. */
	public List<Vec3> path() {
		ArrayDeque<Vec3> points = new ArrayDeque<>();
		for (Node node = end != null ? end : closest; node != null; node = node.previous) points.addFirst(point(node.pos));
		return round(straighten(new ArrayList<>(points)), this::clear);
	}

	private void expand(Node node) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dy = -1; dy <= 1; dy++) {
				for (int dz = -1; dz <= 1; dz++) {
					if (dx == 0 && dy == 0 && dz == 0) continue;
					BlockPos pos = node.pos.offset(dx, dy, dz);
					if (!fits(pos) || !cornersOpen(node.pos, dx, dy, dz)) continue;
					double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
					double cost = node.cost + length + (dy > 0 ? 0.7 : 0);
					// Prefer the floor over floating, and the middle of a tunnel over scraping its walls.
					if (isOpen(pos.below()) && isOpen(pos.below(2))) cost += length;
					if (!isOpen(pos.north()) || !isOpen(pos.south()) || !isOpen(pos.east()) || !isOpen(pos.west())) {
						cost += 0.4;
					}
					Node next = node(pos);
					if (next.done || cost >= next.cost) continue;
					next.cost = cost;
					next.previous = node;
					next.estimate = cost + Math.sqrt(pos.distSqr(goal)) * greed;
					queue.add(new Entry(next, next.estimate));
				}
			}
		}
	}

	/** A diagonal step may not cut through the corner of a block. */
	private boolean cornersOpen(BlockPos from, int dx, int dy, int dz) {
		for (int mask = 1; mask < 7; mask++) {
			int x = (mask & 1) != 0 ? dx : 0, y = (mask & 2) != 0 ? dy : 0, z = (mask & 4) != 0 ? dz : 0;
			if ((x != 0 || y != 0 || z != 0) && !fits(from.offset(x, y, z))) return false;
		}
		return true;
	}

	private boolean reaches(BlockPos pos) {
		Vec3 from = point(pos).add(0, 0.6, 0);
		Vec3 to = Vec3.atCenterOf(goal);
		double distance = from.distanceTo(to);
		if (distance > REACH) return false;
		// Being close is not enough, there may still be a wall in between.
		for (double along = 0; along < distance; along += 0.2) {
			BlockPos block = BlockPos.containing(from.lerp(to, along / distance));
			if (block.equals(goal)) return true;
			if (!isOpen(block)) return false;
		}
		return true;
	}

	private List<Vec3> straighten(List<Vec3> points) {
		if (points.size() < 3) return points;
		List<Vec3> result = new ArrayList<>();
		int at = 0;
		result.add(points.getFirst());
		while (at < points.size() - 1) {
			int next = at + 1;
			for (int far = Math.min(points.size() - 1, at + 24); far > next; far--) {
				if (clear(points.get(at), points.get(far))) {
					next = far;
					break;
				}
			}
			result.add(points.get(next));
			at = next;
		}
		return result;
	}

	/** Turns sharp corners into curves, except where a curve would touch a wall. */
	public static List<Vec3> round(List<Vec3> points, java.util.function.BiPredicate<Vec3, Vec3> clear) {
		if (points.size() < 3) return points;
		List<Vec3> result = new ArrayList<>();
		result.add(points.getFirst());
		for (int i = 1; i < points.size() - 1; i++) {
			Vec3 corner = points.get(i);
			Vec3 before = points.get(i - 1).subtract(corner);
			Vec3 after = points.get(i + 1).subtract(corner);
			List<Vec3> curve = null;
			for (double radius = 3; radius >= 0.75 && curve == null; radius /= 2) {
				Vec3 start = corner.add(before.normalize().scale(Math.min(radius, before.length() / 2)));
				Vec3 stop = corner.add(after.normalize().scale(Math.min(radius, after.length() / 2)));
				List<Vec3> attempt = new ArrayList<>();
				boolean fits = true;
				for (int step = 0; step <= 6; step++) {
					double t = step / 6.0;
					Vec3 point = start.lerp(corner, t).lerp(corner.lerp(stop, t), t);
					if (step > 0 && !clear.test(attempt.getLast(), point)) {
						fits = false;
						break;
					}
					attempt.add(point);
				}
				if (fits) curve = attempt;
			}
			if (curve == null) result.add(corner);
			else result.addAll(curve);
		}
		result.add(points.getLast());
		return result;
	}

	private boolean clear(Vec3 from, Vec3 to) {
		double distance = from.distanceTo(to);
		int steps = Math.max(1, (int) Math.ceil(distance / 0.25));
		for (int i = 0; i <= steps; i++) {
			Vec3 at = from.lerp(to, (double) i / steps);
			for (int side = 0; side < 4; side++) {
				double x = (side & 1) == 0 ? -0.3 : 0.3, z = (side & 2) == 0 ? -0.3 : 0.3;
				if (!fits(BlockPos.containing(at.x + x, at.y, at.z + z))) return false;
			}
		}
		return true;
	}

	private static Vec3 point(BlockPos pos) {
		return new Vec3(pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5);
	}

	private boolean fits(BlockPos feet) {
		return isOpen(feet) && isOpen(feet.above());
	}

	private boolean isOpen(BlockPos pos) {
		long key = pos.asLong();
		byte known = openCache.get(key);
		if (known == 0) {
			known = (byte) (open.test(pos) ? 1 : 2);
			openCache.put(key, known);
		}
		return known == 1;
	}

	private Node node(BlockPos pos) {
		return nodes.computeIfAbsent(pos.asLong(), key -> new Node(pos.immutable()));
	}
}