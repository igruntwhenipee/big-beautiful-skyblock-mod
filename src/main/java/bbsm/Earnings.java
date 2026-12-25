package bbsm;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Measures income from what the game says was gained. That includes Fortune, spread, Pristine, pets, attributes and
 * abilities without having to know any of them. Amounts are kept, not coins, so other prices apply to the past too.
 */
public final class Earnings {
	private static final long BUCKET_MILLIS = 10_000;
	/** Rates are taken over this much time spent mining. */
	private static final int BUCKETS = 60;
	/** Too little time gives wild numbers. */
	private static final long MIN_MILLIS = 30_000;
	/** Corpses are few and one key can cost millions, so they are spread over at least this long. */
	private static final long CORPSE_MILLIS = 3_600_000;
	private static final long LOOT_LINES_MILLIS = 3_000;
	/** Loot may show up in the sacks message after it was listed in chat. */
	private static final long SACK_DELAY_MILLIS = 60_000;

	private static final Pattern SACK_LINE = Pattern.compile("^([+-])([\\d,]+) (.+?) \\([^()]+\\)$");
	private static final Pattern CORPSE = Pattern.compile("^(\\w+) CORPSE LOOT!.*$");
	private static final Pattern LOOT = Pattern.compile("^(.+?)(?: x([\\d,]+))?(?: \\(\\d+\\))?$");
	private static final Pattern SCRAP = Pattern.compile("^EXCAVATOR! You found an? (.+?)!.*$");
	static final Map<String, String> KEYS = Map.of("TUNGSTEN", "TUNGSTEN_KEY", "UMBER", "UMBER_KEY",
			"VANGUARD", "SKELETON_KEY");

	private static final class Bucket {
		private long millis;
		private final Map<Material, Long> time = new EnumMap<>(Material.class);
		private final Map<String, Double> mined = new HashMap<>();
		private final Map<String, Double> corpses = new HashMap<>();
		private final Map<String, Double> keys = new HashMap<>();
	}

	private final Prices prices;
	private final Deque<Bucket> recent = new ArrayDeque<>();
	private Bucket session = new Bucket();
	/** Starting over does not clear it. */
	final ShaftLog shafts;
	/** Listed in chat already, so not to be counted again when it reaches the sacks. */
	private final Map<String, Double> expected = new HashMap<>();
	private long expectedUntil;
	private long lootUntil;
	private boolean lootStarted, corpseSeen;

	public Earnings(Prices prices) {
		this.prices = prices;
		shafts = new ShaftLog(prices);
	}

	public void reset() {
		recent.clear();
		session = new Bucket();
		expected.clear();
		corpseSeen = false;
		lootUntil = 0;
	}

	/** Adds time spent earning. The material is what was mined last, or null. */
	public void spend(Material material, long millis) {
		shafts.spend(millis);
		if (recent.isEmpty() || recent.getLast().millis >= BUCKET_MILLIS) {
			recent.add(new Bucket());
			if (recent.size() > BUCKETS) recent.removeFirst();
		}
		for (Bucket bucket : List.of(recent.getLast(), session)) {
			bucket.millis += millis;
			if (material != null) bucket.time.merge(material, millis, Long::sum);
		}
	}

	/**
	 * Reads the lists that show when pointing at a "[Sacks]" message.
	 *
	 * @param millis how much time the message is about
	 */
	public void onSacks(Collection<String> hoverTexts, long now, long millis) {
		long mined = now - millis / 2;
		// The same list hangs on several parts of the message.
		Set<String> lists = new LinkedHashSet<>(hoverTexts);
		Map<Material, Double> raw = new EnumMap<>(Material.class);
		Map<String, Double> other = new HashMap<>();
		if (now > expectedUntil) expected.clear();
		for (String list : lists) {
			for (String line : list.split("\n")) {
				Matcher matcher = SACK_LINE.matcher(AbilityTracker.clean(line));
				if (!matcher.matches()) continue;
				String id = prices.id(matcher.group(3));
				if (id == null) continue;
				double amount = number(matcher.group(2));
				if (matcher.group(1).equals("-")) amount = -amount;
				else amount -= takeExpected(id, amount);
				Material material = Material.ofItem(id);
				// Compacting takes raw items out and puts enchanted ones in, which evens out here.
				if (material != null) raw.merge(material, amount * Material.rawIn(id), Double::sum);
				else other.merge(id, amount, Double::sum);
			}
		}
		// A loss means that something was taken out by hand.
		raw.forEach((material, amount) -> {
			if (amount > 0) add(material.forms.getFirst().id(), amount, false, mined);
		});
		other.forEach((id, amount) -> {
			if (amount > 0) add(id, amount, false, mined);
		});
	}

	private double takeExpected(String id, double amount) {
		double taken = Math.min(amount, expected.getOrDefault(id, 0.0));
		if (taken > 0) expected.merge(id, -taken, Double::sum);
		return taken;
	}

	/** Reads the loot that is listed in chat after opening a corpse. */
	public void onChat(String message, long now) {
		for (String part : message.split("\n")) {
			String text = AbilityTracker.clean(part);
			Matcher corpse = CORPSE.matcher(text);
			Matcher scrap = SCRAP.matcher(text);
			if (corpse.matches()) {
				lootUntil = now + LOOT_LINES_MILLIS;
				lootStarted = false;
				String key = KEYS.get(corpse.group(1));
				if (key != null) session.keys.merge(key, 1.0, Double::sum);
				corpseSeen = true;
				shafts.corpse(key, now);
			} else if (scrap.matches()) {
				listed(scrap.group(1), 1, false, now);
			} else if (now <= lootUntil) {
				if (text.startsWith("REWARDS")) lootStarted = true;
				else if (lootStarted && part.contains("\u25ac")) lootUntil = 0;
				else if (lootStarted && !text.isEmpty()) {
					Matcher loot = LOOT.matcher(text);
					if (loot.matches()) listed(loot.group(1), loot.group(2) == null ? 1 : number(loot.group(2)), true, now);
				}
			}
		}
	}

	private void listed(String name, double amount, boolean corpse, long now) {
		String id = prices.id(name);
		if (id == null) return;
		add(id, amount, corpse, now);
		if (now > expectedUntil) expected.clear();
		expected.merge(id, amount, Double::sum);
		expectedUntil = now + SACK_DELAY_MILLIS;
	}

	private void add(String id, double amount, boolean corpse, long time) {
		shafts.add(id, amount, time);
		if (recent.isEmpty()) spend(null, 0);
		if (corpse) session.corpses.merge(id, amount, Double::sum);
		else for (Bucket bucket : List.of(recent.getLast(), session)) bucket.mined.merge(id, amount, Double::sum);
	}

	private static double number(String text) {
		return Double.parseDouble(text.replace(",", ""));
	}

	private double worth(Map<String, Double> items, boolean toNpc) {
		return items.entrySet().stream().mapToDouble(item -> item.getValue() * prices.sell(item.getKey(), toNpc)).sum();
	}

	private static double perHour(double coins, long millis) {
		return millis < MIN_MILLIS ? Double.NaN : coins * 3_600_000 / millis;
	}

	/** Coins per hour while mining this, or NaN while there is too little to go by. */
	public double rate(Material material, boolean toNpc) {
		double amount = 0;
		long millis = 0;
		for (Bucket bucket : recent) {
			amount += bucket.mined.getOrDefault(material.forms.getFirst().id(), 0.0);
			millis += bucket.time.getOrDefault(material, 0L);
		}
		return amount == 0 ? Double.NaN : perHour(amount * prices.raw(material, toNpc), millis);
	}

	/** Coins per hour from everything, or NaN. Below zero if keys cost more than was earned. */
	public double totalRate(boolean toNpc) {
		double coins = 0;
		long millis = 0;
		for (Bucket bucket : recent) {
			coins += worth(bucket.mined, toNpc);
			millis += bucket.millis;
		}
		double corpses = (corpseLoot(toNpc) - keyCost()) * 3_600_000 / Math.max(session.millis, CORPSE_MILLIS);
		return coins == 0 && corpses == 0 ? Double.NaN : perHour(coins, millis) + corpses;
	}

	public boolean hasCorpses() {
		return corpseSeen;
	}

	/** What the corpses of this session gave, in coins. */
	public double corpseLoot(boolean toNpc) {
		return worth(session.corpses, toNpc);
	}

	/** What it costs to buy the used keys again. */
	public double keyCost() {
		return session.keys.entrySet().stream().mapToDouble(key -> key.getValue() * prices.buy(key.getKey())).sum();
	}

	public double sessionCoins(boolean toNpc) {
		return worth(session.mined, toNpc) + corpseLoot(toNpc) - keyCost();
	}

	public long sessionMillis() {
		return session.millis;
	}

	/** What was gained in the session, for the in-game test. */
	List<String> gained() {
		return new ArrayList<>(session.mined.keySet());
	}
}