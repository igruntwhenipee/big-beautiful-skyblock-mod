package bbsm;

import bbsm.Prices.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * One of the guide's notes with today's prices in it. A number can have a hidden formula right behind it, like
 * {@code 420k%%=sell:REFINED_UMBER - 160 * sell:ENCHANTED_UMBER%%}, and the result takes the number's place. While a price is
 * missing, the number saved in the note stays. This hides everything between double percent signs. Obsidian does too, but while
 * a note is edited only inside of tables and callouts, so formulas belong there.
 */
final class LiveNote {
	/** Lines that have nothing else on them go completely, also in a callout. */
	private static final Pattern HIDDEN = Pattern.compile("(?ms)^(?:> ?)?%%(?:(?!%%).)*+%%\n|%%.*?%%");
	/** Formulas that are long or needed twice get a name, each on a hidden line. They can use the names above them. */
	private static final Pattern NAMED = Pattern.compile("(?m)^(?:> ?)?(\\w+) = (.+)$");
	private static final Pattern NUMBER = Pattern.compile("([\\w.+-]*)%%=(.+?)%%");
	/** From the callout with the best method to the last row of the table with the others. */
	private static final Pattern METHODS = Pattern.compile("(?m)^.*%%=methods%%(?s:.*?)%%end%%.*$");
	/** What to mine for one or more methods, after a line like {@code %%mine:Sludge, Scatha}. */
	private static final Pattern MINE = Pattern.compile("(?m)^%%mine:([^\n%]+)\n((?s:.*?))%%\n?");
	private static final int METHODS_SHOWN = 10;
	/** What earns less than this share of a method's money is not named. */
	private static final double LEAST_SHARE = 0.04;
	private static final int EARNERS_SHOWN = 5;

	final String text;
	/** What earns the money and what to mine, by the method's name in the table. */
	final Map<String, String> details = new HashMap<>();
	/** When the oldest of its prices was read. 0 if the note has none, or if some are missing. */
	final long since;

	private final Prices prices;
	private final Map<String, Double> named = new HashMap<>();
	private long oldest = Long.MAX_VALUE;

	LiveNote(String note, Prices prices) {
		this.prices = prices;
		HIDDEN.matcher(note).results().flatMap(hidden -> NAMED.matcher(hidden.group()).results())
				.forEach(line -> named.put(line.group(1), value(line.group(2))));
		String filled = METHODS.matcher(note).replaceAll(saved -> Matcher.quoteReplacement(methods(saved.group())));
		if (METHODS.matcher(note).find()) {
			MINE.matcher(note).results().forEach(mine -> {
				for (String name : mine.group(1).trim().split(", *")) details.put(name, mine.group(2));
			});
			for (Method method : prices.methods()) {
				String earners = earners(method);
				if (!earners.isEmpty()) details.merge(name(method), earners, (steps, first) -> first + steps);
			}
		}
		filled = MINE.matcher(filled).replaceAll("");
		filled = NUMBER.matcher(filled).replaceAll(number -> Matcher.quoteReplacement(result(number.group(1), number.group(2))));
		text = HIDDEN.matcher(filled).replaceAll("");
		since = oldest == Long.MAX_VALUE ? 0 : oldest;
	}

	private String result(String saved, String formula) {
		double value = value(formula);
		if (!Double.isNaN(value)) return MoneyTracker.coins(value);
		oldest = 0;
		return saved;
	}

	/** Adds and multiplies. Every sign has spaces around it, because the names of items can have dashes. */
	double value(String formula) {
		double sum = 0, product = 1;
		for (String part : formula.trim().split("\\s+")) {
			switch (part) {
				case "*" -> {}
				case "+", "-" -> {
					sum += product;
					product = part.equals("+") ? 1 : -1;
				}
				default -> product *= factor(part);
			}
		}
		return sum + product;
	}

	/** A price like sell:UMBER_KEY, a name from above, or a plain number. Not a number if it is unknown. */
	private double factor(String part) {
		int colon = part.indexOf(':');
		if (colon > 0) {
			String kind = part.substring(0, colon);
			oldest = Math.min(oldest, prices.time(kind));
			double price = prices.find(kind, part.substring(colon + 1));
			return price > 0 ? price : Double.NaN;
		}
		if (named.containsKey(part)) return named.get(part);
		try {
			return Double.parseDouble(part);
		} catch (NumberFormatException e) {
			return Double.NaN;
		}
	}

	private String methods(String saved) {
		List<Method> methods = prices.methods();
		if (methods.isEmpty()) return saved;
		oldest = Math.min(oldest, prices.time("methods"));
		Method best = methods.getFirst();
		StringBuilder text = new StringBuilder("> [!tip] " + name(best) + "\n> About **" + MoneyTracker.coins(best.coinsPerHour())
				+ " an hour** on average, measured by SkyCofl from " + best.contributors() + " players.\n"
				+ "> Click a method to see what to mine.\n\n"
				+ "| Method | An hour | Where | You need | Tracked |\n| --- | --- | --- | --- | --- |\n");
		for (Method method : methods.subList(0, Math.min(METHODS_SHOWN, methods.size()))) {
			text.append("| ").append(String.join(" | ", name(method), MoneyTracker.coins(method.coinsPerHour()), clean(method.where()),
					clean(method.need()).replace("Heart of the Mountain", "HOTM"), Math.round(method.communityTrackedHours()) + " h")).append(" |\n");
		}
		return text.toString();
	}

	/** The materials and items that a method's money comes from, the best first. */
	private static String earners(Method method) {
		if (method.drops() == null) return "";
		Map<String, Double> coins = new HashMap<>();
		for (Method.Drop drop : method.drops()) {
			// Keys for corpses are bought or forged, so they say nothing about what to mine.
			if (drop.itemTag() == null || drop.itemName() == null || Earnings.KEYS.containsValue(drop.itemTag())) continue;
			Material material = Material.ofItem(drop.itemTag());
			coins.merge(material != null ? material.label : clean(drop.itemName()).replaceAll("^Enchanted | Ingot$", ""),
					drop.contributionPerHour(), Double::sum);
		}
		String list = coins.entrySet().stream().filter(item -> item.getValue() > 0 && item.getValue() >= LEAST_SHARE * method.coinsPerHour())
				.sorted(Map.Entry.<String, Double>comparingByValue().reversed()).limit(EARNERS_SHOWN)
				.map(item -> item.getKey() + " " + MoneyTracker.coins(item.getValue())).collect(Collectors.joining(", "));
		return list.isEmpty() ? "" : "**Coins an hour from:** " + list + "\n\n";
	}

	private static String name(Method method) {
		return clean(method.name()).replace(" Mining", "");
	}

	/** These words come from a website, so nothing in them may count as a table or a formula. */
	static String clean(String words) {
		return words == null ? "" : words.replaceAll("[^\\w '().,-]", "");
	}
}
