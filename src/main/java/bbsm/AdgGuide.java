package bbsm;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Leads a class through the floor 7 boss, as the Advanced Dungeon Guides do it. It only knows what the chat says and where the player is. */
final class AdgGuide {
	private static final int GRAY = 0xFFA0A6B0, WHITE = 0xFFFFFFFF;
	private static final double ARRIVED = 3.5;

	enum Role {
		ARCHER, BERSERK, HEALER, MAGE, TANK;

		String label() {
			return name().charAt(0) + name().substring(1).toLowerCase(Locale.ROOT);
		}
	}

	/** The parts of the fight. S1 to S4 are the sections of Goldor. */
	enum Part { MAXOR, STORM, S1, S2, S3, S4, GOLDOR, NECRON }

	enum Kind { JOB, GO, CRYSTAL, PLACE, LEAP, DO }

	/** @param place the name of a spot, a class for a leap, or empty */
	record Step(Part part, Kind kind, String place, String text) {}

	private static final Map<String, Part> LINES = Map.of(
			"[BOSS] Maxor: WELL! WELL! WELL! LOOK WHO'S HERE!", Part.MAXOR,
			"[BOSS] Storm: Pathetic Maxor, just like expected.", Part.STORM,
			"[BOSS] Storm: I should have known that I stood no chance.", Part.S1,
			"The Core entrance is opening!", Part.GOLDOR,
			"[BOSS] Necron: You went further than any human before, congratulations.", Part.NECRON,
			"[BOSS] Necron: Finally, I heard so much about you. The Eye likes you very much.", Part.NECRON);
	private static final Pattern DONE = Pattern.compile("(\\w{1,16}) (?:activated a (terminal|lever)|completed a (device))! \\((\\d+)/(\\d+)\\)");
	private static final Pattern PICKED_UP = Pattern.compile("(\\w{1,16}) picked up an Energy Crystal!");
	private static final Pattern PLACED = Pattern.compile("\\d/2 Energy Crystals are now active!");
	private static final Pattern LEAPED = Pattern.compile("You have teleported to \\w{1,16}!?");
	/** In a dungeon the tab list says "[312] Name (Mage XLIV)". */
	private static final Pattern IN_TAB = Pattern.compile("(?:\\[\\d+\\] )?(?:\\[[^\\]]+\\] )?(\\w{1,16})\\b.*\\((Archer|Berserk|Healer|Mage|Tank) [IVXLC\\d]+\\)");

	private final Map<String, BlockPos> spots = new HashMap<>();
	private final Map<Role, List<Step>> ways = new EnumMap<>(Role.class);
	private Role role;
	private Part part;
	private int next;
	private long partSince;
	/** The terminals, levers and devices somebody did. */
	private final Set<String> done = new HashSet<>();

	AdgGuide(List<String> lines) {
		for (String line : lines) {
			if (line.isBlank() || line.startsWith("#")) continue;
			String[] parts = line.split("\\|", -1);
			if (parts[0].equals("spot")) {
				spots.put(parts[1], new BlockPos(Integer.parseInt(parts[2]), Integer.parseInt(parts[3]), Integer.parseInt(parts[4])));
			} else {
				ways.computeIfAbsent(Role.valueOf(parts[0]), each -> new ArrayList<>())
						.add(new Step(Part.valueOf(parts[1]), Kind.valueOf(parts[2].toUpperCase(Locale.ROOT)), parts[3], parts[4]));
			}
		}
	}

	/** The player's class. @return whether the tab list says it */
	boolean onTabList(List<String> tabList, String player) {
		for (String line : tabList) {
			Matcher found = IN_TAB.matcher(AbilityTracker.clean(line));
			if (!found.matches() || !found.group(1).equals(player)) continue;
			setRole(Role.valueOf(found.group(2).toUpperCase(Locale.ROOT)));
			return true;
		}
		return false;
	}

	void setRole(Role now) {
		if (now == role) return;
		role = now;
		next = 0;
		moveOn();
	}

	/** On changing the world. */
	void leave() {
		role = null;
		part = null;
		next = 0;
		done.clear();
	}

	/**
	 * @param where where another player is, or null if they are not in sight
	 * @return whether the boss just began
	 */
	boolean onChat(String message, String player, Function<String, Vec3> where, long now) {
		String text = AbilityTracker.clean(message);
		Part begins = LINES.get(text);
		if (begins != null) {
			if (begins == Part.MAXOR) done.clear();
			begin(begins, now);
			return begins == Part.MAXOR;
		}
		if (part == null) return false;
		Matcher found = DONE.matcher(text);
		if (found.matches()) {
			String what = found.group(2) == null ? found.group(3) : found.group(2);
			String nearest = nearest(what, where.apply(found.group(1)));
			if (nearest != null) done.add(nearest);
			// The last one opens the next section. After the fourth, the core opens with a line of its own.
			if (found.group(4).equals(found.group(5)) && part.compareTo(Part.S1) >= 0 && part.compareTo(Part.S4) < 0) begin(Part.values()[part.ordinal() + 1], now);
			else moveOn();
			return false;
		}
		Step step = step();
		if (step == null) return false;
		found = PICKED_UP.matcher(text);
		if (found.matches() && found.group(1).equals(player) && step.kind == Kind.CRYSTAL) advance();
		else if (step.kind == Kind.PLACE && PLACED.matcher(text).matches()) advance();
		else if (LEAPED.matcher(text).matches()) leaped();
		return false;
	}

	private void begin(Part begins, long now) {
		part = begins;
		partSince = now;
		next = 0;
		moveOn();
	}

	/** The terminal, lever or device of this section that is closest to a player and not done yet. A device can also be one of a later section. */
	private String nearest(String what, Vec3 player) {
		if (player == null) return null;
		String best = null;
		double closest = Double.MAX_VALUE;
		for (Map.Entry<String, BlockPos> spot : spots.entrySet()) {
			String name = spot.getKey();
			if (!name.matches("S\\d\\..") || done.contains(name)) continue;
			char last = name.charAt(3);
			String kind = last == 'D' ? "device" : Character.isDigit(last) ? "terminal" : "lever";
			if (!kind.equals(what) || !kind.equals("device") && !name.startsWith(part.name())) continue;
			double distance = Vec3.atCenterOf(spot.getValue()).distanceToSqr(player);
			if (distance < closest) {
				closest = distance;
				best = name;
			}
		}
		return best;
	}

	/** Whatever was before the leap is over then, even if the mod missed it. */
	private void leaped() {
		List<Step> steps = steps();
		for (int i = next; i < steps.size(); i++) {
			if (steps.get(i).kind != Kind.LEAP) continue;
			next = i + 1;
			moveOn();
			return;
		}
	}

	private void advance() {
		next++;
		moveOn();
	}

	/** Leaves out what is done already. */
	private void moveOn() {
		List<Step> steps = steps();
		while (next < steps.size() && steps.get(next).kind == Kind.JOB && done.contains(steps.get(next).place)) next++;
	}

	void tick(Vec3 player) {
		Step step = step();
		if (step != null && step.kind == Kind.GO && Vec3.atCenterOf(goal()).distanceTo(player) < ARRIVED) advance();
	}

	/** Goes on by hand. */
	void skip() {
		if (step() != null) advance();
	}

	/** What the class does in this part. */
	private List<Step> steps() {
		return role == null || part == null ? List.of() : ways.get(role).stream().filter(step -> step.part == part).toList();
	}

	/** Null if there is nothing left to do in this part, or no boss. */
	Step step() {
		List<Step> steps = steps();
		return next < steps.size() ? steps.get(next) : null;
	}

	/** Where to go. Null if the step has no place, like a leap. */
	BlockPos goal() {
		Step step = step();
		return step == null ? null : spots.get(step.place);
	}

	Role role() {
		return role;
	}

	Part part() {
		return part;
	}

	Map<Role, List<Step>> ways() {
		return ways;
	}

	Map<String, BlockPos> spots() {
		return spots;
	}

	/** Empty outside of the boss. */
	List<InfoPanel.Line> lines(Vec3 player, int accent, long now) {
		List<Step> steps = steps();
		if (steps.isEmpty()) return List.of();
		List<InfoPanel.Line> lines = new ArrayList<>();
		String name = part.name().startsWith("S") && part != Part.STORM ? part.name() : part.name().charAt(0) + part.name().substring(1).toLowerCase(Locale.ROOT);
		lines.add(new InfoPanel.Line("ADG " + role.label(), name, Look.TEXT));
		Step step = step();
		if (step == null) lines.add(new InfoPanel.Line("Done, help the others", accent));
		else {
			BlockPos goal = goal();
			lines.add(new InfoPanel.Line(step.text, goal == null ? "" : Math.round(Vec3.atCenterOf(goal).distanceTo(player)) + "m", accent));
			if (next + 1 < steps.size()) lines.add(new InfoPanel.Line("Then: " + steps.get(next + 1).text, GRAY));
		}
		// Both pads are pressed to the second.
		if (part == Part.STORM) lines.add(new InfoPanel.Line("Storm since", String.format(Locale.ROOT, "%.1f s", (now - partSince) / 1000.0), WHITE));
		return lines;
	}
}
