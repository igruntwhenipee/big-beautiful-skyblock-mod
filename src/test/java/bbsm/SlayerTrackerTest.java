package bbsm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bbsm.SlayerTracker.Boss;
import bbsm.SlayerTracker.Level;
import bbsm.SlayerTracker.Quest;
import java.util.List;
import org.junit.jupiter.api.Test;

class SlayerTrackerTest {
	private final SlayerTracker slayer = new SlayerTracker();
	private long now = 1_000_000;

	private void sidebar(String boss, String progress) {
		slayer.tick(List.of("www.hypixel.net", " \u00a7c" + progress, "\u00a74" + boss, "Slayer Quest"), List.of(), "Apple", now);
	}

	/** One whole quest: the time for the mobs, then for the boss. */
	private void quest(String boss, int seconds) {
		slayer.onChat("  \u00a75\u00a7lSLAYER QUEST STARTED!");
		for (int i = 0; i < seconds; i++) {
			now += 1000;
			sidebar(boss, "(" + i + "/5,000) Combat XP");
		}
		sidebar(boss, "Slay the boss!");
		slayer.onChat("  \u00a7a\u00a7lSLAYER QUEST COMPLETE!");
	}

	private boolean shows(String text, String value) {
		return slayer.lines().stream().anyMatch(line -> line.text().equals(text) && line.value().equals(value));
	}

	@Test
	void readsTheQuestInAnyOrder() {
		sidebar("Voidgloom Seraph IV", "(1.2k/22k) Combat XP");
		assertEquals(new Quest(Boss.ENDERMAN, 4), slayer.quest());
		assertTrue(shows("Combat XP", "1.2k / 22k"));
		assertTrue(shows("Beat one boss to see your level", ""));
		sidebar("Voidgloom Seraph IV", "38/40 Kills");
		assertTrue(shows("Kills", "38 / 40"));
		sidebar("Voidgloom Seraph IV", "Slay the boss!");
		assertTrue(shows("Slay the boss!", ""));
		// Only in the tab list.
		slayer.tick(List.of("Hub"), List.of("Slayer:", " Sven Packmaster II", " (0/2k) Combat XP"), "Apple", now);
		assertEquals(new Quest(Boss.WOLF, 2), slayer.quest());
		slayer.tick(List.of("Hub"), List.of("Skeleton Whatever II"), "Apple", now);
		assertNull(slayer.quest());
		assertTrue(slayer.lines().isEmpty());
	}

	@Test
	void countsToTheNextLevel() {
		quest("Revenant Horror IV", 90);
		slayer.onChat("   \u00a7eZombie Slayer LVL 6 \u00a75- \u00a77Next LVL in \u00a7d45,300 XP\u00a77!");
		assertEquals(new Level(6, 45_300), slayer.level(Boss.ZOMBIE));
		assertEquals(91, slayer.bossesLeft());
		assertEquals(91 * 50_000, slayer.coinsLeft());
		assertTrue(shows("XP to Zombie Slayer 7", "45,300"));
		// Another slayer's level says nothing about this one.
		slayer.onChat("   Spider Slayer LVL 2 - Next LVL in 100 XP!");
		assertEquals(91, slayer.bossesLeft());
	}

	@Test
	void usesWhatTheGameGivesAndTakes() {
		quest("Revenant Horror IV", 10);
		slayer.onChat("   Zombie Slayer LVL 6 - Next LVL in 45,000 XP!");
		quest("Revenant Horror IV", 10);
		// A mayor gives 25% more.
		slayer.onChat("   Zombie Slayer LVL 6 - Next LVL in 44,375 XP!");
		assertEquals(71, slayer.bossesLeft());
		slayer.onChat("Took 25k coins from your bank for auto-slayer...");
		assertEquals(71 * 25_000, slayer.coinsLeft());
		// Far more than one boss gives, so a message was missed.
		slayer.onChat("   Zombie Slayer LVL 6 - Next LVL in 40,000 XP!");
		assertEquals(64, slayer.bossesLeft());
		// Only a part came from the bank.
		slayer.onChat("Took 3k coins from your bank for auto-slayer...");
		assertEquals(64 * 25_000, slayer.coinsLeft());
	}

	@Test
	void levelsUpAndEnds() {
		quest("Inferno Demonlord III", 10);
		slayer.onChat("   Blaze Slayer LVL 7 - Next LVL in 100 XP!");
		slayer.onChat("   LVL UP! \u279c Blaze Slayer LVL 8");
		assertEquals(new Level(8, -1), slayer.level(Boss.BLAZE));
		assertEquals(0, slayer.bossesLeft());
		assertTrue(shows("Blaze Slayer 8", ""));
		slayer.onChat("   Blaze Slayer LVL 9 - LVL MAXED OUT!");
		assertTrue(shows("Blaze Slayer 9", "highest"));
		assertEquals(0, slayer.coinsLeft());
	}

	@Test
	void measuresBossesPerHour() {
		// This one was already going, so nobody knows how long it took.
		sidebar("Revenant Horror IV", "(4k/5,000) Combat XP");
		slayer.onChat("  SLAYER QUEST COMPLETE!");
		assertTrue(shows("Bosses per hour", "counting..."));
		quest("Revenant Horror IV", 120);
		quest("Revenant Horror IV", 120);
		assertEquals(3, slayer.slain());
		assertEquals(30, slayer.perHour(), 0.5);
		// A break doesn't count.
		slayer.onChat("  SLAYER QUEST STARTED!");
		for (int i = 0; i < 1000; i++) {
			now += 1000;
			sidebar("Revenant Horror IV", "(1/5,000) Combat XP");
		}
		quest("Revenant Horror IV", 60);
		assertEquals(30, slayer.perHour(), 3);
		slayer.reset();
		assertTrue(Double.isNaN(slayer.perHour()));
	}

	@Test
	void countsEveryBossOnce() {
		quest("Tarantula Broodfather III", 5);
		// Talking to Maddox later, or another message about the same boss.
		slayer.onChat("  NICE! SLAYER BOSS SLAIN!");
		sidebar("Tarantula Broodfather III", "Boss slain!");
		slayer.onChat("  SLAYER QUEST COMPLETE!");
		assertEquals(1, slayer.slain());
		slayer.onChat("  SLAYER QUEST STARTED!");
		slayer.onChat("  SLAYER QUEST FAILED!");
		slayer.onChat("  SLAYER QUEST COMPLETE!");
		assertEquals(1, slayer.slain());
	}

	@Test
	void vampiresHaveNoCoinsAndProfilesTheirOwnLevels() {
		quest("Riftstalker Bloodfiend V", 5);
		slayer.onChat("   Vampire Slayer LVL 4 - Next LVL in 1,000 XP!");
		assertEquals(0, slayer.bossesLeft());
		quest("Riftstalker Bloodfiend V", 5);
		slayer.onChat("   Vampire Slayer LVL 4 - Next LVL in 850 XP!");
		assertEquals(6, slayer.bossesLeft());
		assertEquals(0, slayer.coinsLeft());
		slayer.tick(List.of("Riftstalker Bloodfiend V"), List.of(), "Banana", now);
		assertNull(slayer.level(Boss.VAMPIRE));
	}
}