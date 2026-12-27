package bbsm;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

/**
 * What the player has, read from the menus they open themselves. It only looks at what is on the screen: it never opens or clicks
 * anything, and nothing leaves this computer. Every SkyBlock profile is remembered on its own.
 */
final class Gear {
	/** An item with its colors as codes. The names are the ones in SkyCrypt's answer, so that {@link Profile} can read both. */
	record Thing(String display_name, List<String> lore) {
		String name() {
			return Profile.plain(display_name).trim();
		}

		boolean says(String words) {
			return lore.stream().anyMatch(line -> Profile.plain(line).toLowerCase(Locale.ROOT).contains(words));
		}
	}

	private static final class Kept {
		final Map<String, List<Thing>> menus = new LinkedHashMap<>();
		/** The HOTM level the player set themselves, or 0. */
		int hotm;
	}

	private static final class Saved {
		String current = "";
		Map<String, Kept> profiles = new HashMap<>();
	}

	static final String INVENTORY = "Inventory";
	/** It is in the middle of the tree, so it is not on the screen at once. */
	private static final String CORE = "Core of the Mountain";
	private static final String HOTM = "Heart of the Mountain", PETS = "Pets", ATTRIBUTES = "Attribute Menu";
	/** What the next upgrade needs, and how to get there. */
	private static final Map<String, String> NEEDED = new LinkedHashMap<>();
	static {
		NEEDED.put(HOTM, "type /hotm and scroll all the way up and down");
		NEEDED.put("Stats & Equipment", "type /stats");
		NEEDED.put(PETS, "type /pets");
		NEEDED.put("Accessory Bag", "SkyBlock menu, Your Bags");
		NEEDED.put(ATTRIBUTES, "type /huntingbox and click the item at the top");
	}
	/** A menu with its page before or behind it. */
	private static final Pattern TITLE = Pattern.compile(
			"(?:\\((\\d+)/(\\d+)\\) )?(Heart of the Mountain|Stats & Equipment|Pets|Accessory Bag|Attribute Menu|Wardrobe|Equipment Sets|Ender Chest"
					+ "|Inventory|[A-Za-z ]*Backpack \\(Slot #\\d+\\))(?: \\((\\d+)/(\\d+)\\))?");
	private static final Pattern PROFILE = Pattern.compile("(?:You are playing on profile|Profile): ([A-Za-z]+).*");
	private static final Pattern TIER = Pattern.compile("Tier (\\d+)");
	private static final Pattern PET = Pattern.compile("\\[Lvl (\\d+)\\] ?\u00a7(.)(.+)");
	private static final Pattern ATTRIBUTE = Pattern.compile("(.+) ([IVX]+)");
	private static final String PET_COLORS = "fa956d";
	private static final int TOP = 10;

	private Saved saved = new Saved();
	private boolean changed;
	private long version;

	// ---- Reading ----

	static Thing thing(ItemStack stack) {
		List<String> lore = new ArrayList<>(stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines().stream().map(Gear::coded).toList());
		// Its text may not say so.
		if (stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().contains("divan_powder_coating")) lore.add("Divan's Powder Coating");
		return new Thing(coded(stack.getHoverName()), lore);
	}

	/** The text with color codes, because only its colors tell the tier of a gemstone and the rarity of a pet. */
	static String coded(Component text) {
		StringBuilder coded = new StringBuilder();
		text.visit((style, part) -> {
			if (style.getColor() != null) {
				for (ChatFormatting format : ChatFormatting.values()) {
					if (style.getColor().equals(TextColor.fromLegacyFormat(format))) coded.append(format);
				}
			}
			coded.append(part);
			return Optional.empty();
		}, Style.EMPTY);
		return coded.toString();
	}

	/** For chat and the tab list: both say which profile this is. */
	void onText(String text) {
		Matcher found = PROFILE.matcher(AbilityTracker.clean(text));
		if (!found.matches() || found.group(1).equals(saved.current)) return;
		// What was read before the name was known belongs to it.
		Kept early = saved.profiles.remove("");
		if (early != null) saved.profiles.putIfAbsent(found.group(1), early);
		saved.current = found.group(1);
		changed();
	}

	/** @param things everything in the menu, without the player's own inventory */
	void read(String title, List<ItemStack> stacks) {
		readThings(title, stacks.stream().filter(stack -> !stack.isEmpty()).map(Gear::thing).toList());
	}

	void readThings(String title, List<Thing> all) {
		Matcher found = TITLE.matcher(AbilityTracker.clean(title));
		List<Thing> things = all.stream().filter(thing -> !thing.name().isEmpty()).toList();
		// The items come a moment after the menu.
		if (!found.matches() || things.isEmpty()) return;
		Map<String, List<Thing>> menus = kept().menus;
		String menu = found.group(3), key = menu;
		if (menu.equals(HOTM)) {
			// It scrolls, so keep what was seen before.
			Map<String, Thing> merged = new LinkedHashMap<>();
			Stream.concat(menus.getOrDefault(HOTM, List.of()).stream(), things.stream()).forEach(thing -> merged.put(thing.name(), thing));
			things = List.copyOf(merged.values());
		} else {
			String page = found.group(1) != null ? found.group(1) : found.group(4), pages = found.group(2) != null ? found.group(2) : found.group(5);
			String of = pages == null ? "" : "/" + pages;
			if (pages != null) key += " " + page + of;
			// With more or fewer pages than before, things have moved.
			if (menus.keySet().removeIf(old -> isOf(old, menu) && (pages == null ? !old.equals(menu) : !old.endsWith(of)))) changed();
		}
		if (things.equals(menus.put(key, things))) return;
		changed();
	}

	private static boolean isOf(String key, String menu) {
		return key.equals(menu) || key.startsWith(menu + " ");
	}

	private Kept kept() {
		return saved.profiles.computeIfAbsent(saved.current, name -> new Kept());
	}

	private void changed() {
		changed = true;
		version++;
	}

	// ---- Questions ----

	/** Another number whenever there is something new to show. */
	long version() {
		return version;
	}

	/** The SkyBlock profile's name, or empty if the game has not said it yet. */
	String profileName() {
		return saved.current;
	}

	private List<Thing> all(String menu) {
		return kept().menus.entrySet().stream().filter(entry -> isOf(entry.getKey(), menu)).flatMap(entry -> entry.getValue().stream()).toList();
	}

	/** The menus that mining needs. */
	List<String> toOpen() {
		return toOpen(NEEDED.keySet());
	}

	/** Which of these menus are still to be opened, with the way there. */
	List<String> toOpen(Collection<String> menus) {
		List<String> open = new ArrayList<>();
		NEEDED.forEach((menu, way) -> {
			if (!menus.contains(menu)) return;
			List<String> seen = kept().menus.keySet().stream().filter(key -> isOf(key, menu)).toList();
			int pages = seen.isEmpty() || !seen.getFirst().contains("/") ? 1 : Integer.parseInt(seen.getFirst().replaceAll(".*/", ""));
			if (seen.isEmpty() || menu.equals(HOTM) && (hotm() < 0 || all(HOTM).stream().noneMatch(thing -> thing.name().equals(CORE)))) open.add("**" + menu + "**: " + way);
			else if (seen.size() < pages) open.add("**" + menu + "**: " + way + ". Look at all " + pages + " pages, " + seen.size() + " done");
		});
		return open;
	}

	/** The HOTM level the menu shows, or -1 if that can't be told. A reached tier is green, and the one after it has to be seen, too. */
	private int readHotm() {
		int level = 0;
		boolean end = false;
		for (Thing thing : all(HOTM)) {
			Matcher tier = TIER.matcher(thing.name());
			if (!tier.matches()) continue;
			int number = Integer.parseInt(tier.group(1));
			boolean reached = thing.display_name.startsWith("\u00a7a");
			if (reached) level = Math.max(level, number);
			end |= !reached || number == TOP;
		}
		return end ? level : -1;
	}

	private int hotm() {
		int read = readHotm();
		return read >= 0 ? read : kept().hotm > 0 ? kept().hotm : -1;
	}

	/** Whether the player has to say it, because the menu was open and did not. */
	boolean asksForHotm() {
		return !all(HOTM).isEmpty() && readHotm() < 0;
	}

	int ownHotm() {
		return kept().hotm;
	}

	void nextOwnHotm() {
		kept().hotm = kept().hotm % TOP + 1;
		changed();
	}

	/** The level of an attribute. 0 if the player does not have it, -1 if their menu was never open. */
	int attribute(String name) {
		List<Thing> things = all(ATTRIBUTES);
		if (things.isEmpty()) return -1;
		return things.stream().map(thing -> ATTRIBUTE.matcher(thing.name())).filter(found -> found.matches() && found.group(1).equals(name))
				.mapToInt(found -> Math.max(0, Profile.NUMERALS.indexOf(found.group(2).toLowerCase(Locale.ROOT)))).findFirst().orElse(0);
	}

	/** The attributes the player has at level 1 or higher, or null if their menu was never open. */
	Set<String> ownedAttributes() {
		List<Thing> things = all(ATTRIBUTES);
		if (things.isEmpty()) return null;
		return things.stream().map(thing -> ATTRIBUTE.matcher(thing.name()))
				.filter(found -> found.matches() && Profile.NUMERALS.indexOf(found.group(2).toLowerCase(Locale.ROOT)) > 0)
				.map(found -> found.group(1)).collect(Collectors.toSet());
	}

	/** For mining. Null as long as the HOTM level is not known. */
	Profile profile(boolean ironman) {
		return hotm() < 0 ? null : anyProfile(ironman);
	}

	/** For everything besides mining, where the HOTM level does not matter. */
	Profile anyProfile(boolean ironman) {
		int hotm = Math.max(0, hotm());
		Gson gson = new Gson();
		JsonObject stats = new JsonObject(), all = new JsonObject(), skills = new JsonObject(), mining = new JsonObject(), hunting = new JsonObject();
		stats.addProperty("game_mode", ironman ? "ironman" : "");
		mining.add("level", level(hotm));
		JsonArray perks = new JsonArray();
		for (Thing thing : all(HOTM)) {
			// The menu shows the first level of these, too.
			boolean locked = thing.display_name.startsWith("\u00a7c");
			perks.add(gson.toJsonTree(new Thing(thing.name(), locked ? List.of() : thing.lore)));
			if (thing.name().equals(CORE)) {
				mining.add("peakOfTheMountain", level(0));
				if (!locked) thing.lore.stream().map(line -> Profile.LEVEL.matcher(Profile.plain(line).trim())).filter(Matcher::matches)
						.forEach(found -> mining.add("peakOfTheMountain", level(Integer.parseInt(found.group(1)))));
			}
		}
		mining.add("hotm", perks);
		JsonArray shards = new JsonArray();
		for (Thing thing : all(ATTRIBUTES)) {
			Matcher found = ATTRIBUTE.matcher(thing.name());
			if (!found.matches()) continue;
			JsonObject shard = new JsonObject();
			shard.addProperty("abilityName", found.group(1));
			shard.addProperty("abilityLevel", Profile.NUMERALS.indexOf(found.group(2).toLowerCase(Locale.ROOT)));
			shards.add(shard);
		}
		hunting.add("shards", shards);
		skills.add("mining", mining);
		skills.add("hunting", hunting);
		all.add("skills", skills);
		JsonArray pets = new JsonArray();
		for (Thing thing : all(PETS)) {
			Matcher found = PET.matcher(thing.display_name);
			if (!found.find()) continue;
			JsonObject pet = gson.toJsonTree(new Thing(Profile.plain(found.group(3)), thing.lore)).getAsJsonObject();
			int rarity = PET_COLORS.indexOf(found.group(2));
			pet.addProperty("rarity", rarity < 0 ? "" : Profile.RARITIES.get(rarity));
			pet.addProperty("level", Integer.parseInt(found.group(1)));
			pets.add(pet);
		}
		JsonObject petList = new JsonObject();
		petList.add("pets", pets);
		all.add("pets", petList);
		all.add("gear", gson.toJsonTree(kept().menus.entrySet().stream()
				.filter(entry -> !isOf(entry.getKey(), HOTM) && !isOf(entry.getKey(), PETS) && !isOf(entry.getKey(), ATTRIBUTES))
				.flatMap(entry -> entry.getValue().stream()).toList()));
		return new Profile(stats.toString(), all.toString());
	}

	private static JsonObject level(int number) {
		JsonObject level = new JsonObject();
		level.addProperty("level", number);
		return level;
	}

	// ---- The file ----

	void load(Path file) throws IOException {
		if (!Files.exists(file)) return;
		try {
			Saved read = new Gson().fromJson(Files.readString(file), Saved.class);
			if (read != null && read.current != null && read.profiles != null) saved = read;
		} catch (JsonParseException e) {
			// It fills up again as the menus are opened.
			throw new IOException("Damaged file " + file, e);
		}
	}

	void save(Path file) throws IOException {
		if (!changed) return;
		Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
		Files.writeString(temporary, new Gson().toJson(saved));
		Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
		changed = false;
	}
}
