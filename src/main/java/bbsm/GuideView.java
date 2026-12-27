package bbsm;

import bbsm.GuideFolder.Content;
import bbsm.GuideFolder.Page;
import bbsm.GuideFolder.Picture;
import bbsm.GuideText.Block;
import bbsm.GuideText.Box;
import bbsm.GuideText.Heading;
import bbsm.GuideText.Span;
import bbsm.GuideText.Table;
import bbsm.GuideText.Text;
import com.mojang.blaze3d.Blaze3D;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The tabs Mining Guide, HOTM Trees, Foraging Guide and Combat Guide: a list of the guide's pages, or the page that is open. {@link SettingsScreen} does the scrolling. */
final class GuideView {
	private static final Logger LOGGER = LoggerFactory.getLogger(Look.ID);
	private static final String BACK = "< Back";
	private static final int LINE = 11, PADDING = 8, INDENT = 10;
	private static final int ENTRY_HEIGHT = 24, PROFILE_HEIGHT = 20, GAP = 4;
	private static final int CELL_PADDING = 5, ARROW = 9;
	/** The table with this in its first cell has rows that fold out, see {@link LiveNote#details}. */
	private static final String FOLDS = "Method";
	private static final int LARGE_MARGIN = 8, LARGE_FOOTER = 14;
	private static final long JUST_NOW = 60_000, LIVE = 15 * 60_000;

	interface Drawing {
		void draw(GuiGraphicsExtractor graphics, int x, int y, boolean hovered);
	}

	/**
	 * @param x from the left of the page, like y from its top
	 * @param click what a click on it does, or null
	 */
	private record Piece(int x, int y, int width, int height, Drawing drawing, Runnable click) {}

	/** The open page's name in each tab, or null for the list. Kept while the game runs, so the guide opens where it was closed. */
	private static final Map<String, String> open = new HashMap<>();

	private final GuideFolder mining, foraging, combat;
	/** The folders to open. The guides that come with the mod are not in them. */
	private final Path ownMining, ownForaging, ownCombat;
	private final MoneyTracker money;
	private final SkyCrypt skyCrypt;
	private final Gear gear;
	private final Settings settings;
	private final GuidePictures pictures = new GuidePictures();
	/** Called when another page or list is opened. */
	private final Runnable turned;
	final ShardView shards;
	private static final String FROM_GAME = """
			## Where this comes from

			From the menus you opened, remembered on this computer%s. Nothing is sent anywhere.

			- Bought something new? Wear it, carry it or open its menu again.
			- Your wardrobe, equipment sets, ender chest and backpacks count, too, once you open them. Other chests don't.
			- You are set to **%s**. The buttons in the Mining Guide tab change that.
			""";
	private static final String NO_KEY = """
			## SkyCrypt, not needed

			With a free key from sky.shiiyu.moe, this tab can read your profile there instead of from your menus. Then it sends your player id to \
			SkyCrypt while it is open. The key stays in the settings file on this computer. Never show it to anybody.
			""";	private boolean pasteFailed;
	private final List<Piece> pieces = new ArrayList<>();
	/** The methods that are folded out, and the rows to click by their method. */
	private final Set<String> unfolded = new HashSet<>();
	private final Map<String, Piece> methods = new HashMap<>();
	/** The pages in the list by their name. */
	private final Map<String, Piece> entries = new HashMap<>();
	/** The open tab, one without settings. */
	private String tab = Config.GUIDE;
	private Content content;
	private long priceVersion, profileVersion, gearVersion;
	/** The open page, with its prices. */
	private LiveNote note;
	private int width, height;
	/** The file of the picture that fills the window, or null. */
	private String large;

	GuideView(GuideFolder mining, Path ownMining, GuideFolder foraging, Path ownForaging, GuideFolder combat, Path ownCombat, MoneyTracker money,
			SkyCrypt skyCrypt, Gear gear, Settings settings, Runnable turned) {
		this.gear = gear;
		this.skyCrypt = skyCrypt;
		this.mining = mining;
		this.ownMining = ownMining;
		this.foraging = foraging;
		this.ownForaging = ownForaging;
		this.combat = combat;
		this.ownCombat = ownCombat;
		this.money = money;
		this.settings = settings;
		this.turned = turned;
		shards = new ShardView(money, gear, settings, turned);
		content = mining.content();
		// Then they are ready when the player gets to their tab.
		mining.update(now());
		foraging.update(now());
		combat.update(now());
	}

	/** Where the open tab's pages are. */
	private GuideFolder folder() {
		return tab.equals(Config.FORAGING) ? foraging : tab.equals(Config.COMBAT_GUIDE) ? combat : mining;
	}

	private static long now() {
		return System.nanoTime() / 1_000_000;
	}

	/** Looks for changes. Call this once per frame. @return whether there is something new to lay out */
	boolean update() {
		pictures.tidy();
		folder().update(now());
		money.updateGuidePrices();
		if (tab.equals(Config.SHARDS)) shards.update();
		if (tab.equals(Config.NEXT)) {
			skyCrypt.update(settings.skyCryptKey, Minecraft.getInstance().getUser().getProfileId(), System.currentTimeMillis());
		}
		if (content == folder().content() && priceVersion == money.prices.version() && profileVersion == skyCrypt.version()
				&& gearVersion == gear.version()) return false;
		gearVersion = gear.version();
		profileVersion = skyCrypt.version();
		content = folder().content();
		priceVersion = money.prices.version();
		if (large != null && content.picture(large) == null) large = null;
		return true;
	}

	void close() {
		pictures.close();
	}

	/** The open page, or null for the list. */
	private Page page() {
		return content.page(open.get(tab));
	}

	boolean isPageOpen() {
		return page() != null || tab.equals(Config.SHARDS) && shards.open() != null;
	}

	/** @param name null for the list */
	void open(String name) {
		if (tab.equals(Config.SHARDS)) {
			shards.open(null);
			return;
		}
		open.put(tab, name);
		turned.run();
	}

	// ---- Layout ----

	/**
	 * @param find what to look for among the shards
	 * @return how tall it all is
	 */
	int layOut(String tab, int width, String find) {
		this.tab = tab;
		this.width = width;
		content = folder().content();
		pieces.clear();
		methods.clear();
		entries.clear();
		Page page = page();
		// A page needs a little room below its name.
		height = page == null && !tab.equals(Config.NEXT) && !tab.equals(Config.LOG) ? 0 : 4;
		if (tab.equals(Config.SHARDS)) shards.layOut(this, width, find);
		else if (tab.equals(Config.UPDATES)) layOutPage(GuideText.read(updates()));
		else if (tab.equals(Config.NEXT)) layOutNext();
		else if (tab.equals(Config.LOG)) layOutPage(GuideText.read(money.earnings.shafts.page(settings.npcPrices, settings.money)));
		else if (page == null) layOutList();
		else {
			note = new LiveNote(page.text(), money.prices);
			layOutPage(GuideText.read(note.text));
		}
		return height;
	}

	/** The list of changes that comes with the mod, so every player sees it. */
	static String updates() {
		try (InputStream file = GuideView.class.getResourceAsStream("/glacite/updates.md")) {
			return new String(file.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Puts something next to what is already at this height. {@link #space} goes on below it. */
	void put(int x, int pieceWidth, int pieceHeight, Runnable click, Drawing drawing) {
		pieces.add(new Piece(x, height, pieceWidth, pieceHeight, drawing, click));
	}

	void space(int space) {
		height += space;
	}

	/** Written like a note. */
	void text(String note) {
		layOutPage(GuideText.read(note));
	}

	private void add(int space, int pieceHeight, Runnable click, Drawing drawing) {
		if (!pieces.isEmpty()) height += space;
		pieces.add(new Piece(0, height, width, pieceHeight, drawing, click));
		height += pieceHeight;
	}

	/**
	 * The folder HOTM Trees has a tab of its own. Pages in the folders Normal and Ironman are only for that kind of profile,
	 * all others are for both. A picture that is on a page is not listed again.
	 */
	static List<Page> shown(List<Page> pages, Path folder, String tab, boolean ironman) {
		Path trees = folder.resolve(Config.TREES), other = folder.resolve(ironman ? "Normal" : "Ironman");
		return pages.stream().filter(page -> page.file().startsWith(trees) == tab.equals(Config.TREES) && !page.file().startsWith(other)
				&& (page.picture() == null || pages.stream().noneMatch(note -> note.text().contains(page.picture())))).toList();
	}

	List<Page> pages(boolean ironman) {
		return shown(content.pages(), folder().folder(), tab, ironman);
	}

	private void layOutList() {
		List<Page> pages = pages(settings.guideIronman);
		if (!pages.equals(pages(!settings.guideIronman))) {
			profile("Normal", 0, false);
			profile("Ironman", (width + GAP) / 2, true);
			height += PROFILE_HEIGHT;
		}
		boolean steps = false;
		for (Page page : pages) {
			String picture = page.picture(), step = page.step();
			if (steps && step == null) layOutPage(GuideText.read("## Extras"));
			steps = step != null;
			LiveNote live = new LiveNote(page.text(), money.prices);
			entry(picture == null ? "written_book" : "painting", step, title(page.name()), () -> when(page, live),
					picture == null ? () -> open(page.name()) : () -> large = picture);
			entries.put(page.name(), pieces.getLast());
		}
		if (pages.isEmpty()) {
			layOutPage(GuideText.read("Nothing here yet. Notes (.md) and pictures (.png, .jpg) in the folder below show up here by themselves."));
		}
		Path own = tab.equals(Config.FORAGING) ? ownForaging : tab.equals(Config.COMBAT_GUIDE) ? ownCombat : ownMining;
		boolean builtIn = !folder().folder().equals(own);
		Path home = tab.equals(Config.TREES) && !builtIn ? own.resolve(tab) : own;
		entry("item_frame", null, builtIn ? "Use my own guide" : "Open the folder", () -> builtIn ? "Put your notes in this folder" : "", () -> {
			try {
				Files.createDirectories(home);
				Blaze3D.openPath(home);
			} catch (IOException e) {
				LOGGER.warn("Could not open {}", home, e);
			}
		});
	}

	/** The drill in the player's hand, or else the first one in the inventory. Empty if there is none. */
	private static ItemStack drill() {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) return ItemStack.EMPTY;
		return Stream.concat(Stream.of(player.getMainHandItem()), player.getInventory().getNonEquipmentItems().stream())
				.filter(stack -> !stack.isEmpty() && read(stack).isDrill()).findFirst().orElse(ItemStack.EMPTY);
	}

	private static Profile.Item read(ItemStack stack) {
		return new Profile.Item(AbilityTracker.clean(stack.getHoverName().getString()).toLowerCase(Locale.ROOT), Gear.thing(stack).lore());
	}

	/** The calculator. SkyCrypt wants to be named and linked wherever its data is shown. */
	private void layOutNext() {
		boolean hasKey = !settings.skyCryptKey.isEmpty(), fromSkyCrypt = skyCrypt.profile() != null;
		Profile profile = fromSkyCrypt ? skyCrypt.profile() : gear.profile(settings.guideIronman);
		if (skyCrypt.problem() != null) layOutPage(GuideText.read("> [!warning] No new data\n> " + skyCrypt.problem() + " It tries again every minute.\n"));
		List<String> toOpen = fromSkyCrypt ? List.of() : gear.toOpen();
		if (!toOpen.isEmpty()) {
			layOutPage(GuideText.read("## Open these menus once\n\n" + (profile == null ? "Then this tab says what to get next." : "Until then, things you have may show up as missing.")
					+ " The mod remembers what it sees.\n\n" + toOpen.stream().map(line -> "- " + line + "\n").collect(Collectors.joining())));
		}
		if (!fromSkyCrypt && gear.asksForHotm()) {
			entry("experience_bottle", null, "My HOTM level", () -> gear.ownHotm() == 0 ? "Click to set it" : "" + gear.ownHotm(), gear::nextOwnHotm);
		}
		if (profile != null) {
			Path home = mining.folder();
			note = new LiveNote(Upgrades.page(profile, money.prices, step -> shown(content.pages(), home, Config.GUIDE, profile.ironman).stream()
					.filter(page -> ("Step " + step).equals(page.step())).map(page -> page.step() + ": " + title(page.name()))
					.findFirst().orElse("Step " + step)), money.prices);
			layOutPage(GuideText.read(note.text));
		}
		ItemStack stack = drill();
		layOutPage(GuideText.read(new LiveNote(Upgrades.drillPage(stack.isEmpty() ? null : read(stack), AbilityTracker.clean(stack.getHoverName().getString()),
				profile == null ? settings.guideIronman : profile.ironman, money.prices), money.prices).text));
		layOutPage(GuideText.read(fromSkyCrypt ? "Data from SkyCrypt, read at " + clock(skyCrypt.readAt())
				+ ". This mod is not affiliated with or endorsed by Hypixel or SkyCrypt." : FROM_GAME.formatted(
				gear.profileName().isEmpty() ? "" : " for your profile **" + gear.profileName() + "**", settings.guideIronman ? "Ironman" : "Normal")));
		if (!hasKey) {
			layOutPage(GuideText.read(NO_KEY));
			entry("name_tag", null, "Paste my key", () -> pasteFailed ? "That is no SkyCrypt key" : "From the clipboard", () -> {
				String key = Minecraft.getInstance().keyboardHandler.getClipboard().trim();
				pasteFailed = !SkyCrypt.isKey(key);
				if (pasteFailed) return;
				settings.skyCryptKey = key;
				skyCrypt.restart();
			});
			return;
		}
		entry("ender_eye", null, "Open my SkyCrypt page", () -> "sky.shiiyu.moe",
				() -> Blaze3D.openUri(URI.create("https://sky.shiiyu.moe/stats/" + Minecraft.getInstance().getUser().getProfileId())));
		entry("barrier", null, "Remove my key", () -> "", () -> {
			settings.skyCryptKey = "";
			skyCrypt.restart();
		});
	}
	private static String clock(long time) {
		return DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()))
				.replace('\u202F', ' ');
	}

	/** One of the two buttons above the list. */
	private void profile(String name, int left, boolean ironman) {
		int buttonWidth = (width - GAP) / 2;
		pieces.add(new Piece(left, height, buttonWidth, PROFILE_HEIGHT, (graphics, x, y, hovered) -> {
			boolean chosen = settings.guideIronman == ironman;
			Look.box(graphics, x, y, buttonWidth, PROFILE_HEIGHT, Look.MEDIUM, chosen ? Look.CONTROL : hovered ? Look.CARD_HOVER : Look.CARD);
			Look.centered(graphics, name, x + buttonWidth / 2, y + 6, chosen ? Look.first() : hovered ? Look.TEXT : Look.SOFT, true);
		}, () -> {
			settings.guideIronman = ironman;
			turned.run();
		}));
	}

	/** The name without what the list already says. */
	private static String title(String name) {
		return name.replaceFirst("^(Step \\d+|Extra) - ", "");
	}

	/** @param step stands out before the name, or null */
	private void entry(String icon, String step, String name, Supplier<String> note, Runnable click) {
		int nameX = step == null ? 28 : 34 + Look.width(step, true);
		Identifier texture = Identifier.withDefaultNamespace("textures/item/" + icon + ".png");
		add(GAP, ENTRY_HEIGHT, click, (graphics, x, y, hovered) -> {
			Look.box(graphics, x, y, width, ENTRY_HEIGHT, Look.MEDIUM, hovered ? Look.CARD_HOVER : Look.CARD);
			graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x + 6, y + 4, 0, 0, 16, 16, 16, 16);
			int noteWidth = Look.width(note.get(), false);
			if (step != null) Look.text(graphics, step, x + 28, y + 8, Look.first(), true);
			Look.text(graphics, Look.cut(name, true, width - nameX - PADDING * 2 - noteWidth), x + nameX, y + 8, hovered ? Look.first() : Look.TEXT, true);
			Look.text(graphics, note.get(), x + width - PADDING - noteWidth, y + 8, Look.SOFT, false);
		});
	}

	private void layOutPage(List<Block> blocks) {
		boolean item = false;
		for (Block block : blocks) {
			boolean afterItem = item;
			item = block instanceof Text text && !text.marker().isEmpty();
			// The items of a list stay close together.
			int space = item && afterItem ? 2 : 6;
			switch (block) {
				case Heading heading -> heading(heading);
				case Text text -> {
					Lines lines = new Lines(text, width);
					add(space, lines.height(), null, (graphics, x, y, hovered) -> lines.draw(graphics, x, y));
				}
				case Box box -> box(box.lines().stream().map(line -> new Lines(line, width - PADDING * 2 - 4)).toList());
				case Table table -> table(table.rows());
				case GuideText.Picture picture -> picture(picture.file());
			}
		}
	}

	private static Component styled(List<Span> spans, boolean bold) {
		MutableComponent result = Component.empty();
		for (Span span : spans) result.append(Look.styled(span.text(), bold || span.bold()));
		return result;
	}

	/** Text in lines that fit, behind its dot or number. */
	private static final class Lines {
		final List<FormattedCharSequence> lines;
		final String marker;
		final int markerLeft, left;

		Lines(Text text, int width) {
			marker = text.marker();
			markerLeft = text.indent() * INDENT;
			left = markerLeft + (marker.isEmpty() ? 0 : Math.max(INDENT, Look.width(marker, true) + 4));
			lines = Look.font().split(styled(text.text(), false), Math.max(INDENT, width - left));
		}

		int height() {
			// An empty line in a callout still leaves a gap.
			return lines.isEmpty() ? LINE / 2 : lines.size() * LINE;
		}

		void draw(GuiGraphicsExtractor graphics, int x, int y) {
			if (!marker.isEmpty()) Look.text(graphics, marker, x + markerLeft, y, Look.first(), true);
			drawLines(graphics, lines, x + left, y, Look.TEXT);
		}
	}

	private static void drawLines(GuiGraphicsExtractor graphics, List<FormattedCharSequence> lines, int x, int y, int color) {
		for (int i = 0; i < lines.size(); i++) graphics.text(Look.font(), lines.get(i), x, y + i * LINE, color, false);
	}

	private void heading(Heading heading) {
		List<FormattedCharSequence> lines = Look.font().split(styled(heading.text(), true), width);
		boolean main = heading.level() < 3;
		add(10, lines.size() * LINE + (main ? 3 : 0), null, (graphics, x, y, hovered) -> {
			drawLines(graphics, lines, x, y, main ? Look.first() : Look.second());
			if (main) graphics.fill(x, y + lines.size() * LINE, x + width, y + lines.size() * LINE + 1, Look.CONTROL);
		});
	}

	private void box(List<Lines> box) {
		int boxHeight = box.stream().mapToInt(Lines::height).sum() + PADDING * 2 - 2;
		add(6, boxHeight, null, (graphics, x, y, hovered) -> {
			Look.box(graphics, x, y, width, boxHeight, Look.MEDIUM, Look.CARD);
			graphics.fill(x + 3, y + 5, x + 5, y + boxHeight - 5, Look.first());
			int lineY = y + PADDING;
			for (Lines lines : box) {
				lines.draw(graphics, x + PADDING + 4, lineY);
				lineY += lines.height();
			}
		});
	}

	private void table(List<List<List<Span>>> rows) {
		int columns = rows.stream().mapToInt(List::size).max().orElse(0);
		int[] least = new int[columns], wanted = new int[columns];
		for (int row = 0; row < rows.size(); row++) {
			for (int i = 0; i < rows.get(row).size(); i++) {
				List<Span> cell = rows.get(row).get(i);
				wanted[i] = Math.max(wanted[i], Look.font().width(styled(cell, row == 0)));
				for (Span span : cell) {
					for (String word : span.text().split(" ")) least[i] = Math.max(least[i], Look.width(word, row == 0 || span.bold()));
				}
			}
		}
		boolean folds = tab.equals(Config.GUIDE) && note != null && plain(rows.getFirst()).equals(FOLDS);
		int indent = folds ? ARROW : 0;
		int[] widths = share(least, wanted, width - indent - columns * CELL_PADDING * 2);
		List<List<List<FormattedCharSequence>>> cells = new ArrayList<>();
		int[] heights = new int[rows.size()], full = new int[rows.size()];
		List<List<Lines>> details = new ArrayList<>();
		for (int row = 0; row < rows.size(); row++) {
			List<List<FormattedCharSequence>> line = new ArrayList<>();
			for (int i = 0; i < rows.get(row).size(); i++) {
				line.add(Look.font().split(styled(rows.get(row).get(i), row == 0), widths[i]));
				heights[row] = Math.max(heights[row], line.getLast().size() * LINE + 6);
			}
			cells.add(line);
			String detail = folds && unfolded.contains(plain(rows.get(row))) ? note.details.get(plain(rows.get(row))) : null;
			details.add(detail == null ? List.of() : GuideText.read(detail).stream().filter(Text.class::isInstance)
					.map(text -> new Lines((Text) text, width - indent - PADDING * 2)).toList());
			full[row] = heights[row] + (detail == null ? 0 : details.getLast().stream().mapToInt(text -> text.height() + 2).sum() + PADDING);
		}
		int tableHeight = Arrays.stream(full).sum();
		add(6, tableHeight, null, (graphics, x, y, hovered) -> {
			Look.box(graphics, x, y, width, tableHeight, Look.MEDIUM, Look.CARD);
			int rowY = y;
			for (int row = 0; row < cells.size(); row++) {
				if (row > 0) graphics.fill(x, rowY, x + width, rowY + 1, Look.CONTROL);
				int cellX = x + CELL_PADDING + indent;
				for (int i = 0; i < cells.get(row).size(); i++) {
					drawLines(graphics, cells.get(row).get(i), cellX, rowY + 4, row == 0 ? Look.second() : Look.TEXT);
					cellX += widths[i] + CELL_PADDING * 2;
				}
				int detailY = rowY + heights[row] + 2;
				for (Lines text : details.get(row)) {
					text.draw(graphics, x + PADDING + indent, detailY);
					detailY += text.height() + 2;
				}
				rowY += full[row];
			}
		});
		if (!folds) return;
		int top = height - tableHeight;
		for (int row = 0; row < rows.size(); row++) {
			String name = plain(rows.get(row));
			int rowHeight = heights[row];
			if (row > 0 && note.details.containsKey(name)) {
				methods.put(name, new Piece(0, top, width, rowHeight, (graphics, x, y, hovered) -> {
					if (hovered) graphics.fill(x, y + 1, x + width, y + rowHeight, 0x18FFFFFF);
					arrow(graphics, x + 4, y + 5, unfolded.contains(name), hovered ? Look.first() : Look.SOFT);
				}, () -> {
					if (!unfolded.remove(name)) unfolded.add(name);
				}));
				pieces.add(methods.get(name));
			}
			top += full[row];
		}
	}

	/** What the first cell of a row says. */
	private static String plain(List<List<Span>> row) {
		return row.getFirst().stream().map(Span::text).collect(Collectors.joining());
	}

	/** Points down if open, else to the right. */
	static void arrow(GuiGraphicsExtractor graphics, int x, int y, boolean open, int color) {
		for (int i = 0; i < 4; i++) {
			if (open) graphics.fill(x + i, y + 2 + i, x + 7 - i, y + 3 + i, color);
			else graphics.fill(x + 1 + i, y + i, x + 2 + i, y + 7 - i, color);
		}
	}

	/** Gives every column of a table the room it wants. If there is not enough, the columns with long text get less. */
	static int[] share(int[] least, int[] wanted, int space) {
		int must = Arrays.stream(least).sum(), all = Arrays.stream(wanted).sum();
		int[] widths = new int[least.length];
		for (int i = 0; i < widths.length; i++) {
			if (all <= space) widths[i] = wanted[i] + (space - all) / widths.length;
			else if (must < space) widths[i] = least[i] + (wanted[i] - least[i]) * (space - must) / (all - must);
			else widths[i] = Math.max(1, least[i] * space / Math.max(1, must));
		}
		return widths;
	}

	private void picture(String file) {
		Picture picture = content.picture(file);
		if (picture == null) {
			layOutPage(List.of(new Text(List.of(new Span("Missing picture: " + file, false)), "", 0)));
			return;
		}
		int[] size = fit(picture, width, Integer.MAX_VALUE);
		add(6, size[1], () -> large = file, (graphics, x, y, hovered) -> {
			int left = x + (width - size[0]) / 2;
			pictures.draw(graphics, picture, left, y, size[0], size[1]);
			if (hovered) graphics.outline(left, y, size[0], size[1], Look.first());
		});
	}

	/** Width and height of a picture that has to fit. It never gets bigger than it is. */
	private static int[] fit(Picture picture, int mostWidth, int mostHeight) {
		double scale = 1.0 / Minecraft.getInstance().getWindow().getGuiScale();
		scale = Math.min(scale, Math.min((double) mostWidth / picture.width(), (double) mostHeight / picture.height()));
		return new int[] {Math.max(1, (int) (picture.width() * scale)), Math.max(1, (int) (picture.height() * scale))};
	}

	// ---- Drawing ----

	/** How old a page is, or its prices if it has any. */
	private static String when(Page page, LiveNote note) {
		boolean priced = note.since > 0;
		long time = priced ? note.since : page.version().time(), age = System.currentTimeMillis() - time;
		if (priced && age < LIVE) return "Live prices";
		// A file in the mod has no real date.
		if (!priced && page.file().getFileSystem() != FileSystems.getDefault()) return "";
		String what = priced ? "Prices from " : "Updated ";
		if (age < JUST_NOW) return what + "just now";
		ZonedDateTime at = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault());
		if (!at.toLocalDate().equals(LocalDate.now())) return what + at.format(DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH));
		// Java puts a special narrow space before AM and PM.
		return what + at.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)).replace('\u202F', ' ');
	}

	/** The line above an open page. The mouse is measured from the line's top left. */
	void drawHeading(GuiGraphicsExtractor graphics, int x, int y, int mouseX, int mouseY) {
		Page page = page();
		String name = page == null ? shards.open().name() : page.name(), when = page == null ? "" : when(page, note);
		Look.text(graphics, BACK, x, y, isBack(mouseX, mouseY) ? Look.first() : Look.SOFT, true);
		int nameX = x + Look.width(BACK, true) + 10, whenX = x + width - Look.width(when, false);
		Look.text(graphics, Look.cut(name, true, whenX - 8 - nameX), nameX, y, Look.TEXT, true);
		Look.text(graphics, when, whenX, y, Look.SOFT, false);
	}

	/** Whether this place on the line above an open page is the way back to the list. */
	boolean isBack(double x, double y) {
		return x >= -4 && x < Look.width(BACK, true) + 5 && y >= -4 && y < LINE + 2;
	}

	/** Only what is between the top and the bottom can be seen. */
	void draw(GuiGraphicsExtractor graphics, int x, int y, int top, int bottom, int mouseX, int mouseY) {
		for (Piece piece : pieces) {
			int at = y + piece.y;
			if (at >= bottom || at + piece.height <= top) continue;
			boolean hovered = piece.click != null && mouseY >= top && mouseY < bottom && over(piece, mouseX - x, mouseY - y);
			piece.drawing.draw(graphics, x + piece.x, at, hovered);
		}
	}

	private boolean over(Piece piece, double x, double y) {
		return x >= piece.x && x < piece.x + piece.width && y >= piece.y && y < piece.y + piece.height;
	}

	/** @param x from the left of the page, like y from its top */
	boolean click(double x, double y) {
		for (Piece piece : pieces) {
			if (piece.click == null || !over(piece, x, y)) continue;
			// This may lay the page out again.
			piece.click.run();
			return true;
		}
		return false;
	}

	// ---- One picture over the whole window ----

	boolean isLarge() {
		return large != null;
	}

	void closeLarge() {
		large = null;
	}

	void drawLarge(GuiGraphicsExtractor graphics, int screenWidth, int screenHeight) {
		Picture picture = content.picture(large);
		int[] size = fit(picture, screenWidth - LARGE_MARGIN * 2, screenHeight - LARGE_MARGIN - LARGE_FOOTER);
		graphics.fill(0, 0, screenWidth, screenHeight, 0xE6000000);
		pictures.draw(graphics, picture, (screenWidth - size[0]) / 2, Math.max(LARGE_MARGIN, (screenHeight - LARGE_FOOTER - size[1]) / 2), size[0], size[1]);
		Look.centered(graphics, "Click to close", screenWidth / 2, screenHeight - LARGE_FOOTER + 3, Look.SOFT, false);
	}

	// ---- For the in-game test ----

	Content content() {
		return content;
	}

	LiveNote note() {
		return note;
	}

	/** The middle of a page's entry in the list, from the top left of the list. */
	int[] entry(String name) {
		if (!entries.containsKey(name)) throw new IllegalArgumentException(name + " is not in " + entries.keySet());
		return middle(entries.get(name));
	}

	int[] last() {
		return middle(pieces.getLast());
	}

	int[] piece(int number) {
		return middle(pieces.get(number));
	}

	int[] profile(boolean ironman) {
		return middle(pieces.get(ironman ? 1 : 0));
	}

	/** The middle of a method's row in the open page. */
	int[] method(String name) {
		return middle(methods.get(name));
	}

	boolean isUnfolded(String method) {
		return unfolded.contains(method);
	}

	private static int[] middle(Piece piece) {
		return new int[] {piece.x + piece.width / 2, piece.y + piece.height / 2};
	}
}
