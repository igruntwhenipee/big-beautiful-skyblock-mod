package bbsm;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;

/** Everything on the settings screen. To add a setting, add it to a category here. */
final class Config {
	/** The categories without settings. {@link GuideView} shows them. */
	/** Behind the skill in the name of every upgrade tab. */
	static final String NEXT_BEST = " Next Best Upgrade";
	static final String NEXT = "Mining" + NEXT_BEST, NEXT_FORAGING = "Foraging" + NEXT_BEST, NEXT_COMBAT = "Combat" + NEXT_BEST, NEXT_DUNGEONS = "Dungeon" + NEXT_BEST;
	static final String GUIDE = "Mining Guide", TREES = "HOTM Trees", LOG = "Mineshaft Log",
			FORAGING = "Foraging Guide", TREE_ROUTE = "Tree Route", SHARDS = "Shard Fusion", COMBAT_GUIDE = "Combat Guide", SLAYER = "Slayer",
			DUNGEON_GUIDE = "Floor Guide", DROPS = "Best Drops", ADG = "ADG", ADG_LINE = "ADG Line", TIMERS = "Boss Timers", TERMINALS = "Terminals", UPDATES = "Updates", WORDS = "Hard Words";
	/** The guides besides the mining guide, and their folders in the mod. */
	static final Map<String, String> GUIDES = Map.of(FORAGING, "foraging", COMBAT_GUIDE, "combat", DUNGEON_GUIDE, "dungeons", ADG, "adg");

	/** A fold-out on the left, and the tabs in it. They follow each other in {@link #of}. */
	record Fold(String name, String icon, List<String> tabs) {}

	static final String MINING = "Mining Utils", GALATEA = "Galatea", COMBAT = "Combat", DUNGEONS = "Dungeons", UPGRADES = "Upgrades";
	static final List<String> NEXTS = List.of(NEXT, NEXT_FORAGING, NEXT_COMBAT, NEXT_DUNGEONS);
	static final List<Fold> FOLDS = List.of(
			new Fold(MINING, "pickaxe", List.of(GUIDE, TREES, LOG, "Lines", "Tunnels", "Mineshafts", "Dwarven", "Ability", "Money")),
			new Fold(GALATEA, "tree", List.of(FORAGING, TREE_ROUTE, SHARDS)),
			new Fold(COMBAT, "sword", List.of(COMBAT_GUIDE, SLAYER)),
			new Fold(DUNGEONS, "door", List.of(DUNGEON_GUIDE, DROPS, ADG, ADG_LINE, TIMERS, TERMINALS)),
			new Fold(UPGRADES, "up", NEXTS));

	/** One stop of the tutorial. */
	record Tip(String tab, String text) {}

	static final List<Tip> TUTORIAL = List.of(
			new Tip("General", "Hi! Everything in this mod is on this screen. Type /bbsm in the chat to open it. The tabs are on the left. Click Next to see what each one does."),
			new Tip(WORDS, "You don't know a word? If it has a line below it, point at it with your mouse, and it is explained. This page has all of them. Big numbers are short: 10k is 10 thousand, 1.5M is one and a half million."),
			new Tip(GUIDE, "Everything for mining is under Mining Utils. This guide takes you from the start to the very best gear. Do step 1, then step 2, and so on. Pick Ironman only if you play Ironman."),
			new Tip(TREES, "These pictures show which perks to unlock, and in which order. Follow the numbers. Click a picture to make it big."),

			new Tip(LOG, "A list of all mineshafts you went into. It shows which kind makes you the most coins."),
			new Tip("Lines", "In the game, a line shows you where to go. Here you can change its color, how thick it is and how it moves."),
			new Tip("Tunnels", "In the Glacite Tunnels, the line goes to tungsten first. When your pickaxe power is ready, it goes to glacite. Use your power there!"),
			new Tip("Mineshafts", "When you go into a mineshaft, big letters tell you to mine it or to skip it. Then the line goes to every spot where a corpse can be."),
			new Tip("Dwarven", "When you stand at mithril or titanium, one block is marked. Mine that one, it gets you the most."),
			new Tip("Ability", "Your pickaxe has a special power. After you use it, you have to wait. This bar fills up while you wait, and big letters tell you when it is ready."),
			new Tip("Money", "This box shows how many coins you make in an hour. Type /widgets and turn on Stats, then it shows your mining numbers, too."),
			new Tip(FORAGING, "Everything for cutting trees and hunting is under Galatea. This guide starts with your first trees and ends with the very best gear."),
			new Tip(TREE_ROUTE, "On Galatea the line takes you from tree to tree in a big circle. When you get your Tree Gift, it goes to the next tree."),
			new Tip(SHARDS, "Click the shard you want. The mod tells you the cheapest way to get it: buy it, or fuse it from other shards. It shows every step. Use the search box on top to find one."),
			new Tip(COMBAT_GUIDE, "Everything for fighting is under Combat. This guide goes through the slayer bosses one by one: what to wear, what the boss does, and when you are ready for the next."),
			new Tip(SLAYER, "This box comes up while you do a slayer. It shows how many bosses, coins and hours you need for your next level."),
			new Tip(DUNGEON_GUIDE, "Everything for the Catacombs is under Dungeons. Start with step 1 before your first run. Every step tells you what to wear and how to beat the boss."),
			new Tip(DROPS, "This page shows how many coins each floor makes in an hour, and which drops are worth the most today."),
			new Tip(ADG, "This is for very good players. On floor 7 every player has their own jobs. Here you see yours, with maps."),
			new Tip(ADG_LINE, "On floor 7 you see your next job, one step at a time, from the first room to the last boss. Turn it off if your party does it another way."),
			new Tip(TIMERS, "In some boss fights you have to do a thing at the right second. A box counts down and tells you when: the pads at Storm, and the Fire Freeze Staff at the Professor."),
			new Tip(TERMINALS, "The terminals on floor 7 turn all black, and only what you have to click is green. You still click everything yourself."),
			new Tip(NEXT, "Under Upgrades you see the next best thing to get for mining. First open the menus it asks for, so it knows what you have."),
			new Tip(NEXT_FORAGING, "The same for cutting trees: axes, armor, pets and shards, the next one on top."),
			new Tip(NEXT_COMBAT, "The same for fighting slayer bosses: swords, armor and healing."),
			new Tip(NEXT_DUNGEONS, "The same for dungeons. Click My class first, because every class needs other gear."),
			new Tip("Look", "Pick the colors you like, and drag the boxes to where you want them. That is all. Have fun!"));

	/** @param icon see {@link Look#icon} */
	record Category(String name, String icon, String help, List<Option> options) {}

	sealed interface Option {
		String name();

		String help();

		/** Whether it still has the value it came with. */
		default boolean isDefault() {
			return true;
		}

		default void reset() {}

		default boolean matches(String search) {
			String text = (name() + " " + help()).toLowerCase(Locale.ROOT);
			for (String word : search.toLowerCase(Locale.ROOT).trim().split("\\s+")) if (!text.contains(word)) return false;
			return true;
		}
	}

	record Toggle(String name, String help, BooleanSupplier value, Consumer<Boolean> change, boolean normal) implements Option {
		@Override
		public boolean isDefault() {
			return value.getAsBoolean() == normal;
		}

		@Override
		public void reset() {
			change.accept(normal);
		}
	}

	record Slider(String name, String help, String unit, int min, int max, int step, IntSupplier value, IntConsumer change,
			int normal) implements Option {
		@Override
		public boolean isDefault() {
			return value.getAsInt() == normal;
		}

		@Override
		public void reset() {
			change.accept(normal);
		}

		double part() {
			return Math.clamp((double) (value.getAsInt() - min) / (max - min), 0, 1);
		}

		void set(double part) {
			long steps = Math.round((max - min) * Math.clamp(part, 0, 1) / step);
			change.accept(Math.clamp(min + steps * step, min, max));
		}
	}

	/** One of a few values. A click goes to the next one. */
	record Choice(String name, String help, List<String> values, IntSupplier value, IntConsumer change, int normal) implements Option {
		@Override
		public boolean isDefault() {
			return value.getAsInt() == normal;
		}

		@Override
		public void reset() {
			change.accept(normal);
		}

		void next(int by) {
			change.accept(Math.floorMod(value.getAsInt() + by, values.size()));
		}
	}

	record Action(String name, String help, String button, Runnable run) implements Option {}

	record Color(String name, String help, IntSupplier value, IntConsumer change, int normal) implements Option {
		@Override
		public boolean isDefault() {
			return value.getAsInt() == normal;
		}

		@Override
		public void reset() {
			change.accept(normal);
		}
	}

	/** Shows what the line looks like. */
	record Preview(String name, String help) implements Option {}

	/** The theme with the player's two colors. One past the last if they made their own. */
	private static int theme(Settings settings) {
		int index = 0;
		for (Look.Theme theme : Look.THEMES) {
			if (theme.first() == settings.firstColor && theme.second() == settings.secondColor) break;
			index++;
		}
		return index;
	}

	private static void setTheme(Settings settings, int index) {
		// "My own" can't be chosen, only made. Coming from the first one, go to the last one.
		int known = index < Look.THEMES.size() ? index : theme(settings) == 0 ? index - 1 : 0;
		settings.firstColor = Look.THEMES.get(known).first();
		settings.secondColor = Look.THEMES.get(known).second();
	}

	/** The picture on top, with the mod's name on it. */
	record Banner(String name, String help) implements Option {
		@Override
		public boolean matches(String search) {
			return false;
		}
	}

	/** Pictures to click, each leads to a tab. */
	record Tiles(String name, String help, List<String> tabs) implements Option {
		@Override
		public boolean matches(String search) {
			return false;
		}
	}

	private Config() {}

	static List<Category> of(GlaciteGuide guide) {
		Settings now = guide.settings(), normal = new Settings(null);
		return List.of(
				new Category("General", "home", "Start here.", List.of(
						new Banner("Banner", ""),
						new Action("Mod tutorial", "New here? This shows you every tab. You can stop any time.", "Start", () -> {
							if (Minecraft.getInstance().gui.screen() instanceof SettingsScreen screen) screen.tutorial(0);
						}),
						new Tiles("Guides", "", List.of(GUIDE, FORAGING, COMBAT_GUIDE, DUNGEON_GUIDE, TREES, SHARDS, ADG, WORDS)),
						new Toggle("Guide lines", "Lines in the game that show you where to mine.",
								() -> now.enabled, on -> now.enabled = on, normal.enabled),
						new Action("Skip this target", "The line goes to the next place. You can also pick a key for this.", "Skip", guide::skip),
						new Action("Keys", "Pick a key to skip, and a key to open this screen.", "Open", () -> {
							Minecraft client = Minecraft.getInstance();
							client.gui.setScreen(new KeyBindsScreen(client.gui.screen(), client.options));
						}))),
				new Category(WORDS, "words", "What do all these words mean?", List.of()),
				new Category(GUIDE, "book_mining", "Start with step 1 and go down the list.", List.of()),
				new Category(TREES, "nodes", "Which perks to unlock. Follow the numbers.", List.of()),

				new Category(LOG, "list", "The mineshafts you went into.", List.of()),
				new Category("Lines", "line", "How the lines in the game look.", List.of(
						new Preview("Preview", ""),
						new Choice("Line style", "Flow moves to where you should go.", List.of("Solid", "Glow", "Dashes", "Flow"),
								() -> now.lineStyle, value -> now.lineStyle = value, normal.lineStyle),
						new Choice("Line colors", "A color for each ore, one color for all, or a rainbow.",
								List.of("By ore", "One color", "Rainbow"), () -> now.lineColors, value -> now.lineColors = value,
								normal.lineColors),
						new Color("Tungsten color", "", () -> now.tungstenColor, value -> now.tungstenColor = value, normal.tungstenColor),
						new Color("Glacite color", "", () -> now.glaciteColor, value -> now.glaciteColor = value, normal.glaciteColor),
						new Color("Gemstone color", "For jade, ruby and all other gems.", () -> now.gemstoneColor, value -> now.gemstoneColor = value,
								normal.gemstoneColor),
						new Color("Corpse color", "", () -> now.corpseColor, value -> now.corpseColor = value, normal.corpseColor),
						new Color("One color", "Only used if Line colors is set to One color.", () -> now.lineColor,
								value -> now.lineColor = value, normal.lineColor),
						new Slider("Line width", "How thick the line is.", "", 1, 15, 1,
								() -> now.lineWidth, value -> now.lineWidth = value, normal.lineWidth),
						new Slider("Line strength", "Lower means you can see through it more.", "%", 20, 100, 5,
								() -> now.lineOpacity, value -> now.lineOpacity = value, normal.lineOpacity),
						new Toggle("Filled markers", "On: marked blocks are colored in. Off: only their edges.",
								() -> now.filledMarkers, on -> now.filledMarkers = on, normal.filledMarkers),
						new Toggle("Labels", "Shows the name of the place and how far away it is.",
								() -> now.labels, on -> now.labels = on, normal.labels),
						new Slider("Label size", "How big those letters are.", "%", 50, 250, 10,
								() -> now.textSize, value -> now.textSize = value, normal.textSize))),
				new Category("Tunnels", "tunnel", "Where the line goes in the Glacite Tunnels.", List.of(
						new Choice("Route", "What to mine while you wait for your pickaxe power.",
								guide.hasJadeRoute() ? List.of("Tungsten", "Jade") : List.of("Tungsten"), () -> now.jadeRoute && guide.hasJadeRoute() ? 1 : 0, value -> guide.setRoute(value == 1),
								normal.jadeRoute ? 1 : 0),
						new Slider("Vein done at", "When this much of a tungsten vein is gone, the line goes to the next one.", "%", 20, 100, 5,
								() -> now.veinPercent, value -> now.veinPercent = value, normal.veinPercent),
						new Slider("Mining Spread", "Helps to pick the best block. You only need this if your tab list doesn't show your Mining Spread.", "",
								0, 2000, 50, () -> now.miningSpread, value -> now.miningSpread = value, normal.miningSpread))),
				new Category("Mineshafts", "cart", "First the corpses, then the gems.", List.of(
						new Toggle("Mine or skip", "Big letters tell you if this mineshaft is worth it.",
								() -> now.shaftText, on -> now.shaftText = on, normal.shaftText),
						new Toggle("Corpse spots", "Marks every place where a corpse can be. You have to look if one is there.",
								() -> now.corpses, on -> now.corpses = on, normal.corpses),
						new Slider("Search range", "How far the line may go to find tungsten.", " blocks", 10, 500, 10,
								() -> now.range, value -> now.range = value, normal.range))),
				new Category("Dwarven", "cube", "Help with mithril and titanium.", List.of(
						new Toggle("Best block", "Marks the best block to mine next to you.",
								() -> now.mithril, on -> now.mithril = on, normal.mithril),
						new Color("Mithril color", "", () -> now.mithrilColor, value -> now.mithrilColor = value, normal.mithrilColor),
						new Color("Titanium color", "", () -> now.titaniumColor, value -> now.titaniumColor = value, normal.titaniumColor))),
				new Category("Ability", "bolt", "The special power of your pickaxe.", List.of(
						new Toggle("Cooldown bar", "Fills up while you wait. The number is how many seconds are left.",
								() -> now.abilityBar, on -> now.abilityBar = on, normal.abilityBar),
						new Toggle("Ready text", "Big letters when you can use your power again.",
								() -> now.readyText, on -> now.readyText = on, normal.readyText),
						new Slider("Bar size", "To move the bar, go to Look and click Move panels.", "%", 50, 200, 10,
								() -> now.barSize, value -> now.barSize = value, normal.barSize),
						new Choice("Bar style", "Minecraft looks like the green XP bar.", List.of("Minecraft", "Smooth"),
								() -> now.smoothBar ? 1 : 0, value -> now.smoothBar = value == 1, normal.smoothBar ? 1 : 0),
						new Color("Bar color", "For the Smooth style.", () -> now.barColor, value -> now.barColor = value, normal.barColor),
						new Color("Ready text color", "", () -> now.readyColor, value -> now.readyColor = value, normal.readyColor),
						new Slider("Ready text size", "How big those letters are.", "%", 100, 400, 50,
								() -> now.readySize, value -> now.readySize = value, normal.readySize))),
				new Category("Money", "coin", "How many coins you make.", List.of(
						new Toggle("Money panel", "A box that shows your coins per hour while you mine.", () -> now.money, on -> now.money = on, normal.money),
						new Choice("Prices", "Bazaar: what other players pay you. NPC: what a shop pays you.",
								List.of("Bazaar", "NPC"), () -> now.npcPrices ? 1 : 0, value -> now.npcPrices = value == 1,
								normal.npcPrices ? 1 : 0),
						new Toggle("Stats and pet", "Shows your mining numbers and your pet. Type /widgets and turn on Stats first.",
								() -> now.moneyStats, on -> now.moneyStats = on, normal.moneyStats),
						new Action("Start over", "Count your coins from zero again.", "Reset", () -> guide.money().reset()))),
				new Category(FORAGING, "book_green", "Start with step 1 and go down the list.", List.of()),
				new Category(TREE_ROUTE, "pin", "A line to the next tree on Galatea.", List.of(
						new Toggle("Tree guide", "The line goes to a tree. When you get your Tree Gift, it goes to the next one.",
								() -> now.trees, on -> now.trees = on, normal.trees),
						new Choice("Moonglade Marsh", "Which trees to cut there. Pick Fig if you have less than 300 Sweep.", List.of("Fig", "Mangrove"),
								() -> now.mangrove ? 1 : 0, value -> now.mangrove = value == 1, normal.mangrove ? 1 : 0),
						new Choice("Route", "Best: a route from a good player, with 20 to 26 trees. Shortest: the mod makes its own round from the trees it knows.", List.of("Best", "Shortest"),
								() -> now.treeRoute ? 0 : 1, value -> now.treeRoute = value == 0, normal.treeRoute ? 0 : 1),
						new Slider("Trees per round", "Only for Shortest. With 17, the first tree has grown back when you are done.", "", 5, 45, 1,
								() -> now.treeRound, value -> now.treeRound = value, normal.treeRound),
						new Color("Tree color", "", () -> now.treeColor, value -> now.treeColor = value, normal.treeColor))),
				new Category(SHARDS, "shard", "Click a shard. See the cheapest way to get it.", List.of()),
				new Category(COMBAT_GUIDE, "book_red", "Start with step 1 and go down the list.", List.of()),
				new Category(SLAYER, "skull", "How far it is to your next slayer level.", List.of(
						new Toggle("Slayer panel", "A box that comes up while you do a slayer. Beat one boss, then it knows your level.",
								() -> now.slayer, on -> now.slayer = on, normal.slayer),
						new Action("Count from zero", "Count your bosses per hour again. Good after you got better gear.", "Reset", () -> guide.slayer().reset()))),
				new Category(DUNGEON_GUIDE, "book_purple", "Start with step 1 and go down the list.", List.of()),
				new Category(DROPS, "chest", "Which dungeon loot is worth the most today.", List.of()),
				new Category(ADG, "people", "Who does what on floor 7. For good players.", List.of()),
				new Category(ADG_LINE, "flag", "Your next job on floor 7, one step at a time.", List.of(
						new Toggle("ADG guide line", "Shows where to go next, and when to leap. Turn it off if your party does it another way.",
								() -> now.adg, on -> now.adg = on, normal.adg),
						new Choice("Class", "Your job in the dungeon. Auto finds it by itself.",
								Stream.concat(Stream.of("Auto"), Stream.of(AdgGuide.Role.values()).map(AdgGuide.Role::label)).toList(),
								() -> now.adgClass, value -> now.adgClass = value, normal.adgClass),

						new Color("ADG line color", "", () -> now.adgColor, value -> now.adgColor = value, normal.adgColor),
						new Action("Skip this step", "Is the line stuck? Click this. Your skip key does the same.", "Skip", guide::skip))),
				new Category(TIMERS, "bolt", "Counts down to the right moment.", List.of(
						new Toggle("Pad timer", "Floor 7 and Master Mode 7: when to stand on the purple and the yellow pad in the Storm fight.",
								() -> now.padTimer, on -> now.padTimer = on, normal.padTimer),
						new Toggle("Fire Freeze timer", "Floor 3 and Master Mode 3: when to use the Fire Freeze Staff, so the Professor is frozen as soon as he comes.",
								() -> now.freezeTimer, on -> now.freezeTimer = on, normal.freezeTimer),
						new Choice("Professor", "Fast: everybody in your party has finished this floor before. Slow: somebody is new, so he talks longer.", List.of("Fast", "Slow"),
								() -> now.freezeSlow ? 1 : 0, value -> now.freezeSlow = value == 1, normal.freezeSlow ? 1 : 0))),
				new Category(TERMINALS, "cube", "Makes the terminals on floor 7 easy to see.", List.of(
						new Toggle("Simple terminals", "All black, and only what you have to click is green. It never clicks for you, and it can't stop a wrong click.",
								() -> now.terminals, on -> now.terminals = on, normal.terminals),
						new Color("Click color", "The color of what you have to click.", () -> now.terminalColor, value -> now.terminalColor = value, normal.terminalColor))),
				new Category(NEXT, "pickaxe", "What to get next to mine better.", List.of()),
				new Category(NEXT_FORAGING, "tree", "What to get next to cut trees better.", List.of()),
				new Category(NEXT_COMBAT, "sword", "What to get next to fight better.", List.of()),
				new Category(NEXT_DUNGEONS, "door", "What to get next for dungeons.", List.of()),
				new Category("Look", "brush", "Make the mod look how you like it.", List.of(
						new Choice("Theme", "The colors of the mod.",
								Stream.concat(Look.THEMES.stream().map(Look.Theme::name), Stream.of("My own")).toList(),
								() -> theme(now), value -> setTheme(now, value), 0),
						new Color("Main color", "Pick your own color here.", () -> now.firstColor,
								value -> now.firstColor = value, normal.firstColor),
						new Color("Second color", "", () -> now.secondColor, value -> now.secondColor = value, normal.secondColor),
						new Choice("Font", "What the letters look like.", List.of("Pixel", "Smooth", "Minecraft"), () -> now.font,
								value -> now.font = value, normal.font),
						new Toggle("Pixel corners", "Little steps at the corners of every box.", () -> now.roundCorners, on -> now.roundCorners = on, normal.roundCorners),
						new Slider("Panel background", "How dark the boxes in the game are.", "%", 0, 100, 5,
								() -> now.panelOpacity, value -> now.panelOpacity = value, normal.panelOpacity),
						new Slider("Panel size", "How big the boxes in the game are.", "%", 70, 200, 10,
								() -> now.panelSize, value -> now.panelSize = value, normal.panelSize),
						new Action("Move panels", "Drag the boxes to where you want them.", "Move", () -> {
							Minecraft client = Minecraft.getInstance();
							client.gui.setScreen(new MovePanelsScreen(guide, client.gui.screen()));
						}),
						new Action("Reset places", "Puts all boxes and the power bar back where they were at first.", "Reset", () -> {
							now.panelX = normal.panelX;
							now.panelY = normal.panelY;
							now.moneyX = normal.moneyX;
							now.moneyY = normal.moneyY;
							now.slayerX = normal.slayerX;
							now.slayerY = normal.slayerY;
							now.padX = normal.padX;
							now.padY = normal.padY;
							now.barX = normal.barX;
							now.barY = normal.barY;
						}),
						new Toggle("Info panel", "A box that shows where the line goes and how far it is.",
								() -> now.panel, on -> now.panel = on, normal.panel))),
				new Category(UPDATES, "star", "What is new in the mod.", List.of()));
	}
}