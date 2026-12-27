package bbsm;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bbsm.TargetPicker.Target;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GlaciteGuideTest {
	private static void row(VeinMemory memory, OreKind kind, int x, int length) {
		for (int i = 0; i < length; i++) memory.saw(new BlockPos(x, 0, i), kind);
	}

	private static Target pick(VeinMemory memory, OreKind kind, double x, Target previous) {
		return TargetPicker.pick(kind, memory.veins(kind, 1000), x, 0, 0, 100, previous);
	}

	@Test
	void chatSwitchesAbility() {
		AbilityTracker ability = new AbilityTracker();
		ability.onChat("\u00a7aYou used your \u00a7r\u00a76Pickobulus \u00a7r\u00a7aPickaxe Ability!");
		assertFalse(ability.isReady());
		ability.onChat("Guided Sheep is now available!");
		assertFalse(ability.isReady());
		ability.onChat("Pickobulus is now available!");
		assertTrue(ability.isReady());
	}

	@Test
	void tabListSwitchesAbilityAndDoesNotUndoFresherChat() {
		AbilityTracker ability = new AbilityTracker();
		ability.onTabList(List.of("Pickaxe Ability:", " Pickobulus: 37s"));
		assertFalse(ability.isReady());
		ability.onTabList(List.of(" Pickobulus: Available"));
		assertTrue(ability.isReady());
		ability.onChat("You used your Pickobulus Pickaxe Ability!");
		ability.onTabList(List.of(" Pickobulus: Available"));
		assertFalse(ability.isReady());
		ability.onTabList(List.of(" Pickobulus: 39s"));
		ability.onTabList(List.of(" Pickobulus: Available"));
		assertTrue(ability.isReady());
	}

	@Test
	void cooldownBarFollowsTheGame() {
		AbilityTracker ability = new AbilityTracker();
		assertFalse(ability.known());
		assertEquals(1, ability.progress(0));
		assertEquals(Long.MAX_VALUE, ability.millisReady(0));
		long used = 1_000_000;
		ability.onChat("You used your Pickobulus Pickaxe Ability!", used);
		assertEquals(0, ability.progress(used), 1e-9);
		assertEquals(0.5, ability.progress(used + 20_000), 1e-9);
		assertEquals(20_000, ability.millisLeft(used + 20_000));
		// Rounded to whole seconds, so it must not make the bar jump. A real difference counts.
		ability.onChat("Your Pickaxe ability is on cooldown for 39s. (2)", used + 1800);
		assertEquals(20_000, ability.millisLeft(used + 20_000));
		ability.onChat("Your Pickaxe ability is on cooldown for 10s.", used + 20_000);
		assertEquals(10_000, ability.millisLeft(used + 20_000));
		assertEquals(0.75, ability.progress(used + 20_000), 1e-9);
		ability.onChat("Pickobulus is now available!", used + 30_500);
		assertTrue(ability.isReady());
		assertEquals(500, ability.millisReady(used + 31_000));
		assertEquals(40_000, ability.cooldown());
	}

	@Test
	void cooldownIsMeasured() {
		AbilityTracker ability = new AbilityTracker();
		// Cut short once, by a perk or a new server. That says nothing.
		ability.onChat("You used your Pickobulus Pickaxe Ability!", 100_000);
		ability.onChat("Pickobulus is now available!", 105_000);
		assertEquals(40_000, ability.cooldown());
		for (int i = 2; i <= 3; i++) {
			ability.onChat("You used your Pickobulus Pickaxe Ability!", i * 100_000);
			ability.onChat("Pickobulus is now available!", i * 100_000 + 34_000);
		}
		assertEquals(34_000, ability.cooldown());
		// Pressing again right away tells it at once.
		ability.onChat("You used your Pickobulus Pickaxe Ability!", 400_000);
		ability.onChat("Your Pickaxe ability is on cooldown for 47s.", 401_000);
		assertEquals(48_000, ability.cooldown());
		// The message got lost.
		ability.update(449_000);
		assertFalse(ability.isReady());
		ability.update(452_000);
		assertTrue(ability.isReady());
	}

	@Test
	void cooldownFromTheTabList() {
		AbilityTracker ability = new AbilityTracker();
		ability.onTabList(List.of(" Pickobulus: 1m 5s"), 1000);
		assertEquals(65_000, ability.millisLeft(1000));
		assertEquals(0, ability.progress(1000), 1e-9);
		ability.onTabList(List.of(" Pickobulus: 30s"), 36_000);
		assertEquals(30_000, ability.millisLeft(36_000));
		// The tab list knows best, however long it takes.
		ability.update(500_000);
		assertFalse(ability.isReady());
		assertEquals(0.99, ability.progress(500_000), 1e-9);
		ability.onTabList(List.of(" Pickobulus: Available"), 501_000);
		assertEquals(0, ability.millisReady(501_000));
	}

	@Test
	void colorCodes() {
		assertEquals(0xFFFFC94D, ColorPicker.parse("#FFC94D"));
		assertEquals(0xFF00ff7f, ColorPicker.parse(" 00ff7f "));
		assertNull(ColorPicker.parse("#FFF"));
		assertNull(ColorPicker.parse("gold!!"));
		assertEquals("#0A0B0C", ColorPicker.code(0xFF0A0B0C));
		// Taking a color apart and putting it together again gives the same color.
		for (int color : new int[] {0xFFFFC94D, 0xFF5CE1FF, 0xFF000000, 0xFFFFFFFF, 0xFF123456, 0xFFFF00FE, 0xFF808080}) {
			float[] parts = ColorPicker.split(color);
			int again = net.minecraft.util.Mth.hsvToArgb(Math.min(parts[0], 0.9999f), parts[1], parts[2], 255);
			for (int shift = 0; shift < 24; shift += 8) assertEquals(color >> shift & 255, again >> shift & 255, 1, ColorPicker.code(color));
		}
	}

	@Test
	void theNewLookLeavesOwnColorsAlone(@TempDir Path folder) throws IOException {
		Path file = folder.resolve("settings.properties");
		Files.writeString(file, "firstColor=#FFC94D\nsecondColor=#6FE0FF\nsmoothFont=true\n");
		Settings plain = new Settings(file);
		plain.load();
		assertEquals(Look.THEMES.getFirst().first(), plain.firstColor);
		Files.writeString(file, "firstColor=#FF5C6C\nsecondColor=#6FE0FF\n");
		Settings own = new Settings(file);
		own.load();
		assertEquals(0xFFFF5C6C, own.firstColor);
		// Picking gold again in the new version counts.
		Files.writeString(file, "firstColor=#FFC94D\nsecondColor=#6FE0FF\nfont=0\n");
		Settings again = new Settings(file);
		again.load();
		assertEquals(0xFFFFC94D, again.firstColor);
	}

	@Test
	void lookIsSaved(@TempDir Path folder) throws IOException {
		Path file = folder.resolve("settings.properties");
		Settings settings = new Settings(file);
		settings.tungstenColor = 0xFF123ABC;
		settings.lineStyle = LineStyle.FLOW;
		settings.font = Look.MINECRAFT;
		settings.save();
		Settings loaded = new Settings(file);
		loaded.load();
		assertEquals(0xFF123ABC, loaded.tungstenColor);
		assertEquals(LineStyle.FLOW, loaded.lineStyle);
		assertEquals(Look.MINECRAFT, loaded.font);
		assertEquals(OreKind.CORPSE.color, loaded.corpseColor);
		assertEquals(0xFF123ABC, LineStyle.of(loaded, OreKind.TUNGSTEN));
		loaded.lineColors = LineStyle.ONE_COLOR;
		assertEquals(loaded.lineColor, LineStyle.of(loaded, OreKind.TUNGSTEN));
	}

	@Test
	void keepsWhatTheOldModSaved(@TempDir Path config) throws IOException {
		Files.writeString(config.resolve("glacite-guide.properties"), "lineWidth=9");
		Files.writeString(config.resolve("glacite-guide-veins.txt"), "a");
		Files.writeString(config.resolve("glacite-guide-veins-RUBY_1.txt"), "b");
		Files.writeString(config.resolve("other.properties"), "c");
		Path folder = ConfigFiles.folder(config);
		Settings settings = new Settings(folder.resolve("settings.properties"));
		settings.load();
		assertEquals(9, settings.lineWidth);
		assertEquals("a", Files.readString(folder.resolve("veins.txt")));
		assertEquals("b", Files.readString(folder.resolve("veins-RUBY_1.txt")));
		// Newer files win, and the old ones stay.
		Files.writeString(folder.resolve("veins.txt"), "new");
		ConfigFiles.folder(config);
		assertEquals("new", Files.readString(folder.resolve("veins.txt")));
		assertTrue(Files.exists(config.resolve("glacite-guide-veins.txt")));
		try (var files = Files.list(folder)) {
			assertEquals(3, files.count());
		}
	}

	@Test
	void dashesMoveTowardTheTarget() {
		assertEquals(0, LineStyle.shift(LineStyle.DASHES, 12.3));
		double before = LineStyle.shift(LineStyle.FLOW, 0.1), after = LineStyle.shift(LineStyle.FLOW, 0.2);
		assertTrue(after > before);
		for (double time = 0; time < 5; time += 0.07) {
			double shift = LineStyle.shift(LineStyle.FLOW, time);
			assertTrue(shift >= 0 && shift < LineStyle.PERIOD);
		}
	}

	@Test
	void detectsAreas() {
		assertEquals(Area.TUNNELS, Area.detect(List.of(" \u00a77\u23e3 \u00a7bGlacite Tunnels"), List.of("Area: Dwarven Mines")));
		assertEquals(Area.MINESHAFT, Area.detect(List.of(), List.of("Area: Mineshaft")));
		assertEquals(Area.DWARVEN_MINES, Area.detect(List.of(" \u23e3 The Forge"), List.of("Area: Dwarven Mines")));
		assertEquals(Area.DWARVEN_MINES, Area.detect(List.of(" \u23e3 Royal Mines"), List.of()));
		assertEquals(Area.BASE_CAMP, Area.detect(List.of(" \u23e3 Dwarven Base Camp"), List.of("Area: Dwarven Mines")));
		assertEquals(Area.NONE, Area.detect(List.of(" \u23e3 Village"), List.of("Area: Hub")));
		for (String island : List.of("Gold Mine", "Deep Caverns", "Dwarven Mines", "Crystal Hollows", "Mineshaft")) {
			assertTrue(Area.isMiningIsland(List.of(), List.of("\u00a7b\u00a7lArea: \u00a77" + island)), island);
		}
		assertTrue(Area.isMiningIsland(List.of(" \u00a77\u23e3 \u00a7bMithril Deposits"), List.of()));
		for (String island : List.of("Hub", "Galatea", "The End", "Private Island", "Crimson Isle")) {
			assertFalse(Area.isMiningIsland(List.of(), List.of("Area: " + island)), island);
		}
		assertFalse(Area.isMiningIsland(List.of(" \u00a77\u23e3 \u00a7cThe Catacombs \u00a77(F7)"), List.of("Dungeon: Catacombs")));
		// The guide lines are only for the glacite areas.
		for (Area area : Area.values()) assertEquals(area == Area.TUNNELS || area == Area.MINESHAFT, area.hasLines());
	}

	/** At the origin, looking along z, everything in reach, blocks worth 10 and 100 coins. */
	private static MithrilPlan.Pick bestMithril(Map<BlockPos, MithrilPlan.Ore> vein, Set<BlockPos> visible, int spread, BlockPos previous) {
		return bestMithril(vein, visible, Set.of(), spread, previous);
	}

	private static MithrilPlan.Pick bestMithril(Map<BlockPos, MithrilPlan.Ore> vein, Set<BlockPos> visible, Set<BlockPos> started,
			int spread, BlockPos previous) {
		return MithrilPlan.best(vein, visible, started, new MithrilPlan.Miner(spread, 8000, new Vec3(0.5, 0.5, -3), new Vec3(0, 0, 1), 5), 10, 100, previous);
	}

	@Test
	void bestMithrilBlock() {
		Map<BlockPos, MithrilPlan.Ore> vein = new HashMap<>();
		// A gray wall, with one blue block at the left and a group of three at the right.
		for (int x = -3; x <= 3; x++) for (int y = -1; y <= 1; y++) vein.put(new BlockPos(x, y, 0), MithrilPlan.Ore.GRAY);
		vein.put(new BlockPos(-3, 0, 0), MithrilPlan.Ore.BLUE);
		for (int y = -1; y <= 1; y++) vein.put(new BlockPos(3, y, 0), MithrilPlan.Ore.BLUE);
		Set<BlockPos> all = Set.copyOf(vein.keySet());
		// With spread the group wins, best mined in its middle.
		MithrilPlan.Pick pick = bestMithril(vein, all, 200, null);
		assertEquals(MithrilPlan.Ore.BLUE, pick.ore());
		assertEquals(3, pick.pos().getX());
		assertEquals(3, pick.blocks());
		// Titanium beats it, but only in view.
		BlockPos titanium = new BlockPos(0, 0, 1);
		vein.put(titanium, MithrilPlan.Ore.TITANIUM);
		assertEquals(pick.pos(), bestMithril(vein, all, 200, null).pos());
		Set<BlockPos> more = new HashSet<>(all);
		more.add(titanium);
		assertEquals(titanium, bestMithril(vein, more, 200, null).pos());
		assertNull(bestMithril(vein, Set.of(), 200, null));
		// Spread can't break more than there is.
		assertEquals(1, bestMithril(Map.of(titanium, MithrilPlan.Ore.TITANIUM), Set.of(titanium), 900, null).blocks());
	}

	@Test
	void mithrilMarkerStaysPut() {
		Map<BlockPos, MithrilPlan.Ore> vein = new HashMap<>();
		for (int x = -3; x <= 3; x++) vein.put(new BlockPos(x, 0, 0), MithrilPlan.Ore.GREEN);
		// All alike, so the one that was marked before stays marked.
		for (int x = -1; x <= 1; x++) assertEquals(x, bestMithril(vein, vein.keySet(), 0, new BlockPos(x, 0, 0)).pos().getX());
		assertEquals(0, bestMithril(vein, vein.keySet(), 0, null).pos().getX());
	}

	@Test
	void mithrilPlanIsFast() {
		Map<BlockPos, MithrilPlan.Ore> vein = new HashMap<>();
		for (BlockPos pos : BlockPos.betweenClosed(-5, -5, 0, 5, 5, 5)) vein.put(pos.immutable(), MithrilPlan.Ore.GREEN);
		Set<BlockPos> front = new HashSet<>(vein.keySet());
		front.removeIf(pos -> pos.getZ() > 0);
		for (int i = 0; i < 20; i++) bestMithril(vein, front, 500, null);
		long start = System.nanoTime();
		for (int i = 0; i < 10; i++) bestMithril(vein, front, 500, null);
		double millis = (System.nanoTime() - start) / 1e7;
		System.out.println("mithril plan took " + millis + " ms");
		assertTrue(millis < 25, "took " + millis + " ms");
	}

	@Test
	void picksNearestTungstenAndBiggestGlacite() {
		VeinMemory memory = new VeinMemory();
		row(memory, OreKind.TUNGSTEN, 10, 5);
		row(memory, OreKind.TUNGSTEN, 40, 30);
		row(memory, OreKind.GLACITE, 12, 5);
		row(memory, OreKind.GLACITE, 50, 25);
		row(memory, OreKind.GLACITE, 300, 90);
		assertEquals(10, pick(memory, OreKind.TUNGSTEN, 0, null).pos().getX());
		Target glacite = pick(memory, OreKind.GLACITE, 0, null);
		assertEquals(50, glacite.pos().getX());
		assertEquals(25, glacite.size());
		assertEquals(12, glacite.pos().getZ());
	}

	@Test
	void lineDoesNotFlickerBetweenSimilarVeins() {
		VeinMemory memory = new VeinMemory();
		row(memory, OreKind.TUNGSTEN, 0, 5);
		row(memory, OreKind.TUNGSTEN, 20, 5);
		Target first = pick(memory, OreKind.TUNGSTEN, 9, null);
		assertEquals(0, first.pos().getX());
		assertEquals(0, pick(memory, OreKind.TUNGSTEN, 11, first).pos().getX());
		assertEquals(20, pick(memory, OreKind.TUNGSTEN, 15, first).pos().getX());
	}

	@Test
	void minedVeinIsSkippedUntilItRegrows() {
		VeinMemory memory = new VeinMemory();
		row(memory, OreKind.TUNGSTEN, 10, 5);
		for (int i = 0; i < 5; i++) memory.sawMined(new BlockPos(10, 0, i), 1000);
		assertNull(pick(memory, OreKind.TUNGSTEN, 0, null));
		assertEquals(1, memory.veins(OreKind.TUNGSTEN, 1001 + OreKind.TUNGSTEN.regrowMillis).size());
	}

	@Test
	void savesAndSkipsDamagedLines(@TempDir Path folder) throws Exception {
		Path file = folder.resolve("veins.txt");
		VeinMemory memory = new VeinMemory();
		row(memory, OreKind.GLACITE, -7, 4);
		SaveFile.save(file, memory);
		Files.writeString(file, Files.readString(file) + "GLACITE 1\nnonsense a b c\n");
		VeinMemory loaded = new VeinMemory();
		SaveFile.load(file, loaded);
		assertEquals(memory.all(), loaded.all());
	}

	private static List<String> data(String name) throws Exception {
		Path file = Path.of("src/main/resources/glacite", name);
		// The public code comes without some of them, see CREDITS.txt.
		Assumptions.assumeTrue(Files.exists(file), name);
		return Files.readAllLines(file);
	}

	@Test
	void everyPublishedTungstenVeinIsReachable() throws Exception {
		RouteMap map = new RouteMap(data("tunnels.txt"));
		RouteMap.Search search = map.search(new Vec3(9, 122, 249), (a, b) -> true);
		int veins = 0;
		for (int i = 0; i < map.nodes().size(); i++) {
			if (!map.nodes().get(i).tungsten()) continue;
			veins++;
			assertTrue(search.distanceTo(i) < 1000, "no route to " + map.nodes().get(i).pos());
			assertEquals(map.nodes().get(i).point(), search.pathTo(i).getLast());
		}
		assertEquals(43, veins);
	}

	@Test
	void everyGlaciteSpotIsReachableAndCloseToItsAim() throws Exception {
		RouteMap map = new RouteMap(data("tunnels.txt"));
		RouteMap.Search search = map.search(new Vec3(9, 122, 249), (a, b) -> true);
		List<JadeRoute.Stop> spots = JadeRoute.read(data("glacite-spots.txt"));
		assertEquals(21, spots.size());
		for (JadeRoute.Stop spot : spots) {
			assertTrue(spot.stand().closerThan(spot.aim(), 12), "aim too far: " + spot);
			int node = map.nearest(spot.stand());
			assertTrue(search.distanceTo(node) < 1000, "no route to " + spot);
			double off = Math.sqrt(map.nodes().get(node).pos().distSqr(spot.stand()));
			System.out.printf("spot %s is %.1f from the route map%n", spot.stand().toShortString(), off);
			assertTrue(off < 40, "far from the route map: " + spot);
		}
	}

	private static Vec3 at(JadeRoute.Stop stop) {
		return Vec3.atCenterOf(stop.stand());
	}

	@Test
	void jadeRouteRunsInOrder() throws Exception {
		JadeRoute route = new JadeRoute(data("jade-route.txt"));
		List<JadeRoute.Stop> stops = route.stops();
		assertEquals(32, stops.size());
		assertEquals(6, stops.stream().filter(JadeRoute.Stop::isGlacite).count());
		assertTrue(JadeRoute.read(data("glacite-spots.txt")).containsAll(
				stops.stream().filter(JadeRoute.Stop::isGlacite).toList()));

		// Jade first, also when the ability is ready.
		assertEquals(stops.get(1), route.next(at(stops.get(0)), true, s -> false, s -> false));
		// The line stays while there is jade left, and leaves with the player.
		assertEquals(stops.get(1), route.next(at(stops.get(1)), true, s -> false, stops.get(1)::equals));
		assertEquals(stops.get(1), route.next(at(stops.get(1)).add(0, 9, 0), true, s -> false, stops.get(1)::equals));
		assertEquals(stops.get(2), route.next(at(stops.get(1)).add(0, 17, 0), true, s -> false, stops.get(1)::equals));
		// Glacite in its turn if the ability is ready, otherwise on to the next jade.
		route.restart();
		assertEquals(stops.get(5), route.next(at(stops.get(5)), true, s -> false, s -> false));
		assertEquals(stops.get(6), route.next(at(stops.get(5)), false, s -> false, s -> false));
		route.restart();
		assertEquals(stops.get(6), route.next(at(stops.get(5)), true, s -> true, s -> false));
		// The last spot leads back to the start.
		route.restart();
		assertEquals(stops.get(0), route.next(at(stops.get(31)), false, s -> false, s -> false));
	}

	@Test
	void tungstenRouteIsOneFixedLap() throws Exception {
		RouteMap map = new RouteMap(data("tunnels.txt"));
		long start = System.nanoTime();
		FixedLap route = new FixedLap(map);
		List<Integer> order = route.order();
		double lap = 0;
		for (int i = 0; i < order.size(); i++) {
			lap += Math.sqrt(map.nodes().get(order.get(i)).pos().distSqr(map.nodes().get(order.get((i + 1) % order.size())).pos()));
		}
		System.out.printf("tungsten lap of %d veins, %.0f blocks in straight lines, planned in %d ms%n", order.size(), lap,
				(System.nanoTime() - start) / 1_000_000);
		assertEquals(43, order.size());
		assertEquals(43, new HashSet<>(order).size());
		assertEquals(order, new FixedLap(map).order());

		// Joins at the closest vein, then keeps to the order however far away the next one is.
		int first = order.get(10), second = order.get(11), third = order.get(12);
		java.util.function.IntToDoubleFunction nearFirst = i -> i == first ? 1 : i == second ? 900 : 50;
		assertEquals(first, route.next(nearFirst, i -> false));
		assertEquals(11, route.position());
		assertEquals(first, route.next(i -> i == third ? 1 : 99, i -> false));
		assertEquals(second, route.next(nearFirst, i -> i == first));
		// A vein that is mined already is left out.
		assertEquals(third, route.next(nearFirst, i -> i == first || i == second));
		// The first one grew back, but its turn comes again in the next lap.
		assertEquals(third, route.next(nearFirst, i -> false));
		assertEquals(-1, route.next(nearFirst, i -> true));
		route.restart();
		assertEquals(0, route.position());
	}
	@Test
	void gemRoutePassesEveryVeinWithBigOnesEarly() {
		GemRoute.Stop small = new GemRoute.Stop(new BlockPos(6, 0, 0), GemRoute.weight(4));
		GemRoute.Stop big = new GemRoute.Stop(new BlockPos(0, 0, 9), GemRoute.weight(60));
		GemRoute.Stop far = new GemRoute.Stop(new BlockPos(0, 0, 40), GemRoute.weight(60));
		assertEquals(List.of(big, small), GemRoute.plan(Vec3.ZERO, List.of(small, big), null));
		assertEquals(3, GemRoute.plan(Vec3.ZERO, List.of(small, big, far), null).size());
		// Small ones on the way are not left behind.
		GemRoute.Stop onTheWay = new GemRoute.Stop(new BlockPos(0, 0, 4), GemRoute.weight(4));
		assertEquals(onTheWay, GemRoute.plan(Vec3.ZERO, List.of(big, far, onTheWay), null).getFirst());
		// A plan is only given up for a clearly better one.
		GemRoute.Stop left = new GemRoute.Stop(new BlockPos(-10, 0, 0), 30), right = new GemRoute.Stop(new BlockPos(9, 0, 0), 30);
		assertEquals(left, GemRoute.plan(new Vec3(0.5, 0.5, 0.5), List.of(left, right), left).getFirst());
		assertEquals(big, GemRoute.plan(Vec3.ZERO, List.of(big, far), far).getFirst());
		assertTrue(GemRoute.plan(Vec3.ZERO, List.of(), null).isEmpty());
	}

	@Test
	void gemRouteWithManyVeinsIsFast() {
		java.util.Random random = new java.util.Random(5);
		List<GemRoute.Stop> stops = java.util.stream.IntStream.range(0, 80).mapToObj(i -> new GemRoute.Stop(
				new BlockPos(random.nextInt(90), random.nextInt(30), random.nextInt(50)), GemRoute.weight(random.nextInt(60)))).toList();
		for (int i = 0; i < 20; i++) GemRoute.plan(Vec3.ZERO, stops, stops.get(3));
		long start = System.nanoTime();
		for (int i = 0; i < 10; i++) GemRoute.plan(new Vec3(i, 0, 0), stops, stops.get(3));
		double millis = (System.nanoTime() - start) / 1e7;
		System.out.println("gem route took " + millis + " ms");
		assertTrue(millis < 20, "took " + millis + " ms");
	}

	@Test
	void oldSavedPanesAndCobblestoneAreForgotten(@TempDir Path folder) throws Exception {
		Path file = folder.resolve("veins.txt");
		Files.writeString(file, "GEMSTONE 1 2 3\nTUNGSTEN 4 5 6\nGEM_BLOCK 7 8 9\nCLAY 1 1 1\nGLACITE 2 2 2\n");
		VeinMemory memory = new VeinMemory();
		SaveFile.load(file, memory);
		assertEquals(1, memory.count(OreKind.GEMSTONE));
		assertEquals(1, memory.count(OreKind.TUNGSTEN));
		assertEquals(1, memory.count(OreKind.GLACITE));
		SaveFile.save(file, memory);
		VeinMemory again = new VeinMemory();
		SaveFile.load(file, again);
		assertEquals(memory.all(), again.all());
	}

	@Test
	void corpsesThatAreNotOpenedDoNotHoldTheLine() {
		CorpseRun run = new CorpseRun(List.of(A, B, C));
		run.onTabList(List.of("Lapis: NOT LOOTED", "Lapis: NOT LOOTED", "Umber: NOT LOOTED"), at(A), 0);
		// An unknown helmet might be a Lapis corpse, until the player was there and left it.
		run.found(A, CorpseRun.Type.OTHER);
		run.found(B, CorpseRun.Type.LAPIS);
		assertEquals(List.of(B, A, C), open(run));
		run.passBy(at(A), 1000);
		run.passBy(at(A).add(10, 0, 0), 2000);
		assertEquals(List.of(B, C), open(run));
		// Standing at a Lapis corpse without opening it: later once more.
		run.passBy(at(B), 3000);
		assertEquals(List.of(B, C), open(run));
		run.passBy(at(B), 8000);
		assertEquals(List.of(C), open(run));
		run.passBy(at(C), 9000);
		run.found(C, CorpseRun.Type.LAPIS);
		run.onChat("  LAPIS CORPSE LOOT! ", at(C), 10_000);
		assertEquals(List.of(B), open(run));
		run.passBy(at(B), 11_000);
		run.passBy(at(A), 12_000);
		assertTrue(open(run).isEmpty());
	}
	private static Set<BlockPos> box(int x, int y, int z) {
		Set<BlockPos> blocks = new HashSet<>();
		BlockPos.betweenClosed(0, 0, 0, x - 1, y - 1, z - 1).forEach(pos -> blocks.add(pos.immutable()));
		return blocks;
	}

	@Test
	void miningSpreadIsNotWasted() {
		Set<BlockPos> ore = box(5, 3, 1);
		assertEquals(4, SpreadPlan.best(ore, ore, Set.of(), 300, new Vec3(0, 0, -3), null).yield());
		// Two pairs far apart: fine with no spread, a waste with 300.
		Set<BlockPos> pairs = Set.of(new BlockPos(0, 0, 0), new BlockPos(1, 0, 0), new BlockPos(9, 0, 0), new BlockPos(9, 1, 0));
		assertNull(SpreadPlan.best(pairs, pairs, Set.of(), 300, Vec3.ZERO, null));
		assertEquals(1, SpreadPlan.best(pairs, pairs, Set.of(), 0, Vec3.ZERO, null).yield());
	}

	@Test
	void onlyReachableBlocksAreSuggestedAndTheMarkerStays() {
		Set<BlockPos> ore = box(6, 3, 3);
		BlockPos only = new BlockPos(5, 1, 1);
		assertEquals(only, SpreadPlan.best(ore, List.of(only), Set.of(), 300, Vec3.ZERO, null).pos());
		BlockPos first = SpreadPlan.best(ore, ore, Set.of(), 300, new Vec3(0, 1.5, -3), null).pos();
		// It stays while the player walks along the vein, and moves on once it is mined or far away.
		assertEquals(first, SpreadPlan.best(ore, ore, Set.of(), 300, new Vec3(4, 1.5, -3), first).pos());
		Set<BlockPos> left = new HashSet<>(ore);
		left.remove(first);
		assertNotEquals(first, SpreadPlan.best(left, left, Set.of(), 300, new Vec3(0, 1.5, -3), first).pos());
		assertNotEquals(first, SpreadPlan.best(ore, ore, Set.of(), 300, new Vec3(12, 1.5, -3), first).pos());
	}

	@Test
	void startedBlocksDoNotCountForSpread() {
		// Two rows of four. If the close one was started, a hit there finds nothing fresh to spread to.
		Set<BlockPos> close = new HashSet<>(), far = new HashSet<>();
		for (int x = 0; x < 4; x++) {
			close.add(new BlockPos(x, 0, 0));
			far.add(new BlockPos(x, 0, 4));
		}
		Set<BlockPos> ore = new HashSet<>(close);
		ore.addAll(far);
		assertTrue(close.contains(SpreadPlan.best(ore, ore, Set.of(), 300, Vec3.ZERO, null).pos()));
		assertTrue(far.contains(SpreadPlan.best(ore, ore, close, 300, Vec3.ZERO, null).pos()));
		Map<BlockPos, MithrilPlan.Ore> vein = new HashMap<>();
		for (BlockPos pos : close) vein.put(pos, MithrilPlan.Ore.GRAY);
		assertEquals(4, bestMithril(vein, close, Set.of(), 300, null).blocks());
		assertEquals(1, bestMithril(vein, close, close, 300, null).blocks());
	}
	@Test
	void bigSpreadOnABigVeinIsFast() {
		Set<BlockPos> ore = box(12, 12, 2);
		SpreadPlan.best(ore, ore, Set.of(), 1000, Vec3.ZERO, null);
		long start = System.nanoTime();
		SpreadPlan.best(ore, ore, Set.of(), 1000, Vec3.ZERO, null);
		long millis = (System.nanoTime() - start) / 1_000_000;
		System.out.println("spread plan took " + millis + " ms");
		assertTrue(millis < 200, "took " + millis + " ms");
	}

	@Test
	void readsMiningSpreadAndRepeatedChat() {
		assertEquals(1380, AbilityTracker.miningSpread(List.of("Stats:", " Mining Speed: \u00a761,500", " Mining Spread: \u00a7e\ue0161,380")));
		assertEquals(-1, AbilityTracker.miningSpread(List.of("Gemstone Spread: 12")));
		AbilityTracker ability = new AbilityTracker();
		ability.onChat("You used your Pickobulus Pickaxe Ability! (2)");
		assertFalse(ability.isReady());
		ability.onChat("Pickobulus is now available! (3)");
		assertTrue(ability.isReady());
	}

	/** An L-shaped path. */
	private static PathLine corner() {
		return new PathLine(List.of(new Vec3(0, 0, 0), new Vec3(20, 0, 0), new Vec3(20, 0, 20)));
	}

	@Test
	void lineFollowsThePlayerWithoutJumping() {
		PathLine line = corner();
		double before = line.project(new Vec3(0, 0, 1));
		List<Vec3> last = line.lead(new Vec3(0, 0, 1), before, 8);
		// Walk along the path, a little beside it, in frame sized steps.
		for (double x = 0.05; x < 19; x += 0.05) {
			Vec3 player = new Vec3(x, 0, 1);
			double at = line.project(player);
			assertTrue(at >= before && at - before < 0.2, "position jumped at " + x);
			List<Vec3> next = line.lead(player, at, 8);
			// The curve is the part that moves with the player.
			for (int i = 0; i <= 24; i++) {
				assertTrue(next.get(i).distanceTo(last.get(i)) < 0.6, "line jumped at " + x + " point " + i);
			}
			assertEquals(line.end(), next.getLast());
			before = at;
			last = next;
		}
	}

	@Test
	void curveJoinsThePathInItsDirection() {
		List<Vec3> line = corner().lead(new Vec3(0, 0, 3), 0, 8);
		Vec3 arriving = line.get(24).subtract(line.get(23)).normalize();
		assertTrue(arriving.distanceTo(new Vec3(1, 0, 0)) < 0.1, "kink at the seam: " + arriving);
	}

	@Test
	void linesGrowAndBlend() {
		List<Vec3> line = List.of(new Vec3(0, 0, 0), new Vec3(10, 0, 0));
		assertEquals(4, new PathLine(PathLine.cut(line, 4)).length(), 1e-9);
		assertEquals(10, new PathLine(PathLine.cut(line, 40)).length(), 1e-9);
		List<Vec3> other = List.of(new Vec3(0, 2, 0), new Vec3(10, 2, 0));
		assertEquals(new Vec3(10, 1, 0), PathLine.blend(line, other, 0.5).getLast());
		// A path of one point and a finished path must not break anything.
		PathLine point = new PathLine(List.of(new Vec3(1, 1, 1)));
		for (Vec3 at : point.lead(new Vec3(1, 1, 1), 0, 8)) assertFalse(Double.isNaN(at.x));
	}

	@Test
	void settingsAreKeptAndDamageIsIgnored(@TempDir Path folder) throws Exception {
		Path file = folder.resolve("settings.properties");
		Settings settings = new Settings(file);
		settings.jadeRoute = true;
		settings.lineWidth = 9;
		settings.save();
		Settings loaded = new Settings(file);
		loaded.load();
		assertTrue(loaded.jadeRoute);
		assertEquals(9, loaded.lineWidth);
		Files.writeString(file, "lineWidth=abc\ntextSize=9999\n");
		Settings damaged = new Settings(file);
		damaged.load();
		assertEquals(6, damaged.lineWidth);
		assertEquals(250, damaged.textSize);
	}

	@Test
	void readsMineshaftLayouts() throws Exception {
		Mineshafts shafts = new Mineshafts(data("mineshaft-ores.txt"), data("mineshaft-corpses.txt"));
		assertEquals("RUBY_2", Mineshafts.layout(List.of("SKYBLOCK", "\u00a7712/23/26 \u00a78m12AB RUBY_2")));
		assertEquals("", Mineshafts.layout(List.of("Glacite Mineshafts")));
		assertEquals(83, shafts.ores("RUBY_2").size());
		assertEquals(60, shafts.ores("ONYX_C").size());
		assertEquals(5, shafts.corpses("TUNG_1").size());
		assertTrue(shafts.ores("TUNG_1").isEmpty());
		assertEquals("Ruby", Mineshafts.gemName("RUBY_2"));
	}

	private static final BlockPos A = new BlockPos(0, 5, 0), B = new BlockPos(30, 5, 0), C = new BlockPos(60, 5, 0);

	private static List<BlockPos> open(CorpseRun run) {
		return run.open().stream().map(CorpseRun.Spot::pos).toList();
	}

	private static Vec3 at(BlockPos pos) {
		return Vec3.atCenterOf(pos);
	}

	@Test
	void corpsesStopAfterLapisUnlessAsked() {
		CorpseRun run = new CorpseRun(List.of(A, B, C));
		List<String> tab = List.of("\u00a7b\u00a7lFrozen Corpses:", " \u00a79Lapis\u00a7f: \u00a7cNOT LOOTED", " Umber: NOT LOOTED");
		run.onTabList(tab, at(A), 0);
		assertEquals(List.of(A, B, C), open(run));
		run.found(B, CorpseRun.Type.UMBER);
		assertEquals(List.of(A, C), open(run));
		// The only Lapis corpse is found, so the other spots do not matter.
		run.found(C.above(), CorpseRun.Type.LAPIS);
		assertEquals(List.of(C), open(run));
		assertTrue(run.onChat("  LAPIS CORPSE LOOT!  (2)", at(C), 10_000));
		// The tab list still shows the old state.
		run.onTabList(tab, at(C), 10_500);
		assertTrue(open(run).isEmpty());
		assertEquals("1 Umber", run.leftText(false));
		run.answer(false);
		assertTrue(open(run).isEmpty());
		run.answer(true);
		assertEquals(List.of(B), open(run));
		run.onTabList(List.of("Lapis: LOOTED", "Umber: LOOTED"), at(B), 20_000);
		assertTrue(open(run).isEmpty());
		assertTrue(run.allLooted());
	}

	@Test
	void corpseChatFromOtherModsCountsOnce() {
		CorpseRun run = new CorpseRun(List.of(A, new BlockPos(6, 5, 0), C));
		run.found(A, CorpseRun.Type.LAPIS);
		run.found(new BlockPos(6, 5, 0), CorpseRun.Type.LAPIS);
		run.onTabList(List.of("Lapis: NOT LOOTED", "Lapis: NOT LOOTED"), at(A), 0);
		run.onChat("  LAPIS CORPSE LOOT! ", at(A), 5000);
		run.onChat("\u25c6 Lapis corpse \u00b7 5 items \u00b7 +91.5k", at(A), 5010);
		assertEquals(List.of(new BlockPos(6, 5, 0)), open(run));
		assertFalse(run.onChat("[SkyHanni] Found a Lapis Corpse at 1 2 3.", at(A), 9000));
		assertFalse(run.onChat("Party > Bob: Lapis corpse here", at(A), 9000));
	}

	@Test
	void corpsesWithoutTabListAreSearched() {
		CorpseRun run = new CorpseRun(List.of(A, B));
		for (int i = 0; i < 3; i++) run.looked(run.spots().getFirst(), true);
		assertEquals(List.of(B), open(run));
		run.found(B, CorpseRun.Type.VANGUARD);
		assertEquals("1 Vanguard", run.leftText(false));
	}

	@Test
	void missedCorpseIsLookedForOnceMore() {
		CorpseRun run = new CorpseRun(List.of(A, B));
		run.onTabList(List.of("Lapis: NOT LOOTED"), at(A), 0);
		for (int round = 0; round < 2; round++) {
			for (CorpseRun.Spot spot : run.spots()) for (int i = 0; i < 3; i++) run.looked(spot, true);
			assertEquals(round == 0 ? 2 : 0, open(run).size());
		}
	}

	@Test
	void corpseRouteIsTheShortest() {
		BlockPos near = new BlockPos(-8, 1, 0), right = new BlockPos(20, 1, 0), farRight = new BlockPos(40, 1, 0);
		RoutePlanner planner = new RoutePlanner();
		planner.plan(List.of(farRight, right, near), new BlockPos(0, 1, 0));
		// A flat corridor.
		assertTrue(planner.run(pos -> pos.getY() >= 1 && pos.getY() <= 3 && Math.abs(pos.getZ()) <= 2 && Math.abs(pos.getX()) < 60,
				System.nanoTime() + 5_000_000_000L));
		assertEquals(List.of(near, right, farRight), planner.order());
		planner.plan(List.of(farRight, right), new BlockPos(-8, 1, 0));
		assertEquals(List.of(right, farRight), planner.order());
	}

	@Test
	void corpseRouteKnowsAboutWalls() {
		// Just behind the wall is a long way round, so the farther place in the open comes first.
		BlockPos behind = new BlockPos(0, 1, 11), inFront = new BlockPos(9, 1, 5);
		RoutePlanner planner = new RoutePlanner();
		planner.plan(List.of(behind, inFront), new BlockPos(0, 1, 7));
		assertTrue(planner.run(pos -> room(pos, true), System.nanoTime() + 5_000_000_000L));
		assertEquals(List.of(inFront, behind), planner.order());
	}

	@Test
	void corpsesDecideWhichGemsAreWorthIt() {
		assertTrue(Mineshafts.hasGoodGems("JASP_1", 2, true));
		assertFalse(Mineshafts.hasGoodGems("JASP_1", 1, true));
		assertTrue(Mineshafts.hasGoodGems("ONYX_C", 3, true));
		assertFalse(Mineshafts.hasGoodGems("TOPA_1", 3, true));
		assertFalse(Mineshafts.hasGoodGems("RUBY_C", 4, true));
		assertFalse(Mineshafts.hasGoodGems("TUNG_1", 4, true));
		assertFalse(Mineshafts.hasGoodGems("JADE_1", 3, true));
		assertEquals(new Mineshafts.Verdict(Mineshafts.Answer.MINE, "Jasper is the best gem. 1 Lapis corpse, 1 is enough."), Mineshafts.verdict("JASP_1", 1, false, 0));
		assertEquals(new Mineshafts.Verdict(Mineshafts.Answer.MINE, "Onyx is a good gem. 3 corpses, 3 are enough."), Mineshafts.verdict("ONYX_2", 3, true, 0));
		assertEquals(new Mineshafts.Verdict(Mineshafts.Answer.SKIP, "Jade is a weak gem. 2 Lapis corpses, it needs 3. Open them, then leave."), Mineshafts.verdict("JADE_1", 2, false, 0));
		assertEquals(new Mineshafts.Verdict(Mineshafts.Answer.SKIP, "Citrine is a good gem. 0 Lapis corpses, it needs 2."), Mineshafts.verdict("CITR_1", 0, false, 0));
		assertEquals(new Mineshafts.Verdict(Mineshafts.Answer.CHECK, "Peridot is a good gem. Mine it if you find 2 Lapis corpses or more."), Mineshafts.verdict("PERI_1", -1, false, 0));
		assertEquals(new Mineshafts.Verdict(Mineshafts.Answer.SKIP, "No gems, only a Vanguard corpse. Its key costs 43.0M."), Mineshafts.verdict("FAIR_1", 1, false, 43e6));
		assertNull(Mineshafts.verdict("TEST_1", 2, false, 0));
		// Every published layout has an answer, however many corpses there are.
		for (String layout : List.of("RUBY_C", "OPAL_1", "TITA_1", "TUNG_1", "UMBE_1", "LITT_L")) {
			assertEquals(Mineshafts.Answer.SKIP, Mineshafts.verdict(layout, 4, true, 0).answer(), layout);
		}
		// Without keys only Lapis corpses count, and one less is enough.
		assertTrue(Mineshafts.hasGoodGems("ONYX_C", 2, false));
		assertFalse(Mineshafts.hasGoodGems("ONYX_C", 1, false));
		// The tab list may not show them.
		assertTrue(Mineshafts.hasGoodGems("ONYX_C", -1, false));
		assertFalse(Mineshafts.hasGoodGems("RUBY_C", -1, false));
		CorpseRun run = new CorpseRun(List.of());
		assertEquals(-1, run.total(true));
		run.onTabList(List.of(" Lapis: LOOTED", " Lapis: NOT LOOTED", " Umber: NOT LOOTED"), Vec3.ZERO, 0);
		assertEquals(2, run.total(true));
		assertEquals(3, run.total(false));
	}

	/** A room with a floor and a wall across it that is open only at x = 9. */
	private static boolean room(BlockPos pos, boolean gap) {
		if (pos.getX() < 0 || pos.getX() > 10 || pos.getY() < 1 || pos.getY() > 4 || pos.getZ() < 0 || pos.getZ() > 20) {
			return false;
		}
		return pos.getZ() != 10 || gap && pos.getX() >= 8;
	}

	@Test
	void pathGoesAroundAWall() {
		PathSearch search = new PathSearch(pos -> room(pos, true), new BlockPos(1, 1, 2), new BlockPos(1, 1, 19), 60_000, PathSearch.EXACT);
		assertTrue(search.run(System.nanoTime() + 5_000_000_000L));
		assertTrue(search.found());
		List<Vec3> path = search.path();
		assertTrue(path.size() > 4, "should curve");
		for (int i = 1; i < path.size(); i++) {
			for (double t = 0; t <= 1; t += 0.02) {
				BlockPos block = BlockPos.containing(path.get(i - 1).lerp(path.get(i), t));
				assertTrue(room(block, true), "path goes through a wall at " + block);
			}
		}
	}

	@Test
	void sealedGoalHasNoPath() {
		PathSearch search = new PathSearch(pos -> room(pos, false), new BlockPos(1, 1, 2), new BlockPos(1, 1, 19), 60_000, PathSearch.EXACT);
		assertTrue(search.run(System.nanoTime() + 5_000_000_000L));
		assertFalse(search.found());
	}
}