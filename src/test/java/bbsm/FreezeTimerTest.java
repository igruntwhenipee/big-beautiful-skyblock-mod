package bbsm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FreezeTimerTest {
	private static final String LINE = "[BOSS] The Professor: Oh? You found my Guardians' one weakness?";
	private final FreezeTimer timer = new FreezeTimer();

	private String shows(long now, boolean slow) {
		var lines = timer.lines(now, slow);
		return lines.isEmpty() ? "" : lines.get(1).value();
	}

	@Test
	void countsDownInAFastAndInASlowFight() {
		timer.onChat("Party > Me: " + LINE, 5000);
		assertTrue(timer.lines(5000, false).isEmpty());
		timer.onChat("\u00a7c[BOSS] The Professor\u00a7r\u00a7f: Oh? You found my Guardians' one weakness?", 10_000);
		assertEquals("2.0 s", shows(11_000, false));
		assertEquals("4.3 s", shows(11_000, true));
		assertEquals("USE IT NOW", shows(13_000, false));
		assertEquals("USE IT NOW", shows(15_300, true));
		assertEquals("", shows(15_000, false));
		assertEquals("", shows(17_300, true));
	}

	@Test
	void forgetsOnLeaving() {
		timer.onChat(LINE, 10_000);
		timer.leave();
		assertEquals("", shows(11_000, false));
	}
}
