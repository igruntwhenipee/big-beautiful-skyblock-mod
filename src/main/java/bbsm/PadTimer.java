package bbsm;

import java.util.List;
import java.util.Locale;

/**
 * Counts down to the purple and the yellow pad in the Storm fight of floor 7 and Master Mode 7.
 *
 * <p>Both follow his own lines, not the time since the fight began: his lightning comes 6 seconds later if too few skeletons
 * died, and a slow server moves everything. The gaps come from recorded runs. Hypixel looks at the pads once a second.
 */
final class PadTimer {
	private static final int PURPLE = 0xFFC77DFF, YELLOW = 0xFFFFE75C, GRAY = 0xFFA0A6B0, NOW = 0xFF6BE675;
	/** From the lightning line to the purple pad. It counts 0.4 s later, so there is time to step on. */
	private static final long AFTER_LIGHTNING = 2100;
	/** From "Storm is enraged" to the yellow pad. */
	private static final long AFTER_ENRAGED = 1750;
	/** When the purple pad is due in a fast fight, only for a guess until the lightning. */
	private static final long USUAL = 29_500;

	/** When he said it, or 0. */
	private long began, lightning, enraged;
	private int crushes;

	void onChat(String message, long now) {
		String text = AbilityTracker.clean(message).replace("!", "").trim();
		if (text.equals("[BOSS] Storm: Pathetic Maxor, just like expected.")) {
			leave();
			began = now;
		}
		if (began == 0) return;
		switch (text) {
			// He does it again later in a long fight.
			case "[BOSS] Storm: ENERGY HEED MY CALL", "[BOSS] Storm: THUNDER LET ME BE YOUR CATALYST" -> {
				if (lightning == 0) lightning = now;
			}
			case "Storm is enraged" -> {
				if (enraged == 0) enraged = now;
			}
			// The line of the first crush can come after "enraged", so count them.
			case "[BOSS] Storm: Oof", "[BOSS] Storm: Ouch, that hurt" -> {
				if (++crushes == 2) leave();
			}
			case "[BOSS] Storm: I should have known that I stood no chance." -> leave();
			default -> {}
		}
	}

	/** On changing the world, and when the pads are done. */
	void leave() {
		began = lightning = enraged = 0;
		crushes = 0;
	}

	/** Empty outside of the Storm fight. */
	List<InfoPanel.Line> lines(long now) {
		if (began == 0) return List.of();
		boolean crushed = crushes > 0 || enraged > 0;
		return List.of(new InfoPanel.Line("Storm pads", Look.TEXT),
				crushed ? new InfoPanel.Line("Purple pad", "Done", GRAY)
						: lightning > 0 ? line("Purple pad", lightning + AFTER_LIGHTNING - now, PURPLE)
						: new InfoPanel.Line("Purple pad", guess(began + USUAL - now), PURPLE),
				enraged > 0 ? line("Yellow pad", enraged + AFTER_ENRAGED - now, YELLOW)
						: new InfoPanel.Line("Yellow pad", crushed ? "Get ready" : "After purple", crushed ? YELLOW : GRAY));
	}

	private static InfoPanel.Line line(String pad, long left, int color) {
		return left > 0 ? new InfoPanel.Line(pad, String.format(Locale.ROOT, "%.1f s", left / 1000.0), color) : new InfoPanel.Line(pad, "STAND ON IT", NOW);
	}

	/** The lightning is due 2 seconds before the pad. Without it the guess was wrong. */
	private static String guess(long left) {
		return left > 1500 ? "About " + (left + 999) / 1000 + " s" : "After lightning";
	}
}
