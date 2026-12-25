package bbsm;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The player's mining stats and pet, from the tab list. */
public final class MiningStats {
	/** An icon stands before the number, and something may follow it. */
	private static final Pattern STAT = Pattern.compile("^(Mining Speed|Mining Fortune|Gemstone Fortune|Dwarven Metal Fortune|Pristine"
			+ "|Mining Spread|Gemstone Spread): *([\\d,]+(?:\\.\\d+)?)(?: .*)?$");	private static final Pattern PET_LINE = Pattern.compile("^\\[Lvl \\d+] (.+?)$");
	private static final Pattern PET_CHAT = Pattern.compile(
			"^(?:Autopet equipped your \\[Lvl \\d+] (.+?)! VIEW RULE|You summoned your (.+?)!)(?: \\(\\d+\\))?$");
	private static final Pattern NO_PET = Pattern.compile("^You despawned your .+!(?: \\(\\d+\\))?$");
	/** Blocks are mined no faster than this, unless they break at once. */
	private static final double FASTEST_TICKS = 4;

	private final Map<String, Double> values = new HashMap<>();
	private String pet = "";

	/** Takes over exactly what is shown now, so another tool in hand shows its own stats. */
	public void onTabList(List<String> lines) {
		values.clear();
		for (String line : lines) {
			Matcher matcher = STAT.matcher(AbilityTracker.clean(line));
			if (matcher.matches()) values.put(matcher.group(1), Double.parseDouble(matcher.group(2).replace(",", "")));
		}
		for (int i = 0; i + 1 < lines.size(); i++) {
			if (!AbilityTracker.clean(lines.get(i)).equals("Pet:")) continue;
			Matcher matcher = PET_LINE.matcher(AbilityTracker.clean(lines.get(i + 1)));
			if (matcher.matches()) pet = matcher.group(1);
		}
	}

	public void onChat(String message) {
		String text = AbilityTracker.clean(message);
		Matcher matcher = PET_CHAT.matcher(text);
		if (matcher.matches()) pet = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
		else if (NO_PET.matcher(text).matches()) pet = "";
	}

	public String pet() {
		return pet;
	}

	/** Whether the tab list shows any stat. */
	public boolean known() {
		return !values.isEmpty();
	}

	public boolean has(String stat) {
		return values.containsKey(stat);
	}

	public double get(String stat) {
		return values.getOrDefault(stat, 0.0);
	}

	public String text(String stat) {
		return has(stat) ? String.format(Locale.ROOT, "%,.0f", get(stat)) : "?";
	}

	/**
	 * Raw gemstones per hour without ever stopping, or -1 if a stat is missing. Only for gemstones, it is not
	 * published how much a block of metal drops.
	 */
	public double mostPerHour(Material gem) {
		if (!gem.isGem() || !has("Mining Speed") || !has("Mining Fortune") || !has("Pristine")) return -1;
		double ticks = Math.max(FASTEST_TICKS, gem.strength * 30.0 / Math.max(1, get("Mining Speed")));
		double fortune = 1 + (get("Mining Fortune") + get("Gemstone Fortune")) / 100;
		double pristine = Math.min(100, get("Pristine")) / 100;
		// A block drops 3 to 5 rough ones, or with Pristine a single flawed one worth 80. All 48 Pristine drops in
		// the player's logs were 1 (sometimes 2) times Fortune.
		double drops = fortune * (4 * (1 - pristine) + 80 * pristine);
		return 72_000 / ticks * drops * (1 + (get("Mining Spread") + get("Gemstone Spread")) / 100);
	}
}