package bbsm;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** Finds the cheapest way to get attribute shards: buying them, or fusing them from others. */
final class Fusion {
	/**
	 * @param rarity a place in {@link Profile#RARITIES}
	 * @param amount how many of it go into one fusion
	 * @param item its id at the Bazaar
	 * @param type what its attribute is good for
	 * @param head the texture of its head at Mojang, or the id of the block it looks like
	 */
	record Shard(int index, String name, int rarity, boolean reptile, int amount, String item, String type, String attribute, String effect, String head) {
		boolean matches(String words) {
			String all = (name + " " + attribute + " " + effect).toLowerCase(java.util.Locale.ROOT);
			return all.contains(words.strip().toLowerCase(java.util.Locale.ROOT));
		}

		/** How many it takes to get from one level to another. */
		int needed(int from, int to) {
			return LEVELS[rarity][to] - LEVELS[rarity][from];
		}
	}

	/** @param result how many come out */
	record Recipe(int result, Shard first, Shard second) {}

	/**
	 * @param bought how many of each to buy
	 * @param paid what those cost
	 * @param fused how often to fuse each, what is needed first comes first
	 * @param coins infinite if there are not enough for sale
	 */
	record Plan(Shard target, Map<Shard, Integer> bought, Map<Shard, Double> paid, Map<Shard, Integer> fused, Map<Shard, Recipe> recipes, double coins) {
		int fusions() {
			return fused.values().stream().mapToInt(Integer::intValue).sum();
		}
	}

	static final int TOP = 10;
	private static final int[][] LEVELS = {{0, 1, 4, 9, 15, 22, 30, 40, 54, 72, 96}, {0, 1, 3, 6, 10, 15, 21, 28, 36, 48, 64},
			{0, 1, 3, 6, 9, 13, 17, 22, 28, 36, 48}, {0, 1, 2, 4, 6, 9, 12, 16, 20, 25, 32}, {0, 1, 2, 3, 5, 7, 9, 12, 15, 19, 24}};
	/** What the clicks of one fusion are worth in coins. Keeps it from fusing hundreds of times to save a little. */
	private static final double WORK = 1000;
	/** Fusing has to save this part of the price. */
	private static final double LEAST_SAVED = 0.1;
	/** Pure Reptile gives this chance for a double result with each level. */
	private static final double DOUBLED = 0.02;
	private static final int ROUNDS = 12;

	/** Reading it takes a moment, so that happens in the background. */
	static final CompletableFuture<Fusion> LOADED = CompletableFuture.supplyAsync(Fusion::new);

	final List<Shard> shards = new ArrayList<>();
	private final List<List<Recipe>> recipes = new ArrayList<>();

	Fusion() {
		Map<String, Shard> byId = new HashMap<>();
		for (String line : read("shards.txt")) {
			String[] parts = line.split("\\|");
			Shard shard = new Shard(shards.size(), parts[1], Profile.RARITIES.indexOf(parts[2]), parts[3].equals("1"), Integer.parseInt(parts[4]),
					parts[5], parts[6], parts[7], parts[8], parts[9]);
			byId.put(parts[0], shard);
			shards.add(shard);
			recipes.add(new ArrayList<>());
		}
		// What comes out, how many, then pairs of what goes in.
		for (String line : read("fusions.txt")) {
			String[] parts = line.split(" ");
			List<Recipe> into = recipes.get(byId.get(parts[0]).index);
			for (int i = 2; i < parts.length; i += 2) into.add(new Recipe(Integer.parseInt(parts[1]), byId.get(parts[i]), byId.get(parts[i + 1])));
		}
	}

	private static List<String> read(String name) {
		try (BufferedReader file = new BufferedReader(new InputStreamReader(Fusion.class.getResourceAsStream("/glacite/" + name), StandardCharsets.UTF_8))) {
			return file.lines().toList();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** What buying this many costs, through as many offers as that takes. Infinite if there are not enough. */
	static double cost(double[][] offers, double amount) {
		double left = amount, cost = 0;
		for (double[] offer : offers) {
			double taken = Math.min(left, offer[0]);
			cost += taken * offer[1];
			left -= taken;
			if (left <= 0) return cost;
		}
		return Double.POSITIVE_INFINITY;
	}

	/**
	 * The best way, which is buying it if fusing does not save enough.
	 *
	 * @param offers by the id at the Bazaar: how many at which price, the cheapest first
	 * @param pureReptile the level of that attribute
	 */
	Plan best(Shard target, int amount, Function<String, double[][]> offers, int pureReptile) {
		double[][][] sold = shards.stream().map(shard -> offers.apply(shard.item)).toArray(double[][][]::new);
		double reptile = 1 + DOUBLED * pureReptile;
		double[] price = new double[shards.size()];
		for (int i = 0; i < price.length; i++) price[i] = cost(sold[i], 1);
		Plan buy = plan(new Recipe[price.length], target, amount, sold, reptile), best = null;
		// Large amounts use up the cheap offers. So correct the prices to what these amounts really cost, and look again.
		for (int round = 0; round < ROUNDS; round++) {
			Plan plan = plan(solve(price, reptile), target, amount, sold, reptile);
			if (plan == null) break;
			if (best == null || withWork(plan) < withWork(best)) best = plan;
			boolean changed = false;
			for (Map.Entry<Shard, Integer> need : plan.bought.entrySet()) {
				int i = need.getKey().index;
				double real = plan.paid.get(need.getKey()) / need.getValue();
				if (Math.abs(real - price[i]) > price[i] * 0.001) {
					price[i] = real;
					changed = true;
				}
			}
			if (!changed) break;
		}
		return best != null && withWork(best) <= buy.coins * (1 - LEAST_SAVED) && best.coins < Double.POSITIVE_INFINITY ? best : buy;
	}

	private static double withWork(Plan plan) {
		return plan.coins + plan.fusions() * WORK;
	}

	private static double result(Recipe recipe, double reptile) {
		return recipe.first.reptile || recipe.second.reptile ? recipe.result * reptile : recipe.result;
	}

	/** The cheapest recipe for one of each shard, or null where buying is cheaper. */
	private Recipe[] solve(double[] price, double reptile) {
		double[] cost = price.clone();
		Recipe[] choice = new Recipe[cost.length];
		for (boolean better = true; better;) {
			better = false;
			for (int i = 0; i < cost.length; i++) {
				for (Recipe recipe : recipes.get(i)) {
					double fused = (cost[recipe.first.index] * recipe.first.amount + cost[recipe.second.index] * recipe.second.amount + WORK) / result(recipe, reptile);
					if (fused >= cost[i] - 0.01) continue;
					cost[i] = fused;
					choice[i] = recipe;
					better = true;
				}
			}
		}
		return choice;
	}

	/** Whole fusions only. Null if the choices go in a circle, which doubled reptiles could do. */
	private static Plan plan(Recipe[] choice, Shard target, int amount, double[][][] sold, double reptile) {
		List<Shard> order = new ArrayList<>();
		if (!sort(choice, target, order, new HashSet<>())) return null;
		Map<Shard, Integer> need = new HashMap<>(Map.of(target, amount)), bought = new LinkedHashMap<>(), fused = new LinkedHashMap<>();
		Map<Shard, Double> paid = new HashMap<>();
		Map<Shard, Recipe> used = new HashMap<>();
		double coins = 0;
		for (Shard shard : order.reversed()) {
			int wanted = need.get(shard);
			Recipe recipe = choice[shard.index];
			if (recipe == null) {
				double cost = cost(sold[shard.index], wanted);
				bought.put(shard, wanted);
				paid.put(shard, cost);
				coins += cost;
				continue;
			}
			int times = (int) Math.ceil(wanted / result(recipe, reptile) - 1e-9);
			fused.put(shard, times);
			used.put(shard, recipe);
			need.merge(recipe.first, times * recipe.first.amount, Integer::sum);
			need.merge(recipe.second, times * recipe.second.amount, Integer::sum);
		}
		Map<Shard, Integer> steps = new LinkedHashMap<>();
		new ArrayList<>(fused.keySet()).reversed().forEach(shard -> steps.put(shard, fused.get(shard)));
		return new Plan(target, Collections.unmodifiableMap(bought), paid, Collections.unmodifiableMap(steps), used, coins);
	}

	/** Puts everything a shard is made of before it. @return false if it is made of itself */
	private static boolean sort(Recipe[] choice, Shard shard, List<Shard> order, Set<Shard> open) {
		if (order.contains(shard)) return true;
		if (!open.add(shard)) return false;
		Recipe recipe = choice[shard.index];
		if (recipe != null && !(sort(choice, recipe.first, order, open) && sort(choice, recipe.second, order, open))) return false;
		return order.add(shard);
	}
}