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
			new Theme("Sky Islands", 0xFFB266FF, 0xFF7FB2FF),
			new Theme("Gold & Ice", 0xFFFFC94D, 0xFF6FE0FF),
			new Theme("Ruby", 0xFFFF5C6C, 0xFFFFB36B),
			new Theme("Jade", 0xFF4FE08A, 0xFFD3F06B),
			new Theme("Amethyst", 0xFFB98CFF, 0xFFFF8FD0),
			new Theme("Sapphire", 0xFF5B9DFF, 0xFF7FF0E0),
			new Theme("Snow", 0xFFFFFFFF, 0xFFA9B8DC));

	/** Night purple, from the deepest to the lightest. */
	static final int RAIL = 0xFF0B071B, INK = 0xFF110B26, CARD = 0xFF190F36, CARD_HOVER = 0xFF26184F, CONTROL = 0xFF3B2589,
			CONTROL_HOVER = 0xFF5B3BC4;
	/** The thin edge around windows and cards. */
	static final int EDGE = 0xFF4B31A0, CARD_EDGE = 0xFF33216F;
	static final int TEXT = 0xFFFBF7FF, SOFT = 0xFFCDC3EA;
	/** What {@link Settings#font} can be. Pixel letters for names, smooth ones for reading. */
	static final int PIXEL = 0, SMOOTH = 1, MINECRAFT = 2;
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

	/** Only the edge of a box. */
	static void edge(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int corner, int color) {
		if (width <= 0 || height <= 0) return;
		if (!settings.roundCorners) {
			graphics.outline(x, y, width, height, color);
			return;
		}
		int pixels = Math.clamp(Math.round(guiScale() * zoom), 2, 4);
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, id("round/e" + corner + "_" + pixels), x, y, width, height, color);
	}

	static void frame(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int corner, int fill, int edge) {
		box(graphics, x, y, width, height, corner, fill);
		edge(graphics, x, y, width, height, corner, edge);
	}

	/** Something in a list. @param hover from 0 to 1 */
	static void card(GuiGraphicsExtractor graphics, int x, int y, int width, int height, double hover) {
		frame(graphics, x, y, width, height, MEDIUM, ARGB.srgbLerp((float) hover, CARD, CARD_HOVER), ARGB.srgbLerp((float) hover, CARD_EDGE, first()));
	}

	/** The main color, but darker and stronger. */
	static int deep() {
		int color = first();
		return ARGB.color(deep(ARGB.red(color)), deep(ARGB.green(color)), deep(ARGB.blue(color)));
	}

	private static int deep(int part) {
		return part * part * 85 / 25_500;
	}

	/** White, or dark on a light color. */
	private static int letters(int background) {
		return ARGB.red(background) * 3 + ARGB.green(background) * 6 + ARGB.blue(background) > 1350 ? RAIL : TEXT;
	}

	/** A button that stands out, with light from above. @param hover from 0 to 1 */
	static void button(GuiGraphicsExtractor graphics, String label, int x, int y, int width, int height, double hover) {
		int fill = ARGB.srgbLerp((float) hover * 0.35f, deep(), first());
		frame(graphics, x, y, width, height, MEDIUM, fill, first());
		graphics.fill(x + 3, y + 1, x + width - 3, y + 2, ARGB.srgbLerp(0.4f, first(), 0xFFFFFFFF));
		graphics.fill(x + 3, y + height - 2, x + width - 3, y + height - 1, ARGB.srgbLerp(0.4f, fill, RAIL));
		centered(graphics, label, x + width / 2, y + (height - 8) / 2, letters(fill), true);
	}

	/** A short number in a small frame. */
	static void number(GuiGraphicsExtractor graphics, String number, int x, int y) {
		frame(graphics, x, y, 16, 16, MEDIUM, deep(), first());
		centered(graphics, number, x + 8, y + 4, letters(deep()), true);
	}

	/** An icon in a frame of its own. */
	static void tile(GuiGraphicsExtractor graphics, String icon, int x, int y, int size, boolean hovered) {
		frame(graphics, x, y, size, size, LARGE, hovered ? CARD_HOVER : RAIL, hovered ? first() : CONTROL_HOVER);
		icon(graphics, icon, x + size / 8, y + size / 8, size - size / 4);
	}

	/** A size at which pixel letters stay sharp. */
	static float sharp(float scale) {
		return Math.max(1, (float) Math.round(scale * guiScale()) / guiScale());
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

	/** One of the mod's icons. Made by tools/pixel-art.ps1. */
	static void icon(GuiGraphicsExtractor graphics, String name, int x, int y, int size) {
		int pixels = size * guiScale() * zoom <= 40 ? 32 : 64;
		graphics.blit(RenderPipelines.GUI_TEXTURED, iconFile(name, pixels), x, y, 0, 0, size, size, size, size);
	}

	static Identifier iconFile(String name, int pixels) {
		return id("textures/gui/icon/" + name + "_" + pixels + ".png");
	}

	// ---- Text ----

	static Font font() {
		return Minecraft.getInstance().font;
	}

	/** Every size on screen has its own letters, so they are always sharp. */
	private static Style style(boolean bold) {
		return settings.font == PIXEL && bold ? Style.EMPTY : readingStyle(bold);
	}

	private static Style readingStyle(boolean bold) {
		if (settings.font == MINECRAFT) return Style.EMPTY;
		int size = Math.clamp(Math.round(guiScale() * zoom), 1, LARGEST_FONT);
		return Style.EMPTY.withFont(new FontDescription.Resource(id((bold ? "bold_" : "regular_") + size)));
	}

	static MutableComponent styled(String text, boolean bold) {
		return Component.literal(text).withStyle(style(bold));
	}

	/** For long text: bold words in it have the same kind of letters as the others. */
	static MutableComponent reading(String text, boolean bold) {
		return Component.literal(text).withStyle(readingStyle(bold));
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
		graphics.text(font(), styled(text, bold), x, y, color, settings.font == MINECRAFT);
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
		graphics.text(font(), themed(text, style(true)), x, y, 0xFFFFFFFF, settings.font != SMOOTH);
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
			frame(graphics, left, -TAG_HEIGHT, width, TAG_HEIGHT, MEDIUM, panelBackground(), ARGB.color(200, EDGE));
			box(graphics, left + TAG_PADDING, -TAG_HEIGHT + 5, 5, 5, SMALL, color);
			int textX = left + TAG_PADDING + 8, textY = -TAG_HEIGHT + 4;
			text(graphics, name, textX, textY, TEXT, true);
			if (!distance.isEmpty()) text(graphics, distance, textX + nameWidth + 5, textY, SOFT, true);
		});
	}
}
