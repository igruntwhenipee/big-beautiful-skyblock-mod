package bbsm;

import bbsm.TargetPicker.Target;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Leads around one fixed round of trees on Galatea and picks the best log of each. Trees are remembered once they were in view.
 */
final class TreeGuide {
	static final long REGROW_MILLIS = OreKind.TREE.regrowMillis;
	/** Known trees that are still missing after that time are looked at again this much later. */
	private static final long STILL_GONE_MILLIS = 10_000;
	/** Two finds this close together, seen from above, are the same tree. */
	private static final double SAME_TREE = 8;
	/** The marks for protected trees stand beside the trunk. */
	private static final double PROTECTED_RANGE = 9;
	/** How far the logs of one tree can be from its middle. */
	private static final int WIDTH = 14, BELOW = 10, ABOVE = 30;
	/** Fewer logs are a tree that is nearly cut, or no tree. */
	private static final int MIN_LOGS = 15, MAX_LOGS = 900;
	private static final double CHECK_RANGE = 32, MARK_RANGE = 24;

	record Tree(TreeKind kind, BlockPos pos) {}

	private final Function<String, List<String>> resources;
	private final Map<Area, RouteMap> maps = new HashMap<>();
	/** Logs that belong to buildings, the ground or the trees nobody can cut. */
	private LongOpenHashSet scenery;
	private Area area = Area.NONE;
	private Path file;
	private final List<Tree> trees = new ArrayList<>();
	private final Set<BlockPos> seen = new HashSet<>();
	private final Map<BlockPos, Long> cutUntil = new HashMap<>(), skippedUntil = new HashMap<>();
	/** Logs in view that belong to no known tree. */
	private final Set<BlockPos> strays = new HashSet<>();
	private List<Tree> choice = List.of();
	private FixedLap lap = new FixedLap(new double[0][0], 0);
	private int lapSize;
	private Tree current;
	private int step, left;

	/** @param resources reads one of the mod's own files */
	TreeGuide(Function<String, List<String>> resources) {
		this.resources = resources;
	}

	RouteMap map() {
		return maps.computeIfAbsent(area, a -> new RouteMap(resources.apply(a == Area.TORRHUS ? "torrhus.txt" : "galatea.txt")));
	}

	/** Loads what is known about an island. Does nothing if it is the same one. */
	void enter(Area next, Path folder) throws IOException {
		Path nextFile = folder.resolve(next == Area.TORRHUS ? "trees-torrhus.txt" : "trees-moonglade.txt");
		if (next == area && nextFile.equals(file)) return;
		area = next;
		file = nextFile;
		leave();
		trees.clear();
		if (scenery == null) {
			scenery = new LongOpenHashSet();
			for (String line : resources.apply("tree-scenery.txt")) {
				String[] parts = line.split(" ");
				scenery.add(BlockPos.asLong(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2])));
			}
		}
		if (Files.exists(file)) read(Files.readAllLines(file));
		if (area == Area.MOONGLADE) read(resources.apply("tree-spots.txt"));
	}

	/** On changing the lobby: everything may have grown back. */
	void leave() {
		seen.clear();
		cutUntil.clear();
		skippedUntil.clear();
		strays.clear();
		current = null;
		choice = List.of();
		lap.restart();
	}

	private void read(List<String> lines) {
		for (String line : lines) {
			String[] parts = line.split(" ");
			try {
				add(new Tree(TreeKind.valueOf(parts[0]),
						new BlockPos(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3]))));
			} catch (IllegalArgumentException | ArrayIndexOutOfBoundsException e) {
				// Skip a damaged line, keep the rest.
			}
		}
	}

	/** Adds a tree unless it is known or protected. */
	boolean add(Tree tree) {
		if (known(tree.kind, tree.pos)) return false;
		for (RouteMap.Node node : map().nodes()) {
			if (node.blocked() && flat(node.pos(), tree.pos) <= PROTECTED_RANGE && Math.abs(node.pos().getY() - tree.pos.getY()) < 20) return false;
		}
		return trees.add(tree);
	}

	void forget() throws IOException {
		trees.clear();
		leave();
		Files.deleteIfExists(file);
		if (area == Area.MOONGLADE) read(resources.apply("tree-spots.txt"));
	}

	private void save() throws IOException {
		Files.write(file, trees.stream().map(tree -> tree.kind + " " + tree.pos.getX() + " " + tree.pos.getY() + " " + tree.pos.getZ()).toList());
	}

	private static double flat(BlockPos a, BlockPos b) {
		return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
	}

	// ---- Looking ----

	private static String name(BlockState state) {
		return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
	}

	/** The tree a log belongs to, or null for anything else. */
	private TreeKind kindAt(ClientLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.isAir()) return null;
		TreeKind kind = TreeKind.of(name(state));
		// Each island has its own trees, the same wood elsewhere is a building.
		return kind == null || kind == TreeKind.HELIX != (area == Area.TORRHUS) || scenery.contains(pos.asLong()) ? null : kind;
	}

	private static int stepOf(TreeKind kind, BlockState state) {
		return kind.step(name(state), !state.hasProperty(RotatedPillarBlock.AXIS) || state.getValue(RotatedPillarBlock.AXIS) == Direction.Axis.Y);
	}

	boolean isLog(ClientLevel level, BlockPos pos) {
		return kindAt(level, pos) != null;
	}

	/** Call for every block that comes into view. */
	void saw(ClientLevel level, BlockPos pos) {
		TreeKind kind = kindAt(level, pos);
		if (kind == null) return;
		seen.add(pos.immutable());
		if (!known(kind, pos)) strays.add(pos.immutable());
	}

	private boolean known(TreeKind kind, BlockPos pos) {
		return trees.stream().anyMatch(tree -> tree.kind == kind && flat(tree.pos, pos) <= SAME_TREE);
	}

	/** Remembers the tree of one of the strays. One at a time is quick enough. */
	private void learn(ClientLevel level) throws IOException {
		strays.removeIf(pos -> {
			TreeKind kind = kindAt(level, pos);
			return kind == null || known(kind, pos);
		});
		if (strays.isEmpty()) return;
		BlockPos start = strays.iterator().next();
		TreeKind kind = kindAt(level, start);
		Set<BlockPos> logs = new HashSet<>(Set.of(start));
		Deque<BlockPos> open = new ArrayDeque<>(logs);
		// shortcut: trees whose branches touch are found as one in between, until the logs of one of them are gone
		while (!open.isEmpty() && logs.size() < MAX_LOGS) {
			BlockPos pos = open.poll();
			for (BlockPos next : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
				if (logs.contains(next) || flat(next, start) > WIDTH * 2 || kindAt(level, next) != kind) continue;
				BlockPos found = next.immutable();
				logs.add(found);
				open.add(found);
			}
		}
		strays.removeAll(logs);
		if (logs.size() < MIN_LOGS) return;
		// A helix tree always has both colors.
		if (kind == TreeKind.HELIX && logs.stream().map(pos -> stepOf(kind, level.getBlockState(pos))).distinct().count() < 2) return;
		if (add(new Tree(kind, middle(logs)))) save();
	}

	/** The foot of a tree: in the middle seen from above, as low as its lowest log. */
	static BlockPos middle(Collection<BlockPos> logs) {
		double x = 0, z = 0;
		int y = Integer.MAX_VALUE;
		for (BlockPos pos : logs) {
			x += pos.getX();
			z += pos.getZ();
			y = Math.min(y, pos.getY());
		}
		return new BlockPos((int) Math.round(x / logs.size()), y, (int) Math.round(z / logs.size()));
	}

	/** The logs left of a tree, with the step each belongs to. */
	// shortcut: other wood this close counts too, unless tree-scenery.txt lists it. Branches lose touch once the trunk is cut.
	private Map<BlockPos, Integer> logs(ClientLevel level, Tree tree) {
		List<Tree> others = trees.stream().filter(other -> other != tree && other.kind == tree.kind && flat(other.pos, tree.pos) <= WIDTH * 2).toList();
		Map<BlockPos, Integer> logs = new HashMap<>();
		for (BlockPos pos : BlockPos.betweenClosed(tree.pos.offset(-WIDTH, -BELOW, -WIDTH), tree.pos.offset(WIDTH, ABOVE, WIDTH))) {
			if (kindAt(level, pos) != tree.kind) continue;
			double distance = flat(pos, tree.pos);
			if (others.stream().anyMatch(other -> flat(pos, other.pos) < distance)) continue;
			logs.put(pos.immutable(), stepOf(tree.kind, level.getBlockState(pos)));
		}
		return logs;
	}

	/** Whether the trunk of a tree is there. */
	private boolean stands(ClientLevel level, Tree tree) {
		for (BlockPos pos : BlockPos.betweenClosed(tree.pos.offset(-3, -3, -3), tree.pos.offset(3, 12, 3))) {
			if (kindAt(level, pos) == tree.kind) return true;
		}
		return false;
	}

	private void setCut(Tree tree, boolean cut, long now) {
		if (!cut) cutUntil.remove(tree.pos);
		else if (cutUntil.merge(tree.pos, now + REGROW_MILLIS, (before, fresh) -> before) <= now) cutUntil.put(tree.pos, now + STILL_GONE_MILLIS);
	}

	// ---- Choosing ----

	/**
	 * @param previous the block marked until now, or null
	 * @return null as long as no tree of the kind is known
	 */
	Target pick(ClientLevel level, Vec3 eye, TreeKind kind, int size, int sweep, BlockPos previous, long now) throws IOException {
		learn(level);
		List<Tree> wanted = trees.stream().filter(tree -> tree.kind == kind).toList();
		if (!wanted.equals(choice) || lapSize != size) {
			choice = wanted;
			lapSize = size;
			lap = round(wanted.stream().map(Tree::pos).toList(), size);
		}
		for (int i : lap.order()) {
			Tree tree = choice.get(i);
			if (tree.equals(current) || !tree.pos.closerToCenterThan(eye, CHECK_RANGE) || !level.isLoaded(tree.pos)) continue;
			setCut(tree, !stands(level, tree), now);
		}
		// The current one counts until its last log is gone, because only a whole tree gives a Tree Gift.
		Map<BlockPos, Integer> logs = logsNear(level, eye);
		if (logs != null) setCut(current, logs.isEmpty(), now);
		int next = lap.next(i -> Vec3.atCenterOf(choice.get(i).pos).distanceTo(eye), i -> readyAt(choice.get(i)) > now);
		// All cut: wait at the one that grows back first.
		if (next < 0) next = lap.order().stream().min(Comparator.comparingLong(i -> readyAt(choice.get(i)))).orElse(-1);
		if (next < 0) {
			current = null;
			return null;
		}
		if (!choice.get(next).equals(current)) {
			current = choice.get(next);
			logs = logsNear(level, eye);
		}
		step = 0;
		left = 0;
		if (logs == null || logs.isEmpty()) return new Target(OreKind.TREE, current.pos, 1);
		left = logs.size();
		step = logs.values().stream().min(Integer::compare).orElseThrow();
		Set<BlockPos> part = new HashSet<>();
		logs.forEach((pos, of) -> {
			if (of == step) part.add(pos);
		});
		// Only mark logs that were in view.
		List<BlockPos> reachable = GlaciteGuide.exposed(level, part).stream().filter(seen::contains).toList();
		for (int cut = kind.logsPerCut(sweep); cut > 0; cut /= 2) {
			SpreadPlan.Break best = SpreadPlan.bestOf(part, reachable, Set.of(), cut, eye, previous);
			if (best != null) return new Target(OreKind.TREE, best.pos(), best.yield());
		}
		return new Target(OreKind.TREE, current.pos, 1);
	}

	private Map<BlockPos, Integer> logsNear(ClientLevel level, Vec3 eye) {
		return current != null && current.pos.closerToCenterThan(eye, MARK_RANGE) && level.isLoaded(current.pos) ? logs(level, current) : null;
	}

	private long readyAt(Tree tree) {
		return Math.max(cutUntil.getOrDefault(tree.pos, 0L), skippedUntil.getOrDefault(tree.pos, 0L));
	}

	/** The shortest round past this many of the trees. It does not depend on where the player is. */
	static FixedLap round(List<BlockPos> trees, int size) {
		double[][] way = new double[trees.size()][trees.size()];
		for (int a = 0; a < way.length; a++) for (int b = 0; b < way.length; b++) way[a][b] = Math.sqrt(trees.get(a).distSqr(trees.get(b)));
		return new FixedLap(way, size);
	}

	void skip(long now) {
		if (current != null) skippedUntil.put(current.pos, now + REGROW_MILLIS);
	}

	// ---- What to show ----

	/** For example "Fig trunk". */
	String label() {
		return current == null ? "Tree" : left == 0 ? current.kind.label + " tree" : current.kind.label + " " + current.kind.steps.get(step);
	}

	String progress() {
		return "Tree " + lap.position() + "/" + lap.order().size() + (left > 0 ? ", " + left + " logs left" : "");
	}

	List<Tree> trees() {
		return trees;
	}
}