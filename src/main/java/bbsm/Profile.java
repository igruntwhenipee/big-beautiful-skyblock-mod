package bbsm;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** What SkyCrypt or {@link Gear} knows about the player's mining. SkyCrypt changes its answers without notice, so whatever is missing stays empty. */
final class Profile {
	/** The heads of the wither lords are helmets, too. */
	static final List<String> ARMOR = List.of("helmet|head", "chestplate", "leggings", "boots");
	static final List<String> EQUIPMENT = List.of("necklace|pendant", "cloak", "belt", "gauntlet|handwarmers");
	static final List<String> RARITIES = List.of("common", "uncommon", "rare", "epic", "legendary", "mythic");
	static final Pattern LEVEL = Pattern.compile("^Level (\\d+)( ?/.*)?$");
	/** A gemstone in its slot: the brackets have the color of its tier, the icon that of the gemstone, if it is another one. */
	private static final Pattern GEM = Pattern.compile("\u00a7(.)\\[(?:\u00a7(.))?[^\\[\\]\u00a7]+(?:\u00a7.)?\\]");
	/** Rough, Flawed, Fine, Flawless, Perfect. */
	private static final String TIERS = "fa956";
	static final int FINE = 2, FLAWLESS = 3, PERFECT = 4;
	static final char JADE = 'a', AMBER = '6', TOPAZ = 'e';
	/** The best first. */
	static final List<String> DRILLS = List.of("Divan's Drill", "DR-X655", "DR-X555", "Jasper Drill", "KGR-12", "DR-X455", "DR-X355", "LT-522",
			"TX-15", "SX-R326", "SX-R226");
	static final List<String> NUMERALS = List.of("", "i", "ii", "iii", "iv", "v", "vi", "vii", "viii", "ix", "x");

	/** @param name in small letters, without colors */
	record Item(String name, List<String> lore) {
		boolean mentions(String words) {
			return lore.stream().anyMatch(line -> plain(line).toLowerCase(Locale.ROOT).contains(words));
		}

		boolean isDrill() {
			return DRILLS.stream().anyMatch(drill -> name.contains(drill.toLowerCase(Locale.ROOT)));
		}

		/** The level of an enchantment, or 0. They stand in one line with commas, or each above its explanation. */
		int enchantment(String enchantment) {
			Pattern pattern = Pattern.compile("(?:^|, )" + enchantment + " ([ivx]+)(?=,|\\s|$)");
			return lore.stream().map(line -> pattern.matcher(plain(line).toLowerCase(Locale.ROOT).trim())).filter(Matcher::find)
					.mapToInt(found -> Math.max(0, NUMERALS.indexOf(found.group(1)))).max().orElse(0);
		}

		/** Its rarity then stands between two letters that keep changing. */
		boolean recombobulated() {
			return lore.stream().anyMatch(line -> plain(line).trim().matches("\\S [A-Z ]+ \\S"));
		}

		/** How many gemstones of a kind and at least that tier are in it. */
		int gems(char gem, int tier) {
			return (int) lore.stream().flatMap(line -> GEM.matcher(line).results())
					.filter(slot -> (slot.group(2) == null ? slot.group(1) : slot.group(2)).charAt(0) == gem && TIERS.indexOf(slot.group(1)) >= tier).count();
		}
	}

	/** @param held the item it holds in small letters, or null if SkyCrypt sent nothing about it */
	record Pet(String name, int rarity, int level, String held) {
		boolean isForMining() {
			return name.matches(".*(Scatha|Mithril Golem|Glacite Golem|Mole|Armadillo).*");
		}

		String rarityName() {
			return rarity < 0 ? "" : RARITIES.get(rarity);
		}
	}

	private record Perk(int level, boolean maxed) {}

	final String id;
	final boolean ironman, inventoryOpen;
	final double coins;
	/** The core is -1 as long as it is not known. */
	final int hotm, coreOfTheMountain, forging;
	final double mithril, gemstone, glacite;
	final List<Item> items = new ArrayList<>();
	final List<Pet> pets = new ArrayList<>();
	private final Map<String, Perk> perks = new HashMap<>();
	/** The levels of attributes from shards, by the attribute's name. */
	private final Map<String, Integer> attributes = new HashMap<>();

	/**
	 * @param stats SkyCrypt's answer to /api/stats
	 * @param combined its answer to /api/combined
	 */
	Profile(String stats, String combined) {
		JsonObject about = JsonParser.parseString(stats).getAsJsonObject(), all = JsonParser.parseString(combined).getAsJsonObject();
		id = text(about, "profile_id");
		ironman = text(about, "game_mode").equals("ironman");
		coins = number(about, "purse") + number(about, "bank") + number(about, "personalBank");
		inventoryOpen = !(at(about, "apiSettings", "inventory") instanceof JsonElement open && open.isJsonPrimitive() && !open.getAsBoolean());
		JsonElement mining = at(all, "skills", "mining");
		if (at(mining, "level", "level") == null) throw new IllegalStateException("SkyCrypt sent no HOTM level");
		hotm = (int) number(mining, "level", "level");
		coreOfTheMountain = at(mining, "peakOfTheMountain", "level") == null ? -1 : (int) number(mining, "peakOfTheMountain", "level");
		mithril = number(mining, "powder", "mithril", "total");
		gemstone = number(mining, "powder", "gemstone", "total");
		glacite = number(mining, "powder", "glacite", "total");
		forging = list(at(mining, "forge")).size();
		for (JsonElement perk : list(at(mining, "hotm"))) {
			for (JsonElement line : list(at(perk, "lore"))) {
				Matcher level = LEVEL.matcher(plain(line.getAsString()).trim());
				if (level.matches()) perks.put(text(perk, "display_name"), new Perk(Integer.parseInt(level.group(1)), level.group(2) == null));
			}
			if (!text(perk, "display_name").isEmpty()) perks.putIfAbsent(text(perk, "display_name"), new Perk(0, false));
		}
		for (JsonElement shard : list(at(all, "skills", "hunting", "shards"))) {
			attributes.put(text(shard, "abilityName"), (int) number(shard, "abilityLevel"));
		}
		collect(at(all, "gear"));
		collect(at(mining, "gear"));
		collect(at(all, "accessories", "accessories"));
		for (JsonElement pet : list(at(all, "pets", "pets"))) {
			pets.add(new Pet(text(pet, "display_name"), RARITIES.indexOf(text(pet, "rarity").toLowerCase(Locale.ROOT)), (int) number(pet, "level"),
					held(list(at(pet, "lore")))));
		}
	}

	/** Items are nested differently in every part, so take whatever has a name. */
	private void collect(JsonElement part) {
		if (part == null) return;
		if (part.isJsonArray()) part.getAsJsonArray().forEach(this::collect);
		if (!part.isJsonObject()) return;
		if (part.getAsJsonObject().has("display_name")) {
			items.add(new Item(plain(text(part, "display_name")).toLowerCase(Locale.ROOT),
					list(at(part, "lore")).stream().map(JsonElement::getAsString).toList()));
		}
		part.getAsJsonObject().asMap().values().forEach(this::collect);
	}

	private static String held(List<JsonElement> lore) {
		if (lore.isEmpty()) return null;
		return lore.stream().map(line -> plain(line.getAsString()).toLowerCase(Locale.ROOT)).filter(line -> line.startsWith("held item: "))
				.map(line -> line.substring(11)).findFirst().orElse("");
	}

	// ---- Questions ----

	/** The best one, or null. */
	Item drill() {
		for (String drill : DRILLS) {
			for (Item item : items) if (item.name.contains(drill.toLowerCase(Locale.ROOT)) && !item.lore.isEmpty()) return item;
		}
		return null;
	}

	/** Whether a mining pet holds one of these. Also true without such a pet, so that nobody buys an item for nothing. */
	boolean petHolds(String... names) {
		List<Pet> known = pets.stream().filter(pet -> pet.isForMining() && pet.held != null).toList();
		return known.isEmpty() || known.stream().anyMatch(pet -> any(pet.held, names));
	}

	/** For how many slots there is a recombobulated piece of a set. */
	int recombobulated(List<String> slots, String set) {
		return (int) slots.stream().filter(slot -> inSlot(slot, set).anyMatch(Item::recombobulated)).count();
	}

	boolean has(String... names) {
		for (String name : names) if (items.stream().anyMatch(item -> item.name.contains(name))) return true;
		return false;
	}

	/** For how many slots there is an item of one of these sets. */
	int pieces(List<String> slots, String... sets) {
		return (int) slots.stream().filter(slot -> inSlot(slot, sets).findAny().isPresent()).count();
	}

	/** How many gemstones of a kind and at least that tier are in the armor of these sets. For each slot the best piece counts. */
	int gems(char gem, int tier, String... sets) {
		return ARMOR.stream().mapToInt(slot -> inSlot(slot, sets).mapToInt(item -> item.gems(gem, tier)).max().orElse(0)).sum();
	}

	private Stream<Item> inSlot(String slot, String... sets) {
		return items.stream().filter(item -> any(item.name, slot.split("\\|")) && any(item.name, sets));
	}

	private static boolean any(String name, String[] words) {
		for (String word : words) if (name.contains(word)) return true;
		return false;
	}

	/** Whether a drill part or the like is on something the player has. */
	boolean mentioned(String words) {
		return items.stream().anyMatch(item -> item.mentions(words));
	}

	boolean pet(String name, String rarity) {
		return pets.stream().anyMatch(pet -> pet.name.contains(name) && pet.rarity >= RARITIES.indexOf(rarity));
	}

	int attribute(String name) {
		return attributes.getOrDefault(name, 0);
	}

	/** Also true for a perk that was not seen yet, so that nobody is told to level what may be done. */
	boolean maxed(String perk) {
		return !perks.containsKey(perk) || perks.get(perk).maxed;
	}

	/** Also true as long as its level is not known. */
	boolean core(int level) {
		return coreOfTheMountain < 0 || coreOfTheMountain >= level;
	}

	// ---- Reading ----

	static String plain(String text) {
		return text.replaceAll("\u00a7.", "");
	}

	/** Null if it is not there. */
	private static JsonElement at(JsonElement from, String... path) {
		for (String name : path) {
			if (from == null || !from.isJsonObject()) return null;
			from = from.getAsJsonObject().get(name);
		}
		return from == null || from.isJsonNull() ? null : from;
	}

	private static String text(JsonElement from, String... path) {
		return at(from, path) instanceof JsonElement found && found.isJsonPrimitive() ? found.getAsString() : "";
	}

	private static double number(JsonElement from, String... path) {
		return at(from, path) instanceof JsonElement found && found.isJsonPrimitive() && found.getAsJsonPrimitive().isNumber() ? found.getAsDouble() : 0;
	}

	private static List<JsonElement> list(JsonElement found) {
		return found != null && found.isJsonArray() ? found.getAsJsonArray().asList() : List.of();
	}
}
