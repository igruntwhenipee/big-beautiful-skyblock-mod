package bbsm;

import bbsm.Fusion.Plan;
import bbsm.Fusion.Recipe;
import bbsm.Fusion.Shard;
import com.google.common.collect.ImmutableMultimap;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;

/** The tab Shard Fusion: all shards, or the cheapest way to get the one that is open. {@link GuideView} shows what this lays out. */
final class ShardView {
	private static final int CARD_WIDTH = 100, CARD_HEIGHT = 27, GAP = 4, CHIP_HEIGHT = 16, STEP_HEIGHT = 20;
	private static final int BOX_WIDTH = 88, LEAST_BOX_WIDTH = 40, BOX_HEIGHT = 55, LEVEL_GAP = 14;
	/** Today is dear if it costs this many times the usual. */
	private static final double DEAR = 1.3;
	/** Common, uncommon, rare, epic, legendary: the game's colors, but bright enough for a dark background. */
	private static final int[] COLORS = {0xFFF6F2E9, 0xFF6BE36B, 0xFF7C9CFF, 0xFFCF7BFF, 0xFFFFB338};
	private static final String ALL = "All", HIDE = "Hide shards I own";
	private static final Map<Shard, ItemStack> heads = new HashMap<>();

	/** A plan someone started on. It stays the same, even if another one becomes cheaper, or what they bought would be useless. */
	private record Started(int amount, Plan plan, Set<String> done) {}

	private static final Map<Shard, Started> started = new HashMap<>();
	/** Kept while the game runs, like the open shard. */
	private static Shard open;
	private static String type = ALL;
	/** The number the player set, or 0 for the next level or the highest. */
	private static int own;
	private static boolean next;

	private final MoneyTracker money;
	private final Gear gear;
	private final Settings settings;
	private final Runnable turned;
	private Plan plan;
	private int wanted;

	ShardView(MoneyTracker money, Gear gear, Settings settings, Runnable turned) {
		this.money = money;
		this.gear = gear;
		this.settings = settings;
		this.turned = turned;
	}

	Shard open() {
		return open;
	}

	/** @param shard null for the list */
	void open(Shard shard) {
		open = shard;
		own = 0;
		turned.run();
	}

	// For the in-game test.
	Plan plan() {
		return plan;
	}

	int wanted() {
		return wanted;
	}

	/** Asks for the usual prices of what is on the page. */
	void update() {
		if (open == null || plan == null) return;
		Stream.concat(Stream.of(open), plan.bought().keySet().stream()).forEach(shard -> money.updateUsual(shard.item()));
	}

	void layOut(GuideView page, int width, String find) {
		if (open == null) list(page, width, find);
		else shard(page, width);
	}

	// ---- The list ----

	private void list(GuideView page, int width, String find) {
		Fusion fusion = Fusion.LOADED.join();
		int x = 0;
		for (String name : Stream.concat(Stream.of(ALL), fusion.shards.stream().map(Shard::type).distinct().sorted()).toList()) {
			int chip = Look.width(name, true) + 12;
			if (x + chip > width) {
				x = 0;
				page.space(CHIP_HEIGHT + GAP);
			}
			chip(page, x, chip, name, name.equals(type), () -> {
				type = name;
				turned.run();
			});
			x += chip + GAP;
		}
		page.space(CHIP_HEIGHT + GAP);
		chip(page, 0, Look.width(HIDE, true) + 12, HIDE, settings.hideOwnedShards, () -> {
			settings.hideOwnedShards = !settings.hideOwnedShards;
			turned.run();
		});
		page.space(CHIP_HEIGHT + GAP * 2);
		if (settings.hideOwnedShards && gear.ownedAttributes() == null) {
			page.text("The mod doesn't know your shards yet, so you see all of them. Type /huntingbox and click the item at the top once.");
		}
		List<Shard> shown = shown(find);
		if (shown.isEmpty()) page.text("No shard found. Look under **All**, or search for something else."
				+ (settings.hideOwnedShards ? " The ones you own are hidden." : ""));
		int columns = Math.max(2, (width + GAP) / (CARD_WIDTH + GAP)), card = (width - GAP * (columns - 1)) / columns;
		for (int i = 0; i < shown.size(); i++) {
			Shard shard = shown.get(i);
			page.put(i % columns * (card + GAP), card, CARD_HEIGHT, () -> open(shard), (graphics, left, top, hovered) -> {
				Look.card(graphics, left, top, card, CARD_HEIGHT, hovered ? 1 : 0);
				graphics.fill(left + 3, top + 5, left + 5, top + CARD_HEIGHT - 5, COLORS[shard.rarity()]);
				graphics.item(head(shard), left + 8, top + 5);
				Look.text(graphics, Look.cut(shard.name(), true, card - 32), left + 28, top + 4, COLORS[shard.rarity()], true);
				Look.text(graphics, Look.cut(shard.attribute(), false, card - 32), left + 28, top + 15, Look.SOFT, false);
			});
			if (i % columns == columns - 1 || i == shown.size() - 1) page.space(CARD_HEIGHT + GAP);
		}
	}

	/** The shards of the chosen type that fit the search, without the player's own if they are hidden. */
	List<Shard> shown(String find) {
		Set<String> owned = settings.hideOwnedShards ? gear.ownedAttributes() : null;
		return Fusion.LOADED.join().shards.stream().filter(shard -> (type.equals(ALL) || shard.type().equals(type)) && shard.matches(find)
				&& (owned == null || !owned.contains(shard.attribute()))).toList();
	}

	/** The head it has in the game. Minecraft loads the picture like another player's skin. */
	private static ItemStack head(Shard shard) {
		return heads.computeIfAbsent(shard, key -> {
			if (key.head().contains(":")) return new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(key.head())));
			String skin = "{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/" + key.head() + "\"}}}";
			Property texture = new Property("textures", Base64.getEncoder().encodeToString(skin.getBytes(StandardCharsets.UTF_8)));
			ItemStack stack = new ItemStack(Items.PLAYER_HEAD);
			stack.set(DataComponents.PROFILE, ResolvableProfile.createResolved(new GameProfile(
					UUID.nameUUIDFromBytes(key.head().getBytes(StandardCharsets.UTF_8)), "", new PropertyMap(ImmutableMultimap.of("textures", texture)))));
			return stack;
		});
	}

	private static void chip(GuideView page, int x, int width, String name, boolean chosen, Runnable click) {
		page.put(x, width, CHIP_HEIGHT, click, (graphics, left, top, hovered) -> {
			Look.frame(graphics, left, top, width, CHIP_HEIGHT, Look.MEDIUM, chosen ? Look.CONTROL : hovered ? Look.CARD_HOVER : Look.CARD, chosen ? Look.first() : Look.CARD_EDGE);
			Look.centered(graphics, name, left + width / 2, top + 4, chosen || hovered ? Look.TEXT : Look.SOFT, true);
		});
	}

	// ---- One shard ----

	private void shard(GuideView page, int width) {
		Shard shard = open;
		int level = gear.attribute(shard.attribute()), from = Math.max(0, level);
		int most = shard.needed(from, Fusion.TOP), amount = own > 0 ? own : next && from < Fusion.TOP ? shard.needed(from, from + 1) : most;
		page.space(GAP);
		page.text("**" + shard.attribute() + ":** " + shard.effect());
		page.space(GAP);
		amounts(page, amount);
		page.text(level < 0 ? "This starts from level 0. Type /huntingbox and click the item at the top once, then the mod knows your level."
				: level == Fusion.TOP ? "You have this at level 10 already." : "You are at level " + level + ".");
		plan = null;
		wanted = amount;
		if (amount == 0) return;
		if (!money.prices.hasBazaar()) {
			page.text("Getting the prices...");
			return;
		}
		Started before = started.get(shard);
		if (before != null && (before.amount != amount || before.done.isEmpty())) {
			started.remove(shard);
			before = null;
		}
		plan = before != null ? before.plan : Fusion.LOADED.join().best(shard, amount, money.prices::offers, Math.max(0, gear.attribute("Pure Reptile")));
		page.text(answer(shard, amount));
		if (plan.fused().isEmpty()) return;
		page.text("## What it is made of");
		tree(page, width, amount);
		page.text("## What to do\n\nClick a step when you are done with it.");
		steps(page, width, amount, before == null ? Set.of() : before.done);
	}

	private void amounts(GuideView page, int amount) {
		int x = 0;
		for (String name : List.of("Max", "Next level", "-10", "-1", "", "+1", "+10")) {
			// The number itself is between the buttons.
			int width = name.isEmpty() ? 34 : Look.width(name, true) + 12;
			boolean chosen = own == 0 && name.equals(next ? "Next level" : "Max");
			if (name.isEmpty()) {
				page.put(x, width, CHIP_HEIGHT, null, (graphics, left, top, hovered) -> Look.centered(graphics, "" + amount, left + width / 2, top + 4, Look.TEXT, true));
			} else chip(page, x, width, name, chosen, () -> {
				if (name.equals("Max") || name.equals("Next level")) {
					own = 0;
					next = name.startsWith("Next");
				} else own = Math.clamp(amount + Integer.parseInt(name), 1, 999);
				turned.run();
			});
			x += width + GAP;
		}
		page.space(CHIP_HEIGHT + GAP);
	}

	/** The short answer on top, as a note. */
	private String answer(Shard shard, int amount) {
		double buy = Fusion.cost(money.prices.offers(shard.item()), amount);
		boolean sold = buy < Double.POSITIVE_INFINITY, fuse = !plan.fused().isEmpty();
		List<String> lines = new ArrayList<>();
		if (!fuse && !sold) {
			return money.prices.offers(shard.item()).length == 0 ? "> [!tip] You can't get it now\n> Nobody sells it at the Bazaar right now, and you can't buy the parts to fuse it."
					: "> [!tip] Too few for sale\n> The Bazaar doesn't have " + amount + " of them, and you can't fuse them right now. Try a smaller number.";
		}
		String coins = MoneyTracker.coins(plan.coins());
		Prices.Usual usual = money.prices.usual(shard.item());
		double normal = usual == null ? 0 : usual.buy() * amount;
		boolean dear = sold && usual != null && buy > normal * DEAR;
		if (dear && normal < plan.coins() * 1.1) {
			lines.add("[!tip] Wait! It normally costs " + MoneyTracker.coins(normal));
			lines.add("**It costs too much today.** Buying costs " + MoneyTracker.coins(buy) + (fuse ? ", fusing " + coins + " with " + plan.fusions() + " fusions." : "."));
		} else if (!fuse) {
			lines.add("[!tip] Buy it: " + coins);
			lines.add("Fusing it would save you almost nothing.");
		} else {
			lines.add("[!tip] Fuse it: " + coins + (sold && buy > plan.coins() ? ", saves " + MoneyTracker.coins(buy - plan.coins()) : ""));
			lines.add((sold ? "Buying all " + amount + " costs " + MoneyTracker.coins(buy) + "." : "The Bazaar doesn't have " + amount + " of them.")
					+ " This takes " + plan.fusions() + " fusions.");
			if (dear) lines.add("**It costs too much today.** Normally you can buy it for about " + MoneyTracker.coins(normal) + ".");
		}		if (fuse) plan.bought().forEach((part, count) -> {
			Prices.Usual week = money.prices.usual(part.item());
			if (week != null && plan.paid().get(part) > week.buy() * count * DEAR) {
				lines.add("**" + part.name() + " costs a lot today.** Normally it is about " + MoneyTracker.coins(week.buy() * count) + ".");
			}
		});
		if (plan.bought().keySet().stream().allMatch(part -> money.prices.usual(part.item()) != null)) {
			double orders = plan.bought().entrySet().stream().mapToDouble(part -> money.prices.usual(part.getKey().item()).order() * part.getValue()).sum();
			if (orders < plan.coins() * 0.95) lines.add("You can wait? Then buy orders for " + (fuse ? "the parts" : "it") + " normally cost about " + MoneyTracker.coins(orders) + ".");
		}
		if (fuse && gear.attribute("Pure Reptile") > 0 && plan.recipes().values().stream().anyMatch(recipe -> recipe.first().reptile() || recipe.second().reptile())) {
			lines.add("Your Pure Reptile sometimes gives you two at once, so this counts on some luck. You may need a few more.");
		}
		return "> " + String.join("\n> ", lines);
	}

	private void steps(GuideView page, int width, int amount, Set<String> done) {
		Plan plan = this.plan;
		plan.bought().forEach((shard, count) -> step(page, width, amount, done, shard, "Buy " + count + " " + shard.name(), null, MoneyTracker.coins(plan.paid().get(shard))));
		plan.fused().forEach((shard, times) -> {
			Recipe recipe = plan.recipes().get(shard);
			step(page, width, amount, done, shard, "Fuse " + recipe.first().amount() + " " + recipe.first().name() + " + " + recipe.second().amount() + " " + recipe.second().name(),
					"Pick " + shard.name(), times == 1 ? "once" : times + " times");
		});
	}

	/**
	 * @param icon what this step gives
	 * @param pick a second line, or null
	 */
	private void step(GuideView page, int width, int amount, Set<String> done, Shard icon, String what, String pick, String note) {
		boolean checked = done.contains(what + pick);
		int height = pick == null ? STEP_HEIGHT : STEP_HEIGHT + Look.LINE + 1;
		Shard shard = open;
		Plan plan = this.plan;
		page.put(0, width, height, () -> {
			Set<String> now = started.computeIfAbsent(shard, key -> new Started(amount, plan, new HashSet<>())).done;
			if (!now.remove(what + pick)) now.add(what + pick);
		}, (graphics, left, top, hovered) -> {
			Look.card(graphics, left, top, width, height, hovered ? 1 : 0);
			Look.box(graphics, left + 6, top + 5, 10, 10, Look.SMALL, checked ? Look.first() : Look.CONTROL);
			graphics.item(head(icon), left + 22, top + (height - 16) / 2);
			int noteWidth = Look.width(note, true);
			Look.text(graphics, Look.cut(what, false, width - 58 - noteWidth), left + 42, top + 6, checked ? Look.SOFT : Look.TEXT, false);
			if (pick != null) Look.text(graphics, pick, left + 42, top + 7 + Look.LINE, checked ? Look.SOFT : Look.first(), true);
			Look.text(graphics, note, left + width - 8 - noteWidth, top + 6, checked ? Look.SOFT : Look.first(), true);
		});
		page.space(height + GAP);
	}

	// ---- The tree ----

	/** A box of the tree. What is fused in two places only shows once what it is made of. */
	private record Node(Shard shard, String middle, String last, boolean fused, List<Node> parts) {
		int levels() {
			return 1 + parts.stream().mapToInt(Node::levels).max().orElse(0);
		}
	}

	private Node node(Shard shard, int amount, Set<Shard> shown) {
		Integer times = plan.fused().get(shard);
		if (times == null) {
			return new Node(shard, "buy " + amount, MoneyTracker.coins(plan.paid().get(shard) * amount / plan.bought().get(shard)), false, List.of());
		}
		if (!shown.add(shard)) return new Node(shard, "need " + amount, "see above", true, List.of());
		Recipe recipe = plan.recipes().get(shard);
		return new Node(shard, "need " + amount, "fuse " + times + "x", true,
				List.of(node(recipe.first(), times * recipe.first().amount(), shown), node(recipe.second(), times * recipe.second().amount(), shown)));
	}

	/**
	 * A box with everything below it.
	 *
	 * @param apart from the middle of the first part's box to the second's
	 * @param reach for each level how far it goes to the left and right of this box's middle
	 */
	private record Placed(Node node, Placed first, Placed second, int apart, List<int[]> reach) {
		int left() {
			return reach.stream().mapToInt(level -> level[0]).min().orElse(0);
		}

		int width() {
			return reach.stream().mapToInt(level -> level[1]).max().orElse(0) - left();
		}
	}

	/** @param left where the part goes that needs more levels. Changes from level to level, so a long tree stays narrow. */
	private static Placed place(Node node, int box, boolean left) {
		List<int[]> reach = new ArrayList<>();
		reach.add(new int[] {-box / 2, box - box / 2});
		if (node.parts.isEmpty()) return new Placed(node, null, null, 0, reach);
		Node one = node.parts.getFirst(), two = node.parts.getLast();
		boolean turn = left ? two.levels() > one.levels() : one.levels() > two.levels();
		Placed first = place(turn ? two : one, box, !left), second = place(turn ? one : two, box, !left);
		int apart = 0, levels = Math.max(first.reach.size(), second.reach.size());
		for (int i = 0; i < Math.min(first.reach.size(), second.reach.size()); i++) apart = Math.max(apart, first.reach.get(i)[1] - second.reach.get(i)[0] + GAP);
		for (int i = 0; i < levels; i++) {
			int[] a = i < first.reach.size() ? first.reach.get(i) : null, b = i < second.reach.size() ? second.reach.get(i) : null;
			int before = -apart / 2, after = before + apart;
			reach.add(new int[] {a == null ? b[0] + after : b == null ? a[0] + before : Math.min(a[0] + before, b[0] + after),
					a == null ? b[1] + after : b == null ? a[1] + before : Math.max(a[1] + before, b[1] + after)});
		}
		return new Placed(node, first, second, apart, reach);
	}

	private void tree(GuideView page, int width, int amount) {
		Node root = node(open, amount, new HashSet<>());
		int box = BOX_WIDTH;
		Placed placed = place(root, box, true);
		while (placed.width() > width && box > LEAST_BOX_WIDTH) placed = place(root, box -= 2, true);
		Placed tree = placed;
		int boxWidth = box, middle = (width - tree.width()) / 2 - tree.left(), height = root.levels() * (BOX_HEIGHT + LEVEL_GAP) - LEVEL_GAP;
		page.space(GAP);
		page.put(0, width, height, null, (graphics, left, top, hovered) -> draw(graphics, tree, boxWidth, left + middle, top));
		page.space(height + GAP);
	}

	private static void draw(GuiGraphicsExtractor graphics, Placed placed, int box, int middle, int top) {
		Node node = placed.node;
		if (placed.first != null) {
			int below = top + BOX_HEIGHT + LEVEL_GAP, bar = below - LEVEL_GAP / 2, first = middle - placed.apart / 2, second = first + placed.apart;
			graphics.fill(middle, below - LEVEL_GAP, middle + 1, bar, Look.first());
			graphics.fill(first, bar, second + 1, bar + 1, Look.first());
			graphics.fill(first, bar, first + 1, below, Look.first());
			graphics.fill(second, bar, second + 1, below, Look.first());
			draw(graphics, placed.first, box, first, below);
			draw(graphics, placed.second, box, second, below);
		}
		Look.frame(graphics, middle - box / 2, top, box, BOX_HEIGHT, Look.MEDIUM, node.fused ? Look.CONTROL : Look.CARD, node.fused ? Look.first() : Look.CARD_EDGE);
		graphics.item(head(node.shard), middle - 8, top + 4);
		Look.centered(graphics, Look.cut(node.shard.name(), true, box - 6), middle, top + 21, COLORS[node.shard.rarity()], true);
		Look.centered(graphics, node.middle, middle, top + 32, Look.TEXT, false);
		Look.centered(graphics, node.last, middle, top + 43, node.fused ? Look.first() : Look.SOFT, false);
	}
}