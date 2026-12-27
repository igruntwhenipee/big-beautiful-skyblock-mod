package bbsm;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Feeds the money panel: watches what is mined and what the game says about it. */
final class MoneyTracker {
	private static final int GREEN = 0xFF6BE675;
	private static final int GRAY = 0xFFA0A6B0;
	private static final int WHITE = 0xFFFFFFFF;
	static final int GOLD = 0xFFFFD166;

	/** The clock stops after this long without mining, or without moving in the glacite areas. */
	private static final long IDLE_MILLIS = 20_000;
	/** The sacks message comes up to half a minute after the mining. */
	private static final long SACK_MILLIS = 60_000;
	private static final long SAME_MATERIAL_MILLIS = 60_000;
	private static final double MOVED = 0.5;
	/** Say so when the other buyer pays this much more. */
	private static final double WORTH_SWITCHING = 1.01;

	private static final Pattern SACK_TIME = Pattern.compile("\\(Last (\\d+)s");

	private static final List<String> GEM_STATS = List.of("Mining Speed", "Mining Fortune", "Gemstone Fortune", "Pristine", "Mining Spread",
			"Gemstone Spread");
	private static final List<String> METAL_STATS = List.of("Mining Speed", "Mining Fortune", "Dwarven Metal Fortune", "Mining Spread");

	private final Settings settings;
	final Prices prices = new Prices();
	final Earnings earnings = new Earnings(prices);
	final MiningStats stats = new MiningStats();
	private final PriceFetcher fetcher = new PriceFetcher(prices);
	private Material material;
	private long minedMillis, busyMillis, lastTick;
	private Vec3 place = Vec3.ZERO;
	private boolean shown;
	private boolean sacksSeen;

	MoneyTracker(Settings settings) {
		this.settings = settings;
	}

	void tick(Minecraft client, LocalPlayer player, Area area, boolean onSkyblock, boolean miningIsland) {
		long now = System.currentTimeMillis();
		long passed = Math.clamp(now - lastTick, 0, 250);
		lastTick = now;
		shown = false;
		if (!settings.money || !onSkyblock) return;
		fetcher.update(now);
		if (!miningIsland) return;

		if (client.options.keyAttack.isDown() && client.gui.screen() == null && client.hitResult instanceof BlockHitResult hit
				&& hit.getType() == HitResult.Type.BLOCK) {
			String block = BuiltInRegistries.BLOCK.getKey(client.level.getBlockState(hit.getBlockPos()).getBlock()).getPath();
			Material looked = Material.ofBlock(block, area.hasLines());
			if (looked != null) {
				material = looked;
				minedMillis = busyMillis = now;
			}
		}
		if (player.position().distanceTo(place) > MOVED) {
			place = player.position();
			// Walking to a vein or a corpse is part of the work, but only once mining has begun.
			if ((area.hasLines() || area == Area.DWARVEN_MINES) && busyMillis > 0) busyMillis = now;
		}
		if (busyMillis > 0 && now - busyMillis < IDLE_MILLIS) {
			earnings.spend(now - minedMillis < SAME_MATERIAL_MILLIS ? material : null, passed);
		}
		shown = area != Area.NONE || busyMillis > 0 && now - busyMillis < SACK_MILLIS;
	}

	/** Call this often while the mining guide is open. */
	void updateGuidePrices() {
		fetcher.updateGuide(System.currentTimeMillis());
	}

	/** Call this often while the usual price of this item is wanted. */
	void updateUsual(String id) {
		fetcher.updateUsual(id, System.currentTimeMillis());
	}

	void onChat(Component message) {
		long now = System.currentTimeMillis();
		String text = message.getString();
		stats.onChat(text);
		if (busyMillis == 0 || now - busyMillis > SACK_MILLIS) return;
		if (AbilityTracker.clean(text).startsWith("[Sacks]")) {
			List<String> lists = new ArrayList<>();
			message.visit((style, part) -> {
				if (style.getHoverEvent() instanceof HoverEvent.ShowText(Component value)) lists.add(value.getString());
				return Optional.empty();
			}, Style.EMPTY);
			sacksSeen = true;
			Matcher time = SACK_TIME.matcher(AbilityTracker.clean(text));
			earnings.onSacks(lists, now, time.find() ? Long.parseLong(time.group(1)) * 1000 : 0);
		} else {
			earnings.onChat(text, now);
		}
	}

	void reset() {
		earnings.reset();
		busyMillis = 0;
		material = null;
	}

	boolean shown() {
		return shown;
	}

	int accent() {
		return material == null ? GOLD : material.color;
	}

	List<InfoPanel.Line> lines() {
		boolean npc = settings.npcPrices;
		List<InfoPanel.Line> lines = new ArrayList<>();
		lines.add(new InfoPanel.Line("Money per hour", npc ? "NPC" : "Bazaar", GOLD));
		if (!(npc ? prices.hasItems() : prices.hasBazaar() && prices.hasItems())) {
			lines.add(new InfoPanel.Line(fetcher.failed() ? "No prices yet, trying again" : "Getting prices...", GRAY));
		} else {
			if (material != null) {
				lines.add(new InfoPanel.Line(material.label, rate(earnings.rate(material, npc)), material.color));
			}
			lines.add(new InfoPanel.Line("All together", rate(earnings.totalRate(npc)), GREEN));
			if (earnings.hasCorpses()) lines.add(new InfoPanel.Line("From corpses", coins(earnings.corpseLoot(npc)), 0xFFB79CFF));
			if (earnings.keyCost() > 0) lines.add(new InfoPanel.Line("Paid for keys", coins(-earnings.keyCost()), 0xFFB79CFF));
			double most = material == null ? -1 : stats.mostPerHour(material);
			if (most > 0) lines.add(new InfoPanel.Line("The most you could get", coins(most * prices.raw(material, npc)), GRAY));
			lines.add(new InfoPanel.Line("You made in " + time(earnings.sessionMillis()), coins(earnings.sessionCoins(npc)), WHITE));
			if (!sacksSeen && earnings.sessionMillis() > SACK_MILLIS) {
				lines.add(new InfoPanel.Line("Turn on Sack Messages in the SkyBlock settings", GOLD));
			}
			if (material != null && prices.hasBazaar()) {
				double mine = prices.raw(material, npc), other = prices.raw(material, !npc);
				if (mine > 0 && other > mine * WORTH_SWITCHING) {
					lines.add(new InfoPanel.Line((npc ? "Bazaar" : "NPC") + " pays more",
							"+" + Math.round((other / mine - 1) * 100) + "%", GOLD));
				}
			}
		}
		if (settings.moneyStats) {
			if (stats.known()) {
				boolean gem = material != null && material.isGem();
				for (String stat : gem ? GEM_STATS : METAL_STATS) if (stats.has(stat)) lines.add(new InfoPanel.Line(stat, stats.text(stat), WHITE));
				if (!stats.has("Mining Spread")) lines.add(new InfoPanel.Line("Type /widgets, add Mining Spread", GOLD));
			} else {
				lines.add(new InfoPanel.Line("Type /widgets, turn on Stats", GOLD));
			}
			if (!stats.pet().isEmpty()) lines.add(new InfoPanel.Line("Pet", stats.pet(), WHITE));
		}
		return lines;
	}

	private static String rate(double coins) {
		return Double.isNaN(coins) ? "counting..." : coins(coins);
	}

	static String coins(double coins) {
		double size = Math.abs(coins);
		if (size >= 1e9) return String.format(Locale.ROOT, "%.2fB", coins / 1e9);
		if (size >= 1e6) return String.format(Locale.ROOT, "%.1fM", coins / 1e6);
		if (size >= 1e3) return String.format(Locale.ROOT, "%.0fk", coins / 1e3);
		return String.format(Locale.ROOT, "%.0f", coins);
	}

	static String time(long millis) {
		long minutes = millis / 60_000;
		return minutes >= 60 ? minutes / 60 + "h " + minutes % 60 + "m" : minutes + "m";
	}
}