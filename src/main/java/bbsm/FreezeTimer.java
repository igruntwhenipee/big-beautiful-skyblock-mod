package bbsm;

import java.util.List;
import java.util.Locale;

/** Counts down to the Fire Freeze Staff on floor 3 and Master Mode 3. It freezes 5 seconds after the click, so it has to be used before the Professor can be hit. */
final class FreezeTimer {
	private static final String LINE = "[BOSS] The Professor: Oh? You found my Guardians' one weakness?";
	/** Since 2026-10-06 the bosses talk faster if everybody in the party has finished the floor before. */
	static final long FAST = 3000, SLOW = 5300;
	/** After this it is too late. */
	private static final long SHOWN = 2000;
	private static final int ICE = 0xFF7FE3FF, NOW = 0xFF6BE675;

	/** When he said it, or 0. */
	private long said;

	void onChat(String message, long now) {
		if (AbilityTracker.clean(message).equals(LINE)) said = now;
	}

	void leave() {
		said = 0;
	}

	/** Empty if it is not time for the staff. */
	List<InfoPanel.Line> lines(long now, boolean slow) {
		long left = said + (slow ? SLOW : FAST) - now;
		if (said == 0 || left <= -SHOWN) return List.of();
		return List.of(new InfoPanel.Line("The Professor", Look.TEXT), left > 0
				? new InfoPanel.Line("Fire Freeze Staff", String.format(Locale.ROOT, "%.1f s", left / 1000.0), ICE)
				: new InfoPanel.Line("Fire Freeze Staff", "USE IT NOW", NOW));
	}
}
