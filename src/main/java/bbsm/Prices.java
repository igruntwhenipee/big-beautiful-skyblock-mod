package bbsm;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/** What items sell for, at the Bazaar and to an NPC. For the mining guide also at auctions, and what each way of mining earns. */
public final class Prices {
	/** What the Bazaar keeps of a sale. */
	private static final double AFTER_TAX = 0.9875;
	/** What the Auction House leaves: 2% for the auction and 1% when claiming. */
	private static final double AFTER_AUCTION = 0.97;
	/** A way of mining that was measured for less time than this says too little. */
	private static final double LEAST_HOURS = 20;

	private record Bazaar(double sell, double buy) {}

	/** The middle price of the last week for one piece: bought at once, and with a buy order. */
	record Usual(double buy, double order) {}

	/** A way to make money, as SkyCofl describes it. The names are the ones in its answer. */
	record Method(String name, String category, String where, double coinsPerHour, double communityTrackedHours, int contributors,
			List<Requirement> requirements, List<Drop> drops) {
		record Requirement(String label) {}

		record Drop(String itemTag, String itemName, double contributionPerHour, double priceEach) {}

		/** The hardest requirement comes last. */
		String need() {
			return requirements == null || requirements.isEmpty() ? "" : requirements.getLast().label;
		}

		/** The requirement that starts like this. */
		String need(String start) {
			return requirements == null ? "" : requirements.stream().map(Requirement::label).filter(label -> label != null && label.startsWith(start)).findFirst().orElse("");
		}
	}

	private static final String SHARD = "SHARD_";

	private volatile Map<String, Bazaar> bazaar = Map.of();
	/** Only for shards: how many are offered at which price, the cheapest first. */
	private volatile Map<String, double[][]> offers = Map.of();
	private final Map<String, Usual> usual = new ConcurrentHashMap<>();
	private volatile Map<String, Double> npc = Map.of();
	private volatile Map<String, String> idByName = Map.of();
	private volatile Map<String, Double> auctions = Map.of();
	private volatile List<Method> methods = List.of(), dungeons = List.of();
	/** What items really sold for lately, by SkyCofl. */
	private volatile Map<String, Double> sales = Map.of();
	/** When each of them was read last. */
	private volatile long bazaarTime, auctionTime, methodTime, usualTime;

	/** Reads Hypixel's answer to /v2/skyblock/bazaar. */
	public void readBazaar(String json) {
		Map<String, Bazaar> read = new HashMap<>();
		Map<String, double[][]> shards = new HashMap<>();
		for (Map.Entry<String, JsonElement> product : successful(json).getAsJsonObject("products").entrySet()) {
			JsonObject status = product.getValue().getAsJsonObject().getAsJsonObject("quick_status");
			read.put(product.getKey(), new Bazaar(status.get("sellPrice").getAsDouble(), status.get("buyPrice").getAsDouble()));
			JsonArray sold = product.getValue().getAsJsonObject().getAsJsonArray("buy_summary");
			if (sold != null && product.getKey().startsWith(SHARD)) {
				shards.put(product.getKey(), sold.asList().stream().map(JsonElement::getAsJsonObject)
						.map(offer -> new double[] {offer.get("amount").getAsDouble(), offer.get("pricePerUnit").getAsDouble()}).toArray(double[][]::new));
			}
		}
		offers = shards;
		bazaar = read;
		bazaarTime = System.currentTimeMillis();
	}

	/** Reads SkyCofl's answer to /api/bazaar/{id}/history. */
	void readUsual(String id, String json) {
		List<JsonObject> times = JsonParser.parseString(json).getAsJsonArray().asList().stream().map(JsonElement::getAsJsonObject).toList();
		double buy = middle(times, "buy"), order = middle(times, "sell");
		if (buy <= 0 || order <= 0) return;
		usual.put(id, new Usual(buy, order));
		usualTime = System.currentTimeMillis();
	}

	private static double middle(List<JsonObject> times, String price) {
		double[] sorted = times.stream().filter(time -> time.has(price)).mapToDouble(time -> time.get(price).getAsDouble()).filter(each -> each > 0).sorted().toArray();
		return sorted.length == 0 ? 0 : sorted[sorted.length / 2];
	}

	/** Null if unknown. */
	Usual usual(String id) {
		return usual.get(id);
	}

	double[][] offers(String id) {
		return offers.getOrDefault(id, new double[0][]);
	}

	/** Reads the list of lb.tricked.pro: the cheapest auction of every item. */
	void readAuctions(String json) {
		Map<String, Double> read = new HashMap<>();
		JsonParser.parseString(json).getAsJsonObject().entrySet().forEach(item -> read.put(item.getKey(), item.getValue().getAsDouble()));
		auctions = read;
		auctionTime = System.currentTimeMillis();
	}

	/** Reads SkyCofl's answer to /api/tasks. */
	void readMethods(String json) {
		List<Method> all = Stream.of(new Gson().fromJson(json, Method[].class)).sorted(Comparator.comparingDouble(Method::coinsPerHour).reversed()).toList();
		Map<String, Double> sold = new HashMap<>();
		for (Method method : all) {
			if (method.drops == null) continue;
			for (Method.Drop drop : method.drops) if (drop.itemTag != null && drop.priceEach > 0) sold.merge(drop.itemTag, drop.priceEach, Math::min);
		}
		sales = sold;
		methods = all.stream().filter(method -> "Mining".equals(method.category) && method.communityTrackedHours >= LEAST_HOURS).toList();
		dungeons = all.stream().filter(method -> "Dungeon".equals(method.category) && method.name != null && method.name.matches("[FM][1-7]")).toList();
		methodTime = System.currentTimeMillis();
	}

	/** Reads Hypixel's answer to /v2/resources/skyblock/items. */
	public void readItems(String json) {
		Map<String, Double> prices = new HashMap<>();
		Map<String, String> names = new HashMap<>();
		for (JsonElement element : successful(json).getAsJsonArray("items")) {
			JsonObject item = element.getAsJsonObject();
			String id = item.get("id").getAsString();
			if (item.has("npc_sell_price")) prices.put(id, item.get("npc_sell_price").getAsDouble());
			// Several items can share a name. The ones that are mined matter most.
			if (item.has("name")) {
				names.merge(key(item.get("name").getAsString()), id, (old, now) -> Material.ofItem(now) != null ? now : old);
			}
		}
		npc = prices;
		idByName = names;
	}

	private static JsonObject successful(String json) {
		JsonObject answer = JsonParser.parseString(json).getAsJsonObject();
		if (!answer.has("success") || !answer.get("success").getAsBoolean()) throw new IllegalStateException("Hypixel refused");
		return answer;
	}

	private static String key(String name) {
		return AbilityTracker.clean(name).toLowerCase(Locale.ROOT);
	}

	public boolean hasBazaar() {
		return !bazaar.isEmpty();
	}

	public boolean hasItems() {
		return !idByName.isEmpty();
	}

	/** The id of an item, by the name the game shows, or null. */
	public String id(String name) {
		return idByName.get(key(name));
	}

	/** What one raw piece brings in, sold in whichever form pays most. 0 if unknown. */
	public double raw(Material material, boolean toNpc) {
		double best = 0;
		for (Material.Form form : material.forms) best = Math.max(best, single(form.id(), toNpc) / form.raw());
		return best;
	}

	/** What one item sells for. An item the chosen buyer does not take goes to the other. */
	public double sell(String id, boolean toNpc) {
		Material material = Material.ofItem(id);
		if (material != null) return raw(material, toNpc) * Material.rawIn(id);
		double price = single(id, toNpc);
		return price > 0 ? price : single(id, !toNpc);
	}

	/** What one item costs at the Bazaar right now. */
	public double buy(String id) {
		Bazaar price = bazaar.get(id);
		return price == null ? 0 : price.buy;
	}

	/** Ways of mining, the best first. */
	List<Method> methods() {
		return methods;
	}

	/** The floors of the dungeon, the best first. */
	List<Method> dungeons() {
		return dungeons;
	}

	/**
	 * What one item really brings in. A single auction can ask for anything, so one only counts if real sales confirm it.
	 * 0 if unknown.
	 */
	double sold(String id) {
		if (bazaar.containsKey(id)) return single(id, false);
		return Math.min(auctions.getOrDefault(id, 0.0), sales.getOrDefault(id, 0.0)) * AFTER_AUCTION;
	}

	/** For the mining guide. "sell" and "buy" are at once at the Bazaar, "bin" is the cheapest auction. 0 if unknown. */
	double find(String kind, String id) {
		return switch (kind) {
			case "sell" -> single(id, false);
			case "buy" -> buy(id);
			case "bin" -> auctions.getOrDefault(id, 0.0);
			default -> 0;
		};
	}

	/** When that kind of price was read last. */
	long time(String kind) {
		return switch (kind) {
			case "bin" -> auctionTime;
			case "methods" -> methodTime;
			default -> bazaarTime;
		};
	}

	/** Another number whenever something new was read. */
	long version() {
		return bazaarTime + auctionTime + methodTime + usualTime;
	}

	private double single(String id, boolean toNpc) {
		if (toNpc) return npc.getOrDefault(id, 0.0);
		Bazaar price = bazaar.get(id);
		return price == null ? 0 : price.sell * AFTER_TAX;
	}
}