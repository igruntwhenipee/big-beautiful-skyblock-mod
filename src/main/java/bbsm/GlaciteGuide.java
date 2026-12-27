package bbsm;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import bbsm.CorpseRun.Spot;
import bbsm.JadeRoute.Stop;
import bbsm.TargetPicker.Target;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Guides along a fixed route of tungsten veins while the pickaxe ability recharges, and to the biggest glacite chunk when it is
 * ready.
 *
 * <p>Positions come from published coordinates where those exist. Everything else is only learned by line of sight:
 * rays from the player's eyes stop at the first solid block, so ore behind a wall is never found. Keep it that way,
 * revealing hidden ore is X-ray.
 */
public final class GlaciteGuide implements ClientModInitializer {
	private static final Logger LOGGER = LoggerFactory.getLogger(Look.ID);
	private static final int RAYS_PER_TICK = 120;
	private static final double SIGHT_RANGE = 48;
	private static final double RAY_SPREAD_X = 55;
	private static final double RAY_SPREAD_Y = 38;
	private static final double RECHECK_RANGE = 6;
	private static final int SAVE_EVERY_TICKS = 20 * 60;
	/** In the tunnels the route map covers long trips, so only nearby targets are searched block by block. */
	private static final double TUNNEL_SEARCH_RANGE = 48;
	private static final long SEARCH_NANOS_PER_TICK = 2_000_000;
	private static final int SEARCH_MAX_NODES = 60_000;
	/** How far from its published position a vein's ore may be. */
	private static final int VEIN_RADIUS = 6;
	private static final double VISITED_RANGE = 4;
	/** From this close a glacite spot counts as seen, since its aim may be buried. */
	private static final double SPOT_CHECK_RANGE = 12;
	/** Veins in view are checked for ore up to this far away. */
	private static final double CHECK_RANGE = 64;
	/** The ability breaks a chunk about this far around the aim. */
	private static final int SPOT_RADIUS = 4;
	/** With less of its ice left than this, somebody already used a spot. */
	private static final double SPOT_LEFT = 0.6;
	/** The tab list needs a moment to show the corpses. */
	private static final int LEAVE_TICKS = 100;
	private static final long TAB_WAIT_MILLIS = 4000;
	/** Fresh spots had 100 or more in the game, used ones up to 36. */
	private static final int SPOT_MIN_ICE = 60;
	/** Single tungsten blocks are only marked once the vein is this close. */
	private static final double MARK_RANGE = 24;
	// shortcut: how long a started block stays started is not published, so this is the shortest regrow time. Change it once known.
	private static final long STARTED_MILLIS = 15_000;
	/** Using the ability this close to a glacite spot counts as mining that spot. */
	private static final double ABILITY_RANGE = 16;
	/** Spots with aims this close together are the same vein. */
	private static final double SAME_SPOT_RANGE = 6;
	/** From this close, a vein's ore should be in view. */
	private static final double VEIN_REACH = 10;
	/** From this close a vein is checked even if other blocks hide it. */
	private static final double VEIN_CHECK_RANGE = 8;
	/** A vein with nothing to mine in view is left after this many looks. */
	private static final int NOTHING_LOOKS = 5;
	/** An unchanged path is kept, and only looked over again this often. */
	private static final int REFRESH_TICKS = 40;
	private static final double OFF_PATH = 4;
	/** The curve from the player joins the path at most this far ahead. */
	private static final double CURVE_LENGTH = 8;
	private static final double LINE_PIECE = 0.75;
	private static final double GROW_SECONDS = 0.45;
	private static final double BLEND_SECONDS = 0.3;
	/** From this close, a corpse spot in view without a corpse is empty. */
	private static final double EMPTY_RANGE = 16;
	private static final int REPLAN_TICKS = 100;
	/** The sidebar needs a moment after entering a mineshaft. */
	private static final int LAYOUT_WAIT_TICKS = 100;
	/** This few blocks may be a glimpse of more, or leftovers. */
	private static final int FEW_GEMS = 3;
	/** Gemstones this close to a published vein's position belong to it. */
	private static final double GEM_REACH = 5;
	/** A few leftover blocks farther away than this were left on purpose. */
	private static final double LEFTOVER_RANGE = 8;
	/** From this close, a published vein in view without gemstones is gone. */
	private static final double GEM_CHECK_RANGE = 12;
	/** Jade this close to a route stop belongs to it. */
	private static final double JADE_REACH = 7;
	/** From how far away to aim the ability at gemstones. */
	/** From this close to a gemstone, it is time for the ability. */
	private static final double BOOST_RANGE = 6;
	private final AbilityTracker ability = new AbilityTracker();
	private final MithrilGuide mithril = new MithrilGuide();
	private final RouteMap tunnelRoutes = new RouteMap(resource("tunnels.txt"));
	private final Mineshafts mineshafts = new Mineshafts(resource("mineshaft-ores.txt"),
			resource("mineshaft-corpses.txt"));
	private final List<Stop> glaciteSpots = JadeRoute.read(resource("glacite-spots.txt"));
	private final JadeRoute jadeRoute = new JadeRoute(resource("jade-route.txt"));
	private final FixedLap tungstenRoute = new FixedLap(tunnelRoutes);
	private final TreeGuide trees = new TreeGuide(GlaciteGuide::resource);
	private final Set<OreKind> hinted = EnumSet.noneOf(OreKind.class);
	private final Random random = new Random();

	/** For the in-game test. */
	static GlaciteGuide instance;

	private final Path folder = openFolder();
	private final Settings settings = new Settings(folder.resolve("settings.properties"));
	private final MoneyTracker money = new MoneyTracker(settings);
	private final SkyCrypt skyCrypt = new SkyCrypt();
	private final Gear gear = new Gear();
	private final SlayerTracker slayer = new SlayerTracker();
	private boolean adgHinted;
	private final AdgGuide adg = new AdgGuide(resource("adg-route.txt"));
	private final PadTimer pads = new PadTimer();
	private final FreezeTimer freeze = new FreezeTimer();
	private GuideFolder guideFolder;
	/** The guides next to the mining guide, by their tab. */
	private final Map<String, GuideFolder> otherFolders = new HashMap<>();
	private boolean onSkyblock, miningIsland;
	private KeyMapping skipKey;
	private KeyMapping settingsKey;
	private boolean openSettings;
	private int ticks;
	private Area area = Area.NONE;
	private String layout = "";
	private ClientLevel lastLevel;

	/** Veins seen in the current place, and the file they belong to. Null while the place is unknown. */
	private VeinMemory memory = new VeinMemory();
	private Path memoryFile;

	private final Map<BlockPos, Long> minedOutUntil = new HashMap<>();
	private final Set<BlockPos> visited = new HashSet<>();
	private RouteMap.Search tunnelSearch;
	private Target target;
	/** The published glacite spot being guided to, or null. */
	private Stop spot;
	/** Published places that were seen to be mined, by anyone. Unlike minedOutUntil, seeing them whole undoes it. */
	private final Map<BlockPos, Long> brokenUntil = new HashMap<>();
	/** The most ice seen at each glacite spot. */
	private final Map<BlockPos, Integer> mostIce = new HashMap<>();
	/** When the player last hit a block, for blocks that were started. */
	private final Map<BlockPos, Long> hitAt = new HashMap<>();
	/** The gemstone block of this mineshaft, or null. */
	private Block gemGlass;
	private boolean saidLeave;
	/** Whether this mineshaft is worth mining, and since when that is shown. */
	private Mineshafts.Verdict verdict;
	private long verdictAt, shaftSince;
	/** The most ore seen at each published tungsten vein. Every server has the same ones. */
	private final Map<BlockPos, Integer> mostOre = new HashMap<>();
	/** How much of the tungsten vein is mined, in percent. */
	private int veinMined;
	/** A block of the tungsten vein being mined in a mineshaft, and the most of the vein that was seen. */
	private BlockPos shaftVein;
	private int shaftMost;
	private int nothingInView;
	private int tabSpread = -1;
	private boolean spreadHinted;
	/** Seen veins the player has skipped, by the block that was targeted. */
	private final Map<BlockPos, Long> startedUntil = new HashMap<>();
	private boolean repick;
	/** The corpses of this mineshaft, or null while its layout is unknown. */
	private CorpseRun corpses;
	private RoutePlanner corpseRoute = new RoutePlanner();
	private int plannedTick;
	private int shaftTicks;
	private boolean corpsesDone;
	/** A block of the gemstone vein being mined, and the most of the vein that was seen. */
	private BlockPos gemVein;
	private int gemMost;
	private boolean wasReady = true;
	private PathSearch search;
	private BlockPos searchStart;
	private List<Vec3> path = List.of();
	private BlockPos pathGoal;
	private boolean pathIsExact;
	private int pathTick;
	/** The path stops short of the target. */
	private boolean partial;

	private PathLine line;
	private BlockPos lineTarget;
	/** The line this one is sliding away from, or null if it grows out of the player instead. */
	private PathLine oldLine;
	private long lineNanos;
	private double curveGoal = CURVE_LENGTH;
	private double curve = CURVE_LENGTH;
	private int color, oldColor;
	private long colorNanos, frameNanos;
	private double remaining;
	private Vec3 camera;
	private Vec3 lineStart;
	private Vec3 forward;

	/** A label in the world. The distance is empty for the less important ones. */
	private record Tag(Vec3 at, String name, String distance, int color) {}

	private final List<Tag> tags = new ArrayList<>();

	private static Path openFolder() {
		Path config = FabricLoader.getInstance().getConfigDir();
		try {
			return ConfigFiles.folder(config);
		} catch (IOException e) {
			LOGGER.warn("Could not prepare the mod's folder", e);
			return config.resolve(Look.ID);
		}
	}

	@Override
	public void onInitializeClient() {
		instance = this;
		Look.use(settings);
		try {
			settings.load();
		} catch (IOException e) {
			LOGGER.warn("Could not read the settings", e);
		}
		try {
			money.earnings.shafts.load(shaftFile());
		} catch (IOException e) {
			LOGGER.warn("Could not read the mineshaft log", e);
		}
		try {
			gear.load(gearFile());
		} catch (IOException e) {
			LOGGER.warn("Could not read the remembered gear", e);
		}
		ability.setCooldown(settings.abilityCooldown);
		KeyMapping.Category category = KeyMapping.Category.register(Look.id("main"));
		skipKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key." + Look.ID + ".skip", InputConstants.UNKNOWN.getValue(), category));
		settingsKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key." + Look.ID + ".settings", InputConstants.UNKNOWN.getValue(), category));
		HudElementRegistry.addLast(Look.id("panel"), (graphics, delta) -> {
			Minecraft client = Minecraft.getInstance();
			List<InfoPanel.Line> lines = panelLines();
			drawTags(graphics);
			// That screen draws the panels itself.
			if (client.gui.screen() instanceof MovePanelsScreen) return;
			if (settings.panel && !lines.isEmpty()) {
				InfoPanel.draw(graphics, settings, lines, settings.panelX, settings.panelY, panelAccent(), panelIcon());
			}
			if (settings.money && money.shown()) {
				InfoPanel.draw(graphics, settings, money.lines(), settings.moneyX, settings.moneyY, money.accent(), "coin");
			}
			if (settings.slayer && onSkyblock && slayer.quest() != null) {
				InfoPanel.draw(graphics, settings, slayer.lines(), settings.slayerX, settings.slayerY, slayer.accent(), "skull");
			}
			long now = System.currentTimeMillis();
			List<InfoPanel.Line> bossLines = bossLines(now);
			if (!bossLines.isEmpty()) InfoPanel.draw(graphics, settings, bossLines, settings.padX, settings.padY, Look.first(), "bolt");
			if (settings.abilityBar && showAbility()) {
				AbilityBar.draw(graphics, settings, ability.progress(now), ability.millisLeft(now));
			}
			if (settings.shaftText && verdict != null) AbilityBar.drawVerdict(graphics, settings, verdict, now - verdictAt);
			if (settings.readyText && onSkyblock) AbilityBar.drawReady(graphics, settings, ability.millisReady(now));
		});
		new TerminalView(settings).register();
		ClientTickEvents.END_CLIENT_TICK.register(this::tick);
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> onMessage(message, overlay));
		// Other mods may hide the ability message from chat, so listen for hidden ones too.
		ClientReceiveMessageEvents.GAME_CANCELED.register((message, overlay) -> onMessage(message, overlay));
		LevelRenderEvents.END_EXTRACTION.register(this::placeLineStart);
		LevelRenderEvents.BEFORE_GIZMOS.register(context -> {
			// Choose the frame's own list, whatever else is collecting shapes at the moment.
			try (Gizmos.TemporaryCollection frame = context.levelRenderer().collectPerFrameRenderThreadGizmos()) {
				draw();
			}
		});
		registerCommands();
	}

	/** Where the ability is of use, and elsewhere while it recharges. */
	private boolean showAbility() {
		return onSkyblock && (area != Area.NONE && !area.hasTrees() || ability.known() && !ability.isReady());
	}

	AbilityTracker ability() {
		return ability;
	}

	Stop spot() {
		return spot;
	}

	Target target() {
		return target;
	}

	List<Vec3> path() {
		return path;
	}

	AdgGuide adg() {
		return adg;
	}

	TreeGuide trees() {
		return trees;
	}

	FixedLap tungstenRoute() {
		return tungstenRoute;
	}

	Mineshafts.Verdict verdict() {
		return verdict;
	}

	CorpseRun corpses() {
		return corpses;
	}

	/** Every published place of a kind, for the in-game test. */
	List<BlockPos> published(OreKind kind) {
		if (kind == OreKind.GLACITE) return glaciteSpots.stream().map(Stop::aim).toList();
		return tunnelRoutes.nodes().stream().filter(RouteMap.Node::tungsten).map(RouteMap.Node::pos).toList();
	}

	MithrilGuide mithril() {
		return mithril;
	}

	Gear gear() {
		return gear;
	}

	SkyCrypt skyCrypt() {
		return skyCrypt;
	}

	MoneyTracker money() {
		return money;
	}

	/** The countdown of the boss fight, or empty. */
	List<InfoPanel.Line> bossLines(long now) {
		List<InfoPanel.Line> lines = settings.padTimer ? pads.lines(now) : List.of();
		return lines.isEmpty() && settings.freezeTimer ? freeze.lines(now, settings.freezeSlow) : lines;
	}

	SlayerTracker slayer() {
		return slayer;
	}

	Settings settings() {
		return settings;
	}

	void saveSettings() {
		try {
			settings.save();
		} catch (IOException e) {
			LOGGER.warn("Could not write the settings", e);
		}
	}

	/** Where players can put a guide of their own. */
	Path ownGuide() {
		try {
			if (!settings.guideFolder.isEmpty()) return Path.of(settings.guideFolder);
		} catch (InvalidPathException e) {
			LOGGER.warn("This can't be a folder: {}", settings.guideFolder);
		}
		return folder.resolve("guide");
	}

	/** The mining guide's notes and pictures: the player's own, or else the ones that come with the mod. */
	GuideFolder guideFolder() {
		Path wanted = ownGuide();
		String[] own = wanted.toFile().list();
		if (settings.guideFolder.isEmpty() && (own == null || own.length == 0)) {
			wanted = FabricLoader.getInstance().getModContainer(Look.ID).flatMap(mod -> mod.findPath("guide")).orElse(wanted);
		}
		if (guideFolder == null || !guideFolder.folder().equals(wanted)) guideFolder = new GuideFolder(wanted, Util.nonCriticalIoPool());
		return guideFolder;
	}

	/** Next to the mining guide. */
	Path ownGuide(String tab) {
		return ownGuide().toAbsolutePath().resolveSibling(tab);
	}

	/**
	 * Like {@link #guideFolder}, for another tab's guide.
	 *
	 * @param builtIn the folder in the mod
	 */
	GuideFolder guideFolder(String tab, String builtIn) {
		Path own = ownGuide(tab);
		String[] files = own.toFile().list();
		Path wanted = files != null && files.length > 0 ? own
				: FabricLoader.getInstance().getModContainer(Look.ID).flatMap(mod -> mod.findPath(builtIn)).orElse(own);
		return otherFolders.compute(tab, (name, before) -> before != null && before.folder().equals(wanted) ? before
				: new GuideFolder(wanted, Util.nonCriticalIoPool()));
	}

	boolean hasJadeRoute() {
		return !jadeRoute.stops().isEmpty();
	}

	void setRoute(boolean on) {
		settings.jadeRoute = on && hasJadeRoute();
		jadeRoute.restart();
		setTarget(null);
	}

	private void onMessage(Component message, boolean overlay) {
		if (overlay) return;
		ability.onChat(message.getString());
		money.onChat(message);
		slayer.onChat(message.getString());
		pads.onChat(message.getString(), System.currentTimeMillis());
		freeze.onChat(message.getString(), System.currentTimeMillis());
		gear.onText(message.getString());
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null) adg.onChat(message.getString(), player.getGameProfile().name(), GlaciteGuide::whereIs, System.currentTimeMillis());
		TreeKind cut = area.hasTrees() && player != null ? TreeGuide.gift(message.getString()) : null;
		if (cut != null) {
			trees.done(cut, player.position(), System.currentTimeMillis());
			repick = true;
		}
		if (corpses != null && player != null
				&& corpses.onChat(message.getString(), player.position(), System.currentTimeMillis())) {
			repick = true;
		}
	}

	/** Null if that player is not in sight. */
	private static Vec3 whereIs(String name) {
		ClientLevel level = Minecraft.getInstance().level;
		return level == null ? null : level.players().stream().filter(each -> each.getGameProfile().name().equals(name)).map(each -> each.position()).findFirst().orElse(null);
	}

	private void tick(Minecraft client) {
		if (client.level != lastLevel) {
			save();
			money.earnings.shafts.leave(System.currentTimeMillis());
			saveLogs();
			lastLevel = client.level;
			mithril.clear();
			area = Area.NONE;
			onSkyblock = false;
			miningIsland = false;
			layout = "";
			memory = new VeinMemory();
			memoryFile = null;
			minedOutUntil.clear();
			startedUntil.clear();
			brokenUntil.clear();
			mostIce.clear();
			tungstenRoute.restart();
			trees.leave();
			slayer.leave();
			adg.leave();
			pads.leave();
			freeze.leave();
			shaftVein = null;
			shaftMost = 0;
			visited.clear();
			corpses = null;
			shaftTicks = 0;
			hinted.clear();
			jadeRoute.restart();
			setTarget(null);
		}
		ClientLevel level = client.level;
		LocalPlayer player = client.player;
		if (level == null || player == null) return;

		if (openSettings || settingsKey.consumeClick()) {
			openSettings = false;
			client.gui.setScreen(new SettingsScreen(this));
		}
		while (skipKey.consumeClick()) skip();

		ticks++;
		ability.update(System.currentTimeMillis());
		if (ability.cooldown() != settings.abilityCooldown) {
			settings.abilityCooldown = (int) ability.cooldown();
			saveSettings();
		}
		if (ticks % 10 == 0) {
			List<String> tabList = tabListLines(client);
			List<String> sidebar = sidebarLines(level.getScoreboard());
			ability.onTabList(tabList);
			tabSpread = AbilityTracker.miningSpread(tabList);
			money.stats.onTabList(tabList);
			Objective title = level.getScoreboard().getDisplayObjective(DisplaySlot.SIDEBAR);
			onSkyblock = title != null && AbilityTracker.clean(title.getDisplayName().getString()).contains("SKYBLOCK");
			if (onSkyblock) {
				readGear(client, player, tabList);
				slayer.tick(sidebar, tabList, gear.profileName(), System.currentTimeMillis());
			}
			adg.onTabList(tabList, player.getGameProfile().name(), settings.adgClass > 0 ? AdgGuide.Role.values()[settings.adgClass - 1] : null);
			adg.onSidebar(sidebar, player.position(), System.currentTimeMillis());
			if (settings.adg && adg.role() != null && adg.part() != null && !adgHinted) {
				adgHinted = true;
				say(player, "You see what to do next as " + adg.role().label() + ". Does your party do it another way? Type /bbsm and turn off ADG Line.");
			}
			area = Area.detect(sidebar, tabList);
			miningIsland = onSkyblock && Area.isMiningIsland(sidebar, tabList);
			String before = layout;
			layout = area == Area.MINESHAFT ? Mineshafts.layout(sidebar) : "";
			openMemory();
			if (!layout.equals(before)) enterShaft();
			if (corpses != null) corpses.onTabList(tabList, player.position(), System.currentTimeMillis());
			if (!layout.isEmpty()) judgeShaft(System.currentTimeMillis());
		}
		adg.tick(player.position(), GlaciteGuide::whereIs, System.currentTimeMillis());
		noteHits(client);
		money.tick(client, player, area, onSkyblock, miningIsland);
		if (ticks % SAVE_EVERY_TICKS == 0) saveLogs();
		if (settings.mithril && area == Area.DWARVEN_MINES) {
			mithril.tick(level, player, hitAt.keySet(), miningSpread(), money.stats.get("Mining Speed"), money.prices, settings.npcPrices, ticks);
		} else mithril.clear();
		if (settings.enabled && settings.trees && area.hasTrees()) {
			followTrees(level, player, System.currentTimeMillis());
			return;
		}
		if (!settings.enabled || !area.hasLines()) {
			setTarget(null);
			return;
		}

		long now = System.currentTimeMillis();
		look(level, player, now);

		if (area == Area.MINESHAFT) {
			shaftTicks++;
			if (corpses != null) followCorpses(level, player);
		}
		// Point at the next block as soon as this one is gone.
		if (target != null && target.kind() == OreKind.TUNGSTEN && memory.available(target.pos(), now)
				&& target.pos().closerToCenterThan(player.getEyePosition(), RECHECK_RANGE)
				&& kindOf(level.getBlockState(target.pos())) != OreKind.TUNGSTEN) {
			memory.sawMined(target.pos(), now);
			repick = true;
		}
		boolean ready = ability.isReady();
		OreKind wanted = ready && area != Area.MINESHAFT ? OreKind.GLACITE : OreKind.TUNGSTEN;
		boolean abilityChanged = ready != wasReady;
		if (abilityChanged && !ready && area != Area.MINESHAFT) markSpotsUsed(player, now);
		wasReady = ready;
		if (ticks % 10 == 0 || abilityChanged || repick || target == null && ticks % 2 == 0) {
			repick = false;
			tunnelSearch = area == Area.MINESHAFT ? null
					: tunnelRoutes.search(player.position().add(0, 0.6, 0), (a, b) -> clear(level, player, a, b));
			setTarget(pickTarget(level, player, ready, now));
			if (target == null && !(area == Area.MINESHAFT && (layout.isEmpty() || Mineshafts.gem(layout) != null && !gemsWorth()))
					&& ticks % 100 == 0 && hinted.add(wanted)) {
				say(player, "No " + wanted.label.toLowerCase() + " known here yet. Look around once and I'll remember it.");
			}
		}

		if (target != null && target.kind() == OreKind.TUNGSTEN && target.size() > 1 && tabSpread < 0 && !spreadHinted) {
			spreadHinted = true;
			say(player, "Picking tungsten blocks for " + settings.miningSpread
					+ " Mining Spread. Set yours in /bbsm, or show the stat in your tab list.");
		}
		followPath(level, player);
		if (ticks % SAVE_EVERY_TICKS == 0) save();
	}

	/** On Galatea: the line to the next tree of the round. */
	private void followTrees(ClientLevel level, LocalPlayer player, long now) {
		try {
			trees.enter(area, folder);
			look(level, player, now);
			if (ticks % 10 == 0 || repick) {
				repick = false;
				tunnelSearch = trees.map().search(player.position().add(0, 0.6, 0), (a, b) -> clear(level, player, a, b));
				TreeKind kind = area == Area.TORRHUS ? TreeKind.HELIX : settings.mangrove ? TreeKind.MANGROVE : TreeKind.FIG;
				setTarget(trees.pick(level, player.getEyePosition(), kind, settings.treeRoute, settings.treeRound, now));
				if (target == null && ticks % 100 == 0 && hinted.add(OreKind.TREE)) {
					say(player, "No " + kind.label.toLowerCase() + " trees known here yet. Look at some and I will remember them.");
				}
			}
		} catch (IOException e) {
			LOGGER.warn("Could not read or write the trees", e);
		}
		followPath(level, player);
	}

	// ---- Choosing a target ----

	private Target pickTarget(ClientLevel level, LocalPlayer player, boolean ready, long now) {
		Stop previousSpot = spot;
		spot = null;
		if (area != Area.MINESHAFT) {
			checkSpots(level, player, now);
			if (settings.jadeRoute && hasJadeRoute()) {
				Stop stop = jadeRoute.next(player.position(), ready, s -> usedUp(s, now), s -> jadeAt(s, player, now) != null);
				if (stop != null) {
					if (!stop.isGlacite()) {
						BlockPos jade = jadeAt(stop, player, now);
						return new Target(OreKind.GEMSTONE, jade != null ? jade : stop.stand(), 1);
					}
					spot = stop;
				}
			}
			if (spot == null && ready) spot = nearestSpot(previousSpot, now);
			if (spot != null) return new Target(OreKind.GLACITE, spot.aim(), 1);
		} else {
			if (layout.isEmpty() && shaftTicks < LAYOUT_WAIT_TICKS) return null;
			Target next = pickCorpse();
			if (next == null && gemsWorth()) next = pickGems(level, player, now);
			else if (next == null && Mineshafts.gem(layout) != null) {
				// The gemstones don't pay here, so the next mineshaft is the better target.
				if (!saidLeave && shaftTicks > LEAVE_TICKS && (corpses == null || corpses.open().isEmpty())) {
					saidLeave = true;
					say(player, Mineshafts.gemName(layout) + " is not worth mining here. Better find the next mineshaft.");
				}
				return null;
			}
			// Glacite is only worth it for finding mineshafts, so in here it does not count.
			return next != null ? next : pickFiller(level, player, now);
		}
		return ready ? pickSeen(OreKind.GLACITE, player, now) : pickFiller(level, player, now);
	}

	// ---- Corpses ----

	/** Decides whether to mine this mineshaft, once the tab list had time to show its corpses. */
	private void judgeShaft(long now) {
		boolean known = corpses != null && corpses.total(false) >= 0;
		if (verdict != null && (verdict.answer() != Mineshafts.Answer.CHECK || !known)) return;
		if (!known && corpses != null && now - shaftSince < TAB_WAIT_MILLIS) return;
		boolean keys = corpses != null && corpses.answer() == Boolean.TRUE;
		verdict = Mineshafts.verdict(layout, known ? corpses.total(!keys) : -1, keys, money.prices.buy("SKELETON_KEY"));
		verdictAt = now;
	}

	/** Whether the gemstones of this mineshaft are worth more than looking for the next one. */
	private boolean gemsWorth() {
		boolean keys = corpses != null && corpses.answer() == Boolean.TRUE;
		return Mineshafts.hasGoodGems(layout, corpses == null ? -1 : corpses.total(!keys), keys);
	}

	private void enterShaft() {
		Mineshafts.Gem gem = Mineshafts.gem(layout);
		gemGlass = gem == null ? null : BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(gem.glass() + "_stained_glass"));
		saidLeave = false;
		verdict = null;
		shaftSince = System.currentTimeMillis();
		money.earnings.shafts.enter(layout, shaftSince);
		List<BlockPos> spots = mineshafts.corpses(layout);
		corpses = spots.isEmpty() ? null : new CorpseRun(spots);
		corpseRoute = new RoutePlanner();
		plannedTick = 0;
		corpsesDone = false;
		gemVein = null;
		gemMost = 0;
		visited.clear();
	}

	/** Watches for corpses and keeps the route past them up to date. */
	private void followCorpses(ClientLevel level, LocalPlayer player) {
		if (ticks % 5 == 0) {
			lookForCorpses(level, player);
			corpses.passBy(player.position(), System.currentTimeMillis());
		}
		if (ticks % 10 == 0) {
			List<BlockPos> stops = corpses.open().stream().map(Spot::pos).toList();
			boolean changed = !corpseRoute.hasStops(stops);
			if (changed || !corpseRoute.busy() && ticks - plannedTick >= REPLAN_TICKS && !stops.isEmpty()) {
				corpseRoute.plan(stops, player.blockPosition());
				plannedTick = ticks;
				repick |= changed;
			}
			if (corpses.answer() == Boolean.TRUE && stops.isEmpty() && !corpsesDone) {
				corpsesDone = true;
				say(player, corpses.allLooted() ? "You opened every corpse here." : "You looked at every spot where a corpse can be.");
			}
		}
		if (corpseRoute.run(pos -> level.isLoaded(pos)
				&& level.getBlockState(pos).getCollisionShape(level, pos).isEmpty(), System.nanoTime() + SEARCH_NANOS_PER_TICK)) {
			repick = true;
		}
	}

	/** Only corpses in plain view count. Finding them through walls would be cheating. */
	private void lookForCorpses(ClientLevel level, LocalPlayer player) {
		for (Entity entity : level.entitiesForRendering()) {
			if (!(entity instanceof ArmorStand stand) || stand.isInvisible()) continue;
			ItemStack helmet = stand.getItemBySlot(EquipmentSlot.HEAD);
			if (helmet.isEmpty()) continue;
			if (seesPoint(level, player, stand.position().add(0, 0.5, 0)) || seesPoint(level, player, stand.position().add(0, 1.2, 0))
					|| seesPoint(level, player, stand.getEyePosition())) {
				corpses.found(stand.blockPosition(), corpseType(helmet));
			}
		}
		for (Spot place : corpses.spots()) {
			Vec3 center = Vec3.atCenterOf(place.pos());
			boolean inView = place.pos().closerToCenterThan(player.getEyePosition(), VISITED_RANGE)
					|| place.pos().closerToCenterThan(player.getEyePosition(), EMPTY_RANGE)
					&& (seesPoint(level, player, center) || seesPoint(level, player, center.add(0, 1, 0)));
			corpses.looked(place, inView);
		}
	}

	private static boolean seesPoint(ClientLevel level, LocalPlayer player, Vec3 point) {
		return level.clip(new ClipContext(player.getEyePosition(), point, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE,
				player)).getType() == HitResult.Type.MISS;
	}

	private static CorpseRun.Type corpseType(ItemStack helmet) {
		String name = helmet.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getStringOr("id", "")
				+ " " + AbilityTracker.clean(helmet.getHoverName().getString()).toUpperCase(Locale.ROOT).replace(' ', '_');
		if (name.contains("LAPIS_ARMOR_HELMET")) return CorpseRun.Type.LAPIS;
		if (name.contains("MINERAL_HELMET")) return CorpseRun.Type.TUNGSTEN;
		if (name.contains("YOG_HELMET")) return CorpseRun.Type.UMBER;
		if (name.contains("VANGUARD_HELMET")) return CorpseRun.Type.VANGUARD;
		return CorpseRun.Type.OTHER;
	}

	/** Whether to go on to the corpses that need a key, once the Lapis ones are looted. */
	private Component answerCorpses(boolean goOn) {
		if (corpses == null) return text("This only works in a mineshaft.");
		corpses.answer(goOn);
		corpsesDone = false;
		repick = true;
		return text(goOn ? "OK, on to the other corpses." : "OK, leaving the other corpses.");
	}

	private Target pickCorpse() {
		if (corpses == null) return null;
		List<Spot> open = corpses.open();
		for (BlockPos stop : corpseRoute.order()) {
			for (Spot place : open) if (place.pos().equals(stop)) return new Target(OreKind.CORPSE, stop, 1);
		}
		// The route is planned a moment later.
		return open.isEmpty() ? null : new Target(OreKind.CORPSE, open.getFirst().pos(), 1);
	}

	private static String corpseLabel(Spot place) {
		return place != null && place.state() == CorpseRun.State.FOUND && place.type() != CorpseRun.Type.OTHER
				? place.type().label + " corpse" : "Possible corpse";
	}

	// ---- Gemstones ----

	/** The next vein on a trip past all of them. Stays with a vein until its full blocks are gone. */
	private Target pickGems(ClientLevel level, LocalPlayer player, long now) {
		Vec3 eye = player.getEyePosition();
		List<VeinMemory.Vein> veins = memory.veins(OreKind.GEMSTONE, now).stream().filter(vein -> !started(vein, now)).toList();
		VeinMemory.Vein current = null;
		if (gemVein != null) {
			for (VeinMemory.Vein vein : veins) {
				if (vein.nearestTo(gemVein.getX() + 0.5, gemVein.getY() + 0.5, gemVein.getZ() + 0.5).closerThan(gemVein, 4)
						&& (current == null || vein.size() > current.size())) current = vein;
			}
		}
		boolean mining = current != null && current.size() < gemMost;
		if (mining && current.size() < FEW_GEMS
				&& Vec3.atCenterOf(current.nearestTo(eye.x, eye.y, eye.z)).distanceTo(eye) > LEFTOVER_RANGE) {
			leaveSeenVein(OreKind.GEMSTONE, current.blocks().getFirst(), now);
			current = null;
			mining = false;
		}
		VeinMemory.Vein next = current;
		if (!mining) {
			List<BlockPos> unseen = unseenGems(level, player, now);
			Map<GemRoute.Stop, VeinMemory.Vein> stops = new HashMap<>();
			GemRoute.Stop planned = null;
			for (VeinMemory.Vein vein : veins) {
				BlockPos pos = vein.nearestTo(eye.x, eye.y, eye.z);
				// A single block in view of a vein that was not looked at yet stands for the whole vein.
				boolean glimpse = unseen.removeIf(place -> vein.nearestTo(place.getX() + 0.5, place.getY() + 0.5,
						place.getZ() + 0.5).closerThan(place, GEM_REACH));
				if (vein.size() < FEW_GEMS && !glimpse && vein != current) continue;
				GemRoute.Stop stop = new GemRoute.Stop(pos, GemRoute.weight(vein.size()));
				stops.put(stop, vein);
				if (vein == current) planned = stop;
			}
			for (BlockPos place : unseen) {
				GemRoute.Stop stop = new GemRoute.Stop(place, GemRoute.weight(0));
				stops.put(stop, null);
				if (planned == null && target != null && target.pos().equals(place)) planned = stop;
			}
			List<GemRoute.Stop> route = GemRoute.plan(eye, List.copyOf(stops.keySet()), planned);
			next = route.isEmpty() ? null : stops.get(route.getFirst());
			if (next == null) {
				gemVein = null;
				gemMost = 0;
				return route.isEmpty() ? null : new Target(OreKind.GEMSTONE, route.getFirst().pos(), 1);
			}
			if (next != current) gemMost = 0;
		}
		gemMost = Math.max(gemMost, next.size());
		// From block to block, without jumping between two that are equally close.
		gemVein = next.nearestTo(eye.x, eye.y, eye.z);
		if (target != null && next.blocks().contains(target.pos()) && Vec3.atCenterOf(target.pos()).distanceTo(eye)
				< Vec3.atCenterOf(gemVein).distanceTo(eye) + 2) gemVein = target.pos();
		return new Target(OreKind.GEMSTONE, gemVein, next.size());
	}

	/** Published gemstone veins that were not looked at yet, except those that are known to be mined. */
	private List<BlockPos> unseenGems(ClientLevel level, LocalPlayer player, long now) {
		List<BlockPos> result = new ArrayList<>();
		for (BlockPos pos : mineshafts.ores(layout)) {
			if (visited.contains(pos)) continue;
			if (pos.closerToCenterThan(player.getEyePosition(), VISITED_RANGE)
					|| pos.closerToCenterThan(player.getEyePosition(), GEM_CHECK_RANGE) && canSee(level, player, pos, 2)) {
				visited.add(pos);
				continue;
			}
			List<BlockPos> known = memory.within(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, GEM_REACH).stream()
					.filter(seen -> memory.kind(seen) == OreKind.GEMSTONE).toList();
			if (known.isEmpty() || known.stream().anyMatch(seen -> memory.available(seen, now))) result.add(pos);
		}
		return result;
	}

	/** The closest full block of jade at a route stop, or null if there is none worth staying for. */
	private BlockPos jadeAt(Stop stop, LocalPlayer player, long now) {
		List<BlockPos> jade = memory.within(stop.stand().getX() + 0.5, stop.stand().getY() + 0.5, stop.stand().getZ() + 0.5,
				JADE_REACH).stream().filter(pos -> memory.kind(pos) == OreKind.GEMSTONE && memory.available(pos, now)).toList();
		BlockPos nearest = jade.stream().min(Comparator.comparingDouble(pos -> pos.distToCenterSqr(player.getEyePosition()))).orElse(null);
		return nearest == null || jade.size() < FEW_GEMS && !nearest.closerToCenterThan(player.getEyePosition(), LEFTOVER_RANGE)
				? null : nearest;
	}
	/** The published glacite spot with the shortest walk. */
	private Stop nearestSpot(Stop previous, long now) {
		Stop best = null;
		double bestDistance = Double.MAX_VALUE;
		for (Stop candidate : glaciteSpots) {
			if (usedUp(candidate, now)) continue;
			RouteMap.Node node = tunnelRoutes.nodes().get(tunnelRoutes.nearest(candidate.stand()));
			double distance = tunnelSearch.distanceTo(tunnelRoutes.nearest(candidate.stand()))
					+ Math.sqrt(node.pos().distSqr(candidate.stand()));
			// Stay with the current spot unless another is clearly closer.
			if (candidate.equals(previous)) distance -= 5;
			if (distance < bestDistance) {
				bestDistance = distance;
				best = candidate;
			}
		}
		return best;
	}

	private boolean usedUp(Stop stop, long now) {
		return usedUntil(stop.aim()) > now;
	}

	/** Pickobulus leaves a few blocks behind, so remember where it was used instead of counting what is left. */
	private void markSpotsUsed(LocalPlayer player, long now) {
		if (spot != null && spot.aim().closerToCenterThan(player.position(), ABILITY_RANGE)) markSpotUsed(now);
	}

	private void markSpotUsed(long now) {
		for (Stop other : glaciteSpots) {
			if (other.aim().closerThan(spot.aim(), SAME_SPOT_RANGE)) {
				minedOutUntil.put(other.aim(), now + OreKind.GLACITE.regrowMillis);
			}
		}
	}

	/** Until when a published place is used up, whether by the player or by somebody else. */
	private long usedUntil(BlockPos place) {
		return Math.max(minedOutUntil.getOrDefault(place, 0L), brokenUntil.getOrDefault(place, 0L));
	}

	private void setBroken(BlockPos place, boolean broken, OreKind kind, long now) {
		if (!broken) brokenUntil.remove(place);
		else if (brokenUntil.getOrDefault(place, 0L) <= now) brokenUntil.put(place, now + kind.regrowMillis);
	}

	/** Looks whether somebody already used the glacite spots in view. */
	private void checkSpots(ClientLevel level, LocalPlayer player, long now) {
		for (Stop stop : glaciteSpots) {
			BlockPos aim = stop.aim();
			if (!canCheck(level, player, aim, SPOT_CHECK_RANGE)) continue;
			int ice = 0;
			boolean atAim = false;
			for (BlockPos pos : BlockPos.betweenClosed(aim.offset(-SPOT_RADIUS, -SPOT_RADIUS, -SPOT_RADIUS),
					aim.offset(SPOT_RADIUS, SPOT_RADIUS, SPOT_RADIUS))) {
				if (pos.distSqr(aim) > SPOT_RADIUS * SPOT_RADIUS) continue;
				if (kindOf(level.getBlockState(pos)) != OreKind.GLACITE) continue;
				ice++;
				atAim |= pos.distSqr(aim) <= 3;
			}
			// Ice seen on earlier visits counts too, so a spot that is broken on arrival is still noticed.
			int known = (int) memory.within(aim.getX() + 0.5, aim.getY() + 0.5, aim.getZ() + 0.5, SPOT_RADIUS).stream()
					.filter(pos -> memory.kind(pos) == OreKind.GLACITE).count();
			int most = Math.max(known, mostIce.merge(aim, ice, Math::max));
			setBroken(aim, !atAim || ice < SPOT_MIN_ICE || ice < most * SPOT_LEFT, OreKind.GLACITE, now);
		}
	}

	/** True if a published place is loaded and either close by or in view. Walls block the view. */
	private static boolean canCheck(ClientLevel level, LocalPlayer player, BlockPos place, double closeRange) {
		if (!place.closerToCenterThan(player.position(), CHECK_RANGE)
				|| !level.isLoaded(place.offset(-VEIN_RADIUS, 0, -VEIN_RADIUS))
				|| !level.isLoaded(place.offset(-VEIN_RADIUS, 0, VEIN_RADIUS))
				|| !level.isLoaded(place.offset(VEIN_RADIUS, 0, -VEIN_RADIUS))
				|| !level.isLoaded(place.offset(VEIN_RADIUS, 0, VEIN_RADIUS))) {
			return false;
		}
		if (place.closerToCenterThan(player.position(), closeRange)) return true;
		if (canSee(level, player, place, 3)) return true;
		for (Direction side : Direction.values()) {
			if (canSee(level, player, place.relative(side, 3), 2)) return true;
		}
		return false;
	}

	/** True if nothing blocks the view to a block, or to within some blocks of it. */
	private static boolean canSee(ClientLevel level, LocalPlayer player, BlockPos pos, double within) {
		BlockHitResult hit = level.clip(new ClipContext(player.getEyePosition(), Vec3.atCenterOf(pos),
				ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
		return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().distSqr(pos) <= within * within;
	}

	private Target pickSeen(OreKind kind, LocalPlayer player, long now) {
		Vec3 eye = player.getEyePosition();
		List<VeinMemory.Vein> veins = memory.veins(kind, now);
		List<VeinMemory.Vein> fresh = veins.stream().filter(vein -> !started(vein, now)).toList();
		Target next = TargetPicker.pick(kind, fresh, eye.x, eye.y, eye.z, settings.range, target);
		if (next == null && kind == OreKind.TUNGSTEN) {
			// All were left already: take the one left longest ago, never the one just mined.
			veins = veins.stream().min(Comparator.comparingLong(this::startedUntil)).stream().toList();
		}
		// With nothing else around, an unfinished vein is better than none.
		return next != null ? next : TargetPicker.pick(kind, veins, eye.x, eye.y, eye.z, settings.range, target);
	}

	private boolean started(VeinMemory.Vein vein, long now) {
		return startedUntil(vein) > now;
	}

	private long startedUntil(VeinMemory.Vein vein) {
		long until = 0;
		for (BlockPos pos : vein.blocks()) until = Math.max(until, startedUntil.getOrDefault(pos, 0L));
		return until;
	}

	/** Leaves every remembered block of a vein, so no part of it counts as another vein. */
	private void leaveSeenVein(OreKind kind, BlockPos ore, long now) {
		long until = now + kind.regrowMillis;
		startedUntil.values().removeIf(time -> time <= now);
		startedUntil.put(ore, until);
		for (VeinMemory.Vein vein : memory.veins(kind, now)) {
			if (vein.nearestTo(ore.getX() + 0.5, ore.getY() + 0.5, ore.getZ() + 0.5).closerThan(ore, 4)) {
				for (BlockPos pos : vein.blocks()) startedUntil.put(pos, until);
			}
		}
	}

	private int miningSpread() {
		return tabSpread >= 0 ? tabSpread : settings.miningSpread;
	}

	/** Remembers the blocks the player starts to mine, because Mining Spread avoids them. */
	private void noteHits(Minecraft client) {
		long now = System.currentTimeMillis();
		hitAt.values().removeIf(time -> now - time > STARTED_MILLIS);
		if (client.options.keyAttack.isDown() && client.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
			hitAt.put(hit.getBlockPos().immutable(), now);
		}
	}

	/** The tungsten around a published vein. */
	private Set<BlockPos> tungstenAround(ClientLevel level, BlockPos vein) {
		Set<BlockPos> ore = new HashSet<>();
		for (BlockPos pos : BlockPos.betweenClosed(vein.offset(-VEIN_RADIUS, -VEIN_RADIUS, -VEIN_RADIUS),
				vein.offset(VEIN_RADIUS, VEIN_RADIUS, VEIN_RADIUS))) {
			if (kindOf(level.getBlockState(pos)) == OreKind.TUNGSTEN) ore.add(pos.immutable());
		}
		return ore;
	}

	/** Blocks with an open side, the others can't be hit yet. */
	static List<BlockPos> exposed(ClientLevel level, Collection<BlockPos> ore) {
		List<BlockPos> result = new ArrayList<>();
		for (BlockPos pos : ore) {
			for (Direction side : Direction.values()) {
				BlockPos next = pos.relative(side);
				if (level.getBlockState(next).getCollisionShape(level, next).isEmpty()) {
					result.add(pos);
					break;
				}
			}
		}
		return result;
	}

	/** The next block of a vein: the best one for Mining Spread, or the closest once only scraps are left. */
	private Target nextTungsten(LocalPlayer player, Set<BlockPos> ore, List<BlockPos> reachable) {
		BlockPos previous = target != null && target.kind() == OreKind.TUNGSTEN ? target.pos() : null;
		SpreadPlan.Break best = SpreadPlan.best(ore, reachable, hitAt.keySet(), miningSpread(), player.getEyePosition(), previous);
		if (best != null) return new Target(OreKind.TUNGSTEN, best.pos(), best.yield());
		return reachable.stream().min(Comparator.comparingDouble(pos -> pos.distToCenterSqr(player.getEyePosition())))
				.map(pos -> new Target(OreKind.TUNGSTEN, pos, 1)).orElse(null);
	}

	/** In a mineshaft: the closest seen vein, until enough of it is mined. */
	private Target pickShaftTungsten(ClientLevel level, LocalPlayer player, long now) {
		Vec3 eye = player.getEyePosition();
		List<VeinMemory.Vein> veins = new ArrayList<>(memory.veins(OreKind.TUNGSTEN, now));
		veins.removeIf(vein -> started(vein, now) || distance(vein, eye) > settings.range);
		veins.sort(Comparator.comparingDouble(vein -> distance(vein, eye)));
		if (shaftVein != null) {
			VeinMemory.Vein current = null;
			for (VeinMemory.Vein vein : veins) {
				if (vein.nearestTo(shaftVein.getX() + 0.5, shaftVein.getY() + 0.5, shaftVein.getZ() + 0.5).closerThan(shaftVein, 4)
						&& (current == null || vein.size() > current.size())) current = vein;
			}
			if (current != null) {
				shaftMost = Math.max(shaftMost, current.size());
				veinMined = 100 - 100 * current.size() / shaftMost;
				veins.remove(current);
				if (veinMined < settings.veinPercent) veins.addFirst(current);
				else leaveSeenVein(OreKind.TUNGSTEN, current.blocks().getFirst(), now);
			}
			if (current == null || veinMined >= settings.veinPercent) shaftVein = null;
		}
		for (VeinMemory.Vein vein : veins) {
			Set<BlockPos> ore = new HashSet<>(vein.blocks());
			ore.removeIf(pos -> level.isLoaded(pos) && kindOf(level.getBlockState(pos)) != OreKind.TUNGSTEN);
			Target next = nextTungsten(player, ore, exposed(level, ore));
			if (next == null) continue;
			if (shaftVein == null || !vein.blocks().contains(shaftVein) && !next.pos().closerThan(shaftVein, 4)) {
				shaftMost = vein.size();
				veinMined = 0;
			}
			shaftVein = next.pos();
			return next;
		}
		return null;
	}

	private static double distance(VeinMemory.Vein vein, Vec3 from) {
		return Vec3.atCenterOf(vein.nearestTo(from.x, from.y, from.z)).distanceTo(from);
	}
	/** Leaves the current target for the next one. */
	void skip() {
		if (settings.adg) adg.skip();
		if (target == null) return;
		long now = System.currentTimeMillis();
		if (target.kind() == OreKind.TREE) trees.skip(now);
		else if (target.kind() == OreKind.GLACITE && spot != null) markSpotUsed(now);
		else if (target.kind() == OreKind.CORPSE) corpses.skip(target.pos());
		else if (target.kind() == OreKind.GEMSTONE && area == Area.MINESHAFT) {
			visited.add(target.pos());
			leaveSeenVein(OreKind.GEMSTONE, target.pos(), now);
			gemVein = null;
			gemMost = 0;
		}
		else if (target.kind() == OreKind.GEMSTONE) jadeRoute.skip();
		else if (area != Area.MINESHAFT && target.kind() == OreKind.TUNGSTEN) {
			leaveVein(now);
		} else leaveSeenVein(target.kind(), target.pos(), now);
		repick = true;
	}

	private void leaveVein(long now) {
		for (RouteMap.Node node : tunnelRoutes.nodes()) {
			// Published veins this close together share their ore.
			if (node.tungsten() && node.pos().closerThan(tunnelVein, VEIN_RADIUS)) {
				minedOutUntil.put(node.pos(), now + OreKind.TUNGSTEN.regrowMillis);
			}
		}
	}

	/** What to mine while the ability recharges. */
	private Target pickFiller(ClientLevel level, LocalPlayer player, long now) {
		if (area != Area.MINESHAFT) return pickTunnelTungsten(level, player, now);
		Target next = pickShaftTungsten(level, player, now);

		// Leftovers are better than nothing.
		return next != null ? next : pickSeen(OreKind.TUNGSTEN, player, now);
	}

	/**
	 * Looks how much of the published veins in view is mined. Mined ore turns into bedrock until it grows back, so
	 * that also shows for veins that somebody else mined.
	 */
	private void checkVeins(ClientLevel level, LocalPlayer player, long now) {
		for (RouteMap.Node node : tunnelRoutes.nodes()) {
			if (!node.tungsten() || !canCheck(level, player, node.pos(), VEIN_CHECK_RANGE)) continue;
			int ore = 0, bedrock = 0;
			for (BlockPos pos : BlockPos.betweenClosed(node.pos().offset(-VEIN_RADIUS, -VEIN_RADIUS, -VEIN_RADIUS),
					node.pos().offset(VEIN_RADIUS, VEIN_RADIUS, VEIN_RADIUS))) {
				BlockState state = level.getBlockState(pos);
				if (kindOf(state) == OreKind.TUNGSTEN) ore++;
				else if (state.getBlock() == Blocks.BEDROCK) bedrock++;
			}
			int whole = Math.max(ore + bedrock, mostOre.merge(node.pos(), ore, Math::max));
			int mined = whole == 0 ? 100 : 100 - 100 * ore / whole;
			if (node.pos().equals(tunnelVein)) veinMined = mined;
			setBroken(node.pos(), mined >= settings.veinPercent, OreKind.TUNGSTEN, now);
		}
	}

	/** The next tungsten vein of the fixed route. */
	private Target pickTunnelTungsten(ClientLevel level, LocalPlayer player, long now) {
		checkVeins(level, player, now);
		List<RouteMap.Node> nodes = tunnelRoutes.nodes();
		int next = tungstenRoute.next(tunnelSearch::distanceTo, i -> tunnelSearch.distanceTo(i) == Double.MAX_VALUE
				|| usedUntil(nodes.get(i).pos()) > now);
		// Everything was mined: head for the vein that grows back first.
		boolean allUsed = next < 0;
		if (allUsed) {
			for (int i : tungstenRoute.order()) {
				if (tunnelSearch.distanceTo(i) == Double.MAX_VALUE) continue;
				if (next < 0 || usedUntil(nodes.get(i).pos()) < usedUntil(nodes.get(next).pos())) next = i;
			}
			if (next < 0) return null;
		}
		BlockPos vein = nodes.get(next).pos();
		if (!vein.equals(tunnelVein)) {
			nothingInView = 0;
			veinMined = 0;
		}
		tunnelVein = vein;
		if (!allUsed && tunnelVein.closerToCenterThan(player.position(), MARK_RANGE)) {
			Set<BlockPos> ore = tungstenAround(level, tunnelVein);
			// Only mark blocks that were in view.
			Target block = nextTungsten(player, ore, exposed(level, ore).stream().filter(memory::knows).toList());
			if (block != null) {
				nothingInView = 0;
				return block;
			}
			// Nothing left that can be mined. Wait a moment, blocks may just be coming into view.
			if (tunnelVein.closerToCenterThan(player.position(), VEIN_REACH) && ++nothingInView >= NOTHING_LOOKS) {
				nothingInView = 0;
				leaveVein(now);
				repick = true;
			}
		}
		// Once its ore has been in view, point at the ore itself.
		BlockPos ore = memory.nearest(OreKind.TUNGSTEN, tunnelVein, VEIN_RADIUS + 2, now);
		return new Target(OreKind.TUNGSTEN, ore != null ? ore : tunnelVein, 1);
	}
	private BlockPos tunnelVein;

	private void setTarget(Target next) {
		target = next;
		if (next == null) {
			spot = null;
			path = List.of();
			pathGoal = null;
			search = null;
			line = null;
			oldLine = null;
		}
	}

	// ---- Finding the way there ----

	private void followPath(ClientLevel level, LocalPlayer player) {
		if (target == null) return;
		// At a glacite spot, go to where to stand. The aim is often buried or out of reach.
		BlockPos goal = spot != null ? spot.stand().above() : target.pos();
		// The aim moves by a few blocks while a vein is mined or seen better. The old path stays useful until then.
		boolean newGoal = pathGoal == null || pathGoal.distSqr(goal) > 9;
		if (newGoal) {
			pathGoal = goal;
			pathIsExact = false;
			partial = false;
			pathTick = ticks;
			search = null;
		}
		double offPath = line == null ? Double.MAX_VALUE : line.distanceTo(player.getEyePosition());
		// Nearby the exact path takes over, so only a route that was left or is old gets replaced.
		boolean oldRoute = newGoal || line == null || ticks - pathTick >= REFRESH_TICKS * 3 || offPath > OFF_PATH * 2;
		if (!pathIsExact && tunnelSearch != null && oldRoute && (newGoal || ticks % 10 == 0)) {
			List<Vec3> route = tunnelSearch.pathTo((area.hasTrees() ? trees.map() : tunnelRoutes).nearest(goal));
			if (!route.isEmpty()) {
				route.add(Vec3.atCenterOf(goal));
				setPath(PathSearch.round(route, (a, b) -> clear(level, player, a, b)));
			}
		}

		boolean near = area == Area.MINESHAFT
				|| goal.closerToCenterThan(player.position(), TUNNEL_SEARCH_RANGE);
		// The player has moved on, so an answer from back there is of no use. Without any line, it is better than starting
		// over: someone who teleports a lot would never get one.
		boolean lateSearch = search != null && line != null && !searchStart.closerThan(player.blockPosition(), 16);
		if (!near) {
			pathIsExact = false;
			search = null;
		} else if (lateSearch || search == null && (newGoal || line == null && ticks % 5 == 0 || ticks % 10 == 0
				&& (!pathIsExact || ticks - pathTick >= REFRESH_TICKS || offPath > OFF_PATH))) {
			// A new line should show up at once. Looking it over again later finds the shorter ways.
			boolean quick = line == null || lateSearch || ticks - pathTick < REFRESH_TICKS;
			searchStart = player.blockPosition().immutable();
			search = new PathSearch(pos -> level.isLoaded(pos)
					&& level.getBlockState(pos).getCollisionShape(level, pos).isEmpty(),
					searchStart, goal, SEARCH_MAX_NODES, quick ? PathSearch.QUICK : PathSearch.EXACT);
		}
		if (search != null && search.run(System.nanoTime() + SEARCH_NANOS_PER_TICK * (line == null ? 2 : 1))) {
			pathIsExact = search.found();
			// Out of reach: a line most of the way there is better than none.
			boolean wasPartial = partial;
			partial = !pathIsExact;
			if (pathIsExact || wasPartial || line == null) setPath(search.path());
			search = null;
		}
		// A line to the previous target is only kept for the moment it takes to find the new way.
		if (line != null && !partial && line.end().distanceTo(Vec3.atCenterOf(target.pos())) > 16 && ticks - pathTick > 20) line = null;
		// The next block of a vein is often right beside the last one, so the way there stays and only the end moves.
		if (line != null && !target.pos().equals(lineTarget) && pathGoal.closerThan(target.pos(), 4)) setLine();
		if (line != null) curveGoal = visibleLength(level, player);
	}

	private void setPath(List<Vec3> points) {
		path = points;
		pathTick = ticks;
		setLine();
	}

	private void setLine() {
		lineTarget = target.pos();
		List<Vec3> whole = new ArrayList<>(path);
		// The search ends beside the ore, so the last step is short and in the open. Ability spots are aimed at from afar.
		Vec3 end = Vec3.atCenterOf(target.pos());
		if (path.getLast().distanceTo(end) < (spot != null ? 14 : 4.5)) whole.add(end);
		PathLine next = new PathLine(whole);
		// The same trip slides into place. A new trip grows out of the player.
		oldLine = line != null && line.end().distanceTo(next.end()) < 6 ? line : null;
		line = next;
		lineNanos = System.nanoTime();
	}

	/** How far ahead the curve can join the path without passing through a wall. */
	private double visibleLength(ClientLevel level, LocalPlayer player) {
		Vec3 eye = player.getEyePosition();
		double from = line.project(eye), length = 1;
		while (length < CURVE_LENGTH && clear(level, player, eye, line.at(from + length))) length++;
		return length;
	}
	private static boolean clear(ClientLevel level, LocalPlayer player, Vec3 from, Vec3 to) {
		return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player))
				.getType() == HitResult.Type.MISS;
	}

	// ---- Remembering what was seen ----

	/** Casts rays across the player's view and remembers the ore they land on. */
	private void look(ClientLevel level, LocalPlayer player, long now) {
		Vec3 eye = player.getEyePosition();
		float pitch = player.getViewXRot(1);
		float yaw = player.getViewYRot(1);
		// Light passes through stained glass, so rays that look for gemstones have to stop at it.
		boolean gems = area == Area.MINESHAFT ? gemsWorth() : settings.jadeRoute;
		ClipContext.Block shape = gems ? ClipContext.Block.COLLIDER : ClipContext.Block.VISUAL;
		for (int i = 0; i < RAYS_PER_TICK; i++) {
			double rayPitch = Math.clamp(pitch + (random.nextDouble() * 2 - 1) * RAY_SPREAD_Y, -90, 90);
			double rayYaw = yaw + (random.nextDouble() * 2 - 1) * RAY_SPREAD_X;
			Vec3 end = eye.add(Vec3.directionFromRotation((float) rayPitch, (float) rayYaw).scale(SIGHT_RANGE));
			BlockHitResult hit = level.clip(new ClipContext(eye, end, shape, ClipContext.Fluid.NONE, player));
			if (hit.getType() == HitResult.Type.BLOCK) remember(level, hit.getBlockPos(), now);
		}
		if (area.hasTrees()) return;
		// Blocks mined to air no longer stop a ray, so check the ones within arm's reach directly.
		for (BlockPos pos : memory.within(eye.x, eye.y, eye.z, RECHECK_RANGE)) {
			if (kindOf(level.getBlockState(pos)) == null) memory.sawMined(pos, now);
		}
		if (ticks % 10 != 0) return;
		// Farther away, check the remembered ones that are in plain view.
		int checks = 0;
		for (BlockPos pos : memory.within(eye.x, eye.y, eye.z, SIGHT_RANGE)) {
			if (!memory.available(pos, now) || !level.isLoaded(pos) || kindOf(level.getBlockState(pos)) != null) continue;
			if (canSee(level, player, pos, 0)) memory.sawMined(pos, now);
			if (++checks >= 200) break;
		}
	}

	private void remember(ClientLevel level, BlockPos pos, long now) {
		if (area.hasTrees()) {
			trees.saw(level, pos);
			return;
		}
		OreKind kind = kindOf(level.getBlockState(pos));
		if (kind != null) {
			memory.saw(pos, kind);
		} else if (memory.knows(pos)) {
			memory.sawMined(pos, now);
		}
	}

	private OreKind kindOf(BlockState state) {
		Block block = state.getBlock();
		if (block == Blocks.PACKED_ICE) return OreKind.GLACITE;
		// Cobblestone holds tungsten too, but clay gives more, so only clay is worth going for.
		if (block == Blocks.CLAY) return OreKind.TUNGSTEN;
		if (area == Area.MINESHAFT) {
			// Only full blocks. Panes give less, so they are not worth staying for.
			return block == gemGlass ? OreKind.GEMSTONE : null;
		}
		return block == Blocks.STAINED_GLASS.lime() ? OreKind.GEMSTONE : null;
	}

	/** Every mineshaft layout is always built the same way, so each one gets its own file. */
	private void openMemory() {
		String name;
		if (area == Area.TUNNELS || area == Area.BASE_CAMP) name = "veins.txt";
		else if (!layout.isEmpty()) name = "veins-" + layout + ".txt";
		else return;
		Path file = folder.resolve(name);
		if (file.equals(memoryFile)) return;
		save();
		memory = new VeinMemory();
		memoryFile = file;
		try {
			SaveFile.load(file, memory);
		} catch (IOException e) {
			LOGGER.warn("Could not read {}", file, e);
		}
	}

	private void save() {
		if (memoryFile == null) return;
		try {
			SaveFile.save(memoryFile, memory);
		} catch (IOException e) {
			LOGGER.warn("Could not write {}", memoryFile, e);
		}
	}

	/** Only looks at the menu the player has open. */
	private void readGear(Minecraft client, LocalPlayer player, List<String> tabList) {
		tabList.forEach(gear::onText);
		if (client.gui.screen() instanceof AbstractContainerScreen<?> screen) {
			gear.read(screen.getTitle().getString(), screen.getMenu().slots.stream().filter(slot -> slot.container != player.getInventory())
					.map(Slot::getItem).toList());
		} else if (client.gui.screen() instanceof SettingsScreen) {
			List<ItemStack> stacks = new ArrayList<>();
			for (int i = 0; i < player.getInventory().getContainerSize(); i++) stacks.add(player.getInventory().getItem(i));
			gear.read(Gear.INVENTORY, stacks);
		}
	}

	private Path gearFile() {
		return folder.resolve("gear.json");
	}

	private Path shaftFile() {
		return folder.resolve("mineshafts.txt");
	}

	private void saveLogs() {
		try {
			money.earnings.shafts.save(shaftFile());
		} catch (IOException e) {
			LOGGER.warn("Could not write the mineshaft log", e);
		}
		try {
			gear.save(gearFile());
		} catch (IOException e) {
			LOGGER.warn("Could not write the remembered gear", e);
		}
	}

	/** Empty if the file is not there. The public version comes without the spots and routes nobody gave permission for. */
	private static List<String> resource(String name) {
		InputStream file = GlaciteGuide.class.getResourceAsStream("/glacite/" + name);
		if (file == null) return List.of();
		try (BufferedReader reader = new BufferedReader(new InputStreamReader(file, StandardCharsets.UTF_8))) {
			return reader.lines().filter(line -> !line.isBlank()).toList();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	// ---- Drawing ----

	private void placeLineStart(LevelExtractionContext context) {
		camera = context.camera().position();
		forward = new Vec3(context.camera().forwardVector());
		// Straight ahead, which is where the crosshair is.
		lineStart = camera.add(forward.scale(1.5));
	}

	private static double secondsSince(long nanos, long now) {
		return (now - nanos) / 1e9;
	}

	private void draw() {
		Target current = target;
		tags.clear();
		drawBestMithril();
		drawAdg();
		if (current == null || lineStart == null) return;
		if (area == Area.MINESHAFT && settings.corpses) {
			boolean searching = current.kind() == OreKind.CORPSE;
			for (Spot place : corpses == null ? List.<Spot>of() : corpses.spots()) {
				if (place.pos().equals(current.pos())) continue;
				if (place.state() == CorpseRun.State.FOUND || searching && place.state() == CorpseRun.State.UNKNOWN) {
					drawMarker(place.pos(), corpseLabel(place), Look.SOFT, false);
				}
			}
		}

		long now = System.nanoTime();
		double frame = Math.min(0.1, secondsSince(frameNanos, now));
		frameNanos = now;
		int wanted = LineStyle.of(settings, current.kind());
		if (wanted != color) {
			oldColor = color == 0 ? wanted : color;
			color = wanted;
			colorNanos = now;
		}
		int shown = ARGB.srgbLerp((float) PathLine.ease(secondsSince(colorNanos, now) / BLEND_SECONDS), oldColor, color);

		if (line != null) {
			curve += (curveGoal - curve) * (1 - Math.exp(-8 * frame));
			double at = line.project(camera);
			remaining = camera.distanceTo(line.at(at)) + line.length() - at;
			drawLine(points(at, now), shown);
		} else {
			remaining = camera.distanceTo(Vec3.atCenterOf(current.pos()));
		}
		if (spot != null) drawMarker(spot.stand(), "Stand here", Look.second(), false);
		drawMarker(current.pos(), label(), shown, true);
	}

	/** Straight to the next place, also through walls: the ways there are jumps and leaps, not paths. */
	private void drawAdg() {
		BlockPos goal = settings.adg ? adg.goal() : null;
		if (goal == null || lineStart == null) return;
		Vec3 center = Vec3.atCenterOf(goal);
		int pieces = Math.max(1, (int) Math.ceil(lineStart.distanceTo(center) / LINE_PIECE));
		for (int i = 0; i < pieces; i++) {
			Gizmos.line(lineStart.lerp(center, (double) i / pieces), lineStart.lerp(center, (i + 1.0) / pieces), settings.adgColor, settings.lineWidth).setAlwaysOnTop();
		}
		Gizmos.cuboid(new AABB(goal).inflate(0.02), GizmoStyle.strokeAndFill(settings.adgColor, 3, ARGB.color(settings.filledMarkers ? 90 : 0, settings.adgColor))).setAlwaysOnTop();
		tags.add(new Tag(center.add(0, 0.8, 0), adg.step().text(), Math.round(camera.distanceTo(center)) + "m", settings.adgColor));
	}

	/** The one block to mine next in the Dwarven Mines. There is no line, it is always close by. */
	private void drawBestMithril() {
		MithrilPlan.Pick best = mithril.best();
		if (best == null) return;
		int shown = mithrilColor(best);
		Gizmos.cuboid(new AABB(best.pos()).inflate(0.02), GizmoStyle.strokeAndFill(shown, 3,
				ARGB.color(settings.filledMarkers ? 60 : 0, shown))).setAlwaysOnTop();
		tags.add(new Tag(Vec3.atCenterOf(best.pos()).add(0, 0.8, 0), mithrilName(best), "x" + best.blocks(), shown));
	}

	private int mithrilColor(MithrilPlan.Pick best) {
		return best.ore() == MithrilPlan.Ore.TITANIUM ? settings.titaniumColor : settings.mithrilColor;
	}

	private static String mithrilName(MithrilPlan.Pick best) {
		return best.ore() == MithrilPlan.Ore.TITANIUM ? "Titanium" : "Mithril";
	}

	/** This frame's line, including any movement it is still in. */
	private List<Vec3> points(double at, long now) {
		List<Vec3> points = line.lead(lineStart, at, curve);
		double age = secondsSince(lineNanos, now);
		if (oldLine == null) {
			if (age >= GROW_SECONDS) return points;
			return PathLine.cut(points, new PathLine(points).length() * PathLine.ease(age / GROW_SECONDS));
		}
		if (age < BLEND_SECONDS) {
			return PathLine.blend(oldLine.lead(lineStart, oldLine.project(camera), curve), points,
					PathLine.ease(age / BLEND_SECONDS));
		}
		oldLine = line;
		return points;
	}

	/** What was drawn last, for the in-game test. */
	List<Vec3> drawn = List.of();

	private void drawLine(List<Vec3> points, int shown) {
		drawn = points;
		// Walls hide the line, so it reads as going around them.
		double seconds = LineStyle.seconds(), along = 0;
		if (LineStyle.dashed(settings)) {
			PathLine whole = new PathLine(points);
			for (double end = -LineStyle.shift(settings.lineStyle, seconds); end < whole.length(); end += LineStyle.PERIOD) {
				// Counted from the target back to the player.
				double to = whole.length() - Math.max(0, end), from = Math.max(0, whole.length() - end - LineStyle.DASH);
				if (to > from) piece(whole.at(from), whole.at(to), LineStyle.along(settings, shown, from, seconds));
			}
			return;
		}
		for (int i = 1; i < points.size(); i++) {
			Vec3 from = points.get(i - 1), to = points.get(i);
			// The game sometimes drops a long line that runs away from the camera, short pieces always show.
			int pieces = Math.max(1, (int) Math.ceil(from.distanceTo(to) / LINE_PIECE));
			for (int piece = 0; piece < pieces; piece++) {
				piece(from.lerp(to, (double) piece / pieces), from.lerp(to, (piece + 1.0) / pieces),
						LineStyle.along(settings, shown, along, seconds));
				along += from.distanceTo(to) / pieces;
			}
		}
	}

	private void piece(Vec3 from, Vec3 to, int shown) {
		if (settings.lineStyle == LineStyle.GLOW) Gizmos.line(from, to, LineStyle.glow(shown), settings.lineWidth * LineStyle.GLOW_WIDTH);
		Gizmos.line(from, to, shown, settings.lineWidth);
	}

	String label() {
		return switch (target.kind()) {
			case GLACITE -> spot != null ? "Aim Pickobulus" : "Glacite x" + target.size();
			case TUNGSTEN -> "Tungsten";
			case TREE -> trees.label();
			case GEMSTONE -> area != Area.MINESHAFT ? "Jade route"
					: ability.isReady() && Vec3.atCenterOf(target.pos()).distanceTo(camera) < BOOST_RANGE ? "Use Mining Speed Boost" : Mineshafts.gemName(layout) + (target.size() > 1 ? " x" + target.size() : "");
			case CORPSE -> corpseLabel(corpses == null ? null : corpses.spots().stream()
					.filter(place -> place.pos().equals(target.pos())).findFirst().orElse(null));
		};
	}

	private void drawMarker(BlockPos pos, String label, int shown, boolean main) {
		Vec3 center = Vec3.atCenterOf(pos);
		double distance = camera.distanceTo(center);
		// Clear up close where the block itself matters, stronger from afar.
		int fill = ARGB.color(!settings.filledMarkers ? 0 : (int) (255 * Math.clamp(0.1 + distance * 0.012, 0.15, main ? 0.5 : 0.3)), shown);
		// A tree gets no marked block, only its name.
		if (!main || target.kind() != OreKind.TREE) Gizmos.cuboid(new AABB(pos).inflate(0.02), GizmoStyle.strokeAndFill(shown, main ? 3 : 1.5f, fill)).setAlwaysOnTop();
		if (!main && distance < 4) return;
		tags.add(new Tag(center.add(0, 0.8, 0), label, main ? Math.round(remaining) + "m" : "", shown));
	}

	/** Draws the labels on the screen instead of in the world, where the smooth font stays sharp. */
	private void drawTags(GuiGraphicsExtractor graphics) {
		if (!settings.labels || camera == null) return;
		for (Tag tag : tags) {
			// Points behind the player would show up mirrored.
			if (tag.at.subtract(camera).dot(forward) < 0.1) continue;
			Vec3 on = Minecraft.getInstance().gameRenderer.projectPointToScreen(tag.at);
			if (Math.abs(on.x) > 1.2 || Math.abs(on.y) > 1.2) continue;
			Look.tag(graphics, (on.x + 1) / 2 * graphics.guiWidth(), (1 - on.y) / 2 * graphics.guiHeight(),
					settings.textSize / (tag.distance.isEmpty() ? 125f : 100f), tag.name, tag.distance, tag.color);
		}
	}
	List<InfoPanel.Line> panelLines() {
		LocalPlayer player = Minecraft.getInstance().player;
		if (settings.adg && adg.part() != null && player != null) return adg.lines(player.position(), settings.adgColor, System.currentTimeMillis());
		MithrilPlan.Pick best = mithril.best();
		if (target == null && best == null) return List.of();
		List<InfoPanel.Line> lines = new ArrayList<>();
		if (target != null && target.kind() == OreKind.TREE) {
			return List.of(new InfoPanel.Line("Next tree", Look.TEXT), new InfoPanel.Line(label() + "  " + Math.round(remaining) + "m", panelAccent()),
					new InfoPanel.Line(trees.progress(), 0xFFFFFFFF));
		}
		lines.add(new InfoPanel.Line("Go here next", Look.TEXT));
		if (best != null) lines.add(new InfoPanel.Line(mithrilName(best) + ", breaks " + best.blocks() + " blocks", panelAccent()));
		else lines.add(new InfoPanel.Line(label() + "  " + Math.round(remaining) + "m", panelAccent()));
		lines.add(ability.isReady() ? new InfoPanel.Line("Pickaxe power ready", 0xFF6BE675)
				: new InfoPanel.Line("Pickaxe power " + ability.timeLeft(), 0xFFC3CDE6));
		if (target == null) return lines;
		if (target.kind() == OreKind.CORPSE && corpses != null && !corpses.leftText(true).isEmpty()) {
			lines.add(new InfoPanel.Line("Still to find: " + corpses.leftText(true), 0xFFFFFFFF));
		}
		if (target.kind() == OreKind.TUNGSTEN) {
			String mined = veinMined + "% mined";
			lines.add(new InfoPanel.Line(area == Area.MINESHAFT ? mined : "Ore spot " + tungstenRoute.position() + " of "
					+ tungstenRoute.order().size() + ", " + mined, 0xFFFFFFFF));
		}
		if (settings.jadeRoute && area != Area.MINESHAFT && jadeRoute.position() > 0) {
			lines.add(new InfoPanel.Line("Stop " + jadeRoute.position() + " of " + jadeRoute.stops().size(), 0xFFFFFFFF));
		}
		return lines;
	}

	String panelIcon() {
		if (settings.adg && adg.part() != null) return "flag";
		return target != null && target.kind() == OreKind.TREE ? "pin" : "pickaxe";
	}

	int panelAccent() {
		if (settings.adg && adg.part() != null) return settings.adgColor;
		if (mithril.best() != null) return mithrilColor(mithril.best());
		return target == null ? Look.first() : LineStyle.of(settings, target.kind());
	}
	// ---- Commands and game text ----

	private void registerCommands() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> dispatcher.register(
				ClientCommands.literal("bbsm")
						.executes(context -> {
							// The chat screen is still closing, so open this one on the next tick.
							openSettings = true;
							return 1;
						})
						.then(ClientCommands.literal("toggle").executes(context -> {
							settings.enabled = !settings.enabled;
							saveSettings();
							context.getSource().sendFeedback(text("Guide lines " + (settings.enabled ? "on" : "off")));
							return 1;
						}))
						.then(ClientCommands.literal("skip").executes(context -> {
							skip();
							return 1;
						}))
						.then(ClientCommands.literal("corpses")
								.then(ClientCommands.literal("yes").executes(context -> {
									context.getSource().sendFeedback(answerCorpses(true));
									return 1;
								}))
								.then(ClientCommands.literal("no").executes(context -> {
									context.getSource().sendFeedback(answerCorpses(false));
									return 1;
								})))
						.then(ClientCommands.literal("prices").executes(context -> {
							settings.npcPrices = !settings.npcPrices;
							saveSettings();
							context.getSource().sendFeedback(text("Counting " + (settings.npcPrices ? "NPC" : "Bazaar") + " prices"));
							return 1;
						}))
						.then(ClientCommands.literal("route").executes(context -> {
							setRoute(!settings.jadeRoute);
							saveSettings();
							context.getSource().sendFeedback(text("Jade route " + (settings.jadeRoute ? "on" : "off")));
							return 1;
						}))
						.then(ClientCommands.literal("status").executes(context -> {
							context.getSource().sendFeedback(text("Area: " + area
									+ (layout.isEmpty() ? "" : " " + layout)
									+ ", ability: " + (ability.isReady() ? "ready" : "recharging")
									+ ", jade route: " + (settings.jadeRoute ? "on" : "off")
									+ ", range: " + settings.range
									+ ", Mining Spread: " + miningSpread() + (tabSpread >= 0 ? " (tab list)" : " (settings)")
									+ ", target: " + (target == null ? "none" : target.kind() + " at "
									+ target.pos().toShortString())
									+ ", path points: " + path.size()
									+ (area.hasTrees() ? ", " + trees.progress() + ", trees known: " + trees.trees().size() : "")
									+ (corpses == null ? "" : ", corpses left: " + corpses.leftText(true))
									+ ", blocks seen: " + memory.count(OreKind.TUNGSTEN) + " tungsten, "
									+ memory.count(OreKind.GLACITE) + " glacite"));
							return 1;
						}))
						.then(ClientCommands.literal("range").then(ClientCommands.argument("blocks",
								IntegerArgumentType.integer(10, 500)).executes(context -> {
							settings.range = IntegerArgumentType.getInteger(context, "blocks");
							saveSettings();
							context.getSource().sendFeedback(text("Range set to " + settings.range + " blocks"));
							return 1;
						})))
						.then(ClientCommands.literal("clear").executes(context -> {
							if (area.hasTrees()) {
								try {
									trees.forget();
								} catch (IOException e) {
									LOGGER.warn("Could not forget the trees", e);
								}
							}
							memory.clear();
							setTarget(null);
							save();
							context.getSource().sendFeedback(text(area.hasTrees() ? "Forgot the trees seen here" : "Forgot the veins seen here"));
							return 1;
						}))));
	}

	private static void say(LocalPlayer player, String message) {
		player.sendSystemMessage(text(message));
	}

	private static Component text(String message) {
		return Look.message(message);
	}

	private static List<String> tabListLines(Minecraft client) {
		List<String> lines = new ArrayList<>();
		if (client.getConnection() == null) return lines;
		for (PlayerInfo info : client.getConnection().getListedOnlinePlayers()) {
			Component name = info.getTabListDisplayName();
			if (name != null) lines.add(name.getString());
		}
		return lines;
	}

	private static List<String> sidebarLines(Scoreboard scoreboard) {
		List<String> lines = new ArrayList<>();
		Objective objective = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
		if (objective == null) return lines;
		for (PlayerScoreEntry entry : scoreboard.listPlayerScores(objective)) {
			PlayerTeam team = scoreboard.getPlayersTeam(entry.owner());
			lines.add(PlayerTeam.formatNameForTeam(team, entry.ownerName()).getString());
		}
		return lines;
	}
}
