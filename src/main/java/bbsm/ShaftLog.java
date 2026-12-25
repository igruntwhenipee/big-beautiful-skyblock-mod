package bbsm;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Remembers every mineshaft and what it gave. Amounts are kept, not coins, so today's prices apply to old ones too. */
final class ShaftLog {
	private static final int KEPT = 1000, LISTED = 15, ENOUGH_VISITS = 3;
	private static final long MIN_MILLIS = 120_000;
	private static final Gson GSON = new Gson();

	/** One line of the file. */
	static final class Shaft {
		String layout = "";
		long start, end;
		/** Time spent earning. Standing around does not count. */
		long millis;
		int corpses;
		Map<String, Double> items = new HashMap<>();
		Map<String, Double> keys = new HashMap<>();

		private boolean isEmpty() {
			return millis == 0 && corpses == 0 && items.isEmpty();
		}
	}

	/** All visits to one kind of mineshaft. */
	private record Kind(String name, int visits, int corpses, long millis, double coins) {
		/** NaN if there is too little to go by. */
		double perHour() {
			return millis < MIN_MILLIS ? Double.NaN : coins * 3_600_000 / millis;
		}
	}

	private final Prices prices;
	final List<Shaft> shafts = new ArrayList<>();
	/** The one the player is in, or null. */
	private Shaft open;
	private boolean changed;

	ShaftLog(Prices prices) {
		this.prices = prices;
	}

	/** Seeing the same layout again without having left is still the same mineshaft. */
	void enter(String layout, long now) {
		if (layout.isEmpty() || open != null && open.layout.equals(layout)) return;
		leave(now);
		open = new Shaft();
		open.layout = layout;
		open.start = open.end = now;
		shafts.add(open);
		if (shafts.size() > KEPT) shafts.removeFirst();
	}

	void leave(long now) {
		if (open == null) return;
		open.end = now;
		open = null;
		changed = true;
	}

	void spend(long millis) {
		if (open == null || millis == 0) return;
		open.millis += millis;
		changed = true;
	}

	/** The sacks tell about it later, so it may belong to a mineshaft that is over. */
	private Shaft at(long time) {
		for (Shaft shaft : shafts.reversed()) {
			if (time >= shaft.start) return shaft == open || time <= shaft.end ? shaft : null;
		}
		return null;
	}

	void add(String id, double amount, long time) {
		Shaft shaft = at(time);
		if (shaft == null) return;
		shaft.items.merge(id, amount, Double::sum);
		changed = true;
	}

	/** @param key what opened it, or null */
	void corpse(String key, long time) {
		Shaft shaft = at(time);
		if (shaft == null) return;
		shaft.corpses++;
		if (key != null) shaft.keys.merge(key, 1.0, Double::sum);
		changed = true;
	}

	void load(Path file) throws IOException {
		if (!Files.exists(file)) return;
		for (String line : Files.readAllLines(file)) {
			try {
				Shaft shaft = GSON.fromJson(line, Shaft.class);
				if (shaft != null && shaft.layout != null && shaft.items != null && shaft.keys != null) shafts.add(shaft);
			} catch (JsonParseException e) {
				// Skip a damaged line, keep the rest.
			}
		}
	}

	void save(Path file) throws IOException {
		if (!changed) return;
		Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
		Files.write(temporary, seen().stream().map(GSON::toJson).toList());
		Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
		changed = false;
	}

	/** Without those the player only looked into. */
	private List<Shaft> seen() {
		return shafts.stream().filter(shaft -> !shaft.isEmpty()).toList();
	}

	/** At today's prices, minus the keys. */
	double coins(Shaft shaft, boolean toNpc) {
		return shaft.items.entrySet().stream().mapToDouble(item -> item.getValue() * prices.sell(item.getKey(), toNpc)).sum()
				- shaft.keys.entrySet().stream().mapToDouble(key -> key.getValue() * prices.buy(key.getKey())).sum();
	}

	private List<Kind> kinds(boolean toNpc) {
		Map<String, Kind> kinds = new LinkedHashMap<>();
		for (Shaft shaft : seen()) {
			String name = Mineshafts.name(shaft.layout);
			kinds.merge(name, new Kind(name, 1, shaft.corpses, shaft.millis, coins(shaft, toNpc)),
					(a, b) -> new Kind(name, a.visits + b.visits, a.corpses + b.corpses, a.millis + b.millis, a.coins + b.coins));
		}
		return kinds.values().stream().sorted(Comparator.comparingDouble((Kind kind) ->
				Double.isNaN(kind.perHour()) ? Double.MAX_VALUE : -kind.perHour())).toList();
	}

	/**
	 * The whole page, written like a note of the guide.
	 *
	 * @param measuring whether the money panel is on, which does the counting
	 */
	String page(boolean toNpc, boolean measuring) {
		StringBuilder page = new StringBuilder();
		if (!measuring) page.append("> [!warning] Nothing is counted\n> Turn on the money panel under Money. It does the counting for this list.\n\n");
		List<Shaft> seen = seen();
		if (seen.isEmpty()) {
			return page.append("No mineshaft yet. Every one you mine or loot shows up here by itself, with its corpses, the time and the coins.\n").toString();
		}
		if (!prices.hasBazaar() || !prices.hasItems()) return page.append("Getting prices...\n").toString();
		List<Kind> kinds = kinds(toNpc);
		Kind best = kinds.stream().filter(kind -> kind.visits >= ENOUGH_VISITS && kind.perHour() > 0).findFirst().orElse(null);
		if (best == null) {
			page.append("> [!tip] Keep going\n> After ").append(ENOUGH_VISITS).append(" visits to one kind of mineshaft you see your best one here.\n\n");
		} else {
			page.append("> [!tip] Best for you: ").append(best.name).append("\n> About **").append(MoneyTracker.coins(best.perHour()))
					.append("** an hour, from ").append(best.visits).append(" visits.\n\n");
		}
		page.append("## Which ones pay\n\n| Mineshaft | Visits | Each | An hour |\n| --- | --- | --- | --- |\n");
		for (Kind kind : kinds) {
			row(page, kind.name, kind.visits + ", " + corpses((double) kind.corpses / kind.visits), MoneyTracker.coins(kind.coins / kind.visits),
					Double.isNaN(kind.perHour()) ? "too short" : MoneyTracker.coins(kind.perHour()));
		}
		page.append("\n## Your last ones\n\n| Mineshaft | When | Inside | Coins |\n| --- | --- | --- | --- |\n");
		DateTimeFormatter format = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT);
		for (Shaft shaft : seen.reversed().subList(0, Math.min(LISTED, seen.size()))) {
			row(page, Mineshafts.name(shaft.layout), format.format(Instant.ofEpochMilli(shaft.start).atZone(ZoneId.systemDefault())).replace('\u202F', ' '),
					MoneyTracker.time(shaft.millis) + ", " + corpses(shaft.corpses), MoneyTracker.coins(coins(shaft, toNpc)));
		}
		return page.append("\n- Coins are what you mined and looted, at today's prices, minus the keys you used.\n"
				+ "- The time is only inside, while you mine or walk. Finding the next mineshaft is not in it.\n").toString();
	}

	private static void row(StringBuilder page, String... cells) {
		page.append("| ").append(String.join(" | ", cells)).append(" |\n");
	}

	private static String corpses(double corpses) {
		String number = corpses == Math.rint(corpses) ? "" + (long) corpses : String.format(Locale.ROOT, "%.1f", corpses);
		return number + (corpses == 1 ? " corpse" : " corpses");
	}
}
