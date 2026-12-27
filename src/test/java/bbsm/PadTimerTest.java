package bbsm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PadTimerTest {
	private final PadTimer timer = new PadTimer();

	private void at(double second, String line) {
		timer.onChat(line, millis(second));
	}

	private static long millis(double second) {
		return 1_000_000 + Math.round(second * 1000);
	}

	private void shows(double second, String purple, String yellow) {
		var lines = timer.lines(millis(second));
		assertEquals(purple, lines.get(1).value());
		assertEquals(yellow, lines.get(2).value());
	}

	@Test
	void aFastFightGivesTheTimesOfTheGuide() {
		at(-5, "[BOSS] Storm: ENERGY HEED MY CALL!");
		at(-4, "Party > Me: [BOSS] Storm: Pathetic Maxor, just like expected.");
		assertTrue(timer.lines(millis(0)).isEmpty());
		at(0, "\u00a74[BOSS] Storm\u00a7r\u00a7c: Pathetic Maxor, just like expected.");
		shows(0, "About 30 s", "After purple");
		shows(20, "About 10 s", "After purple");
		at(27.4, "[BOSS] Storm: ENERGY HEED MY CALL!");
		shows(28, "1.5 s", "After purple");
		shows(29.5, "STAND ON IT", "After purple");
		at(33, "[BOSS] Storm: Oof");
		shows(33.1, "Done", "Get ready");
		at(33.75, "\u00a7c\u26a0 Storm is enraged! \u26a0");
		shows(34.5, "Done", "1.0 s");
		shows(35.5, "Done", "STAND ON IT");
		at(38, "[BOSS] Storm: Ouch, that hurt!");
		assertTrue(timer.lines(millis(38)).isEmpty());
	}

	@Test
	void waitsForALateLightningAndIgnoresTheSecondOne() {
		at(0, "[BOSS] Storm: Pathetic Maxor, just like expected.");
		shows(29, "After lightning", "After purple");
		at(33.4, "[BOSS] Storm: THUNDER LET ME BE YOUR CATALYST!");
		shows(33.5, "2.0 s", "After purple");
		at(80, "[BOSS] Storm: ENERGY HEED MY CALL!");
		shows(80, "STAND ON IT", "After purple");
	}

	@Test
	void theFirstCrushMayBeSaidAfterEnraged() {
		at(0, "[BOSS] Storm: Pathetic Maxor, just like expected.");
		at(33.4, "Storm is enraged!");
		at(34, "[BOSS] Storm: Oof");
		shows(34.15, "Done", "1.0 s");
		at(39, "[BOSS] Storm: I should have known that I stood no chance.");
		assertTrue(timer.lines(millis(39)).isEmpty());
	}
}
