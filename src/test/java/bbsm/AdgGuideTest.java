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

	private void chat(String line) {
		guide.onChat(line, "Me", players::get, 1000);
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

	@Test
	void theLeapsAfterMaxorAndStormComeInTheNextPart() {
		party("Archer");
		chat(MAXOR);
		chat(STORM);
		guide.tick(new Vec3(73, 224, 40));
		assertEquals("Leap to the Berserk", text());
		chat("You have teleported to Berserk!");
		assertEquals("Yellow pad, step on it at 35.5 s", text());
		chat(TERMINALS);
		guide.tick(new Vec3(46, 170, 65));
		assertEquals("Leap to the Healer", text());
		// Fell down without a leap.
		guide.tick(new Vec3(100, 120, 90));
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
		assertTrue(guide.onChat("[BOSS] Maxor: WELL WELL WELL LOOK WHO'S HERE", "Me", players::get, 1000));
		assertTrue(guide.onChat("[BOSS] Maxor: WELL! WELL! WELL! LOOK WHO'S HERE", "Me", players::get, 1000));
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
		assertTrue(guide.onChat(MAXOR, "Me", players::get, 1000));
		chat("Archer picked up an Energy Crystal!");
		assertEquals("Get the right crystal", text());
		chat("Me picked up an Energy Crystal!");
		assertEquals("Leap to the Healer", text());
		chat("You have teleported to Healer!");
		assertEquals("Place it", text());
		chat("1/2 Energy Crystals are now active!");
		assertEquals("Right crystal again", text());
		chat("[BOSS] Storm: Pathetic Maxor, just like expected.");
		guide.tick(new Vec3(0, 170, 0));
		assertEquals("Between purple and red, they leap to you", text());
		guide.tick(Vec3.atCenterOf(guide.spots().get("between")));
		assertEquals("All here? Dig in at yellow, prepare the Lights", text());
		guide.tick(Vec3.atCenterOf(guide.spots().get("S2.D")));
		assertEquals("Lights ready? Through the core to device 4", text());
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
		assertEquals("Kill Maxor, wait for the Berserk to drop", text());
		guide.leave();
		assertNull(guide.part());
		assertTrue(guide.lines(Vec3.ZERO, 0, 0).isEmpty());
	}
}
