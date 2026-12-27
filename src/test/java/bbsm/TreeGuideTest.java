package bbsm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bbsm.TreeGuide.Tree;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TreeGuideTest {
	private static List<String> resource(String name) {
		try (InputStream file = TreeGuideTest.class.getResourceAsStream("/glacite/" + name)) {
			return file == null ? List.of() : new String(file.readAllBytes(), StandardCharsets.UTF_8).lines().filter(line -> !line.isBlank()).toList();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** The mod's files without the known spots, as if every tree still had to be found. */
	private static List<String> publicOnly(String name) {
		return name.equals("tree-spots.txt") ? List.of() : resource(name);
	}

	@Test
	void knowsTheKindsOfTrees() {
		assertEquals(TreeKind.FIG, TreeKind.of("stripped_spruce_wood"));
		assertEquals(TreeKind.HELIX, TreeKind.of("stripped_mangrove_wood"));
		assertNull(TreeKind.of("oak_log"));
	}

	@Test
	void readsTheTreeGift() {
		assertEquals(TreeKind.FIG, TreeGuide.gift("                 You helped cut 100% of the Fig Tree."));
		assertEquals(TreeKind.MANGROVE, TreeGuide.gift("\u00a77You helped cut \u00a7a45.5% \u00a77of the \u00a79Mangrove Tree\u00a77. (2)"));
		assertEquals(TreeKind.HELIX, TreeGuide.gift("You helped cut 7% of the Helix Tree."));
		for (String other : List.of("TREE GIFT", "+4 rewards gained! (hover)", "Fig Tree Gift. You helped cut 100.0% and gained 4 rewards!", "Party > Bob: You helped cut 100% of the Fig Tree.", "Sweep Details: 230.69 Sweep"))
			assertNull(TreeGuide.gift(other), other);
	}
	/** Without this, going from Moonglade to Torrhus without knowing a helix tree crashed the game. */
	@Test
	void forgetsTheRoundOnChangingTheIsland(@TempDir Path folder) throws IOException {
		TreeGuide guide = new TreeGuide(TreeGuideTest::resource);
		Vec3 farAway = new Vec3(100_000, 70, 100_000);
		guide.enter(Area.MOONGLADE, folder);
		assertNotNull(guide.pick(null, farAway, TreeKind.FIG, false, 17, 1000));
		guide.enter(Area.TORRHUS, folder);
		assertNull(guide.pick(null, farAway, TreeKind.HELIX, false, 17, 2000));
		guide.enter(Area.MOONGLADE, folder);
		assertNotNull(guide.pick(null, farAway, TreeKind.FIG, false, 17, 3000));
	}

	@Test
	void followsThePublishedRouteInItsOrder(@TempDir Path folder) throws IOException {
		TreeGuide guide = new TreeGuide(TreeGuideTest::resource);
		guide.enter(Area.TORRHUS, folder);
		// Without having seen a single helix tree.
		assertEquals(new BlockPos(-725, 122, -15), startAt(guide, Area.MOONGLADE, TreeKind.FIG, new Vec3(-725, 122, -15), folder));
		assertEquals(new BlockPos(-600, 137, 171), startAt(guide, Area.TORRHUS, TreeKind.HELIX, new Vec3(-600, 137, 171), folder));
		guide.skip(1000);
		assertEquals(new BlockPos(-587, 139, 181), guide.pick(null, Vec3.ZERO, TreeKind.HELIX, true, 17, 2000).pos());
		assertEquals("Tree 11 of 26", guide.progress());
	}

	private static BlockPos startAt(TreeGuide guide, Area area, TreeKind kind, Vec3 eye, Path folder) throws IOException {
		guide.enter(area, folder);
		return guide.pick(null, eye, kind, true, 17, 1000).pos();
	}

	@Test
	void detectsBothIslands() {
		assertEquals(Area.MOONGLADE, Area.detect(List.of(), List.of("Area: Galatea")));
		assertEquals(Area.TORRHUS, Area.detect(List.of(), List.of("Area: Torrhus Canyon")));
		assertFalse(Area.TORRHUS.hasLines());
	}

	@Test
	void roundTakesTheTreesThatStandTogether() {
		List<BlockPos> trees = new ArrayList<>();
		for (int i = 0; i < 4; i++) trees.add(new BlockPos(500 * i, 70, 900));
		for (int i = 0; i < 10; i++) trees.add(new BlockPos((int) (40 * Math.cos(i * Math.PI / 5)), 70, (int) (40 * Math.sin(i * Math.PI / 5))));
		FixedLap lap = TreeGuide.round(trees, 10);
		assertEquals(10, lap.order().size());
		assertTrue(lap.order().stream().allMatch(i -> i >= 4), "Took a tree far away: " + lap.order());
		// Next to each other on the circle, all the way around.
		for (int i = 0; i < 10; i++) {
			int step = Math.floorMod(lap.order().get((i + 1) % 10) - lap.order().get(i), 10);
			assertTrue(step == 1 || step == 9, "Jumps: " + lap.order());
		}
		assertEquals(3, TreeGuide.round(trees.subList(0, 3), 17).order().size());
		assertEquals(-1, TreeGuide.round(List.of(), 17).next(i -> 0, i -> false));
	}

	@Test
	void remembersTreesButNotTwiceAndNoProtectedOnes(@TempDir Path folder) throws IOException {
		Files.writeString(folder.resolve("trees-moonglade.txt"), "FIG -738 115 -39\nFIG -737 114 -38\nnonsense\nOAK 1 2 3\nFIG -734 120 41\nMANGROVE -671 94 31\n");
		TreeGuide guide = new TreeGuide(TreeGuideTest::publicOnly);
		guide.enter(Area.MOONGLADE, folder);
		assertEquals(List.of(new Tree(TreeKind.FIG, new BlockPos(-738, 115, -39)), new Tree(TreeKind.MANGROVE, new BlockPos(-671, 94, 31))), guide.trees());
		guide.enter(Area.TORRHUS, folder);
		assertEquals(List.of(), guide.trees());
	}

	@Test
	void islandMapsAreInOnePiece() {
		for (String name : List.of("galatea.txt", "torrhus.txt")) {
			RouteMap map = new RouteMap(resource(name));
			RouteMap.Search search = map.search(map.nodes().getFirst().point(), (a, b) -> true);
			long reached = java.util.stream.IntStream.range(0, map.nodes().size()).filter(i -> search.distanceTo(i) < Double.MAX_VALUE).count();
			assertTrue(reached > map.nodes().size() * 0.95, name + ": " + reached + " of " + map.nodes().size());
			assertTrue(map.nodes().stream().anyMatch(RouteMap.Node::blocked));
		}
	}

	@Test
	void footOfATree() {
		assertEquals(new BlockPos(10, 60, -5), TreeGuide.middle(List.of(new BlockPos(9, 60, -5), new BlockPos(11, 75, -5), new BlockPos(10, 70, -5))));
	}
}