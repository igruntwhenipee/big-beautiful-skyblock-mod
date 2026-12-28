package bbsm;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** The player's choices, kept between launches. */
public final class Settings {
	public boolean enabled = true;
	public boolean jadeRoute = false;
	public boolean panel = true;
	public boolean corpses = true;
	public int lineWidth = 6;
	/** Percent. */
	public int textSize = 100;
	public int range = 100;
	/** Used while the tab list does not show the stat. 300 is a maxed Efficient Miner perk. */
	public int miningSpread = 300;
	/** A tungsten vein is done when this much of it is mined. */
	public int veinPercent = 80;
	public int panelX = 8;
	public int panelY = 60;
	/** The money per hour panel. */
	public boolean money = true;
	public boolean moneyStats = true;
	/** Mark the best mithril block in the Dwarven Mines. */
	public boolean mithril = true;
	public int mithrilColor = Material.MITHRIL.color;
	public int titaniumColor = 0xFFFFFFFF;
	/** The round of trees on Galatea. */
	public boolean trees = true;
	/** Which trees to cut in the Moonglade Marsh. */
	public boolean mangrove = false;
	public int treeRound = 17;
	/** Whether to follow the published tree routes. */
	public boolean treeRoute = true;
	/** Count what an NPC pays instead of the Bazaar. */
	public boolean npcPrices = false;
	public int moneyX = 8;
	public int moneyY = 130;
	/** The way through the floor 7 boss. */
	public boolean adg = true;
	/** 0 reads the class from the tab list, the others are {@link AdgGuide.Role} from 1 on. */
	public int adgClass = 0;
	public int adgColor = 0xFFFF9BE0;
	/** The countdown to the pads in the Storm fight. */
	public boolean padTimer = true;
	public boolean terminals = true;
	public int terminalColor = 0xFF22D64A;
	/** The countdown to the Fire Freeze Staff. It is never up at the same time as the pads, so both share a place. */
	public boolean freezeTimer = true;
	/** Somebody in the party has not finished the floor before. */
	public boolean freezeSlow = false;
	public int padX = 8;
	public int padY = 8;
	/** The panel for slayer quests. */
	public boolean slayer = true;
	public int slayerX = 180;
	public int slayerY = 24;
	/** The pickaxe ability's cooldown bar. */
	public boolean abilityBar = true;
	public boolean readyText = true;
	/** Says whether to mine a mineshaft on entering it. */
	public boolean shaftText = true;
	/** Percent. */
	public int barSize = 100;
	/** -1 for the normal place. */
	public int barX = -1;
	public int barY = -1;
	/** The ability's cooldown in milliseconds, as last measured. */
	public int abilityCooldown = 40_000;

	// How it all looks.
	/** See {@link LineStyle}. */
	public int lineStyle = LineStyle.SOLID;
	public int lineColors = LineStyle.BY_TARGET;
	/** Used for every line if there is only one color. */
	public int lineColor = 0xFFFFC94D;
	public int tungstenColor = OreKind.TUNGSTEN.color;
	public int glaciteColor = OreKind.GLACITE.color;
	public int gemstoneColor = OreKind.GEMSTONE.color;
	public int corpseColor = OreKind.CORPSE.color;
	public int treeColor = OreKind.TREE.color;
	/** Percent. */
	public int lineOpacity = 100;
	public boolean filledMarkers = true;
	public boolean labels = true;
	/** The two colors of the theme. */
	public int firstColor = Look.THEMES.getFirst().first();
	public int secondColor = Look.THEMES.getFirst().second();
	/** See {@link Look#PIXEL}. */
	public int font = Look.PIXEL;
	public boolean roundCorners = true;
	/** Percent. */
	public int panelOpacity = 80;
	/** Percent. */
	public int panelSize = 100;
	/** Draw the ability bar in the mod's own style instead of the game's. */
	public boolean smoothBar = false;
	public int barColor = 0xFF80FF20;
	public int readyColor = 0xFFFFAA00;
	/** Percent. */
	public int readySize = 200;
	/** Where the mining guide's notes and pictures are. Empty for a folder next to these settings. */
	public String guideFolder = "";
	/** Whether the mining guide shows the pages for Ironman profiles. */
	public boolean guideIronman = false;
	/** For the dungeon upgrades, a place in {@link NextBest#CLASSES}. */
	public int upgradeClass = 0;
	/** For the combat upgrades, a place in {@link Fight}. */
	public int upgradeFight = 0;
	/** Whether the dungeon upgrades are those for Master Mode. */
	public boolean upgradeMaster = false;
	/** In the list of shards: only those the player does not have yet. */
	public boolean hideOwnedShards = false;
	/** The player's own key for SkyCrypt, or empty. Never show or log it. */
	public String skyCryptKey = "";

	private static final int OLD_FIRST = 0xFFFFC94D, OLD_SECOND = 0xFF6FE0FF;
	private final Path file;

	public Settings(Path file) {
		this.file = file;
	}

	public void load() throws IOException {
		if (!Files.exists(file)) return;
		Properties values = new Properties();
		try (Reader reader = Files.newBufferedReader(file)) {
			values.load(reader);
		} catch (IllegalArgumentException e) {
			throw new IOException("Damaged settings", e);
		}
		enabled = Boolean.parseBoolean(values.getProperty("enabled", "" + enabled));
		jadeRoute = Boolean.parseBoolean(values.getProperty("jadeRoute", "" + jadeRoute));
		panel = Boolean.parseBoolean(values.getProperty("panel", "" + panel));
		corpses = Boolean.parseBoolean(values.getProperty("corpses", "" + corpses));
		lineWidth = number(values, "lineWidth", lineWidth, 1, 15);
		textSize = number(values, "textSize", textSize, 50, 250);
		range = number(values, "range", range, 10, 500);
		miningSpread = number(values, "miningSpread", miningSpread, 0, 2000);
		veinPercent = number(values, "veinPercent", veinPercent, 20, 100);
		panelX = number(values, "panelX", panelX, 0, 10_000);
		panelY = number(values, "panelY", panelY, 0, 10_000);
		money = Boolean.parseBoolean(values.getProperty("money", "" + money));
		moneyStats = Boolean.parseBoolean(values.getProperty("moneyStats", "" + moneyStats));
		mithril = Boolean.parseBoolean(values.getProperty("mithril", "" + mithril));
		mithrilColor = color(values, "mithrilColor", mithrilColor);
		titaniumColor = color(values, "titaniumColor", titaniumColor);
		trees = Boolean.parseBoolean(values.getProperty("trees", "" + trees));
		mangrove = Boolean.parseBoolean(values.getProperty("mangrove", "" + mangrove));
		treeRound = number(values, "treeRound", treeRound, 5, 45);
		treeRoute = Boolean.parseBoolean(values.getProperty("treeRoute", "" + treeRoute));
		treeColor = color(values, "treeColor", treeColor);
		npcPrices = Boolean.parseBoolean(values.getProperty("npcPrices", "" + npcPrices));
		moneyX = number(values, "moneyX", moneyX, 0, 10_000);
		moneyY = number(values, "moneyY", moneyY, 0, 10_000);
		adg = Boolean.parseBoolean(values.getProperty("adg", "" + adg));
		adgClass = number(values, "adgClass", adgClass, 0, AdgGuide.Role.values().length);
		adgColor = color(values, "adgColor", adgColor);
		padTimer = Boolean.parseBoolean(values.getProperty("padTimer", "" + padTimer));
		terminals = Boolean.parseBoolean(values.getProperty("terminals", "" + terminals));
		terminalColor = color(values, "terminalColor", terminalColor);
		freezeTimer = Boolean.parseBoolean(values.getProperty("freezeTimer", "" + freezeTimer));
		freezeSlow = Boolean.parseBoolean(values.getProperty("freezeSlow", "" + freezeSlow));
		padX = number(values, "padX", padX, 0, 10_000);
		padY = number(values, "padY", padY, 0, 10_000);
		slayer = Boolean.parseBoolean(values.getProperty("slayer", "" + slayer));
		slayerX = number(values, "slayerX", slayerX, 0, 10_000);
		slayerY = number(values, "slayerY", slayerY, 0, 10_000);
		abilityBar = Boolean.parseBoolean(values.getProperty("abilityBar", "" + abilityBar));
		readyText = Boolean.parseBoolean(values.getProperty("readyText", "" + readyText));
		shaftText = Boolean.parseBoolean(values.getProperty("shaftText", "" + shaftText));
		barSize = number(values, "barSize", barSize, 50, 200);
		barX = number(values, "barX", barX, -1, 10_000);
		barY = number(values, "barY", barY, -1, 10_000);
		abilityCooldown = number(values, "abilityCooldown", abilityCooldown, 1000, 300_000);
		lineStyle = number(values, "lineStyle", lineStyle, 0, 3);
		lineColors = number(values, "lineColors", lineColors, 0, 2);
		lineColor = color(values, "lineColor", lineColor);
		tungstenColor = color(values, "tungstenColor", tungstenColor);
		glaciteColor = color(values, "glaciteColor", glaciteColor);
		gemstoneColor = color(values, "gemstoneColor", gemstoneColor);
		corpseColor = color(values, "corpseColor", corpseColor);
		lineOpacity = number(values, "lineOpacity", lineOpacity, 20, 100);
		filledMarkers = Boolean.parseBoolean(values.getProperty("filledMarkers", "" + filledMarkers));
		labels = Boolean.parseBoolean(values.getProperty("labels", "" + labels));
		// Until 1.20 gold and ice came with the mod. Who never picked something else gets the new look.
		boolean old = !values.containsKey("font") && color(values, "firstColor", OLD_FIRST) == OLD_FIRST && color(values, "secondColor", OLD_SECOND) == OLD_SECOND;
		if (!old) {
			firstColor = color(values, "firstColor", firstColor);
			secondColor = color(values, "secondColor", secondColor);
		}
		font = number(values, "font", font, 0, 2);
		roundCorners = Boolean.parseBoolean(values.getProperty("roundCorners", "" + roundCorners));
		panelOpacity = number(values, "panelOpacity", panelOpacity, 0, 100);
		panelSize = number(values, "panelSize", panelSize, 70, 200);
		smoothBar = Boolean.parseBoolean(values.getProperty("smoothBar", "" + smoothBar));
		barColor = color(values, "barColor", barColor);
		readyColor = color(values, "readyColor", readyColor);
		readySize = number(values, "readySize", readySize, 100, 400);
		guideFolder = values.getProperty("guideFolder", guideFolder).trim();
		guideIronman = Boolean.parseBoolean(values.getProperty("guideIronman", "" + guideIronman));
		upgradeClass = number(values, "upgradeClass", upgradeClass, 0, NextBest.CLASSES.size() - 1);
		upgradeFight = number(values, "upgradeFight", upgradeFight, 0, Fight.values().length - 1);
		upgradeMaster = Boolean.parseBoolean(values.getProperty("upgradeMaster", "" + upgradeMaster));
		hideOwnedShards = Boolean.parseBoolean(values.getProperty("hideOwnedShards", "" + hideOwnedShards));
		skyCryptKey = values.getProperty("skyCryptKey", "").trim();
		if (!SkyCrypt.isKey(skyCryptKey)) skyCryptKey = "";
	}

	private static int color(Properties values, String key, int fallback) {
		Integer color = ColorPicker.parse(values.getProperty(key, ""));
		return color == null ? fallback : color;
	}

	private static int number(Properties values, String key, int fallback, int min, int max) {
		try {
			return Math.clamp(Integer.parseInt(values.getProperty(key, "" + fallback).trim()), min, max);
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	public void save() throws IOException {
		Properties values = new Properties();
		values.setProperty("enabled", "" + enabled);
		values.setProperty("jadeRoute", "" + jadeRoute);
		values.setProperty("panel", "" + panel);
		values.setProperty("corpses", "" + corpses);
		values.setProperty("lineWidth", "" + lineWidth);
		values.setProperty("textSize", "" + textSize);
		values.setProperty("range", "" + range);
		values.setProperty("miningSpread", "" + miningSpread);
		values.setProperty("veinPercent", "" + veinPercent);
		values.setProperty("panelX", "" + panelX);
		values.setProperty("panelY", "" + panelY);
		values.setProperty("money", "" + money);
		values.setProperty("moneyStats", "" + moneyStats);
		values.setProperty("mithril", "" + mithril);
		values.setProperty("mithrilColor", ColorPicker.code(mithrilColor));
		values.setProperty("titaniumColor", ColorPicker.code(titaniumColor));
		values.setProperty("trees", "" + trees);
		values.setProperty("mangrove", "" + mangrove);
		values.setProperty("treeRound", "" + treeRound);
		values.setProperty("treeRoute", "" + treeRoute);
		values.setProperty("treeColor", ColorPicker.code(treeColor));
		values.setProperty("npcPrices", "" + npcPrices);
		values.setProperty("moneyX", "" + moneyX);
		values.setProperty("moneyY", "" + moneyY);
		values.setProperty("adg", "" + adg);
		values.setProperty("adgClass", "" + adgClass);
		values.setProperty("adgColor", ColorPicker.code(adgColor));
		values.setProperty("padTimer", "" + padTimer);
		values.setProperty("terminals", "" + terminals);
		values.setProperty("terminalColor", ColorPicker.code(terminalColor));
		values.setProperty("freezeTimer", "" + freezeTimer);
		values.setProperty("freezeSlow", "" + freezeSlow);
		values.setProperty("padX", "" + padX);
		values.setProperty("padY", "" + padY);
		values.setProperty("slayer", "" + slayer);
		values.setProperty("slayerX", "" + slayerX);
		values.setProperty("slayerY", "" + slayerY);
		values.setProperty("abilityBar", "" + abilityBar);
		values.setProperty("readyText", "" + readyText);
		values.setProperty("shaftText", "" + shaftText);
		values.setProperty("barSize", "" + barSize);
		values.setProperty("barX", "" + barX);
		values.setProperty("barY", "" + barY);
		values.setProperty("abilityCooldown", "" + abilityCooldown);
		values.setProperty("lineStyle", "" + lineStyle);
		values.setProperty("lineColors", "" + lineColors);
		values.setProperty("lineColor", ColorPicker.code(lineColor));
		values.setProperty("tungstenColor", ColorPicker.code(tungstenColor));
		values.setProperty("glaciteColor", ColorPicker.code(glaciteColor));
		values.setProperty("gemstoneColor", ColorPicker.code(gemstoneColor));
		values.setProperty("corpseColor", ColorPicker.code(corpseColor));
		values.setProperty("lineOpacity", "" + lineOpacity);
		values.setProperty("filledMarkers", "" + filledMarkers);
		values.setProperty("labels", "" + labels);
		values.setProperty("firstColor", ColorPicker.code(firstColor));
		values.setProperty("secondColor", ColorPicker.code(secondColor));
		values.setProperty("font", "" + font);
		values.setProperty("roundCorners", "" + roundCorners);
		values.setProperty("panelOpacity", "" + panelOpacity);
		values.setProperty("panelSize", "" + panelSize);
		values.setProperty("smoothBar", "" + smoothBar);
		values.setProperty("barColor", ColorPicker.code(barColor));
		values.setProperty("readyColor", ColorPicker.code(readyColor));
		values.setProperty("readySize", "" + readySize);
		values.setProperty("guideFolder", guideFolder);
		values.setProperty("guideIronman", "" + guideIronman);
		values.setProperty("upgradeClass", "" + upgradeClass);
		values.setProperty("upgradeFight", "" + upgradeFight);
		values.setProperty("upgradeMaster", "" + upgradeMaster);
		values.setProperty("hideOwnedShards", "" + hideOwnedShards);
		values.setProperty("skyCryptKey", skyCryptKey);
		Files.createDirectories(file.getParent());
		try (Writer writer = Files.newBufferedWriter(file)) {
			values.store(writer, Look.NAME);
		}
	}
}
