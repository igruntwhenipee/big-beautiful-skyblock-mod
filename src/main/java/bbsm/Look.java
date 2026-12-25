package bbsm;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;

/** The mod's own look: its font, its colors and its rounded shapes. Everything it draws goes through here. */
final class Look {
	static final String ID = "big-beautiful-skyblock-mod", NAME = "Big Beautiful SkyBlock Mod";

	/** Two colors that give the whole mod its character. */
	record Theme(String name, int first, int second) {}

	static final List<Theme> THEMES = List.of(
			new Theme("Gold & Ice", 0xFFFFC94D, 0xFF6FE0FF),
			new Theme("Ruby", 0xFFFF5C6C, 0xFFFFB36B),
			new Theme("Jade", 0xFF4FE08A, 0xFFD3F06B),
			new Theme("Amethyst", 0xFFB98CFF, 0xFFFF8FD0),
			new Theme("Sapphire", 0xFF5B9DFF, 0xFF7FF0E0),
			new Theme("Snow", 0xFFFFFFFF, 0xFFA9B8DC));

	/** Midnight blue, from the deepest to the lightest. */
	static final int RAIL = 0xFF0A0E1A, INK = 0xFF0F1526, CARD = 0xFF19213A, CARD_HOVER = 0xFF212B4A, CONTROL = 0xFF2C3860,
			CONTROL_HOVER = 0xFF3A487A;
	static final int TEXT = 0xFFF6F2E9, SOFT = 0xFFAEB9D6;
	/** Corner sizes there are pictures for. */
	static final int SMALL = 2, MEDIUM = 4, LARGE = 6;
	static final int LINE = 10;
	private static final int LARGEST_FONT = 8;

	private static Settings settings = new Settings(null);
	/** How much bigger than usual things are being drawn. */
	private static float zoom = 1;

	private Look() {}

	static void use(Settings settings) {
		Look.settings = settings;
	}

	static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(ID, path);
	}

	static int first() {
		return settings.firstColor;
	}

	static int second() {
		return settings.secondColor;
	}

	/** Behind panels and labels, as see-through as the player likes. */
	static int panelBackground() {
		return ARGB.color(settings.panelOpacity * 255 / 100, INK);
	}

	// ---- Shapes ----

	private static int guiScale() {
		return Minecraft.getInstance().getWindow().getGuiScale();
	}

	/** Draws something at another size. What is drawn has its corner at 0, 0. */
	static void scaled(GuiGraphicsExtractor graphics, double x, double y, float scale, Runnable draw) {
		float before = zoom;
		// On whole screen pixels, or the letters get blurry.
		int pixels = guiScale();
		graphics.pose().pushMatrix();
		graphics.pose().translate((float) Math.round(x * pixels) / pixels, (float) Math.round(y * pixels) / pixels);
		graphics.pose().scale(scale, scale);
		zoom = before * scale;
		try {
			draw.run();
		} finally {
			zoom = before;
			graphics.pose().popMatrix();
		}
	}

	static void box(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int corner, int color) {
		if (width <= 0 || height <= 0) return;
		if (!settings.roundCorners) {
			graphics.fill(x, y, x + width, y + height, color);
			return;
		}
		int pixels = Math.clamp(Math.round(guiScale() * zoom), 2, 4);
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, id("round/r" + corner + "_" + pixels), x, y, width, height, color);
	}

	/** A thin bar that goes from one theme color to the other. */
	static void themeBar(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
		int parts = 32;
		for (int i = 0; i < parts; i++) {
			graphics.fill(x + width * i / parts, y, x + width * (i + 1) / parts, y + height, mix((float) i / (parts - 1)));
		}
	}

	private static int mix(float part) {
		return ARGB.srgbLerp(part, first(), second());
	}

	static void logo(GuiGraphicsExtractor graphics, int x, int y, int size) {
		int pixels = Math.clamp(guiScale(), 2, 4);
		graphics.blit(RenderPipelines.GUI_TEXTURED, id("textures/gui/logo_" + pixels + ".png"), x, y, 0, 0, size, size, size, size);
	}

	// ---- Text ----

	static Font font() {
		return Minecraft.getInstance().font;
	}

	/** Every size on screen has its own letters, so they are always sharp. */
	private static Style style(boolean bold) {
		if (!settings.smoothFont) return Style.EMPTY;
		int size = Math.clamp(Math.round(guiScale() * zoom), 1, LARGEST_FONT);
		return Style.EMPTY.withFont(new FontDescription.Resource(id((bold ? "bold_" : "regular_") + size)));
	}

	static Component styled(String text, boolean bold) {
		return Component.literal(text).withStyle(style(bold));
	}

	static int width(String text, boolean bold) {
		return font().width(styled(text, bold));
	}

	/** The part of a text that fits, with dots if something is missing. */
	static String cut(String text, boolean bold, int width) {
		if (width(text, bold) <= width) return text;
		int length = text.length();
		while (length > 0 && width(text.substring(0, length) + "...", bold) > width) length--;
		return text.substring(0, length).strip() + "...";
	}

	static void text(GuiGraphicsExtractor graphics, String text, int x, int y, int color, boolean bold) {
		graphics.text(font(), styled(text, bold), x, y, color, !settings.smoothFont);
	}

	static void centered(GuiGraphicsExtractor graphics, String text, int x, int y, int color, boolean bold) {
		text(graphics, text, x - width(text, bold) / 2, y, color, bold);
	}

	/** Without a background, text needs a shadow. */
	static void shadowed(GuiGraphicsExtractor graphics, String text, int x, int y, int color, boolean bold) {
		graphics.text(font(), styled(text, bold), x - width(text, bold) / 2, y, color, true);
	}

	/** Text that goes from one theme color to the other. */
	static void themeText(GuiGraphicsExtractor graphics, String text, int x, int y) {
		graphics.text(font(), themed(text, style(true)), x, y, 0xFFFFFFFF, !settings.smoothFont);
	}

	private static MutableComponent themed(String text, Style style) {
		MutableComponent result = Component.empty();
		for (int i = 0; i < text.length(); i++) {
			int color = mix(text.length() == 1 ? 0 : (float) i / (text.length() - 1));
			result.append(Component.literal(text.substring(i, i + 1)).withStyle(style.withColor(color & 0xFFFFFF)));
		}
		return result;
	}

	/** A message for the chat. That keeps the game's font, like everything else there. */
	static Component message(String text) {
		return themed("BBSM", Style.EMPTY.withBold(true)).append(Component.literal(" > ").withColor(SOFT))
				.append(Component.literal(text).withColor(0xFFFFFF));
	}

	// ---- Labels in the world ----

	private static final int TAG_HEIGHT = 15, TAG_PADDING = 6;

	/** A rounded label with a dot in the target's color. Its bottom center is at x, y. */
	static void tag(GuiGraphicsExtractor graphics, double x, double y, float scale, String name, String distance, int color) {
		scaled(graphics, x, y, scale, () -> {
			int nameWidth = width(name, true), distanceWidth = distance.isEmpty() ? 0 : 5 + width(distance, true);
			int width = TAG_PADDING * 2 + 8 + nameWidth + distanceWidth, left = -width / 2;
			box(graphics, left, -TAG_HEIGHT, width, TAG_HEIGHT, LARGE, panelBackground());
			box(graphics, left + TAG_PADDING, -TAG_HEIGHT + 5, 5, 5, SMALL, color);
			int textX = left + TAG_PADDING + 8, textY = -TAG_HEIGHT + 4;
			text(graphics, name, textX, textY, TEXT, true);
			if (!distance.isEmpty()) text(graphics, distance, textX + nameWidth + 5, textY, SOFT, true);
		});
	}
}
