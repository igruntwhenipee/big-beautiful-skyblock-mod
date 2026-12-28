package bbsm;

import bbsm.GuideFolder.Content;
import bbsm.GuideFolder.Page;
import bbsm.NextBest.Skill;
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
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The tabs with guides: a list of the guide's pages, or the page that is open. {@link SettingsScreen} does the scrolling. */
final class GuideView {
	private static final Logger LOGGER = LoggerFactory.getLogger(Look.ID);
	private static final String BACK = "< Back";
	/** The thin line below a word that can be explained. */
	private static final int EXPLAINED = 0xB3FFFFFF;
	static final int LINE = 11;
	private static final int PADDING = 8, INDENT = 10;
	private static final int ENTRY_HEIGHT = 24, PROFILE_HEIGHT = 20, FLOORS_HEIGHT = 34, GAP = 4;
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

	/** A word to explain, by its place in a line. */
	private record Mark(int x, int width, Words.Word word) {}

	private static final Map<FormattedCharSequence, List<Mark>> marks = new IdentityHashMap<>();
	/** Where the mouse is, or outside of everything. And the word it is on, or null. */
	private static int pointerX, pointerY;
	private static Words.Word pointed;
	/** The words with a line since the last heading. Null where nothing is explained. */
	private Set<Words.Word> explained = new HashSet<>();

	private final GuideFolder mining;
	/** The guides of the other tabs. */
	private final Map<String, GuideFolder> others;
	/** The folders to open. The guides that come with the mod are not in them. */
	private final Path ownMining;
	private final Map<String, Path> ownOthers;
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

			The mod looks at the menus you open and remembers them on this computer%s. It sends them to nobody.

			- **Got something new?** Put it on, carry it, or open its menu again.
			- Open your wardrobe, equipment sets, ender chest and backpacks once, then the mod knows what is in them. It can't see into other chests.
			- You play **%s**. You can change that at the top of this page.
			""";
	private static final String NO_KEY = """
			## SkyCrypt (you don't need this)

			SkyCrypt is a website that shows SkyBlock players. With a free key from sky.shiiyu.moe, this page can look you up there, so you don't have to open \
			your menus. It then tells SkyCrypt which player you are. The key stays on this computer. It is like a password, so never show it to anybody.
			""";

	private final SlayerTracker slayer;
	private boolean pasteFailed;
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

	GuideView(GuideFolder mining, Path ownMining, Map<String, GuideFolder> others, Map<String, Path> ownOthers, MoneyTracker money,
			SkyCrypt skyCrypt, Gear gear, SlayerTracker slayer, Settings settings, Runnable turned) {
		this.gear = gear;
		this.slayer = slayer;
		this.skyCrypt = skyCrypt;
		this.mining = mining;
		this.ownMining = ownMining;
		this.others = others;
		this.ownOthers = ownOthers;
		this.money = money;
		this.settings = settings;
		this.turned = turned;
		shards = new ShardView(money, gear, settings, turned);
		content = mining.content();
		// Then they are ready when the player gets to their tab.
		mining.update(now());
		others.values().forEach(folder -> folder.update(now()));
	}

	/** Where the open tab's pages are. */
	private GuideFolder folder() {
		Skill skill = Skill.of(tab);
		return others.getOrDefault(skill == null ? tab : skill.guide, mining);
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
		if (Config.NEXTS.contains(tab)) {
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
		explained = tab.equals(Config.WORDS) ? null : new HashSet<>();
		Page page = page();
		// A page needs a little room below its name.
		height = page == null && !Config.NEXTS.contains(tab) && !tab.equals(Config.LOG) && !tab.equals(Config.DROPS) ? 0 : 4;
		if (tab.equals(Config.SHARDS)) shards.layOut(this, width, find);
		else if (tab.equals(Config.UPDATES)) layOutPage(GuideText.read(updates()));
		else if (tab.equals(Config.WORDS)) layOutPage(GuideText.read(Words.page()));
		else if (Config.NEXTS.contains(tab)) layOutNext(Skill.of(tab));
		else if (tab.equals(Config.LOG)) layOutPage(GuideText.read(money.earnings.shafts.page(settings.npcPrices, settings.money)));
		else if (tab.equals(Config.DROPS)) layOutPage(GuideText.read(DungeonDrops.page(money.prices)));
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
			entry(picture == null ? book() : "picture", step, title(page.name()), () -> when(page, live),
					picture == null ? () -> open(page.name()) : () -> large = picture);
			entries.put(page.name(), pieces.getLast());
		}
		if (pages.isEmpty()) {
			layOutPage(GuideText.read("Nothing here yet. Put notes (.md) or pictures (.png, .jpg) in the folder below, and they show up here."));
		}
		Path own = ownOthers.getOrDefault(tab, ownMining);
		boolean builtIn = !folder().folder().equals(own);
		Path home = tab.equals(Config.TREES) && !builtIn ? own.resolve(tab) : own;
		entry("folder", null, builtIn ? "Write my own guide" : "Open my folder", () -> builtIn ? "Opens a folder" : "", () -> {
			try {
				Files.createDirectories(home);
				Blaze3D.openPath(home);
			} catch (IOException e) {
				LOGGER.warn("Could not open {}", home, e);
			}
		});
	}

	/** The open tab's own book. */
	private String book() {
		return switch (tab) {
			case Config.FORAGING -> "book_green";
			case Config.COMBAT_GUIDE -> "book_red";
			case Config.DUNGEON_GUIDE, Config.ADG -> "book_purple";
			default -> "book_mining";
		};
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

	/** The name of a step in the open tab's guide. */
	private String step(int step, boolean ironman) {
		Skill skill = Skill.of(tab);
		return shown(content.pages(), folder().folder(), skill == null ? Config.GUIDE : skill.guide, ironman).stream()
				.filter(page -> ("Step " + step).equals(page.step())).map(page -> page.step() + ": " + title(page.name()))
				.findFirst().orElse("Step " + step);
	}

	private int slayerLevel(String name) {
		SlayerTracker.Boss boss = SlayerTracker.Boss.of(name);
		SlayerTracker.Level level = boss == null ? null : slayer.level(boss);
		return level == null ? -1 : level.level();
	}

	/**
	 * The calculator. SkyCrypt wants to be named and linked wherever its data is shown.
	 *
	 * @param skill null for mining
	 */
	private void layOutNext(Skill opened) {
		Skill skill = opened == Skill.DUNGEONS && settings.upgradeMaster ? Skill.MASTER : opened;
		boolean hasKey = !settings.skyCryptKey.isEmpty(), fromSkyCrypt = skyCrypt.profile() != null;
		Profile profile = fromSkyCrypt ? skyCrypt.profile() : skill == null ? gear.profile(settings.guideIronman) : gear.anyProfile(settings.guideIronman);
		if (opened == Skill.DUNGEONS) {
			floors("Regular", "Floors 1 to 7", 0, false);
			floors("Master Mode", "M1 to M7", (width + GAP) / 2, true);
			height += FLOORS_HEIGHT + GAP;
		}
		if (opened == Skill.COMBAT) fights();
		if (!fromSkyCrypt) {
			profile("Normal", 0, false);
			profile("Ironman", (width + GAP) / 2, true);
			height += PROFILE_HEIGHT;
		}
		if (opened == Skill.DUNGEONS) {
			entry("people", null, "My class", () -> NextBest.CLASSES.get(settings.upgradeClass) + ", click to change", () -> {
				settings.upgradeClass = (settings.upgradeClass + 1) % NextBest.CLASSES.size();
				turned.run();
			});
		}
		if (skyCrypt.problem() != null) layOutPage(GuideText.read("> [!warning] No new data\n> " + skyCrypt.problem() + " It tries again every minute.\n"));
		List<String> toOpen = fromSkyCrypt ? List.of() : skill == null ? gear.toOpen() : gear.toOpen(skill.menus);
		if (!toOpen.isEmpty()) {
			layOutPage(GuideText.read("## Open these menus once\n\n" + (profile == null ? "Then this page tells you what to get next." : "Until you do, it may say you are missing things you already have.")
					+ " The mod remembers what it sees.\n\n" + toOpen.stream().map(line -> "- " + line + "\n").collect(Collectors.joining())));
		}
		if (skill == null && !fromSkyCrypt && gear.asksForHotm()) {
			entry("flask", null, "My HOTM level", () -> gear.ownHotm() == 0 ? "Click to choose" : "" + gear.ownHotm(), gear::nextOwnHotm);
		}
		if (profile != null) {
			note = new LiveNote(skill == null ? Upgrades.page(profile, money.prices, step -> step(step, profile.ironman))
					: NextBest.page(skill, profile, skill == Skill.COMBAT ? settings.upgradeFight : settings.upgradeClass, this::slayerLevel, money.prices, step -> step(step, profile.ironman)), money.prices);
			layOutPage(GuideText.read(note.text));
		}
		if (skill == null) {
			ItemStack stack = drill();
			layOutPage(GuideText.read(new LiveNote(Upgrades.drillPage(stack.isEmpty() ? null : read(stack), AbilityTracker.clean(stack.getHoverName().getString()),
					profile == null ? settings.guideIronman : profile.ironman, money.prices), money.prices).text));
		}
		layOutPage(GuideText.read(fromSkyCrypt ? "Data from SkyCrypt, read at " + clock(skyCrypt.readAt())
				+ ". This mod is not affiliated with or endorsed by Hypixel or SkyCrypt." : FROM_GAME.formatted(
				gear.profileName().isEmpty() ? "" : " for your profile **" + gear.profileName() + "**", settings.guideIronman ? "Ironman" : "Normal")));
		if (!hasKey) {
			layOutPage(GuideText.read(NO_KEY));
			entry("key", null, "Paste my key", () -> pasteFailed ? "That is not a SkyCrypt key" : "Copy it first, then click", () -> {
				String key = Minecraft.getInstance().keyboardHandler.getClipboard().trim();
				pasteFailed = !SkyCrypt.isKey(key);
				if (pasteFailed) return;
				settings.skyCryptKey = key;
				skyCrypt.restart();
			});
			return;
		}
		entry("link", null, "Open my SkyCrypt page", () -> "sky.shiiyu.moe",
				() -> Blaze3D.openUri(URI.create("https://sky.shiiyu.moe/stats/" + Minecraft.getInstance().getUser().getProfileId())));
		entry("trash", null, "Remove my key", () -> "", () -> {
			settings.skyCryptKey = "";
			skyCrypt.restart();
		});
	}
	private static String clock(long time) {
		return DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()))
				.replace('\u202F', ' ');
	}

	/** One of the two big buttons above everything else on the page of dungeon upgrades. */
	private void floors(String name, String under, int left, boolean master) {
		int buttonWidth = (width - GAP) / 2;
		pieces.add(new Piece(left, height, buttonWidth, FLOORS_HEIGHT, (graphics, x, y, hovered) -> {
			boolean chosen = settings.upgradeMaster == master;
			Look.frame(graphics, x, y, buttonWidth, FLOORS_HEIGHT, Look.MEDIUM, chosen ? Look.CONTROL : hovered ? Look.CARD_HOVER : Look.CARD, chosen ? Look.first() : Look.CARD_EDGE);
			Look.centered(graphics, name, x + buttonWidth / 2, y + 8, chosen ? Look.first() : hovered ? Look.TEXT : Look.SOFT, true);
			Look.centered(graphics, under, x + buttonWidth / 2, y + 21, Look.SOFT, false);
		}, () -> {
			settings.upgradeMaster = master;
			turned.run();
		}));
	}

	/** The buttons above the combat upgrades, one for each thing to fight. */
	private void fights() {
		int columns = 4, buttonWidth = (width - GAP * (columns - 1)) / columns;
		for (Fight fight : Fight.values()) {
			int i = fight.ordinal();
			pieces.add(new Piece(i % columns * (buttonWidth + GAP), height + i / columns * PROFILE_HEIGHT, buttonWidth, PROFILE_HEIGHT - GAP, (graphics, x, y, hovered) -> {
				boolean chosen = settings.upgradeFight == i;
				Look.frame(graphics, x, y, buttonWidth, PROFILE_HEIGHT - GAP, Look.MEDIUM, chosen ? Look.CONTROL : hovered ? Look.CARD_HOVER : Look.CARD, chosen ? Look.first() : Look.CARD_EDGE);
				Look.centered(graphics, fight.title, x + buttonWidth / 2, y + (PROFILE_HEIGHT - GAP - 8) / 2, chosen ? Look.first() : hovered ? Look.TEXT : Look.SOFT, true);
			}, () -> {
				settings.upgradeFight = i;
				turned.run();
			}));
		}
		height += (Fight.values().length + columns - 1) / columns * PROFILE_HEIGHT + GAP;
	}

	/** One of the two buttons above the list. */
	private void profile(String name, int left, boolean ironman) {
		int buttonWidth = (width - GAP) / 2;
		pieces.add(new Piece(left, height, buttonWidth, PROFILE_HEIGHT, (graphics, x, y, hovered) -> {
			boolean chosen = settings.guideIronman == ironman;
			Look.frame(graphics, x, y, buttonWidth, PROFILE_HEIGHT, Look.MEDIUM, chosen ? Look.CONTROL : hovered ? Look.CARD_HOVER : Look.CARD, chosen ? Look.first() : Look.CARD_EDGE);
			Look.centered(graphics, name, x + buttonWidth / 2, y + 6, chosen || hovered ? Look.TEXT : Look.SOFT, true);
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
		int nameX = 28;
		String number = step == null ? "" : step.replaceAll("\\D", "");
		add(GAP, ENTRY_HEIGHT, click, (graphics, x, y, hovered) -> {
			Look.card(graphics, x, y, width, ENTRY_HEIGHT, hovered ? 1 : 0);
			if (number.isEmpty()) Look.icon(graphics, icon, x + 6, y + 4, 16);
			else {
				Look.number(graphics, number, x + 6, y + 4);
			}
			int noteWidth = Look.width(note.get(), false);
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
				case Heading heading -> {
					if (explained != null) explained.clear();
					heading(heading);
				}
				case Text text -> {
					Lines lines = new Lines(text, width, explained);
					add(space, lines.height(), null, (graphics, x, y, hovered) -> lines.draw(graphics, x, y));
				}
				case Box box -> box(box.lines().stream().map(line -> new Lines(line, width - PADDING * 2 - 4, explained)).toList());
				case Table table -> table(table.rows());
				case GuideText.Picture picture -> picture(picture.file());
			}
		}
	}

	/** @param explained the words that don't need explaining anymore, or null to explain none */
	private static Component styled(List<Span> spans, boolean bold, Set<Words.Word> explained) {
		MutableComponent result = Component.empty();
		for (Span span : spans) {
			Function<String, MutableComponent> style = part -> bold ? Look.styled(part, true) : Look.reading(part, span.bold());
			result.append(explained == null ? style.apply(span.text()) : Words.marked(span.text(), explained, style));
		}
		return result;
	}

	/** Text in lines that fit, behind its dot or number. */
	private static final class Lines {
		final List<FormattedCharSequence> lines;
		final String marker;
		final int markerLeft, left;

		Lines(Text text, int width, Set<Words.Word> explained) {
			marker = text.marker();
			markerLeft = text.indent() * INDENT;
			left = markerLeft + (marker.isEmpty() ? 0 : Math.max(INDENT, Look.width(marker, true) + 4));
			lines = Look.font().split(styled(text.text(), false, explained), Math.max(INDENT, width - left));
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

	static void drawLines(GuiGraphicsExtractor graphics, List<FormattedCharSequence> lines, int x, int y, int color) {
		for (int i = 0; i < lines.size(); i++) {
			int top = y + i * LINE;
			graphics.text(Look.font(), lines.get(i), x, top, color, false);
			for (Mark mark : marks.computeIfAbsent(lines.get(i), GuideView::marks)) {
				boolean on = pointerX >= x + mark.x && pointerX < x + mark.x + mark.width && pointerY >= top - 1 && pointerY < top + LINE - 1;
				graphics.fill(x + mark.x, top + 9, x + mark.x + mark.width, top + 10, on ? Look.first() : EXPLAINED);
				if (on) pointed = mark.word;
				if (shownMark == null) shownMark = new int[] {x + mark.x + mark.width / 2, top + 4};
			}
		}
	}

	/** Finds the words {@link Words#marked} left its name on. */
	private static List<Mark> marks(FormattedCharSequence line) {
		record Letter(Style style, int code) {}
		List<Letter> letters = new ArrayList<>();
		line.accept((index, style, code) -> letters.add(new Letter(style, code)));
		List<Mark> found = new ArrayList<>();
		for (int i = 0; i < letters.size(); i++) {
			String form = letters.get(i).style.getInsertion();
			Words.Word word = Words.find(form);
			if (word == null) continue;
			int from = i;
			while (i + 1 < letters.size() && form.equals(letters.get(i + 1).style.getInsertion())) i++;
			int start = width(letters.subList(0, from).stream().map(letter -> FormattedCharSequence.codepoint(letter.code, letter.style)).toList());
			int end = width(letters.subList(0, i + 1).stream().map(letter -> FormattedCharSequence.codepoint(letter.code, letter.style)).toList());
			found.add(new Mark(start, end - start, word));
		}
		return found;
	}

	private static int width(List<FormattedCharSequence> letters) {
		return Look.font().width(FormattedCharSequence.fromList(letters));
	}

	/** Call this before drawing. @param x where the mouse is, or -1 if nothing should be explained */
	static void point(int x, int y) {
		pointerX = x;
		pointerY = y;
		pointed = null;
	}

	static void forgetMarks() {
		marks.clear();
	}

	static Words.Word pointed() {
		return pointed;
	}

	/** The word at the mouse on a small card next to it. */
	static void drawPointed(GuiGraphicsExtractor graphics, int screenWidth, int screenHeight) {
		if (pointed == null) return;
		List<FormattedCharSequence> lines = Look.font().split(Look.styled(pointed.meaning(), false), Math.min(190, screenWidth - 30));
		int wide = Look.width(pointed.name(), true);
		for (FormattedCharSequence line : lines) wide = Math.max(wide, Look.font().width(line));
		int cardWidth = wide + PADDING * 2, cardHeight = PADDING * 2 + 12 + lines.size() * LINE - 2;
		int x = Math.clamp(pointerX - cardWidth / 2, 4, Math.max(4, screenWidth - cardWidth - 4));
		int y = pointerY + 12 + cardHeight < screenHeight ? pointerY + 12 : Math.max(4, pointerY - cardHeight - 8);
		Look.frame(graphics, x - 1, y - 1, cardWidth + 2, cardHeight + 2, Look.LARGE, Look.RAIL, Look.first());
		Look.text(graphics, pointed.name(), x + PADDING, y + PADDING, Look.first(), true);
		for (int i = 0; i < lines.size(); i++) graphics.text(Look.font(), lines.get(i), x + PADDING, y + PADDING + 12 + i * LINE, Look.TEXT, false);
	}

	private void heading(Heading heading) {
		List<FormattedCharSequence> lines = Look.font().split(styled(heading.text(), true, null), width);
		boolean main = heading.level() < 3;
		add(10, lines.size() * LINE + (main ? 3 : 0), null, (graphics, x, y, hovered) -> {
			drawLines(graphics, lines, x, y, main ? Look.first() : Look.second());
			if (main) graphics.fill(x, y + lines.size() * LINE, x + width, y + lines.size() * LINE + 1, Look.CONTROL);
		});
	}

	private void box(List<Lines> box) {
		int boxHeight = box.stream().mapToInt(Lines::height).sum() + PADDING * 2 - 2;
		add(6, boxHeight, null, (graphics, x, y, hovered) -> {
			Look.card(graphics, x, y, width, boxHeight, 0);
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
				wanted[i] = Math.max(wanted[i], Look.font().width(styled(cell, row == 0, null)));
				for (Span span : cell) {
					for (String word : span.text().split(" ")) least[i] = Math.max(least[i], Look.font().width(row == 0 ? Look.styled(word, true) : Look.reading(word, span.bold())));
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
				line.add(Look.font().split(styled(rows.get(row).get(i), row == 0, explained), widths[i]));
				heights[row] = Math.max(heights[row], line.getLast().size() * LINE + 6);
			}
			cells.add(line);
			String detail = folds && unfolded.contains(plain(rows.get(row))) ? note.details.get(plain(rows.get(row))) : null;
			details.add(detail == null ? List.of() : GuideText.read(detail).stream().filter(Text.class::isInstance)
					.map(text -> new Lines((Text) text, width - indent - PADDING * 2, explained)).toList());
			full[row] = heights[row] + (detail == null ? 0 : details.getLast().stream().mapToInt(text -> text.height() + 2).sum() + PADDING);
		}
		int tableHeight = Arrays.stream(full).sum();
		add(6, tableHeight, null, (graphics, x, y, hovered) -> {
			Look.card(graphics, x, y, width, tableHeight, 0);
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

	/** The middle of an explained word on the screen, for the in-game test. Set it to null to get a new one. */
	static int[] shownMark;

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
