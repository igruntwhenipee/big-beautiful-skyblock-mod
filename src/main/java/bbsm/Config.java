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
	static final String GUIDE = "Mining Guide", TREES = "HOTM Trees", NEXT = "Next Upgrade", LOG = "Mineshaft Log",
			FORAGING = "Foraging Guide", TREE_ROUTE = "Tree Route", SHARDS = "Shard Fusion", COMBAT_GUIDE = "Combat Guide", SLAYER = "Slayer",
			DUNGEON_GUIDE = "Floor Guide", DROPS = "Best Drops", ADG = "ADG", ADG_LINE = "ADG Line", UPDATES = "Updates";
	/** The guides besides the mining guide, and their folders in the mod. */
	static final Map<String, String> GUIDES = Map.of(FORAGING, "foraging", COMBAT_GUIDE, "combat", DUNGEON_GUIDE, "dungeons", ADG, "adg");

	/** A fold-out on the left, and the tabs in it. They follow each other in {@link #of}. */
	record Fold(String name, String icon, List<String> tabs) {}

	static final String MINING = "Mining Utils", GALATEA = "Galatea", COMBAT = "Combat", DUNGEONS = "Dungeons";
	static final List<Fold> FOLDS = List.of(
			new Fold(MINING, "iron_pickaxe", List.of(GUIDE, TREES, NEXT, LOG, "Lines", "Tunnels", "Mineshafts", "Dwarven", "Ability", "Money")),
			new Fold(GALATEA, "iron_axe", List.of(FORAGING, TREE_ROUTE, SHARDS)),
			new Fold(COMBAT, "iron_sword", List.of(COMBAT_GUIDE, SLAYER)),
			new Fold(DUNGEONS, "trial_key", List.of(DUNGEON_GUIDE, DROPS, ADG, ADG_LINE)));

	/** One stop of the tutorial. */
	record Tip(String tab, String text) {}

	static final List<Tip> TUTORIAL = List.of(
			new Tip("General", "Everything is on this screen. Type /bbsm to open it. Here you can switch the guide lines off and set keys."),
			new Tip(GUIDE, "Everything for mining is under Mining Utils. This is the way from zero to max setup, with live prices. Pick Normal or Ironman, then follow the steps."),
			new Tip(TREES, "Which perks to take, for every kind of mining. Click a picture to make it big."),
			new Tip(NEXT, "Open the menus it lists once. After that it says what to get next for your mining."),
			new Tip(LOG, "Remembers every mineshaft you enter and shows which kind pays best for you."),
			new Tip("Lines", "These lines lead you to the next thing to mine. Change their style, color and width here."),
			new Tip("Tunnels", "In the Glacite Tunnels, the line goes to tungsten while your ability recharges, and to glacite when it is ready."),
			new Tip("Mineshafts", "Big text says if a mineshaft is worth mining. The line then goes to the spots where a corpse may be."),
			new Tip("Dwarven", "At a mithril or titanium vein, the block that earns most is marked. Mine that one."),
			new Tip("Ability", "This bar fills up while your pickaxe ability recharges. Text pops up when it is ready."),
			new Tip("Money", "Your coins per hour, counted from what you really get. Type /widgets and turn on Stats to see your speed and Fortune, too."),
			new Tip(FORAGING, "Everything for foraging and hunting is under Galatea. This is the same kind of guide: from The Park to max setup, with live prices."),
			new Tip(TREE_ROUTE, "On Galatea the line leads you around one fixed round of trees. It goes on to the next one when the Tree Gift is in the chat."),
			new Tip(SHARDS, "Click the attribute shard you want. It says if you should buy or fuse it, and shows every step. The search on top finds shards, and a button hides the ones you own."),
			new Tip(COMBAT_GUIDE, "Everything for combat is under Combat. The guide goes through the slayers in order: what you need, what the boss does, and when to go on."),
			new Tip(SLAYER, "This panel shows up during a slayer quest: how many bosses, coins and hours are left to your next slayer level."),
			new Tip(DUNGEON_GUIDE, "Everything for the Catacombs is under Dungeons. From your first run to Master Mode: what to wear, what each boss does, and how to get S+."),
			new Tip(DROPS, "What each floor earns an hour, and which drops are worth the most today. It changes with the prices."),
			new Tip(ADG, "The roles that good floor 7 parties use, explained for every class, with maps."),
			new Tip(ADG_LINE, "At the floor 7 boss, a line leads you through the ADG role of your class, step by step. Switch it off if your party plays another way."),
			new Tip("Look", "Pick a theme, or drag the panels to where you want them. That is all, have fun!"));

	/** @param icon an item of the game, by its texture's name */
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

	private Config() {}

	static List<Category> of(GlaciteGuide guide) {
		Settings now = guide.settings(), normal = new Settings(null);
		return List.of(
				new Category("General", "compass_00", "The guide as a whole.", List.of(
						new Action("Mod tutorial", "A short tour of all the tabs. You can stop it at any time.", "Start", () -> {
							if (Minecraft.getInstance().gui.screen() instanceof SettingsScreen screen) screen.tutorial(0);
						}),
						new Toggle("Guide lines", "The lines and markers in the Glacite Tunnels and mineshafts.",
								() -> now.enabled, on -> now.enabled = on, normal.enabled),
						new Action("Skip this target", "Go to the next one. You can also set a key for this.", "Skip", guide::skip),
						new Action("Keys", "Set keys for skipping and for opening this screen.", "Open", () -> {
							Minecraft client = Minecraft.getInstance();
							client.gui.setScreen(new KeyBindsScreen(client.gui.screen(), client.options));
						}))),
				new Category(GUIDE, "written_book", "Step by step to max setup. The prices update by themselves.", List.of()),
				new Category(TREES, "heart_of_the_sea", "Follow the numbers. Click a picture to make it big.", List.of()),
				new Category(NEXT, "nether_star", "What is missing on your drill, and what to get next.", List.of()),
				new Category(LOG, "map", "Every mineshaft you were in, and which ones pay for you.", List.of()),
				new Category("Lines", "lead", "Make the guide lines yours.", List.of(
						new Preview("Preview", ""),
						new Choice("Line style", "Flow moves toward the target.", List.of("Solid", "Glow", "Dashes", "Flow"),
								() -> now.lineStyle, value -> now.lineStyle = value, normal.lineStyle),
						new Choice("Line colors", "One for each kind of target, the same for all, or a moving rainbow.",
								List.of("By target", "One color", "Rainbow"), () -> now.lineColors, value -> now.lineColors = value,
								normal.lineColors),
						new Color("Tungsten color", "", () -> now.tungstenColor, value -> now.tungstenColor = value, normal.tungstenColor),
						new Color("Glacite color", "", () -> now.glaciteColor, value -> now.glaciteColor = value, normal.glaciteColor),
						new Color("Gemstone color", "Also for the jade route.", () -> now.gemstoneColor, value -> now.gemstoneColor = value,
								normal.gemstoneColor),
						new Color("Corpse color", "", () -> now.corpseColor, value -> now.corpseColor = value, normal.corpseColor),
						new Color("One color", "For every target, if Line colors is set to One color.", () -> now.lineColor,
								value -> now.lineColor = value, normal.lineColor),
						new Slider("Line width", "How thick the guide line is.", "", 1, 15, 1,
								() -> now.lineWidth, value -> now.lineWidth = value, normal.lineWidth),
						new Slider("Line strength", "Lower is more see-through.", "%", 20, 100, 5,
								() -> now.lineOpacity, value -> now.lineOpacity = value, normal.lineOpacity),
						new Toggle("Filled markers", "Off: only the outline of the marked blocks.",
								() -> now.filledMarkers, on -> now.filledMarkers = on, normal.filledMarkers),
						new Toggle("Labels", "The name and distance above a target.",
								() -> now.labels, on -> now.labels = on, normal.labels),
						new Slider("Label size", "", "%", 50, 250, 10,
								() -> now.textSize, value -> now.textSize = value, normal.textSize))),
				new Category("Tunnels", "clay_ball", "Finding mineshafts in the Glacite Tunnels.", List.of(
						new Choice("Route", "Where to go while the ability recharges. Tungsten is one fixed lap past every vein.",
								guide.hasJadeRoute() ? List.of("Tungsten", "Jade") : List.of("Tungsten"), () -> now.jadeRoute && guide.hasJadeRoute() ? 1 : 0, value -> guide.setRoute(value == 1),
								normal.jadeRoute ? 1 : 0),
						new Slider("Vein done at", "Go to the next tungsten vein when this much is mined, by anyone.", "%", 20, 100, 5,
								() -> now.veinPercent, value -> now.veinPercent = value, normal.veinPercent),
						new Slider("Mining Spread", "Picks the best clay to mine. Only used if your tab list does not show the stat.", "",
								0, 2000, 50, () -> now.miningSpread, value -> now.miningSpread = value, normal.miningSpread))),
				new Category("Mineshafts", "minecart", "Corpses first, then the gemstones if there are enough corpses to make it pay.", List.of(
						new Toggle("Mine or skip", "Big text on entering: is this one worth mining, by its gem and corpses?",
								() -> now.shaftText, on -> now.shaftText = on, normal.shaftText),
						new Toggle("Corpse spots", "Mark the places where a corpse may still be.",
								() -> now.corpses, on -> now.corpses = on, normal.corpses),
						new Slider("Search range", "How far away a tungsten vein may be.", " blocks", 10, 500, 10,
								() -> now.range, value -> now.range = value, normal.range))),
				new Category("Dwarven", "prismarine_shard", "Mithril and titanium in the Dwarven Mines.", List.of(
						new Toggle("Best block", "Marks the one block of the vein you stand at that earns most, with your Mining Spread.",
								() -> now.mithril, on -> now.mithril = on, normal.mithril),
						new Color("Mithril color", "", () -> now.mithrilColor, value -> now.mithrilColor = value, normal.mithrilColor),
						new Color("Titanium color", "", () -> now.titaniumColor, value -> now.titaniumColor = value, normal.titaniumColor))),
				new Category("Ability", "diamond_pickaxe", "Your pickaxe ability's cooldown.", List.of(
						new Toggle("Cooldown bar", "Fills up like the experience bar, with the seconds left above it.",
								() -> now.abilityBar, on -> now.abilityBar = on, normal.abilityBar),
						new Toggle("Ready text", "Big gold text for 3 seconds when it is ready.",
								() -> now.readyText, on -> now.readyText = on, normal.readyText),
						new Slider("Bar size", "Drag the bar itself under Look, Move panels.", "%", 50, 200, 10,
								() -> now.barSize, value -> now.barSize = value, normal.barSize),
						new Choice("Bar style", "Minecraft uses the game's own experience bar.", List.of("Minecraft", "Smooth"),
								() -> now.smoothBar ? 1 : 0, value -> now.smoothBar = value == 1, normal.smoothBar ? 1 : 0),
						new Color("Bar color", "For the Smooth style.", () -> now.barColor, value -> now.barColor = value, normal.barColor),
						new Color("Ready text color", "", () -> now.readyColor, value -> now.readyColor = value, normal.readyColor),
						new Slider("Ready text size", "", "%", 100, 400, 50,
								() -> now.readySize, value -> now.readySize = value, normal.readySize))),
				new Category("Money", "gold_ingot", "Coins per hour of what you are mining.", List.of(
						new Toggle("Money panel", "Show it on screen.", () -> now.money, on -> now.money = on, normal.money),
						new Choice("Prices", "Bazaar: selling at once, after tax. NPC: what any shop pays. Also changes what you already earned.",
								List.of("Bazaar", "NPC"), () -> now.npcPrices ? 1 : 0, value -> now.npcPrices = value == 1,
								normal.npcPrices ? 1 : 0),
						new Toggle("Stats and pet", "Read live from your tab list. Turn on Stats there with /widgets.",
								() -> now.moneyStats, on -> now.moneyStats = on, normal.moneyStats),
						new Action("Start over", "Measure your earnings from zero.", "Reset", () -> guide.money().reset()))),
				new Category(FORAGING, "diamond_axe", "Step by step to max setup. The prices update by themselves.", List.of()),
				new Category(TREE_ROUTE, "golden_axe", "The next tree on Galatea.", List.of(
						new Toggle("Tree guide", "The line to the next tree. It goes on when the Tree Gift is in the chat.",
								() -> now.trees, on -> now.trees = on, normal.trees),
						new Choice("Moonglade Marsh", "Below 300 Sweep cut figs. In the Torrhus Canyon it is always helix.", List.of("Fig", "Mangrove"),
								() -> now.mangrove ? 1 : 0, value -> now.mangrove = value == 1, normal.mangrove ? 1 : 0),
						new Slider("Trees per round", "With 17, the first one is back when you finish.", "", 5, 45, 1,
								() -> now.treeRound, value -> now.treeRound = value, normal.treeRound),
						new Color("Tree color", "", () -> now.treeColor, value -> now.treeColor = value, normal.treeColor))),
				new Category(SHARDS, "amethyst_shard", "Click a shard to see the cheapest way to get it.", List.of()),
				new Category(COMBAT_GUIDE, "diamond_sword", "The slayers in order. The prices update by themselves.", List.of()),
				new Category(SLAYER, "rotten_flesh", "Your slayer quest, and the way to the next level.", List.of(
						new Toggle("Slayer panel", "Shows up during a quest. Your level and XP come from the chat, after your first boss.",
								() -> now.slayer, on -> now.slayer = on, normal.slayer),
						new Action("Count from zero", "Measure your bosses per hour anew, for example with better gear.", "Reset", () -> guide.slayer().reset()))),
				new Category(DUNGEON_GUIDE, "bone", "The Catacombs, floor by floor, with live prices.", List.of()),
				new Category(DROPS, "gold_ingot", "What pays most right now.", List.of()),
				new Category(ADG, "nether_star", "The floor 7 roles of the Advanced Dungeon Guides.", List.of()),
				new Category(ADG_LINE, "ender_eye", "Leads you through your role at the floor 7 boss.", List.of(
						new Toggle("ADG guide line", "Where to go next, and when to leap. Switch it off if your party plays another way.",
								() -> now.adg, on -> now.adg = on, normal.adg),
						new Choice("Class", "Auto reads it from your tab list in the dungeon.",
								Stream.concat(Stream.of("Auto"), Stream.of(AdgGuide.Role.values()).map(AdgGuide.Role::label)).toList(),
								() -> now.adgClass, value -> now.adgClass = value, normal.adgClass),
						new Color("ADG line color", "", () -> now.adgColor, value -> now.adgColor = value, normal.adgColor),
						new Action("Skip this step", "If the line hangs. The key for skipping does the same.", "Skip", guide::skip))),
				new Category("Look", "painting", "The style of the whole mod.", List.of(
						new Choice("Theme", "Two colors for the whole mod.",
								Stream.concat(Look.THEMES.stream().map(Look.Theme::name), Stream.of("My own")).toList(),
								() -> theme(now), value -> setTheme(now, value), 0),
						new Color("Main color", "Pick your own to make your own theme.", () -> now.firstColor,
								value -> now.firstColor = value, normal.firstColor),
						new Color("Second color", "", () -> now.secondColor, value -> now.secondColor = value, normal.secondColor),
						new Choice("Font", "", List.of("Smooth", "Minecraft"), () -> now.smoothFont ? 0 : 1,
								value -> now.smoothFont = value == 0, normal.smoothFont ? 0 : 1),
						new Toggle("Round corners", "", () -> now.roundCorners, on -> now.roundCorners = on, normal.roundCorners),
						new Slider("Panel background", "How dark it is behind panels and labels.", "%", 0, 100, 5,
								() -> now.panelOpacity, value -> now.panelOpacity = value, normal.panelOpacity),
						new Slider("Panel size", "", "%", 70, 200, 10,
								() -> now.panelSize, value -> now.panelSize = value, normal.panelSize),
						new Action("Move panels", "Drag the panels to where you want them.", "Move", () -> {
							Minecraft client = Minecraft.getInstance();
							client.gui.setScreen(new MovePanelsScreen(guide, client.gui.screen()));
						}),
						new Action("Reset places", "Put the panels and the ability bar back where they were at first.", "Reset", () -> {
							now.panelX = normal.panelX;
							now.panelY = normal.panelY;
							now.moneyX = normal.moneyX;
							now.moneyY = normal.moneyY;
							now.slayerX = normal.slayerX;
							now.slayerY = normal.slayerY;
							now.barX = normal.barX;
							now.barY = normal.barY;
						}),
						new Toggle("Info panel", "Show the target, distance and ability.",
								() -> now.panel, on -> now.panel = on, normal.panel))),
				new Category(UPDATES, "clock_00", "What is new in each version.", List.of()));
	}
}