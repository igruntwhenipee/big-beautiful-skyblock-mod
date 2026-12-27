package bbsm;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** The slayer panel: the quest from the sidebar, the level from the chat, and how long the next level takes. */
final class SlayerTracker {
	private static final int GREEN = 0xFF6BE675, GRAY = 0xFFA0A6B0, WHITE = 0xFFFFFFFF, RED = 0xFFFF7070;
	private static final int[] PRICE = {2_000, 7_500, 20_000, 50_000, 100_000}, XP = {5, 25, 100, 500, 1_500};
	/** The clock stops when the quest stands still for this long. The bosses themselves stay for up to 4 minutes. */
	private static final long IDLE_MILLIS = 60_000, BOSS_MILLIS = 240_000;
	/** The clock never jumps further than this, for example after the game was frozen. */
	private static final long LONGEST_STEP = 2_000;
	/** A boss gives its usual XP, or a little more with a mayor. Anything else was not one single boss. */
	private static final double MOST_BONUS = 1.5;

	enum Boss {
		ZOMBIE("Revenant Horror", 0xFF7FC97F, PRICE, XP),
		SPIDER("Tarantula Broodfather", 0xFFD98C8C, PRICE, XP),
		WOLF("Sven Packmaster", 0xFF9CC9E8, PRICE, XP),
		ENDERMAN("Voidgloom Seraph", 0xFFC792EA, PRICE, XP),
		BLAZE("Inferno Demonlord", 0xFFFFA94D, new int[] {10_000, 25_000, 60_000, 150_000}, XP),
		/** Costs motes, not coins. What tier 5 gives is not certain, so it is only shown once it was measured. */
		VAMPIRE("Riftstalker Bloodfiend", 0xFFFF6B81, new int[0], new int[] {10, 25, 60, 120});

		final String label;
		final int color;
		private final int[] price, xp;

		Boss(String label, int color, int[] price, int[] xp) {
			this.label = label;
			this.color = color;
			this.price = price;
			this.xp = xp;
		}

		/** Zombie Slayer, as the game calls it. */
		String slayer() {
			return name().charAt(0) + name().substring(1).toLowerCase(Locale.ROOT);
		}

		/** Null for a slayer this version does not know. */
		static Boss of(String slayer) {
			for (Boss boss : values()) if (boss.slayer().equals(slayer)) return boss;
			return null;
		}
	}

	record Quest(Boss boss, int tier) {
		private static int at(int[] values, int tier) {
			return tier <= values.length ? values[tier - 1] : 0;
		}
	}

	/** @param left the XP to the next level, 0 if there is none, or -1 if it is not known */
	record Level(int level, int left) {}

	private static final List<String> TIERS = List.of("I", "II", "III", "IV", "V");
	private static final Pattern QUEST = Pattern.compile("(" + Stream.of(Boss.values()).map(boss -> boss.label)
			.collect(Collectors.joining("|")) + ") (I{1,3}|IV|V)");
	private static final Pattern PROGRESS = Pattern.compile("\\(?([\\d.,]+[kKmM]?/[\\d.,]+[kKmM]?)\\)? (Combat XP|Kills)");
	private static final Pattern LEVEL = Pattern.compile("(\\w+) Slayer LVL (\\d+) - (?:Next LVL in ([\\d,]+) XP!|LVL MAXED OUT!)");
	private static final Pattern LEVEL_UP = Pattern.compile("LVL UP!\\s+(\\w+) Slayer LVL (\\d+)");
	private static final Pattern PAID = Pattern.compile("Took ([\\d.,]+)([kKmM]?) coins from your bank for auto-slayer.*");
	private static final String FIGHT = "Slay the boss!", SLAIN = "Boss slain!";

	private final Map<Boss, Level> levels = new EnumMap<>(Boss.class);
	/** What the game really gave and took, which differs from the usual with some mayors and perks. */
	private final Map<Quest, Integer> xpSeen = new HashMap<>(), priceSeen = new HashMap<>();
	private String profile = "";
	private Quest quest, last;
	private String progress = "";
	/** A boss is still to come, so the next message about a slain one counts. */
	private boolean open;
	/** Whether the time counts. A quest that was already going when the game started would make the pace look too good. */
	private boolean clocking;
	private int slain, timed;
	private long clock, timedMillis, busyAt, lastTick;

	/** Reads the sidebar, or the tab list if the quest is only there. Call this often. */
	void tick(List<String> sidebar, List<String> tabList, String profile, long now) {
		if (!profile.equals(this.profile)) {
			// Every profile has its own slayer levels. The first name only says whose levels these are.
			if (!this.profile.isEmpty()) levels.clear();
			this.profile = profile;
		}
		String before = progress;
		Quest was = quest;
		if (!read(sidebar)) read(tabList);
		if (!progress.equals(before) || quest != null && !quest.equals(was)) busyAt = now;
		long still = now - busyAt;
		if (clocking && quest != null && still < (progress.equals(FIGHT) ? BOSS_MILLIS : IDLE_MILLIS)) {
			clock += Math.clamp(now - lastTick, 0, LONGEST_STEP);
		}
		lastTick = now;
	}

	private boolean read(List<String> lines) {
		quest = null;
		progress = "";
		for (String line : lines) {
			String text = AbilityTracker.clean(line);
			Matcher found = QUEST.matcher(text);
			if (found.matches()) {
				for (Boss boss : Boss.values()) {
					if (boss.label.equals(found.group(1))) quest = last = new Quest(boss, TIERS.indexOf(found.group(2)) + 1);
				}
			} else if (text.equals(FIGHT) || text.equals(SLAIN) || PROGRESS.matcher(text).matches()) progress = text;
		}
		if (quest != null && PROGRESS.matcher(progress).matches()) open = true;
		return quest != null;
	}

	/** Between two worlds there is no sidebar. */
	void leave() {
		quest = null;
		progress = "";
	}

	void onChat(String message) {
		String text = AbilityTracker.clean(message);
		switch (text) {
			case "SLAYER QUEST STARTED!" -> open = clocking = true;
			case "SLAYER QUEST FAILED!", "Your Slayer Quest has been cancelled!" -> open = false;
			// Which of the two comes depends on whether the next quest starts by itself.
			case "NICE! SLAYER BOSS SLAIN!", "SLAYER QUEST COMPLETE!" -> {
				if (!open) return;
				open = false;
				slain++;
				if (clocking) {
					timed++;
					timedMillis = clock;
				}
				clocking = true;
			}
			default -> onNumbers(text);
		}
	}

	private void onNumbers(String text) {
		Matcher found = LEVEL.matcher(text);
		if (found.matches()) {
			Boss boss = Boss.of(found.group(1));
			if (boss == null) return;
			Level now = new Level(Integer.parseInt(found.group(2)), found.group(3) == null ? 0 : Integer.parseInt(found.group(3).replace(",", "")));
			Level before = levels.put(boss, now);
			if (before == null || before.level != now.level || last == null || last.boss != boss) return;
			int gained = before.left - now.left, usual = Quest.at(boss.xp, last.tier);
			if (gained > 0 && (usual == 0 || gained >= usual && gained <= usual * MOST_BONUS)) xpSeen.put(last, gained);
			return;
		}
		found = LEVEL_UP.matcher(text);
		if (found.matches()) {
			Boss boss = Boss.of(found.group(1));
			int level = Integer.parseInt(found.group(2));
			if (boss != null && (!levels.containsKey(boss) || levels.get(boss).level < level)) levels.put(boss, new Level(level, -1));
			return;
		}
		found = PAID.matcher(text);
		if (found.matches() && last != null) {
			double paid = Double.parseDouble(found.group(1).replace(",", "")) * switch (found.group(2).toLowerCase(Locale.ROOT)) {
				case "k" -> 1_000;
				case "m" -> 1_000_000;
				default -> 1;
			};
			// The purse may have paid a part of it. No discount goes below half.
			int usual = Quest.at(last.boss.price, last.tier);
			if (paid >= usual * 0.45 && paid <= usual) priceSeen.put(last, (int) Math.round(paid));
		}
	}

	void reset() {
		slain = timed = 0;
		clock = timedMillis = 0;
		clocking = false;
	}

	Quest quest() {
		return quest;
	}

	Level level(Boss boss) {
		return levels.get(boss);
	}

	int slain() {
		return slain;
	}

	/** Not a number before the first whole quest. */
	double perHour() {
		return timedMillis == 0 ? Double.NaN : timed * 3_600_000.0 / timedMillis;
	}

	/** How many bosses like this one the next level takes. 0 if that is not known. */
	int bossesLeft() {
		Level level = quest == null ? null : levels.get(quest.boss);
		int xp = quest == null ? 0 : xpSeen.getOrDefault(quest, Quest.at(quest.boss.xp, quest.tier));
		return level == null || level.left <= 0 || xp == 0 ? 0 : Math.ceilDiv(level.left, xp);
	}

	/** What they cost to start. 0 if that is not known. */
	long coinsLeft() {
		return quest == null ? 0 : (long) bossesLeft() * priceSeen.getOrDefault(quest, Quest.at(quest.boss.price, quest.tier));
	}

	int accent() {
		return quest == null ? Look.first() : quest.boss.color;
	}

	/** Empty without a quest. */
	List<InfoPanel.Line> lines() {
		if (quest == null) return List.of();
		List<InfoPanel.Line> lines = new ArrayList<>();
		lines.add(new InfoPanel.Line(quest.boss.label, "Tier " + quest.tier, WHITE));
		Matcher counting = PROGRESS.matcher(progress);
		if (counting.matches()) lines.add(new InfoPanel.Line(counting.group(2), counting.group(1).replace("/", " / "), accent()));
		else if (progress.equals(FIGHT)) lines.add(new InfoPanel.Line(FIGHT, RED));
		else if (progress.equals(SLAIN)) lines.add(new InfoPanel.Line("You won! Start the next one", GREEN));
		Level level = levels.get(quest.boss);
		String name = quest.boss.slayer() + " Slayer ";
		if (level == null) lines.add(new InfoPanel.Line("Beat one boss to see your level", GRAY));
		else if (level.left <= 0) lines.add(new InfoPanel.Line(name + level.level, level.left == 0 ? "highest" : "", WHITE));
		else {
			lines.add(new InfoPanel.Line("XP to " + name + (level.level + 1), String.format(Locale.ROOT, "%,d", level.left), WHITE));
			int bosses = bossesLeft();
			if (bosses > 0) {
				lines.add(new InfoPanel.Line("Bosses to go", String.format(Locale.ROOT, "%,d", bosses), WHITE));
				if (coinsLeft() > 0) lines.add(new InfoPanel.Line("Coins you need", MoneyTracker.coins(coinsLeft()), MoneyTracker.GOLD));
				if (!Double.isNaN(perHour())) {
					lines.add(new InfoPanel.Line("Time to go", MoneyTracker.time(Math.round(bosses / perHour() * 3_600_000)), WHITE));
				}
			}
		}
		lines.add(new InfoPanel.Line("Bosses per hour", Double.isNaN(perHour()) ? "counting..." : String.format(Locale.ROOT, "%.1f", perHour()), GREEN));
		if (slain > 0) lines.add(new InfoPanel.Line("Bosses beaten", "" + slain, GRAY));
		return lines;
	}
}