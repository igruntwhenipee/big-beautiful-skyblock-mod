package bbsm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bbsm.AdgGuide.Kind;
import bbsm.AdgGuide.Part;
import bbsm.AdgGuide.Role;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AdgGuideTest {
	private static final String MAXOR = "[BOSS] Maxor: WELL! WELL! WELL! LOOK WHO'S HERE!", TERMINALS = "[BOSS] Storm: I should have known that I stood no chance.";
	private static final String STORM = "[BOSS] Storm: Pathetic Maxor, just like expected.";
	private AdgGuide guide;
	private final Map<String, Vec3> players = new HashMap<>();

	@BeforeEach
	void read() throws IOException {
		guide = new AdgGuide(Files.readAllLines(Path.of("src/main/resources/glacite/adg-route.txt")));
	}

	private long now = 1000;

	private void chat(String line) {
		guide.onChat(line, "Me", players::get, now);
	}

	private void tick() {
		guide.tick(players.getOrDefault("Me", new Vec3(73, 160, 73)), players::get, now);
	}

	private void at(String player, String spot) {
		players.put(player, Vec3.atCenterOf(guide.spots().get(spot)));
	}

	private String text() {
		return guide.step() == null ? null : guide.step().text();
	}

	@Test
	void everyJobIsSomebodysAndEveryPlaceExists() {
		TreeSet<String> jobs = new TreeSet<>();
		for (Role role : Role.values()) {
			for (Part part : Part.values()) assertTrue(guide.ways().get(role).stream().anyMatch(step -> step.part() == part), role + " does nothing in " + part);
			for (AdgGuide.Step step : guide.ways().get(role)) {
				if (step.kind() == Kind.LEAP) assertTrue(Role.valueOf(step.place()) != role, role + " leaps to itself");
				else if (!step.place().isEmpty()) assertNotNull(guide.spots().get(step.place()), step.place());
				if (step.kind() == Kind.JOB || step.place().equals("S2.D")) jobs.add(step.place());
			}
		}
		TreeSet<String> all = new TreeSet<>(guide.spots().keySet());
		all.removeIf(name -> !name.matches("S\\d\\..") );
		jobs.removeIf(name -> name.startsWith("gate."));
		assertEquals(29, all.size());
		assertEquals(all, jobs);
	}

	@Test
	void readsTheClassFromTheTabList() {
		guide.onTabList(List.of("[301] Other (Tank XL)", "Me"), "Me", null);
		assertNull(guide.role());
		guide.onTabList(List.of("[301] Other (Tank XL)", "\u00a78[\u00a7b312\u00a78] \u00a7bMe \u00a77\u2672 (\u00a7dMage XLIV\u00a77)"), "Me", null);
		assertEquals(Role.MAGE, guide.role());
		guide.onTabList(List.of("[312] [MVP+] Me (Healer 50)"), "Me", null);
		assertEquals(Role.HEALER, guide.role());
		guide.onTabList(List.of("[312] Me (DEAD)"), "Me", null);
		assertEquals(Role.HEALER, guide.role());
		guide.onTabList(List.of("[312] Me (Healer 50)"), "Me", Role.ARCHER);
		assertEquals(Role.ARCHER, guide.role());
	}

	@Test
	void followsTheTerminals() {
		party("Archer");
		assertNull(guide.step());
		chat(TERMINALS);
		assertEquals("Leap to the Healer", text());
		chat("You have teleported to Healer!");
		assertEquals("Terminal 4", text());
		// Somebody else did another one.
		at("Tank", "S1.2");
		chat("Tank activated a terminal! (1/7)");
		assertEquals("Terminal 4", text());
		at("Me", "S1.4");
		chat("Me activated a terminal! (2/7)");
		assertEquals("Drop down to terminal 3", text());
		at("Me", "S1.3");
		chat("Me activated a terminal! (3/7)");
		assertEquals("Leap to the Mage", text());
		assertNull(guide.goal());
		// Helping with a melody is not the leap to the next section.
		chat("You have teleported to Tank!");
		assertEquals("Leap to the Mage", text());
		chat("You have teleported to Mage!");
		assertNull(guide.step());
		chat("Tank activated a terminal! (7/7)");
		assertEquals(Part.S2, guide.part());
		assertEquals("Hold forward, terminal 4", text());
		// The outer wall, where other mods have number 5.
		assertEquals(143, guide.goal().getZ());
	}

	/** Everybody is called like their class, only the player is "Me". */
	private void party(String mine) {
		guide.onTabList(java.util.stream.Stream.of("Archer", "Berserk", "Healer", "Mage", "Tank")
				.map(each -> "[300] " + (each.equals(mine) ? "Me" : each) + " (" + each + " XL)").toList(), "Me", null);
	}

	/** Every leap in the list is over with exactly that leap, and with no other. */
	@Test
	void onlyTheRightLeapCounts() {
		Map<Part, String> begins = Map.of(Part.MAXOR, MAXOR, Part.STORM, STORM, Part.S1, TERMINALS);
		for (Role role : Role.values()) for (Part part : begins.keySet()) {
			guide.leave();
			party(role.label());
			chat(begins.get(part));
			while (guide.step() != null) {
				AdgGuide.Step step = guide.step();
				if (step.kind() == Kind.LEAP) {
					for (Role other : Role.values()) {
						boolean later = guide.ways().get(role).stream().anyMatch(each -> each.part() == part && each.kind() == Kind.LEAP && each.place().equals(other.name()));
						if (other != role && !later) chat("You have teleported to " + other.label() + "!");
						assertEquals(step, guide.step());
					}
					chat("You have teleported to " + Role.valueOf(step.place()).label() + "!");
					assertTrue(guide.step() != step, role + " " + part + " waits for " + step.text());
				} else guide.skip();
			}
		}
	}

	/** Everything that ends a step is a time, classes of others, or a line without what the mod cuts out of the chat. */
	@Test
	void everyEndOfAStepCanHappen() {
		for (Role role : Role.values()) for (AdgGuide.Step step : guide.ways().get(role)) {
			assertTrue(!step.waitsFor().contains(role), role + " waits for itself");
			double last = 0;
			for (String until : step.until()) {
				if (until.matches("[\\d.]+")) assertTrue(Double.parseDouble(until) > last);
				else if (step.waitsFor().isEmpty()) assertEquals(AbilityTracker.clean(until).replace("!", ""), until);
			}
		}
	}

	/** A whole perfect run of every class, from the first room to Necron, without the key for going on. */
	@Test
	void everyClassGetsThroughTheWholeRun() {
		Map<Part, String> begins = Map.of(Part.MAXOR, MAXOR, Part.STORM, STORM, Part.S1, TERMINALS, Part.GOLDOR, "The Core entrance is opening!",
				Part.NECRON, "[BOSS] Necron: You went further than any human before, congratulations.");
		for (Role role : Role.values()) {
			guide.leave();
			players.clear();
			party(role.label());
			guide.onSidebar(List.of("\u00a7cThe Catacombs \u00a77(F7)"), new Vec3(-50, 70, -50), now);
			for (Part part : Part.values()) {
				if (begins.containsKey(part)) chat(begins.get(part));
				assertEquals(part, guide.part());
				int size = (int) guide.ways().get(role).stream().filter(each -> each.part() == part).count();
				for (int i = 0; i < size; i++) {
					AdgGuide.Step step = guide.ways().get(role).stream().filter(each -> each.part() == part).toList().get(i);
					assertEquals(step, guide.step(), role + " " + part);
					switch (step.kind()) {
						case CRYSTAL -> chat("Me picked up an Energy Crystal!");
						case PLACE -> chat("1/2 Energy Crystals are now active!");
						case LEAP -> chat("You have teleported to " + Role.valueOf(step.place()).label() + "!");
						case GO -> {
							at("Me", step.place());
							tick();
						}
						case JOB -> {
							at("Me", step.place());
							if (step.isGate()) chat("The gate has been destroyed!");
							else chat("Me " + (step.place().endsWith("D") ? "completed a device" : step.place().matches(".*\\d") ? "activated a terminal" : "activated a lever") + "! (1/7)");
						}
						case DO -> {
							if (step.until().isEmpty()) assertEquals(size - 1, i, role + " never gets past " + step.text());
							else if (!step.waitsFor().isEmpty()) {
								at("Me", step.place());
								for (Role other : step.waitsFor()) {
									assertEquals(step, guide.step());
									at(other.label(), step.place());
									tick();
								}
							} else if (step.until().getFirst().matches("[\\d.]+")) {
								now += (long) (Double.parseDouble(step.until().getFirst()) * 1000);
								tick();
							} else chat(step.until().getFirst() + "!");
						}
					}
					if (part == Part.STORM && step.kind() == Kind.DO && !step.until().isEmpty()) now = 1000;
				}
				if (part.compareTo(Part.S1) >= 0 && part.compareTo(Part.S4) < 0) chat("Nobody activated a lever! (" + (part == Part.S2 ? "8/8" : "7/7") + ")");
				players.clear();
				if (part == Part.CLEAR) now = 1000;
				// Whoever blows it up, every gate is gone by now.
				if (part.compareTo(Part.S1) >= 0 && part.compareTo(Part.S4) < 0 && guide.ways().get(role).stream().noneMatch(each -> each.part() == part && each.isGate())) chat("The gate has been destroyed!");
			}
		}
	}

	@Test
	void theLeapStaysWhenTheSectionIsOver() {
		party("Archer");
		chat(TERMINALS);
		chat("You have teleported to Healer!");
		chat("Nobody activated a lever! (7/7)");
		assertEquals(Part.S2, guide.part());
		assertEquals("Leap to the Mage", text());
		at("Me", "S1.3");
		tick();
		assertEquals("Leap to the Mage", text());
		// Walked there instead.
		at("Me", "S2.2");
		tick();
		assertEquals("Hold forward, terminal 4", text());
		chat("Nobody activated a lever! (8/8)");
		chat("You have teleported to Tank!");
		assertEquals("Terminal 4", text());
		// The last lever ends the section before the gate breaks.
		chat("Nobody activated a lever! (7/7)");
		assertEquals("Blow up the gate", text());
		chat("The gate has been destroyed!");
		assertEquals("Leap to the Mage", text());
		chat("You have teleported to Mage!");
		assertEquals("Terminal 2", text());
		chat("The Core entrance is opening!");
		assertEquals("Leap to the Mage", text());
		chat("You have teleported to Mage!");
		assertEquals("Run out and shoot Goldor", text());
		chat("[BOSS] Goldor: ....");
		assertEquals("Dig into the far wall", text());
	}

	@Test
	void theTankWaitsForTheLastOnesButNotForever() {
		party("Tank");
		chat(TERMINALS);
		chat("Nobody activated a lever! (7/7)");
		guide.tick(new Vec3(50, 120, 130), players::get, now);
		at("Me", "S2.L");
		chat("Me activated a lever! (2/8)");
		chat("The gate has been destroyed!");
		chat("The gate has been destroyed!");
		at("Me", "ee3");
		tick();
		assertEquals("Wait here, they leap to you", text());
		at("Archer", "ee3");
		at("Berserk", "S2.3");
		tick();
		assertTrue(guide.lines(Vec3.ZERO, 0, now).stream().anyMatch(line -> line.toString().contains("1 of 3")));
		chat("Nobody activated a lever! (8/8)");
		tick();
		assertEquals("Wait here, they leap to you", text());
		now += 9000;
		tick();
		assertEquals("Hold back and jump, terminal 1", text());
	}

	@Test
	void doingAJobEndsWhatIsBeforeIt() {
		party("Berserk");
		chat(TERMINALS);
		assertEquals("Shoot where Goldor comes", text());
		at("Me", "S4.D");
		chat("Me completed a device! (1/7)");
		assertEquals("Shoot Goldor, new mask on, leap to the Mage", text());
	}

	@Test
	void startsInTheRoomsOfFloorSevenOnly() {
		guide.onSidebar(List.of("The Catacombs (F7)"), new Vec3(-50, 70, -50), now);
		assertNull(guide.part());
		party("Mage");
		guide.onSidebar(List.of("The Catacombs (F6)"), new Vec3(-50, 70, -50), now);
		guide.onSidebar(List.of("The Catacombs (F7)"), new Vec3(73, 221, 14), now);
		assertNull(guide.part());
		guide.onSidebar(List.of("The Catacombs (F7)"), new Vec3(-50, 70, -50), now);
		assertEquals(Part.CLEAR, guide.part());
	}

	@Test
	void theLeapsAfterMaxorAndStormComeInTheNextPart() {
		party("Archer");
		chat(MAXOR);
		chat(STORM);
		guide.tick(new Vec3(73, 224, 40), players::get, now);
		assertEquals("Leap to the Berserk", text());
		chat("You have teleported to Berserk!");
		assertEquals("Run to the yellow pad", text());
		chat(TERMINALS);
		guide.tick(new Vec3(46, 170, 65), players::get, now);
		assertEquals("Leap to the Healer", text());
		// Fell down without a leap.
		guide.tick(new Vec3(100, 120, 90), players::get, now);
		assertEquals("Terminal 4", text());
	}

	@Test
	void aLeapToSomebodyUnknownOnlyCountsIfItIsNext() {
		guide.setRole(Role.ARCHER);
		chat(TERMINALS);
		chat("You have teleported to Stranger!");
		assertEquals("Terminal 4", text());
		chat("You have teleported to Stranger!");
		assertEquals("Terminal 4", text());
	}

	@Test
	void theArcherBlowsUpTheGate() {
		party("Archer");
		chat(TERMINALS);
		chat("Nobody activated a lever! (7/7)");
		chat("Nobody activated a lever! (8/8)");
		for (String job : List.of("S3.4", "S3.R", "S3.L")) {
			at("Me", job);
			chat("Me activated a " + (job.equals("S3.4") ? "terminal" : "lever") + "! (3/7)");
		}
		assertEquals("Blow up the gate", text());
		assertNotNull(guide.goal());
		chat("You have teleported to Mage!");
		assertNull(guide.step());
	}

	@Test
	void anOldCountDoesNotSkipASection() {
		party("Mage");
		chat(TERMINALS);
		chat("Nobody activated a lever! (7/7)");
		chat("Me completed a device! (7/7)");
		assertEquals(Part.S2, guide.part());
		chat("Nobody activated a lever! (8/8)");
		chat("Me completed a device! (8/8)");
		assertEquals(Part.S3, guide.part());
	}

	@Test
	void maxorSpeaksWithAndWithoutExclamationMarks() {
		guide.onChat("[BOSS] Maxor: WELL WELL WELL LOOK WHO'S HERE", "Me", players::get, 1000);
		assertEquals(Part.MAXOR, guide.part());
		guide.onChat("[BOSS] Maxor: WELL! WELL! WELL! LOOK WHO'S HERE", "Me", players::get, 1000);
		assertEquals(Part.MAXOR, guide.part());
	}

	@Test
	void leavesOutWhatSomebodyElseDid() {
		guide.setRole(Role.HEALER);
		chat(TERMINALS);
		at("Berserk", "S4.D");
		chat("Berserk completed a device! (1/7)");
		assertEquals("Simon Says", text());
		chat("Nobody activated a lever! (7/7)");
		chat("Nobody activated a lever! (8/8)");
		assertEquals(Part.S3, guide.part());
		at("Berserk", "S3.D");
		at("Me", "S3.2");
		chat("Berserk completed a device! (3/7)");
		chat("Me activated a terminal! (4/7)");
		assertEquals("Leap to the Mage", text());
	}

	@Test
	void countsTheEightJobsOfTheSecondSection() {
		guide.setRole(Role.TANK);
		chat(TERMINALS);
		chat("Nobody activated a lever! (7/7)");
		chat("Nobody activated a lever! (7/8)");
		assertEquals(Part.S2, guide.part());
		chat("Nobody activated a lever! (8/8)");
		chat("Nobody activated a lever! (7/7)");
		assertEquals(Part.S4, guide.part());
		chat("Nobody activated a lever! (7/7)");
		assertEquals(Part.S4, guide.part());
		chat("The Core entrance is opening!");
		assertEquals(Part.GOLDOR, guide.part());
	}

	@Test
	void carriesTheCrystalsAndArrives() {
		party("Berserk");
		guide.onChat(MAXOR, "Me", players::get, 1000);
		assertEquals(Part.MAXOR, guide.part());
		chat("Archer picked up an Energy Crystal!");
		assertEquals("Get the right crystal", text());
		chat("Me picked up an Energy Crystal!");
		assertEquals("Leap to the Healer", text());
		chat("You have teleported to Healer!");
		assertEquals("Place it", text());
		chat("1/2 Energy Crystals are now active!");
		assertEquals("Right crystal again", text());
		chat("[BOSS] Storm: Pathetic Maxor, just like expected.");
		guide.tick(new Vec3(0, 170, 0), players::get, now);
		assertEquals("Between purple and red", text());
		guide.tick(Vec3.atCenterOf(guide.spots().get("between")), players::get, now);
		assertEquals("Wait here, they leap to you", text());
		guide.skip();
		assertEquals("Over the yellow pad, dig in, to the Lights", text());
		guide.tick(Vec3.atCenterOf(guide.spots().get("S2.D")), players::get, now);
		assertEquals("Prepare the Lights, then through the core to device 4", text());
		assertTrue(guide.lines(Vec3.ZERO, 0, 30_500).stream().anyMatch(line -> line.toString().contains("29.5 s")));
	}

	@Test
	void ignoresWhatPlayersWriteAndForgetsOnLeaving() {
		guide.setRole(Role.MAGE);
		chat("Party > Somebody: " + MAXOR);
		assertNull(guide.part());
		chat(MAXOR);
		assertEquals("Lure Maxor into the laser", text());
		guide.skip();
		assertEquals("Hit him, then lure him in again", text());
		guide.leave();
		assertNull(guide.part());
		assertTrue(guide.lines(Vec3.ZERO, 0, 0).isEmpty());
	}
}
