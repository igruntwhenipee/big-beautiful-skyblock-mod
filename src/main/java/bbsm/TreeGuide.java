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
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Leads around one fixed round of trees on Galatea and goes on once the Tree Gift is in the chat. Trees are remembered once they were in view.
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
	private static final double CHECK_RANGE = 32, NEAR = 24, AT_WORK = 16;
	/** The Tree Gift can come a moment after the last log, and longer if branches are left. Somebody else's tree never gives one. */
	private static final long GIFT_WAIT_MILLIS = 3000, BRANCH_WAIT_MILLIS = 8000;
	/** Trees far away are looked at every so many times only. */
	private static final int FAR_EVERY = 4;
	private static final Pattern GIFT = Pattern.compile("You helped cut [\\d.]+% of the (Fig|Mangrove|Helix) Tree\\.?(?: \\(\\d+\\))?");

	record Tree(TreeKind kind, BlockPos pos) {}

	private final Function<String, List<String>> resources;
	private final Map<Area, RouteMap> maps = new HashMap<>();
	/** Logs that belong to buildings, the ground or the trees nobody can cut. */
	private LongOpenHashSet scenery;
	private Area area = Area.NONE;
	private Path file;
	private final List<Tree> trees = new ArrayList<>();
	private final Map<BlockPos, Long> cutUntil = new HashMap<>(), skippedUntil = new HashMap<>();
	/** Logs in view that belong to no known tree. */
	private final Set<BlockPos> strays = new HashSet<>();
	private List<Tree> choice = List.of();
	private FixedLap lap = new FixedLap(new double[0][0], 0);
	private int lapSize;
	private Tree current;
	/** Since when the current tree has no trunk any more, or 0. */
	private long goneSince;
	/** Whether the player was at the current tree while it stood. Only then a Tree Gift can still come. */
	private boolean atWork;
	private int looks;
	/** The published routes, in their order. */
	private final Map<TreeKind, List<Tree>> routes = new EnumMap<>(TreeKind.class);
	private boolean onRoute;

	/** @param resources reads one of the mod's own files */
	TreeGuide(Function<String, List<String>> resources) {
		this.resources = resources;
		for (String line : resources.apply("tree-routes.txt")) {
			if (!line.startsWith("#")) routes.computeIfAbsent(tree(line).kind, kind -> new ArrayList<>()).add(tree(line));
		}
	}

	private static Tree tree(String line) {
		String[] parts = line.split(" ");
		return new Tree(TreeKind.valueOf(parts[0]), new BlockPos(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3])));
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
		cutUntil.clear();
		skippedUntil.clear();
		strays.clear();
		current = null;
		choice = List.of();
		// The round holds places in the list above, so it must go too.
		lap = new FixedLap(new double[0][0], 0);
	}

	private void read(List<String> lines) {
		for (String line : lines) {
			try {
				add(tree(line));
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

	/** Call for every block that comes into view. */
	void saw(ClientLevel level, BlockPos pos) {
		TreeKind kind = kindAt(level, pos);
		if (kind == null) return;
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
		if (kind == TreeKind.HELIX && logs.stream().map(pos -> name(level.getBlockState(pos)).startsWith("stripped_birch")).distinct().count() < 2) return;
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

	/** Whether any log of a tree is there. */
	private boolean anyLeft(ClientLevel level, Tree tree) {
		// The same tree can be known twice: from the route, and from having seen it.
		List<Tree> others = all().filter(other -> other.kind == tree.kind && flat(other.pos, tree.pos) > SAME_TREE && flat(other.pos, tree.pos) <= WIDTH * 2).toList();
		for (BlockPos pos : BlockPos.betweenClosed(tree.pos.offset(-WIDTH, -BELOW, -WIDTH), tree.pos.offset(WIDTH, ABOVE, WIDTH))) {
			if (kindAt(level, pos) != tree.kind) continue;
			double distance = flat(pos, tree.pos);
			if (others.stream().noneMatch(other -> flat(pos, other.pos) < distance)) return true;
		}
		return false;
	}

	private Stream<Tree> all() {
		return Stream.concat(trees.stream(), routes.values().stream().flatMap(List::stream));
	}

	/** Whether the trunk of a tree is there. Those of helix trees wind around the middle. */
	private boolean stands(ClientLevel level, Tree tree) {
		int wide = tree.kind == TreeKind.HELIX ? 6 : 4;
		for (BlockPos pos : BlockPos.betweenClosed(tree.pos.offset(-wide, -4, -wide), tree.pos.offset(wide, 12, wide))) {
			if (kindAt(level, pos) == tree.kind) return true;
		}
		return false;
	}

	private void setCut(Tree tree, boolean cut, long now) {
		if (!cut) {
			// It was gone and has grown back, even if that was quicker than usual.
			if (cutUntil.remove(tree.pos) != null) skippedUntil.remove(tree.pos);
		}
		else if (cutUntil.merge(tree.pos, now + REGROW_MILLIS, (before, fresh) -> before) <= now) cutUntil.put(tree.pos, now + STILL_GONE_MILLIS);
	}

	// ---- Choosing ----

	/**
	 * @param route whether to follow the published route. Otherwise it is the shortest round
	 * @param size how many trees that round has
	 * @return the next tree, or null as long as no tree of the kind is known
	 */
	Target pick(ClientLevel level, Vec3 eye, TreeKind kind, boolean route, int size, long now) throws IOException {
		learn(level);
		List<Tree> published = routes.getOrDefault(kind, List.of());
		boolean follow = route && !published.isEmpty();
		List<Tree> wanted = follow ? published : trees.stream().filter(tree -> tree.kind == kind).toList();
		if (!wanted.equals(choice) || lapSize != size || onRoute != follow) {
			choice = List.copyOf(wanted);
			lapSize = size;
			onRoute = follow;
			lap = follow ? new FixedLap(wanted.size()) : round(wanted.stream().map(Tree::pos).toList(), size);
		}
		boolean far = looks++ % FAR_EVERY == 0;
		for (int i : lap.order()) {
			Tree tree = choice.get(i);
			if (tree.equals(current) || !far && !tree.pos.closerToCenterThan(eye, CHECK_RANGE) || level == null || !level.isLoaded(tree.pos)) continue;
			setCut(tree, !stands(level, tree), now);
		}
		if (current != null && level != null && level.isLoaded(current.pos)) lookAtCurrent(level, eye, now);
		int next = lap.next(i -> Vec3.atCenterOf(choice.get(i).pos).distanceTo(eye), i -> readyAt(choice.get(i)) > now);
		// All cut: wait at the one that grows back first.
		if (next < 0) next = lap.order().stream().min(Comparator.comparingLong(i -> readyAt(choice.get(i)))).orElse(-1);
		Tree before = current;
		current = next < 0 ? null : choice.get(next);
		if (current == null || !current.equals(before)) {
			goneSince = 0;
			atWork = false;
		}
		return current == null ? null : new Target(OreKind.TREE, current.pos, 1);
	}

	private void lookAtCurrent(ClientLevel level, Vec3 eye, long now) {
		if (stands(level, current)) {
			goneSince = 0;
			atWork |= current.pos.closerToCenterThan(eye, AT_WORK);
			setCut(current, false, now);
			return;
		}
		if (goneSince == 0) goneSince = now;
		// Somebody else was here first, so there is nothing to wait for.
		long wait = !atWork ? 0 : anyLeft(level, current) ? BRANCH_WAIT_MILLIS : GIFT_WAIT_MILLIS;
		if (now - goneSince >= wait) setCut(current, true, now);
	}

	/** The kind of tree a chat line says was cut, or null for any other line. */
	static TreeKind gift(String message) {
		Matcher line = GIFT.matcher(AbilityTracker.clean(message));
		return line.matches() ? TreeKind.valueOf(line.group(1).toUpperCase(java.util.Locale.ROOT)) : null;
	}

	/** The Tree Gift came, so the tree is done, even if some logs still hang around. */
	void done(TreeKind kind, Vec3 player, long now) {
		Tree tree = current != null && current.kind == kind && current.pos.closerToCenterThan(player, NEAR) ? current
				: choice.stream().filter(each -> each.kind == kind && each.pos.closerToCenterThan(player, CHECK_RANGE))
				.min(Comparator.comparingDouble(each -> Vec3.atCenterOf(each.pos).distanceTo(player))).orElse(null);
		if (tree != null) skippedUntil.put(tree.pos, now + REGROW_MILLIS);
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

	String label() {
		return current == null ? "Tree" : current.kind.label + " tree";
	}

	String progress() {
		return "Tree " + lap.position() + " of " + lap.order().size();
	}
	boolean ready(Target target, long now) {
		return choice.stream().filter(tree -> tree.pos.equals(target.pos())).allMatch(tree -> readyAt(tree) <= now);
	}

	List<Tree> trees() {
		return trees;
	}
}