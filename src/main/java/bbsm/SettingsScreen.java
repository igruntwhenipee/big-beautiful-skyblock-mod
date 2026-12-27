package bbsm;

import bbsm.Config.Action;
import bbsm.Config.Banner;
import bbsm.Config.Category;
import bbsm.Config.Choice;
import bbsm.Config.Color;
import bbsm.Config.Fold;
import bbsm.Config.Option;
import bbsm.Config.Preview;
import bbsm.Config.Slider;
import bbsm.Config.Tiles;
import bbsm.Config.Toggle;
import com.mojang.blaze3d.platform.InputConstants;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;

import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;

import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;

/**
 * Settings, opened with /bbsm or from Mod Menu: categories on the left, a search box on top, one card per setting.
 * The settings themselves are in {@link Config}, the colors and shapes in {@link Look}.
 */
final class SettingsScreen extends Screen {
	private static final int MAX_WIDTH = 480, MAX_HEIGHT = 320, MARGIN = 10;
	private static final int TITLE_HEIGHT = 32, SIDE_WIDTH = 124, TAB_HEIGHT = 20, LEAST_TAB_HEIGHT = 16, TAB_GAP = 2, TAB_INDENT = 7, SEARCH_WIDTH = 104, SEARCH_HEIGHT = 16;
	private static final int PADDING = 8, CARD_GAP = 4;
	private static final int CONTROL_WIDTH = 92, CONTROL_HEIGHT = 16, SWITCH_WIDTH = 26, SWITCH_HEIGHT = 14;
	private static final int RESET_WIDTH = 30, RESET_HEIGHT = 12;
	private static final int PREVIEW_HEIGHT = 52, LOGO = 20, CLOSE = 14;
	/** The banner's own size, and the row of pictures below it. */
	private static final int BANNER_WIDTH = 884, BANNER_HEIGHT = 194, TILE = 32, TILE_ROW = 60, TILES_IN_ROW = 4;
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
	/** How far the tabs on the left are scrolled, if they don't all fit. */
	private int sideScroll;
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
		guideView = new GuideView(guide.guideFolder(), guide.ownGuide(), others, own, guide.money(), guide.skyCrypt(), guide.gear(), guide.slayer(), settings, () -> {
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
		showTab(category);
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
		GuideView.forgetMarks();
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
					: font.split(Words.marked(option.help(), new HashSet<>(), part -> Look.styled(part, false)), resetLeft() - PADDING * 2 - listLeft());
			int cardHeight = option instanceof Preview ? PREVIEW_HEIGHT
					: option instanceof Banner ? (listRight() - listLeft()) * BANNER_HEIGHT / BANNER_WIDTH
					: option instanceof Tiles tiles ? 16 + (tiles.tabs().size() + TILES_IN_ROW - 1) / TILES_IN_ROW * TILE_ROW + 2
					: Math.max(CONTROL_HEIGHT, 9 + (help.isEmpty() ? 0 : 2 + help.size() * GuideView.LINE)) + PADDING * 2 - 2;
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
		return right - SEARCH_WIDTH - PADDING * 2 - CLOSE;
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

	private int closeLeft() {
		return right - PADDING - CLOSE;
	}

	private int closeTop() {
		return top + (TITLE_HEIGHT - CLOSE) / 2;
	}

	/** The first tab has the banner in place of a heading. */
	private boolean hasBanner() {
		return !searching() && category == 0;
	}

	private int listTop() {
		if (hasBanner()) return headingTop();
		return headingTop() + Look.LINE + (hasTitle() ? 16 : 4);
	}

	/** Whether the open tab's name is above the list. A search and an open page have only one line there. */
	private boolean hasTitle() {
		return !searching() && !(guideOpen() && guideView.isPageOpen());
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
		if (tabTop(index) < top + TITLE_HEIGHT || tabTop(index) + tabHeight() > bottom) showTab(index);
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
		return top + TITLE_HEIGHT + PADDING - sideScroll + tabs.indexOf(tabs.contains(index) ? index : number(fold(index))) * (tabHeight() + TAB_GAP);
	}

	/** In a small window the tabs move closer together. If they still don't fit, they scroll. */
	private int tabHeight() {
		return Math.clamp((bottom - top - TITLE_HEIGHT - PADDING * 3 / 2) / tabs().size() - TAB_GAP, LEAST_TAB_HEIGHT, TAB_HEIGHT);
	}

	private void scrollSide(int to) {
		int all = tabs().size() * (tabHeight() + TAB_GAP) - TAB_GAP + PADDING * 2;
		sideScroll = Math.clamp(to, 0, Math.max(0, all - (bottom - top - TITLE_HEIGHT)));
	}

	/** Scrolls until this tab is in the middle, or as close as it gets. */
	private void showTab(int index) {
		scrollSide(sideScroll + tabTop(index) + tabHeight() / 2 - (top + TITLE_HEIGHT + bottom) / 2);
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
		boolean overList = mouseX >= listLeft() && mouseX < right && mouseY >= listTop() && mouseY < listBottom();
		GuideView.point(overList ? mouseX : -1, overList ? mouseY : -1);

		// No blur, so changes to the line and the panels can be seen right away.
		Look.frame(graphics, left - 3, top - 3, right - left + 6, bottom - top + 6, Look.LARGE, Look.RAIL, Look.CARD_EDGE);
		Look.frame(graphics, left - 1, top - 1, right - left + 2, bottom - top + 2, Look.LARGE, Look.INK, Look.CONTROL_HOVER);
		graphics.fill(left, top + TITLE_HEIGHT, left + SIDE_WIDTH, bottom - 4, Look.RAIL);
		graphics.fill(left + SIDE_WIDTH, top + TITLE_HEIGHT, left + SIDE_WIDTH + 1, bottom, Look.CARD_EDGE);
		Look.themeBar(graphics, left, top + TITLE_HEIGHT - 1, right - left, 1);
		drawTitle(graphics);
		drawClose(graphics, inside(mouseX, mouseY, closeLeft(), closeTop(), CLOSE, CLOSE));

		int tabHeight = tabHeight(), iconSize = Math.min(16, tabHeight);
		// Without the scrolling, or the bar would lag behind.
		double openTab = ease("tab", tabTop(category) + sideScroll) - sideScroll;
		graphics.enableScissor(left, top + TITLE_HEIGHT, left + SIDE_WIDTH, bottom - 2);
		if (!searching()) {
			Look.frame(graphics, left + 5, (int) Math.round(openTab), SIDE_WIDTH - 10, tabHeight, Look.MEDIUM, ARGB.srgbLerp(0.35f, Look.deep(), Look.RAIL), Look.first());
		}
		for (int i : tabs()) {
			boolean fold = i < 0;
			// The whole name is above the page. Here it does not fit.
			String name = fold ? fold(i).name() : categories.get(i).name().replace(Config.NEXT_BEST, "");
			int y = tabTop(i), x = left + (!fold && fold(i) != null ? TAB_INDENT : 0);
			boolean open = !searching() && (fold ? fold(i) != openFold && fold(i) == fold(category) : i == category);
			boolean hovered = mouseY > top + TITLE_HEIGHT && mouseY < bottom && inside(mouseX, mouseY, left, y, SIDE_WIDTH, tabHeight);
			Look.icon(graphics, fold ? fold(i).icon() : categories.get(i).icon(), x + 20 - iconSize / 2, y + (tabHeight - iconSize) / 2, iconSize);
			int color = blend("tab" + i, open || hovered, Look.SOFT, Look.TEXT);
			Look.text(graphics, name, x + 33, y + (tabHeight - 8) / 2, color, true);
			if (fold) GuideView.arrow(graphics, left + SIDE_WIDTH - 15, y + (tabHeight - 8) / 2, fold(i) == openFold, color);
		}
		int side = bottom - top - TITLE_HEIGHT, allTabs = tabs().size() * (tabHeight + TAB_GAP) - TAB_GAP + PADDING * 2;
		if (allTabs > side) {
			Look.box(graphics, left + SIDE_WIDTH - 4, top + TITLE_HEIGHT + 2 + sideScroll * side / allTabs, 3, side * side / allTabs - 4, Look.SMALL, Look.CONTROL_HOVER);
		}
		graphics.disableScissor();

		String heading = !searching() ? categories.get(category).help() : cards.isEmpty() ? "Nothing found. Try another word" : "This is what I found";
		if (guideOpen() && guideView.isPageOpen()) {
			guideView.drawHeading(graphics, listLeft(), headingTop(), mouseX - listLeft(), mouseY - headingTop());
		} else if (!hasBanner()) {
			if (hasTitle()) Look.scaled(graphics, listLeft() + 2, headingTop() - 2, Look.sharp(1.3f), () -> Look.text(graphics, categories.get(category).name(), 0, 0, Look.TEXT, true));
			Look.text(graphics, Look.cut(heading, false, listRight() - listLeft() - 4), listLeft() + 2, headingTop() + (hasTitle() ? 12 : 0), Look.SOFT, false);
		}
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
		if (GuideView.pointed() != null) {
			graphics.nextStratum();
			GuideView.drawPointed(graphics, width, height);
		}
		if (covered) graphics.nextStratum();
		if (picker != null) {
			graphics.fill(0, 0, width, height, 0x80000000);
			picker.draw(graphics, realX, realY);
		}
		if (guideView.isLarge()) guideView.drawLarge(graphics, width, height);
	}

	private void drawTip(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		int x = listLeft(), y = listBottom() + CARD_GAP, boxWidth = listRight() - x, textY = y + PADDING;
		Look.frame(graphics, x - 1, y - 1, boxWidth + 2, tipHeight() + 2, Look.LARGE, Look.CARD, Look.first());
		Look.text(graphics, Config.TUTORIAL.get(tip).tab(), x + PADDING, textY, Look.first(), true);
		for (FormattedCharSequence line : tipLines()) graphics.text(font, line, x + PADDING, (textY += Look.LINE) + 1, Look.TEXT, false);
		Look.text(graphics, tip + 1 + " of " + Config.TUTORIAL.size(), x + PADDING, tipButtonTop() + 4, Look.SOFT, false);
		if (tip > 0) drawTipButton(graphics, "Back", tipBackLeft(), mouseX, mouseY);
		drawTipButton(graphics, "Close", tipCloseLeft(), mouseX, mouseY);
		drawTipButton(graphics, tip + 1 < Config.TUTORIAL.size() ? "Next" : "Done", tipNextLeft(), mouseX, mouseY);
	}

	private void drawTipButton(GuiGraphicsExtractor graphics, String label, int x, int mouseX, int mouseY) {
		boolean on = onTipButton(mouseX, mouseY, x);
		if (label.equals("Next") || label.equals("Done")) Look.button(graphics, label, x, tipButtonTop(), tipButtonWidth(), CONTROL_HEIGHT, ease("tip next", on ? 1 : 0));
		else drawButton(graphics, "tip " + label, label, x, tipButtonTop(), tipButtonWidth(), on);
	}

	private boolean onTipButton(double x, double y, int left) {
		return inside(x, y, left, tipButtonTop(), tipButtonWidth(), CONTROL_HEIGHT);
	}

	private void drawTitle(GuiGraphicsExtractor graphics) {
		Look.logo(graphics, left + PADDING, top + (TITLE_HEIGHT - LOGO) / 2, LOGO);
		int textX = left + PADDING + LOGO + 7, y = searchTop();
		// Bigger, if there is room for it.
		float scale = textX + Look.width(Look.NAME, true) * 1.5f + 30 < searchLeft() ? Look.sharp(1.5f) : 1;
		int[] titleWidth = new int[1];
		Look.scaled(graphics, textX, top + (TITLE_HEIGHT - 9 * scale) / 2, scale, () -> {
			titleWidth[0] = Look.width(Look.NAME, true);
			Look.themeText(graphics, Look.NAME, 0, 0);
		});
		int versionX = textX + Math.round(titleWidth[0] * scale) + 6;
		if (versionX + Look.width(version(), false) < searchLeft() - 4) {
			Look.text(graphics, version(), versionX, top + (TITLE_HEIGHT - 9) / 2 + (scale > 1 ? 2 : 0), Look.SOFT, false);
		}
		Look.frame(graphics, searchLeft(), y, SEARCH_WIDTH, SEARCH_HEIGHT, Look.MEDIUM, Look.RAIL, search.isFocused() ? Look.first() : Look.EDGE);
		if (search.getValue().isEmpty() && !search.isFocused()) Look.text(graphics, "Search...", searchLeft() + 6, y + 4, Look.SOFT, false);
		else Look.text(graphics, search.getValue(), searchLeft() + 6, y + 4, Look.TEXT, false);
		if (search.isFocused()) ColorPicker.cursor(graphics, search, searchLeft() + 6, y + 4);
	}

	private void drawClose(GuiGraphicsExtractor graphics, boolean hovered) {
		int x = closeLeft() + 3, y = closeTop() + 3;
		for (int i = 0; i < 8; i++) {
			graphics.fill(x + i, y + i, x + i + 1, y + i + 1, hovered ? Look.first() : Look.TEXT);
			graphics.fill(x + 7 - i, y + i, x + 8 - i, y + i + 1, hovered ? Look.first() : Look.TEXT);
		}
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
		if (card.option instanceof Banner) {
			drawBanner(graphics, listLeft(), y, cardWidth, card.height);
			return;
		}
		if (card.option instanceof Tiles tiles) {
			drawTiles(graphics, tiles, y, mouseX, mouseY);
			return;
		}
		boolean inList = mouseY >= listTop() && mouseY < listBottom();
		boolean hovered = inList && inside(mouseX, mouseY, listLeft(), y, cardWidth, card.height);
		Look.card(graphics, listLeft(), y, cardWidth, card.height, ease("card" + name, hovered ? 1 : 0));
		int textY = card.help.isEmpty() ? y + (card.height - 8) / 2 : y + PADDING - 1;
		Look.text(graphics, name, listLeft() + PADDING, textY, Look.TEXT, true);
		textY += 11;
		GuideView.drawLines(graphics, card.help, listLeft() + PADDING, textY, Look.SOFT);

		boolean onControl = inList && inside(mouseX, mouseY, x, controlY, CONTROL_WIDTH, CONTROL_HEIGHT);
		switch (card.option) {
			case Toggle toggle -> {
				boolean on = toggle.value().getAsBoolean();
				double along = ease("switch" + name, on ? 1 : 0);
				int switchX = x + CONTROL_WIDTH - SWITCH_WIDTH, knob = switchX + 2 + (int) Math.round(along * (SWITCH_WIDTH - 14));
				Look.frame(graphics, switchX, controlY + 1, SWITCH_WIDTH, SWITCH_HEIGHT, Look.LARGE,
						ARGB.srgbLerp((float) along, Look.RAIL, Look.deep()), ARGB.srgbLerp((float) along, Look.EDGE, Look.first()));
				Look.box(graphics, knob, controlY + 3, 10, 10, Look.MEDIUM, ARGB.srgbLerp((float) along, Look.CONTROL_HOVER, Look.TEXT));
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
			case Action action -> Look.button(graphics, action.button(), x, controlY, CONTROL_WIDTH, CONTROL_HEIGHT, ease("button" + name, onControl ? 1 : 0));
			case Color color -> {
				int value = color.value().getAsInt();
				drawButton(graphics, name, "", x, controlY, onControl);
				Look.box(graphics, x + 4, controlY + 3, 24, 10, Look.MEDIUM, value);
				Look.text(graphics, ColorPicker.code(value), x + 34, controlY + 4, onControl ? Look.TEXT : Look.SOFT, false);
			}
			case Preview preview -> {}
			case Banner banner -> {}
			case Tiles tiles -> {}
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
		Look.frame(graphics, x, y, buttonWidth, CONTROL_HEIGHT, Look.MEDIUM, blend("button" + name, hovered, Look.RAIL, Look.CARD_HOVER), blend("button edge" + name, hovered, Look.EDGE, Look.first()));
		Look.centered(graphics, label, x + buttonWidth / 2, y + 4, Look.TEXT, true);
	}

	/** Sky islands with the mod's name between them. */
	private static void drawBanner(GuiGraphicsExtractor graphics, int x, int y, int boxWidth, int boxHeight) {
		graphics.blit(RenderPipelines.GUI_TEXTURED, Look.id("textures/gui/banner.png"), x, y, 0, 0, boxWidth, boxHeight, boxWidth, boxHeight);
		Look.edge(graphics, x, y, boxWidth, boxHeight, Look.SMALL, Look.CONTROL_HOVER);
		String[] lines = {"Big Beautiful", "SkyBlock Mod"};
		float scale = Look.sharp(Math.min(2, boxWidth * 0.42f / Look.width(lines[0], true)));
		// In a small window the small words would be on top of the islands.
		boolean roomy = boxWidth > 300;
		int lineHeight = Math.round(10 * scale), textY = y + (boxHeight - lineHeight * 2 - (roomy ? 10 : 0)) / 2, middle = x + boxWidth * 52 / 100;
		for (int i = 0; i < 2; i++) {
			String line = lines[i];
			Look.scaled(graphics, middle, textY + i * lineHeight, scale, () -> Look.shadowed(graphics, line, 0, 0, Look.TEXT, true));
		}
		if (roomy) Look.shadowed(graphics, "Your guide to all of SkyBlock", middle, textY + lineHeight * 2 + 1, Look.SOFT, false);
	}

	/** Where a tile is, from the left of the list and the top of its card. */
	private int[] tilePlace(int number) {
		int cell = (listRight() - listLeft()) / TILES_IN_ROW;
		return new int[] {number % TILES_IN_ROW * cell + (cell - TILE) / 2, 16 + number / TILES_IN_ROW * TILE_ROW};
	}

	/** The tile at the mouse, or -1. */
	private int tileAt(Tiles tiles, int cardTop, double x, double y) {
		for (int i = 0; i < tiles.tabs().size(); i++) {
			int[] place = tilePlace(i);
			if (inside(x, y, listLeft() + place[0] - 8, cardTop + place[1], TILE + 16, TILE_ROW - 4)) return i;
		}
		return -1;
	}

	private int tab(Tiles tiles, int number) {
		for (int i = 0; i < categories.size(); i++) if (categories.get(i).name().equals(tiles.tabs().get(number))) return i;
		throw new IllegalArgumentException(tiles.tabs().get(number));
	}

	private void drawTiles(GuiGraphicsExtractor graphics, Tiles tiles, int y, int mouseX, int mouseY) {
		// A little diamond in front of the name.
		for (int i = 0; i < 4; i++) graphics.fill(listLeft() + 5 - i, y + 1 + i, listLeft() + 6 + i, y + 8 - i, Look.first());
		Look.text(graphics, tiles.name(), listLeft() + 14, y + 1, Look.first(), true);
		graphics.fill(listLeft() + 20 + Look.width(tiles.name(), true), y + 4, listRight(), y + 5, Look.EDGE);
		int at = mouseY >= listTop() && mouseY < listBottom() ? tileAt(tiles, y, mouseX, mouseY) : -1;
		for (int i = 0; i < tiles.tabs().size(); i++) {
			int[] place = tilePlace(i);
			int x = listLeft() + place[0], top = y + place[1];
			Look.tile(graphics, categories.get(tab(tiles, i)).icon(), x, top, TILE, i == at);
			String[] words = tiles.tabs().get(i).split(" ");
			for (int j = 0; j < words.length; j++) Look.centered(graphics, words[j], x + TILE / 2, top + TILE + 3 + j * 10, i == at ? Look.first() : Look.TEXT, false);
		}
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
		if (inside(x, y, closeLeft(), closeTop(), CLOSE, CLOSE)) {
			onClose();
			return true;
		}
		for (int i : tabs()) {
			if (y < top + TITLE_HEIGHT || y >= bottom || !inside(x, y, left, tabTop(i), SIDE_WIDTH, tabHeight())) continue;
			if (i < 0) {
				openFold = fold(i) == openFold ? null : fold(i);
				scrollSide(sideScroll);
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
			if (card.option instanceof Tiles tiles) {
				int at = tileAt(tiles, cardTop(card), x, y);
				if (at < 0) continue;
				openTab(tab(tiles, at));
				return true;
			}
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
				case Banner banner -> {}
				case Tiles tiles -> {}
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
		if (picker != null || guideView.isLarge()) return true;
		if (tabHeight() == LEAST_TAB_HEIGHT && inside(x, y, left, top + TITLE_HEIGHT, SIDE_WIDTH, bottom - top - TITLE_HEIGHT)) scrollSide((int) (sideScroll - vertical * SCROLL_STEP));
		else scrollTo(scroll - vertical * SCROLL_STEP);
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

	/** The middle of a picture on the first tab. Scrolls there. */
	int[] tile(int number) {
		for (Card card : cards) {
			if (!(card.option instanceof Tiles)) continue;
			int[] place = tilePlace(number);
			scrollTo(card.y + place[1] - 20);
			shownScroll = scroll;
			return new int[] {listLeft() + place[0] + TILE / 2, cardTop(card) + place[1] + TILE / 2};
		}
		throw new IllegalStateException("No tiles");
	}

	int[] closeButton() {
		return new int[] {closeLeft() + CLOSE / 2, closeTop() + CLOSE / 2};
	}

	String openFold() {
		return openFold == null ? null : openFold.name();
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

	/** Folds out what the tab is in, and scrolls there. */
	int[] tab(String name) {
		for (Fold fold : Config.FOLDS) {
			if (fold.name().equals(name)) {
				showTab(number(fold));
				return new int[] {left + SIDE_WIDTH / 2, tabTop(number(fold)) + tabHeight() / 2};
			}
			if (fold.tabs().contains(name)) openFold = fold;
		}
		for (int i = 0; i < categories.size(); i++) {
			if (!categories.get(i).name().equals(name)) continue;
			showTab(i);
			return new int[] {left + SIDE_WIDTH / 2, tabTop(i) + tabHeight() / 2};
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
