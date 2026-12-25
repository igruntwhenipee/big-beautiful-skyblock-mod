package bbsm;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** The corpses of one mineshaft: which spots are still worth a visit. Lapis first, the others only if the player wants. */
public final class CorpseRun {
	public enum Type {
		LAPIS("Lapis"), TUNGSTEN("Tungsten"), UMBER("Umber"), VANGUARD("Vanguard"),
		/** Looks like a corpse, but its helmet is not a known one. */
		OTHER("Unknown");

		public final String label;

		Type(String label) {
			this.label = label;
		}
	}

	public enum State { UNKNOWN, FOUND, EMPTY, LOOTED, SKIPPED }

	public static final class Spot {
		private BlockPos pos;
		private State state = State.UNKNOWN;
		private Type type;
		private int emptyLooks;
		/** How often the player was at this corpse without opening it. */
		private int passes;
		/** Since when the player is at it, or 0. */
		private long nearSince;
		private boolean counted;

		private Spot(BlockPos pos) {
			this.pos = pos;
		}

		public BlockPos pos() {
			return pos;
		}

		public State state() {
			return state;
		}

		public Type type() {
			return type;
		}
	}

	private static final Pattern TAB = Pattern.compile("^(LAPIS|TUNGSTEN|UMBER|VANGUARD): (NOT )?LOOTED$");
	/** The game's own line, or the short one some chat mods replace it with. */
	private static final Pattern LOOT = Pattern.compile(
			"^(LAPIS|TUNGSTEN|UMBER|VANGUARD) CORPSE(?: LOOT!.*|\\s+\\d+ ITEMS?.*)$");
	private static final String ALREADY = "You've already looted this corpse!";
	/** A corpse lies up to this far from its published spot. */
	private static final double SPOT_RANGE = 4;
	/** How far away the player may stand while looting. */
	private static final double LOOT_RANGE = 8;
	/** The tab list lags behind chat. */
	private static final long TAB_LAG_MILLIS = 3000;
	private static final long REPEAT_MILLIS = 1500;
	/** A spot must look empty this many times in a row, since a corpse may load late. */
	private static final int EMPTY_LOOKS = 3;
	private static final double AT_CORPSE = 5;
	private static final double LEFT_CORPSE = 8;
	/** Standing at a corpse this long without opening it means it is not wanted. */
	private static final long WAIT_MILLIS = 5000;

	private final List<Spot> spots = new ArrayList<>();
	/** Corpses not looted yet by type, from the tab list. Null while it does not show them. */
	private Map<Type, Integer> left;
	private int total = -1, lapisTotal = -1;
	private long lootedAt = Long.MIN_VALUE / 2;
	private Type lastLooted;
	private boolean lookedTwice;
	private Boolean answer;

	public CorpseRun(List<BlockPos> published) {
		for (BlockPos pos : published) spots.add(new Spot(pos));
	}

	public List<Spot> spots() {
		return spots;
	}

	/** Whether the player wants to go on to the other corpses, or null if they have not said. */
	public Boolean answer() {
		return answer;
	}

	public void answer(boolean goOn) {
		answer = goOn;
	}

	/** All corpses in this mineshaft, looted ones too. -1 if the tab list does not show them. */
	int total(boolean lapisOnly) {
		return lapisOnly ? lapisTotal : total;
	}

	// ---- What the game tells ----

	public void onTabList(List<String> lines, Vec3 player, long now) {
		Map<Type, Integer> shown = null;
		int count = 0, lapis = 0;
		for (String line : lines) {
			Matcher matcher = TAB.matcher(AbilityTracker.clean(line).toUpperCase(Locale.ROOT));
			if (!matcher.matches()) continue;
			count++;
			if (matcher.group(1).equals("LAPIS")) lapis++;
			if (shown == null) shown = new EnumMap<>(Type.class);
			shown.merge(Type.valueOf(matcher.group(1)), matcher.group(2) == null ? 0 : 1, Integer::sum);
		}
		if (shown == null) return;
		total = count;
		lapisTotal = lapis;
		if (left != null) {
			for (Map.Entry<Type, Integer> entry : shown.entrySet()) {
				int before = left.getOrDefault(entry.getKey(), 0);
				if (now - lootedAt < TAB_LAG_MILLIS) entry.setValue(Math.min(before, entry.getValue()));
				// Another mod may have swallowed the chat message.
				else if (entry.getValue() < before) markLooted(entry.getKey(), player);
			}
		}
		left = shown;
	}

	/** Returns true if the message was about a corpse. */
	public boolean onChat(String message, Vec3 player, long now) {
		String text = AbilityTracker.clean(message);
		if (text.startsWith(ALREADY)) {
			Spot nearest = nearest(player, LOOT_RANGE);
			if (nearest != null) nearest.state = State.LOOTED;
			return true;
		}
		Matcher matcher = LOOT.matcher(text.toUpperCase(Locale.ROOT));
		if (!matcher.matches()) return false;
		Type type = Type.valueOf(matcher.group(1));
		// The game's line and a chat mod's version of it are the same corpse.
		if (type == lastLooted && now - lootedAt < REPEAT_MILLIS) return true;
		lastLooted = type;
		lootedAt = now;
		markLooted(type, player);
		if (left != null) left.computeIfPresent(type, (key, count) -> Math.max(0, count - 1));
		return true;
	}

	private void markLooted(Type type, Vec3 player) {
		Spot best = null;
		for (Spot spot : spots) {
			if (spot.state == State.LOOTED || spot.state == State.FOUND && spot.type != type && spot.type != Type.OTHER) continue;
			if (!spot.pos.closerToCenterThan(player, LOOT_RANGE)) continue;
			if (best == null || spot.pos.distToCenterSqr(player) < best.pos.distToCenterSqr(player)) best = spot;
		}
		if (best == null) return;
		best.type = type;
		best.state = State.LOOTED;
	}

	private Spot nearest(Vec3 at, double range) {
		Spot best = null;
		for (Spot spot : spots) {
			if (!spot.pos.closerToCenterThan(at, range)) continue;
			if (best == null || spot.pos.distToCenterSqr(at) < best.pos.distToCenterSqr(at)) best = spot;
		}
		return best;
	}

	// ---- What the player sees ----

	/** A corpse came into view. */
	public void found(BlockPos pos, Type type) {
		Spot spot = nearest(Vec3.atCenterOf(pos), SPOT_RANGE);
		if (spot == null) {
			// Anything unfamiliar only counts at a published spot.
			if (type == Type.OTHER) return;
			spot = new Spot(pos);
			spots.add(spot);
		}
		if (spot.state == State.LOOTED || spot.state == State.SKIPPED) return;
		if (type == Type.OTHER && spot.type != null) return;
		spot.state = State.FOUND;
		spot.type = type;
		// Small differences to the published spot do not matter, and the route can stay as it is.
		if (!spot.pos.closerThan(pos, 2.5)) spot.pos = pos;
	}

	/** The spot is in view and no corpse is there, or it is out of view. */
	public void looked(Spot spot, boolean empty) {
		if (spot.state != State.UNKNOWN) return;
		spot.emptyLooks = empty ? spot.emptyLooks + 1 : 0;
		if (spot.emptyLooks >= EMPTY_LOOKS) spot.state = State.EMPTY;
	}

	/** Notes which corpses the player is at but does not open, so the line does not wait there. */
	public void passBy(Vec3 player, long now) {
		for (Spot spot : spots) {
			if (spot.state != State.FOUND) continue;
			if (spot.pos.closerToCenterThan(player, AT_CORPSE)) {
				if (spot.nearSince == 0) spot.nearSince = now;
				if (now - spot.nearSince >= WAIT_MILLIS) pass(spot);
			} else if (spot.nearSince != 0 && !spot.pos.closerToCenterThan(player, LEFT_CORPSE)) {
				pass(spot);
				spot.nearSince = 0;
				spot.counted = false;
			}
		}
	}

	private static void pass(Spot spot) {
		if (!spot.counted) spot.passes++;
		spot.counted = true;
	}

	public void skip(BlockPos pos) {
		for (Spot spot : spots) if (spot.pos.equals(pos)) spot.state = State.SKIPPED;
	}

	// ---- Where to go ----

	/** The spots to visit now. Empty once the Lapis corpses are done, unless the player asked for the rest. */
	public List<Spot> open() {
		List<Spot> lapis = open(true);
		if (!lapis.isEmpty()) return lapis;
		return answer == Boolean.TRUE ? open(false) : List.of();
	}
	/** True if the game says every corpse is looted, or all that were seen are. */
	public boolean allLooted() {
		if (left != null) return left.values().stream().allMatch(count -> count == 0);
		return spots.stream().allMatch(spot -> spot.state == State.LOOTED || spot.state == State.EMPTY);
	}

	private int left(boolean lapis) {
		int count = 0;
		for (Map.Entry<Type, Integer> entry : left.entrySet()) {
			if (entry.getKey() == Type.LAPIS == lapis) count += entry.getValue();
		}
		return count;
	}

	private List<Spot> open(boolean lapis) {
		if (left != null && left(lapis) == 0) return List.of();
		List<Spot> result = candidates(lapis);
		if (result.isEmpty() && left != null && !lookedTwice) {
			// One must be somewhere, so a spot was wrongly taken for empty. Look at them once more.
			lookedTwice = true;
			for (Spot spot : spots) {
				if (spot.state != State.EMPTY) continue;
				spot.state = State.UNKNOWN;
				spot.emptyLooks = 0;
			}
			result = candidates(lapis);
		}
		return result;
	}

	private List<Spot> candidates(boolean lapis) {
		List<Spot> known = new ArrayList<>(), maybe = new ArrayList<>(), passed = new ArrayList<>();
		int found = 0;
		for (Spot spot : spots) {
			if (spot.state == State.UNKNOWN || spot.state == State.FOUND && spot.type == Type.OTHER) {
				if (spot.passes == 0) maybe.add(spot);
			} else if (spot.state == State.FOUND && spot.type == Type.LAPIS == lapis) {
				found++;
				if (spot.passes == 0) known.add(spot);
				else if (spot.passes == 1) passed.add(spot);
			}
		}
		// No need to search once all of them are found.
		if (left == null || found < left(lapis)) known.addAll(maybe);
		// Ones that were passed get a second chance at the end.
		return known.isEmpty() ? passed : known;
	}
	/** For example "2 Lapis, 1 Umber". Empty if unknown. */
	public String leftText(boolean lapisToo) {
		Map<Type, Integer> counts = left;
		if (counts == null) {
			counts = new EnumMap<>(Type.class);
			for (Spot spot : spots) if (spot.state == State.FOUND) counts.merge(spot.type, 1, Integer::sum);
		}
		List<String> parts = new ArrayList<>();
		counts.forEach((type, count) -> {
			if (count > 0 && (lapisToo || type != Type.LAPIS)) parts.add(count + " " + type.label);
		});
		return String.join(", ", parts);
	}
}
