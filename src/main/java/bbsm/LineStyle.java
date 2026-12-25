package bbsm;

import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;

/** How the guide line is drawn. */
final class LineStyle {
	static final int SOLID = 0, GLOW = 1, DASHES = 2, FLOW = 3;
	static final int BY_TARGET = 0, ONE_COLOR = 1, RAINBOW = 2;
	/** One dash with its gap, and the dash alone, in blocks. */
	static final double PERIOD = 1.1, DASH = 0.65;
	/** Blocks per second. */
	private static final double FLOW_SPEED = 2.5;
	/** The glow is this much wider than the line. */
	static final float GLOW_WIDTH = 2.8f;
	private static final int GLOW_ALPHA = 70;
	/** Blocks until the rainbow starts over, and how many times per second it passes. */
	private static final double RAINBOW_LENGTH = 24, RAINBOW_SPEED = 0.25;

	private LineStyle() {}

	static double seconds() {
		return System.nanoTime() / 1e9;
	}

	/** The color the player chose for a kind of target. */
	static int of(Settings settings, OreKind kind) {
		return switch (settings.lineColors) {
			case ONE_COLOR -> settings.lineColor;
			case RAINBOW -> rainbow(0, seconds());
			default -> switch (kind) {
				case TUNGSTEN -> settings.tungstenColor;
				case GLACITE -> settings.glaciteColor;
				case GEMSTONE -> settings.gemstoneColor;
				case CORPSE -> settings.corpseColor;
				case TREE -> settings.treeColor;
			};
		};
	}

	/** The line's color this many blocks along it. */
	static int along(Settings settings, int color, double blocks, double seconds) {
		return ARGB.color(settings.lineOpacity * 255 / 100, settings.lineColors == RAINBOW ? rainbow(blocks, seconds) : color);
	}

	static int glow(int color) {
		return ARGB.color(ARGB.alpha(color) * GLOW_ALPHA / 255, color);
	}

	private static int rainbow(double blocks, double seconds) {
		double hue = blocks / RAINBOW_LENGTH - seconds * RAINBOW_SPEED;
		return Mth.hsvToArgb((float) (hue - Math.floor(hue)), 0.6f, 1, 255);
	}

	static boolean dashed(Settings settings) {
		return settings.lineStyle == DASHES || settings.lineStyle == FLOW;
	}

	/**
	 * How far the dashes have moved, from 0 to one period. They are counted from the target, so they stay in place while
	 * the player walks along the line.
	 */
	static double shift(int style, double seconds) {
		double moved = style == FLOW ? seconds * FLOW_SPEED : 0;
		return moved - Math.floor(moved / PERIOD) * PERIOD;
	}
}
