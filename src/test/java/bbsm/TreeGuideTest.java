package bbsm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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
	void partsInTheRightOrder() {
		assertEquals(TreeKind.FIG, TreeKind.of("stripped_spruce_wood"));
		assertEquals(TreeKind.HELIX, TreeKind.of("stripped_mangrove_wood"));
		assertNull(TreeKind.of("oak_log"));
		assertEquals("trunk", TreeKind.FIG.steps.get(TreeKind.FIG.step("stripped_spruce_wood", true)));
		assertEquals("branches", TreeKind.MANGROVE.steps.get(TreeKind.MANGROVE.step("mangrove_wood", false)));
		assertEquals("trunk", TreeKind.MANGROVE.steps.get(TreeKind.MANGROVE.step("mangrove_wood", true)));
		assertEquals("roots", TreeKind.MANGROVE.steps.get(TreeKind.MANGROVE.step("mangrove_roots", true)));
		assertEquals("light logs", TreeKind.HELIX.steps.get(TreeKind.HELIX.step("stripped_birch_wood", false)));
	}

	@Test
	void sweepDecidesHowManyLogsFall() {
		// The numbers from the Foraging Guide.
		assertEquals(5, TreeKind.FIG.logsPerCut(21));
		assertEquals(10, TreeKind.MANGROVE.logsPerCut(230));
		assertEquals(10, TreeKind.HELIX.logsPerCut(600));
		assertEquals(1, TreeKind.HELIX.logsPerCut(0));
		assertEquals(20, TreeKind.FIG.logsPerCut(3000));
	}

	@Test
	void readsSweep() {
		assertEquals(1234, AbilityTracker.sweep(List.of("Stats:", " Sweep: \uE0231,234")));
		assertEquals(512, AbilityTracker.sweep(List.of("Sweep Details: 512\uE023 Sweep")));
		assertEquals(-1, AbilityTracker.sweep(List.of("Mining Spread: 300")));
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
	void marksTheLogThatCutsTheMost() {
		Set<BlockPos> logs = new HashSet<>();
		for (int y = 0; y < 20; y++) logs.add(new BlockPos(0, y, 0));
		// Lonely and closer.
		BlockPos lonely = new BlockPos(3, 1, 0);
		logs.add(lonely);
		SpreadPlan.Break best = SpreadPlan.bestOf(logs, logs, Set.of(), 10, new Vec3(4, 1.6, 0.5), null);
		assertEquals(10, best.yield());
		assertFalse(best.pos().equals(lonely));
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