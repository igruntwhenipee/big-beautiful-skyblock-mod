package bbsm;

import bbsm.Config.Action;
import bbsm.Config.Category;
import bbsm.Config.Choice;
import bbsm.Config.Color;
import bbsm.Config.Fold;
import bbsm.Config.Option;
import bbsm.Config.Preview;
import bbsm.Config.Slider;
import bbsm.Config.Toggle;
import com.mojang.blaze3d.platform.InputConstants;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;

/**
 * Settings, opened with /bbsm or from Mod Menu: categories on the left, a search box on top, one card per setting.
 * The settings themselves are in {@link Config}, the colors and shapes in {@link Look}.
 */
final class SettingsScreen extends Screen {
	private static final int MAX_WIDTH = 480, MAX_HEIGHT = 320, MARGIN = 10;
	private static final int TITLE_HEIGHT = 32, SIDE_WIDTH = 114, TAB_HEIGHT = 20, TAB_GAP = 2, TAB_INDENT = 7, SEARCH_WIDTH = 104, SEARCH_HEIGHT = 16;
	private static final int PADDING = 8, CARD_GAP = 4;
	private static final int CONTROL_WIDTH = 92, CONTROL_HEIGHT = 16, SWITCH_WIDTH = 26, SWITCH_HEIGHT = 14;
	private static final int RESET_WIDTH = 30, RESET_HEIGHT = 12;
	private static final int PREVIEW_HEIGHT = 52, LOGO = 20;
	private static final int SCROLL_STEP = 28;
	/** How quickly things move to where they belong. */
	private static final double EASE = 16;

	/** @param y from the top of the list, before scrolling */
	private record Card(Option option, List<FormattedCharSequence> help, int y, int height) {}

	/** Kept while the game runs, so the screen opens where it was closed. */
	private static int category;
	/** The fold-out that is open, or null. Only one at a time, or the tabs would not fit in a small window. */
	private static Fold openFold;

	private final GlaciteGuide guide;
	private final Settings settings;
	private final Screen parent;
	private final List<Category> categories;
	/** Where each tab was scrolled to. So the guide is still at the same place after a look at the trees. */
	private final double[] scrolled;
	private final GuideView guideView;
	private final List<Card> cards = new ArrayList<>();
	private final Map<String, Double> moving = new HashMap<>();
	private EditBox search;
	private ColorPicker picker;
	private int left, top, right, bottom;
	private int listHeight;
	/** Where the list is going, and where it is. */
	private double scroll, shownScroll;
	private Slider held;
	/** The open stop of {@link Config#TUTORIAL}, or -1. */
	private int tip = -1;
	private long frameNanos;
	private double frame;

	SettingsScreen(GlaciteGuide guide) {
		this(guide, null);
	}

	SettingsScreen(GlaciteGuide guide, Screen parent) {
		super(Component.literal(Look.NAME));
		this.guide = guide;
		this.parent = parent;
		settings = guide.settings();
		categories = Config.of(guide);
		scrolled = new double[categories.size()];
		Map<String, GuideFolder> others = new HashMap<>();
		Map<String, Path> own = new HashMap<>();
		Config.GUIDES.forEach((tab, builtIn) -> {
			others.put(tab, guide.guideFolder(tab, builtIn));
			own.put(tab, guide.ownGuide(tab));
		});
		guideView = new GuideView(guide.guideFolder(), guide.ownGuide(), others, own, guide.money(), guide.skyCrypt(), guide.gear(), settings, () -> {
			scroll = shownScroll = 0;
			layOut();
		});
	}

	@Override
	protected void init() {
		int panelWidth = Math.min(MAX_WIDTH, width - MARGIN * 2), panelHeight = Math.min(MAX_HEIGHT, height - MARGIN * 2);
		left = (width - panelWidth) / 2;
		top = (height - panelHeight) / 2;
		right = left + panelWidth;
		bottom = top + panelHeight;
		String before = search == null ? "" : search.getValue();
		// Only takes the typing. It is drawn below, in the mod's own style.
		search = new EditBox(font, searchLeft() + 6, searchTop() + 4, SEARCH_WIDTH - 12, 10, Component.literal("Search"));
		search.setBordered(false);
		search.setMaxLength(24);
		search.setValue(before);
		search.setResponder(text -> {
			// Typing leads back to the list of shards.
			if (inShards() && !text.isBlank() && guideView.isPageOpen()) guideView.open(null);
			scroll = shownScroll = 0;
			layOut();
		});
		addWidget(search);
		picker = null;
		layOut();
	}

	private boolean searching() {
		return !search.getValue().isBlank() && !inShards();
	}

	/** There the search looks for shards, not settings. */
	private boolean inShards() {
		return categories.get(category).name().equals(Config.SHARDS);
	}

	private boolean guideOpen() {
		return !searching() && categories.get(category).options().isEmpty();
	}

	private void layOut() {
		cards.clear();
		if (guideOpen()) {
			listHeight = guideView.layOut(categories.get(category).name(), listRight() - listLeft(), search.getValue());
			scrollTo(scroll);
			// If the page got shorter, don't show what is below its end.
			shownScroll = Math.min(shownScroll, furthest());
			return;
		}
		List<Option> options = new ArrayList<>();
		if (searching()) {
			for (Category each : categories) for (Option option : each.options()) if (option.matches(search.getValue())) options.add(option);
		} else options.addAll(categories.get(category).options());
		int y = 0;
		for (Option option : options) {
			List<FormattedCharSequence> help = option.help().isEmpty() ? List.of()
					: font.split(Look.styled(option.help(), false), resetLeft() - PADDING * 2 - listLeft());
			int cardHeight = option instanceof Preview ? PREVIEW_HEIGHT
					: Math.max(CONTROL_HEIGHT, 9 + (help.isEmpty() ? 0 : 2 + help.size() * Look.LINE)) + PADDING * 2 - 2;
			cards.add(new Card(option, help, y, cardHeight));
			y += cardHeight + CARD_GAP;
		}
		listHeight = Math.max(0, y - CARD_GAP);
		scrollTo(scroll);
	}

	/** How far the list can scroll. */
	private int furthest() {
		return Math.max(0, listHeight - (listBottom() - listTop()));
	}

	private void scrollTo(double to) {
		scroll = Math.clamp(to, 0, furthest());
	}

	private int searchLeft() {
		return right - SEARCH_WIDTH - PADDING;
	}

	private int searchTop() {
		return top + (TITLE_HEIGHT - SEARCH_HEIGHT) / 2;
	}

	private int listLeft() {
		return left + SIDE_WIDTH + PADDING;
	}

	private int listRight() {
		return right - PADDING - 4;
	}

	private int headingTop() {
		return top + TITLE_HEIGHT + PADDING + 1;
	}

	private int listTop() {
		return headingTop() + Look.LINE + 4;
	}

	private int listBottom() {
		return bottom - PADDING - (tip < 0 ? 0 : tipHeight() + CARD_GAP);
	}

	private List<FormattedCharSequence> tipLines() {
		return font.split(Look.styled(Config.TUTORIAL.get(tip).text(), false), listRight() - listLeft() - PADDING * 2);
	}

	private int tipHeight() {
		return PADDING * 2 + 11 + tipLines().size() * Look.LINE + 3 + CONTROL_HEIGHT;
	}

	private int tipButtonTop() {
		return bottom - PADDING * 2 - CONTROL_HEIGHT;
	}

	/** All three buttons and the page number fit next to each other, even in a small window. */
	private int tipButtonWidth() {
		int number = Look.width("00 of 00", false) + CARD_GAP;
		return Math.min(CONTROL_WIDTH, (listRight() - listLeft() - PADDING * 2 - number) / 3 - CARD_GAP);
	}

	private int tipNextLeft() {
		return listRight() - PADDING - tipButtonWidth();
	}

	private int tipCloseLeft() {
		return tipNextLeft() - tipButtonWidth() - CARD_GAP;
	}

	private int tipBackLeft() {
		return tipCloseLeft() - tipButtonWidth() - CARD_GAP;
	}

	/** Goes to a stop of the tutorial. Past the last one it is over. */
	void tutorial(int stop) {
		tip = stop < Config.TUTORIAL.size() ? stop : -1;
		if (tip < 0) {
			layOut();
			return;
		}
		for (int i = 0; i < categories.size(); i++) if (categories.get(i).name().equals(Config.TUTORIAL.get(tip).tab())) openTab(i);
	}

	private void openTab(int index) {
		if (!searching()) scrolled[category] = index == category ? 0 : scroll;
		category = index;
		if (fold(index) != null) openFold = fold(index);
		search.setValue("");
		scroll = shownScroll = scrolled[index];
		layOut();
	}

	private int controlLeft() {
		return listRight() - PADDING - CONTROL_WIDTH;
	}

	private int resetLeft() {
		return controlLeft() - RESET_WIDTH - 4;
	}

	private int cardTop(Card card) {
		return listTop() + card.y - (int) Math.round(shownScroll);
	}

	/** Where the top of the guide's page is, even if it is scrolled out of view. */
	private int guideTop() {
		return listTop() - (int) Math.round(shownScroll);
	}

	private int controlTop(Card card) {
		return cardTop(card) + (card.height - CONTROL_HEIGHT) / 2;
	}

	/** The fold-out a tab is in, or null. A fold-out itself is a negative number, see {@link #number}. */
	private Fold fold(int index) {
		if (index < 0) return Config.FOLDS.get(-1 - index);
		return Config.FOLDS.stream().filter(fold -> fold.tabs().contains(categories.get(index).name())).findFirst().orElse(null);
	}

	private static int number(Fold fold) {
		return -1 - Config.FOLDS.indexOf(fold);
	}

	/** What is on the left, from top to bottom: places in the categories, and fold-outs. */
	private List<Integer> tabs() {
		List<Integer> tabs = new ArrayList<>();
		for (int i = 0; i < categories.size(); i++) {
			Fold fold = fold(i);
			if (fold != null && !tabs.contains(number(fold))) tabs.add(number(fold));
			if (fold == null || fold == openFold) tabs.add(i);
		}
		return tabs;
	}

	/** A tab that is folded away is where its fold-out is. */
	private int tabTop(int index) {
		List<Integer> tabs = tabs();
		return top + TITLE_HEIGHT + PADDING + tabs.indexOf(tabs.contains(index) ? index : number(fold(index))) * (tabHeight() + TAB_GAP);
	}
	/** In a small window the tabs move closer together, so that all of them fit. */
	private int tabHeight() {
		return Math.min(TAB_HEIGHT, (bottom - top - TITLE_HEIGHT - PADDING * 3 / 2) / tabs().size() - TAB_GAP);
	}

	private static boolean inside(double x, double y, int left, int top, int width, int height) {
		return x >= left && x < left + width && y >= top && y < top + height;
	}

	// ---- Drawing ----

	/** Moves a value smoothly toward another one, a bit each frame. */
	private double ease(String name, double to) {
		double from = moving.getOrDefault(name, to), now = from + (to - from) * (1 - Math.exp(-EASE * frame));
		if (Math.abs(to - now) < 0.004) now = to;
		moving.put(name, now);
		return now;
	}

	private int blend(String name, boolean on, int off, int color) {
		return ARGB.srgbLerp((float) ease(name, on ? 1 : 0), off, color);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int realX, int realY, float delta) {
		long now = System.nanoTime();
		frame = Math.min(0.1, (now - frameNanos) / 1e9);
		frameNanos = now;
		shownScroll += (scroll - shownScroll) * (1 - Math.exp(-EASE * frame));
		if (Math.abs(scroll - shownScroll) < 0.5) shownScroll = scroll;
		if (guideOpen() && guideView.update()) layOut();
		// Below the color picker and a large picture nothing reacts to the mouse.
		boolean covered = picker != null || guideView.isLarge();
		int mouseX = covered ? -1 : realX, mouseY = covered ? -1 : realY;

		// No blur, so changes to the line and the panels can be seen right away.
		Look.box(graphics, left - 1, top - 1, right - left + 2, bottom - top + 2, Look.LARGE, Look.CONTROL);
		Look.box(graphics, left, top, right - left, bottom - top, Look.LARGE, Look.INK);
		Look.box(graphics, left, top + TITLE_HEIGHT, SIDE_WIDTH, bottom - top - TITLE_HEIGHT, Look.LARGE, Look.RAIL);
		Look.themeBar(graphics, left, top + TITLE_HEIGHT - 1, right - left, 1);
		drawTitle(graphics);

		int tabHeight = tabHeight(), iconSize = Math.min(16, tabHeight);
		double openTab = ease("tab", tabTop(category));
		if (!searching()) {
			Look.box(graphics, left + 5, (int) Math.round(openTab), SIDE_WIDTH - 10, tabHeight, Look.MEDIUM, Look.CONTROL);
			Look.box(graphics, left + 5, (int) Math.round(openTab) + 4, 3, tabHeight - 8, Look.SMALL, Look.first());
		}
		for (int i : tabs()) {
			boolean fold = i < 0;
			String name = fold ? fold(i).name() : categories.get(i).name();
			int y = tabTop(i), x = left + (!fold && fold(i) != null ? TAB_INDENT : 0);
			boolean open = !searching() && (fold ? fold(i) != openFold && fold(i) == fold(category) : i == category);
			boolean hovered = inside(mouseX, mouseY, left, y, SIDE_WIDTH, tabHeight);
			Identifier icon = Identifier.withDefaultNamespace("textures/item/" + (fold ? fold(i).icon() : categories.get(i).icon()) + ".png");
			graphics.blit(RenderPipelines.GUI_TEXTURED, icon, x + 20 - iconSize / 2, y + (tabHeight - iconSize) / 2, 0, 0, iconSize, iconSize, iconSize, iconSize);
			int color = blend("tab" + i, open || hovered, Look.SOFT, Look.TEXT);
			Look.text(graphics, name, x + 33, y + (tabHeight - 8) / 2, color, true);
			if (fold) GuideView.arrow(graphics, left + SIDE_WIDTH - 15, y + (tabHeight - 8) / 2, fold(i) == openFold, color);
		}

		String heading = !searching() ? categories.get(category).help() : cards.isEmpty() ? "Nothing found" : "Search results";
		if (guideOpen() && guideView.isPageOpen()) {
			guideView.drawHeading(graphics, listLeft(), headingTop(), mouseX - listLeft(), mouseY - headingTop());
		} else Look.text(graphics, heading, listLeft() + 2, headingTop(), Look.SOFT, false);
		graphics.enableScissor(listLeft(), listTop(), right, listBottom());
		if (guideOpen()) guideView.draw(graphics, listLeft(), guideTop(), listTop(), listBottom(), mouseX, mouseY);
		for (Card card : cards) {
			if (cardTop(card) < listBottom() && cardTop(card) + card.height > listTop()) drawCard(graphics, card, mouseX, mouseY);
		}
		int space = listBottom() - listTop();
		if (listHeight > space) {
			int barHeight = Math.max(12, space * space / listHeight);
			int barTop = listTop() + (int) ((space - barHeight) * shownScroll / (listHeight - space));
			Look.box(graphics, right - PADDING, listTop(), 4, space, Look.SMALL, Look.RAIL);
			Look.box(graphics, right - PADDING, barTop, 4, barHeight, Look.SMALL, Look.CONTROL_HOVER);
		}
		graphics.disableScissor();
		if (tip >= 0) drawTip(graphics, mouseX, mouseY);
		if (covered) graphics.nextStratum();
		if (picker != null) {
			graphics.fill(0, 0, width, height, 0x80000000);
			picker.draw(graphics, realX, realY);
		}
		if (guideView.isLarge()) guideView.drawLarge(graphics, width, height);
	}

	private void drawTip(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		int x = listLeft(), y = listBottom() + CARD_GAP, boxWidth = listRight() - x, textY = y + PADDING;
		Look.box(graphics, x - 1, y - 1, boxWidth + 2, tipHeight() + 2, Look.LARGE, Look.first());
		Look.box(graphics, x, y, boxWidth, tipHeight(), Look.LARGE, Look.CARD);
		Look.text(graphics, Config.TUTORIAL.get(tip).tab(), x + PADDING, textY, Look.first(), true);
		for (FormattedCharSequence line : tipLines()) graphics.text(font, line, x + PADDING, (textY += Look.LINE) + 1, Look.TEXT, false);
		Look.text(graphics, tip + 1 + " of " + Config.TUTORIAL.size(), x + PADDING, tipButtonTop() + 4, Look.SOFT, false);
		if (tip > 0) drawTipButton(graphics, "Back", tipBackLeft(), mouseX, mouseY);
		drawTipButton(graphics, "Close", tipCloseLeft(), mouseX, mouseY);
		drawTipButton(graphics, tip + 1 < Config.TUTORIAL.size() ? "Next" : "Done", tipNextLeft(), mouseX, mouseY);
	}

	private void drawTipButton(GuiGraphicsExtractor graphics, String label, int x, int mouseX, int mouseY) {
		drawButton(graphics, "tip " + label, label, x, tipButtonTop(), tipButtonWidth(), onTipButton(mouseX, mouseY, x));
	}

	private boolean onTipButton(double x, double y, int left) {
		return inside(x, y, left, tipButtonTop(), tipButtonWidth(), CONTROL_HEIGHT);
	}

	private void drawTitle(GuiGraphicsExtractor graphics) {
		Look.logo(graphics, left + PADDING, top + (TITLE_HEIGHT - LOGO) / 2, LOGO);
		int textX = left + PADDING + LOGO + 7, y = searchTop();
		// Bigger, if there is room for it.
		float scale = textX + Look.width(Look.NAME, true) * 1.5f + 30 < searchLeft() ? 1.5f : 1;
		int[] titleWidth = new int[1];
		Look.scaled(graphics, textX, top + (TITLE_HEIGHT - 9 * scale) / 2, scale, () -> {
			titleWidth[0] = Look.width(Look.NAME, true);
			Look.themeText(graphics, Look.NAME, 0, 0);
		});
		int versionX = textX + Math.round(titleWidth[0] * scale) + 6;
		if (versionX + Look.width(version(), false) < searchLeft() - 4) {
			Look.text(graphics, version(), versionX, top + (TITLE_HEIGHT - 9) / 2 + (scale > 1 ? 2 : 0), Look.SOFT, false);
		}
		if (search.isFocused()) Look.box(graphics, searchLeft() - 1, y - 1, SEARCH_WIDTH + 2, SEARCH_HEIGHT + 2, Look.MEDIUM, Look.first());
		Look.box(graphics, searchLeft(), y, SEARCH_WIDTH, SEARCH_HEIGHT, Look.MEDIUM, Look.CARD);
		if (search.getValue().isEmpty() && !search.isFocused()) Look.text(graphics, "Search...", searchLeft() + 6, y + 4, Look.SOFT, false);
		else Look.text(graphics, search.getValue(), searchLeft() + 6, y + 4, Look.TEXT, false);
		if (search.isFocused()) ColorPicker.cursor(graphics, search, searchLeft() + 6, y + 4);
	}

	private static String version() {
		return FabricLoader.getInstance().getModContainer(Look.ID)
				.map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("");
	}

	private void drawCard(GuiGraphicsExtractor graphics, Card card, int mouseX, int mouseY) {
		int y = cardTop(card), x = controlLeft(), controlY = controlTop(card), cardWidth = listRight() - listLeft();
		String name = card.option.name();
		if (card.option instanceof Preview) {
			drawPreview(graphics, listLeft(), y, cardWidth, card.height);
			return;
		}
		boolean inList = mouseY >= listTop() && mouseY < listBottom();
		boolean hovered = inList && inside(mouseX, mouseY, listLeft(), y, cardWidth, card.height);
		Look.box(graphics, listLeft(), y, cardWidth, card.height, Look.MEDIUM, blend("card" + name, hovered, Look.CARD, Look.CARD_HOVER));
		int textY = card.help.isEmpty() ? y + (card.height - 8) / 2 : y + PADDING - 1;
		Look.text(graphics, name, listLeft() + PADDING, textY, Look.TEXT, true);
		textY += 11;
		for (FormattedCharSequence line : card.help) {
			graphics.text(font, line, listLeft() + PADDING, textY, Look.SOFT, false);
			textY += Look.LINE;
		}

		boolean onControl = inList && inside(mouseX, mouseY, x, controlY, CONTROL_WIDTH, CONTROL_HEIGHT);
		switch (card.option) {
			case Toggle toggle -> {
				boolean on = toggle.value().getAsBoolean();
				double along = ease("switch" + name, on ? 1 : 0);
				int switchX = x + CONTROL_WIDTH - SWITCH_WIDTH, knob = switchX + 2 + (int) Math.round(along * (SWITCH_WIDTH - 14));
				Look.box(graphics, switchX, controlY + 1, SWITCH_WIDTH, SWITCH_HEIGHT, Look.LARGE,
						ARGB.srgbLerp((float) along, Look.CONTROL_HOVER, Look.first()));
				Look.box(graphics, knob, controlY + 3, 10, 10, Look.MEDIUM, ARGB.srgbLerp((float) along, Look.SOFT, Look.INK));
				String word = on ? "On" : "Off";
				Look.text(graphics, word, switchX - 6 - Look.width(word, true), controlY + 4, on ? Look.TEXT : Look.SOFT, true);
			}
			case Slider slider -> {
				int at = (int) Math.round(ease("slider" + name, slider.part()) * (CONTROL_WIDTH - 8));
				Look.centered(graphics, slider.value().getAsInt() + slider.unit(), x + CONTROL_WIDTH / 2, controlY - 2, Look.TEXT, true);
				Look.box(graphics, x, controlY + 10, CONTROL_WIDTH, 4, Look.SMALL, Look.CONTROL_HOVER);
				Look.box(graphics, x, controlY + 10, at + 4, 4, Look.SMALL, Look.first());
				Look.box(graphics, x + at, controlY + 8, 8, 8, Look.MEDIUM, onControl || held == slider ? Look.second() : Look.TEXT);
			}
			case Choice choice -> {
				drawButton(graphics, name, choice.values().get(choice.value().getAsInt()), x, controlY, onControl);
				Look.text(graphics, "<", x + 6, controlY + 4, onControl && mouseX < x + CONTROL_WIDTH / 4 ? Look.first() : Look.SOFT, true);
				Look.text(graphics, ">", x + CONTROL_WIDTH - 11, controlY + 4,
						onControl && mouseX >= x + CONTROL_WIDTH / 4 ? Look.first() : Look.SOFT, true);
			}
			case Action action -> drawButton(graphics, name, action.button(), x, controlY, onControl);
			case Color color -> {
				int value = color.value().getAsInt();
				drawButton(graphics, name, "", x, controlY, onControl);
				Look.box(graphics, x + 4, controlY + 3, 24, 10, Look.MEDIUM, value);
				Look.text(graphics, ColorPicker.code(value), x + 34, controlY + 4, onControl ? Look.TEXT : Look.SOFT, false);
			}
			case Preview preview -> {}
		}
		if (!card.option.isDefault()) {
			boolean onReset = inList && inside(mouseX, mouseY, resetLeft(), controlY + 2, RESET_WIDTH, RESET_HEIGHT);
			Look.centered(graphics, "Reset", resetLeft() + RESET_WIDTH / 2, controlY + 4, onReset ? Look.first() : Look.SOFT, false);
		}
	}

	private void drawButton(GuiGraphicsExtractor graphics, String name, String label, int x, int y, boolean hovered) {
		drawButton(graphics, name, label, x, y, CONTROL_WIDTH, hovered);
	}

	private void drawButton(GuiGraphicsExtractor graphics, String name, String label, int x, int y, int buttonWidth, boolean hovered) {
		Look.box(graphics, x, y, buttonWidth, CONTROL_HEIGHT, Look.MEDIUM, blend("button" + name, hovered, Look.CONTROL, Look.CONTROL_HOVER));
		Look.centered(graphics, label, x + buttonWidth / 2, y + 4, Look.TEXT, true);
	}

	/** A little scene: a line from the crosshair to a marked block, drawn with the player's settings. */
	private void drawPreview(GuiGraphicsExtractor graphics, int x, int y, int boxWidth, int boxHeight) {
		Look.box(graphics, x, y, boxWidth, boxHeight, Look.MEDIUM, Look.RAIL);
		OreKind kind = OreKind.TUNGSTEN;
		double seconds = LineStyle.seconds();
		int color = LineStyle.of(settings, kind);
		int startX = 22, endX = boxWidth - 56, middle = boxHeight / 2 + 6, length = endX - startX;
		// Ten blocks fit in here.
		double blocks = 10;
		float thick = Math.max(1, settings.lineWidth / 2f);
		double shift = LineStyle.shift(settings.lineStyle, seconds);
		for (int i = 0; i < length; i++) {
			double along = (double) i / length, fromEnd = (1 - along) * blocks + shift;
			if (LineStyle.dashed(settings) && fromEnd % LineStyle.PERIOD > LineStyle.DASH) continue;
			int shade = LineStyle.along(settings, color, along * blocks, seconds);
			double curve = middle - Math.sin(along * Math.PI) * 9;
			if (settings.lineStyle == LineStyle.GLOW) {
				bar(graphics, x + startX + i, y + curve, thick * LineStyle.GLOW_WIDTH, LineStyle.glow(shade));
			}
			bar(graphics, x + startX + i, y + curve, thick, shade);
		}
		graphics.fill(x + startX - 4, y + middle, x + startX + 5, y + middle + 1, 0xFFFFFFFF);
		graphics.fill(x + startX, y + middle - 4, x + startX + 1, y + middle + 5, 0xFFFFFFFF);
		if (settings.filledMarkers) graphics.fill(x + endX, y + middle - 7, x + endX + 14, y + middle + 7, ARGB.color(90, color));
		graphics.outline(x + endX, y + middle - 7, 14, 14, color);
		if (settings.labels) Look.tag(graphics, x + endX + 7, y + middle - 10, settings.textSize / 100f, kind.label, "10m", color);
	}

	/** One slice of the preview's line, on whole screen pixels. */
	private static void bar(GuiGraphicsExtractor graphics, int x, double middle, float thick, int color) {
		graphics.pose().pushMatrix();
		graphics.pose().translate(x, (float) (middle - thick / 2));
		graphics.pose().scale(1, thick);
		graphics.fill(0, 0, 1, 1, color);
		graphics.pose().popMatrix();
	}

	// ---- Mouse ----

	private void openPicker(Color color, int controlY) {
		int x = Math.clamp(controlLeft() - ColorPicker.WIDTH - 6, 2, Math.max(2, width - ColorPicker.WIDTH - 2));
		int y = Math.clamp(controlY - ColorPicker.HEIGHT / 2, 2, Math.max(2, height - ColorPicker.HEIGHT - 2));
		picker = new ColorPicker(color, x, y);
		addWidget(picker.code);
	}

	private void closePicker() {
		removeWidget(picker.code);
		setFocused(null);
		picker = null;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double x = event.x(), y = event.y();
		if (guideView.isLarge()) {
			guideView.closeLarge();
			return true;
		}
		if (picker != null) {
			setFocused(null);
			if (picker.code.mouseClicked(event, doubleClick)) setFocused(picker.code);
			else if (!picker.contains(x, y) || picker.click(x, y)) closePicker();
			return true;
		}
		if (super.mouseClicked(event, doubleClick)) return true;
		setFocused(null);
		if (tip >= 0 && onTipButton(x, y, tipNextLeft())) {
			tutorial(tip + 1);
			return true;
		}
		if (tip > 0 && onTipButton(x, y, tipBackLeft())) {
			tutorial(tip - 1);
			return true;
		}
		if (tip >= 0 && onTipButton(x, y, tipCloseLeft())) {
			tutorial(Config.TUTORIAL.size());
			return true;
		}
		for (int i : tabs()) {
			if (!inside(x, y, left, tabTop(i), SIDE_WIDTH, tabHeight())) continue;
			if (i < 0) {
				openFold = fold(i) == openFold ? null : fold(i);
				return true;
			}
			// A click on the open guide leads back to its list.
			if (i == category && guideOpen()) guideView.open(null);
			openTab(i);
			return true;
		}
		if (guideOpen() && guideView.isPageOpen() && guideView.isBack(x - listLeft(), y - headingTop())) {
			guideView.open(null);
			return true;
		}
		if (y < listTop() || y >= listBottom()) return false;
		if (guideOpen()) {
			if (!guideView.click(x - listLeft(), y - guideTop())) return false;
			// A row may have folded out.
			layOut();
			return true;
		}
		for (Card card : cards) {
			int controlY = controlTop(card);
			if (!card.option.isDefault() && inside(x, y, resetLeft(), controlY + 2, RESET_WIDTH, RESET_HEIGHT)) {
				card.option.reset();
				layOut();
				return true;
			}
			if (!inside(x, y, controlLeft(), controlY, CONTROL_WIDTH, CONTROL_HEIGHT)) continue;
			switch (card.option) {
				case Toggle toggle -> toggle.change().accept(!toggle.value().getAsBoolean());
				case Slider slider -> {
					held = slider;
					slide(x);
				}
				// The left arrow and a right click go back.
				case Choice choice -> choice.next(event.button() == InputConstants.MOUSE_BUTTON_RIGHT
						|| x < controlLeft() + CONTROL_WIDTH / 4.0 ? -1 : 1);
				case Action action -> action.run().run();
				case Color color -> openPicker(color, controlY);
				case Preview preview -> {}
			}
			// Another font takes other room.
			layOut();
			return true;
		}
		return false;
	}

	private void slide(double x) {
		held.set((x - controlLeft() - 4) / (CONTROL_WIDTH - 8));
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (picker != null) {
			picker.drag(event.x(), event.y());
			return true;
		}
		if (held == null) return super.mouseDragged(event, dx, dy);
		slide(event.x());
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		held = null;
		if (picker != null) picker.release();
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
		if (picker == null && !guideView.isLarge()) scrollTo(scroll - vertical * SCROLL_STEP);
		return true;
	}

	@Override
	public void onClose() {
		// Esc closes the color picker or a large picture first.
		if (picker != null) closePicker();
		else if (guideView.isLarge()) guideView.closeLarge();
		else minecraft.gui.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void removed() {
		guideView.close();
		guide.saveSettings();
	}

	// ---- For the in-game test ----

	void searchFor(String text) {
		search.setValue(text);
	}

	ColorPicker picker() {
		return picker;
	}

	/** The open stop of the tutorial, or -1. */
	int tip() {
		return tip;
	}

	int[] tipButton(boolean next) {
		return new int[] {(next ? tipNextLeft() : tipCloseLeft()) + tipButtonWidth() / 2, tipButtonTop() + CONTROL_HEIGHT / 2};
	}

	int[] tipBack() {
		return new int[] {tipBackLeft() + tipButtonWidth() / 2, tipButtonTop() + CONTROL_HEIGHT / 2};
	}

	/** Folds out what the tab is in. */
	int[] tab(String name) {
		for (Fold fold : Config.FOLDS) {
			if (fold.name().equals(name)) return new int[] {left + SIDE_WIDTH / 2, tabTop(number(fold)) + tabHeight() / 2};
			if (fold.tabs().contains(name)) openFold = fold;
		}
		for (int i = 0; i < categories.size(); i++) {
			if (categories.get(i).name().equals(name)) return new int[] {left + SIDE_WIDTH / 2, tabTop(i) + tabHeight() / 2};
		}
		throw new IllegalArgumentException(name);
	}

	/** A point on a setting's control, from 0 at its left end to 1 at its right end. Scrolls there if needed. */
	int[] control(String name, double along) {
		for (Card card : cards) {
			if (!card.option.name().equals(name)) continue;
			if (cardTop(card) < listTop() || cardTop(card) + card.height > listBottom()) scrollTo(card.y);
			shownScroll = scroll;
			return new int[] {controlLeft() + 4 + (int) (along * (CONTROL_WIDTH - 8)), controlTop(card) + CONTROL_HEIGHT / 2};
		}
		throw new IllegalArgumentException(name);
	}

	GuideView guideView() {
		return guideView;
	}

	/** The middle of a page's entry in the mining guide. Scrolls there if needed. */
	int[] guidePage(String name) {
		return inGuide(guideView.entry(name));
	}

	/** The middle of a method's row on the open page. */
	int[] guideMethod(String name) {
		return inGuide(guideView.method(name));
	}

	/** The middle of the last thing on the page, like the last step of a fusion. */
	int[] guideStep() {
		return inGuide(guideView.last());
	}

	/** The middle of the button that hides the player's own shards. It comes after "All" and the types. */
	int[] shardToggle() {
		return inGuide(guideView.piece(1 + (int) Fusion.LOADED.join().shards.stream().map(Fusion.Shard::type).distinct().count()));
	}

	/** The middle of one of the two buttons above the mining guide's list. */
	int[] guideProfile(boolean ironman) {
		return inGuide(guideView.profile(ironman));
	}

	private int[] inGuide(int[] at) {
		scrollTo(at[1] - (listBottom() - listTop()) / 2.0);
		shownScroll = scroll;
		return new int[] {listLeft() + at[0], guideTop() + at[1]};
	}

	boolean isAtEnd() {
		return scroll >= furthest();
	}

	int[] guideBack() {
		return new int[] {listLeft() + 10, headingTop() + 4};
	}

	int[] resetButton(String name) {
		return new int[] {resetLeft() + RESET_WIDTH / 2, control(name, 0)[1]};
	}
}
