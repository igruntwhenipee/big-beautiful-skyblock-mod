package bbsm;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;

/** The pickaxe ability's cooldown, drawn with the game's own experience bar, so resource packs change it too. */
final class AbilityBar {
	private static final Identifier BACKGROUND = Identifier.withDefaultNamespace("hud/experience_bar_background");
	private static final Identifier PROGRESS = Identifier.withDefaultNamespace("hud/experience_bar_progress");
	static final int WIDTH = 182, HEIGHT = 5;
	/** The number reaches this far above the bar, as the experience level does. */
	static final int NUMBER = 6;
	private static final int NUMBER_COLOR = 0xFF80FF20, OUTLINE = 0xFF000000;
	/** Where it is until the player moves it. */
	private static final double NORMAL_Y = 0.62;

	private static final String READY = "Pickaxe Ability Ready";
	private static final long SHOWN = 3000, FADE = 500;
	private static final long VERDICT_SHOWN = 8000;

	private AbilityBar() {}

	static int x(Settings settings, int screenWidth) {
		int width = WIDTH * settings.barSize / 100;
		return settings.barX < 0 ? (screenWidth - width) / 2 : Math.clamp(settings.barX, 0, Math.max(0, screenWidth - width));
	}

	static int y(Settings settings, int screenHeight) {
		int height = HEIGHT * settings.barSize / 100;
		return settings.barY < 0 ? (int) (screenHeight * NORMAL_Y) : Math.clamp(settings.barY, 0, Math.max(0, screenHeight - height));
	}

	static void draw(GuiGraphicsExtractor graphics, Settings settings, double progress, long millisLeft) {
		if (settings.smoothBar) {
			drawSmooth(graphics, settings, progress, millisLeft);
			return;
		}
		Font font = Look.font();
		graphics.pose().pushMatrix();
		graphics.pose().translate(x(settings, graphics.guiWidth()), y(settings, graphics.guiHeight()));
		graphics.pose().scale(settings.barSize / 100f, settings.barSize / 100f);
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, BACKGROUND, 0, 0, WIDTH, HEIGHT);
		int filled = Math.min(WIDTH, (int) (progress * (WIDTH + 1)));
		if (filled > 0) graphics.blitSprite(RenderPipelines.GUI_TEXTURED, PROGRESS, WIDTH, HEIGHT, 0, 0, 0, 0, filled, HEIGHT);
		if (millisLeft > 0) {
			String seconds = "" + (millisLeft + 999) / 1000;
			int x = (WIDTH - font.width(seconds)) / 2, y = -NUMBER;
			graphics.text(font, seconds, x + 1, y, OUTLINE, false);
			graphics.text(font, seconds, x - 1, y, OUTLINE, false);
			graphics.text(font, seconds, x, y + 1, OUTLINE, false);
			graphics.text(font, seconds, x, y - 1, OUTLINE, false);
			graphics.text(font, seconds, x, y, NUMBER_COLOR, false);
		}
		graphics.pose().popMatrix();
	}

	/** The same bar in the mod's own style. */
	private static void drawSmooth(GuiGraphicsExtractor graphics, Settings settings, double progress, long millisLeft) {
		Look.scaled(graphics, x(settings, graphics.guiWidth()), y(settings, graphics.guiHeight()), settings.barSize / 100f, () -> {
			Look.box(graphics, -1, -1, WIDTH + 2, HEIGHT + 2, Look.SMALL, Look.panelBackground());
			// Narrower than its corners it would look odd.
			int filled = (int) (progress * WIDTH);
			if (filled >= HEIGHT) Look.box(graphics, 0, 0, filled, HEIGHT, Look.SMALL, settings.barColor);
			if (millisLeft > 0) Look.shadowed(graphics, "" + (millisLeft + 999) / 1000, WIDTH / 2, -NUMBER - 5, Look.TEXT, true);
		});
	}

	/** Whether to mine the mineshaft the player just entered. Above the place of the other text, as both can show at once. */
	static void drawVerdict(GuiGraphicsExtractor graphics, Settings settings, Mineshafts.Verdict verdict, long millisShown) {
		if (millisShown >= VERDICT_SHOWN) return;
		int alpha = (int) (255 * Math.min(1, (double) (VERDICT_SHOWN - millisShown) / FADE));
		String title = switch (verdict.answer()) {
			case MINE -> "MINE IT";
			case SKIP -> "SKIP IT";
			case CHECK -> "CHECK THE CORPSES";
		};
		int color = switch (verdict.answer()) {
			case MINE -> 0xFF62E57C;
			case SKIP -> 0xFFFF6B6B;
			case CHECK -> 0xFFFFD75C;
		};
		Look.scaled(graphics, graphics.guiWidth() / 2.0, graphics.guiHeight() * 0.16, settings.readySize / 100f,
				() -> Look.shadowed(graphics, title, 0, 0, ARGB.color(alpha, color), true));
		Look.scaled(graphics, graphics.guiWidth() / 2.0, graphics.guiHeight() * 0.16 + 13 * settings.readySize / 100.0, 1,
				() -> Look.shadowed(graphics, verdict.why(), 0, 0, ARGB.color(alpha, Look.TEXT), true));
	}

	/** The big text above the crosshair, for a moment after the ability became ready. */
	static void drawReady(GuiGraphicsExtractor graphics, Settings settings, long millisReady) {
		if (millisReady >= SHOWN) return;
		int alpha = (int) (255 * Math.min(1, (double) (SHOWN - millisReady) / FADE));
		Look.scaled(graphics, graphics.guiWidth() / 2.0, graphics.guiHeight() * 0.3, settings.readySize / 100f,
				() -> Look.shadowed(graphics, READY, 0, 0, ARGB.color(alpha, settings.readyColor), true));
	}
}