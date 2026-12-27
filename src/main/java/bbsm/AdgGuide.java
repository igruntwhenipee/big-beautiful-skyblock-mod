package bbsm;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Leads a class through floor 7, as the Advanced Dungeon Guides do it. It only knows what the chat says, the time, and where the players in sight are. */
final class AdgGuide {
	private static final int GRAY = 0xFFA0A6B0, WHITE = 0xFFFFFFFF;
	private static final double ARRIVED = 3.5, HERE = 8;
	/** So long the last ones may take to leap after a section is over. Somebody dead never comes. */
	private static final long LAST_LEAPS = 8000;
	private static final String GATE = "The gate has been destroyed";

	enum Role {
		ARCHER, BERSERK, HEALER, MAGE, TANK;

		String label() {
			return name().charAt(0) + name().substring(1).toLowerCase(Locale.ROOT);
		}
	}

	/** The parts of the run. S1 to S4 are the sections of Goldor. */
	enum Part { CLEAR, MAXOR, STORM, S1, S2, S3, S4, GOLDOR, NECRON }

	enum Kind { JOB, GO, CRYSTAL, PLACE, LEAP, DO }

	/**
	 * @param place the name of a spot, a class for a leap, or empty
	 * @param until what else ends the step: seconds since the part began, classes that have to come here, or a chat line. More than one with ;
	 */
	record Step(Part part, Kind kind, String place, String text, List<String> until) {
		/** The classes this step waits for. */
		List<Role> waitsFor() {
			return until.stream().filter(each -> each.matches("[A-Z]+(,[A-Z]+)*")).flatMap(each -> Stream.of(each.split(","))).map(Role::valueOf).toList();
		}

		boolean isGate() {
			return place.startsWith("gate.");
		}
	}

	/** Without exclamation marks, because Maxor's line comes with and without them. */
	private static final Map<String, Part> LINES = Map.of(
			"[BOSS] Maxor: WELL WELL WELL LOOK WHO'S HERE", Part.MAXOR,
			"[BOSS] Storm: Pathetic Maxor, just like expected.", Part.STORM,
			"[BOSS] Storm: I should have known that I stood no chance.", Part.S1,
			"The Core entrance is opening", Part.GOLDOR,
			"[BOSS] Necron: You went further than any human before, congratulations.", Part.NECRON,
			"[BOSS] Necron: Finally, I heard so much about you. The Eye likes you very much.", Part.NECRON);
	private static final Pattern DONE = Pattern.compile("(\\w{1,16}) (?:activated a (terminal|lever)|completed a (device))! \\((\\d+)/(\\d+)\\)");
	private static final Pattern PICKED_UP = Pattern.compile("(\\w{1,16}) picked up an Energy Crystal!");
	private static final Pattern PLACED = Pattern.compile("\\d/2 Energy Crystals are now active!");
	private static final Pattern LEAPED = Pattern.compile("You have teleported to (\\w{1,16})!?");
	/** Who is below this height has left the part before, so the leap down is over. */
	private static final Map<Part, Integer> BELOW = Map.of(Part.STORM, 196, Part.S1, 150);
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
	/** The class of everybody in the party, by name. */
	private final Map<String, Role> classes = new HashMap<>();
	/** What is left from the section before, and then what the class does in this part. */
	private List<Step> steps = List.of();
	/** Who came here since the step began. */
	private final Set<Role> here = EnumSet.noneOf(Role.class);

	AdgGuide(List<String> lines) {
		for (String line : lines) {
			if (line.isBlank() || line.startsWith("#")) continue;
			String[] parts = line.split("\\|", -1);
			if (parts[0].equals("spot")) {
				spots.put(parts[1], new BlockPos(Integer.parseInt(parts[2]), Integer.parseInt(parts[3]), Integer.parseInt(parts[4])));
			} else {
				ways.computeIfAbsent(Role.valueOf(parts[0]), each -> new ArrayList<>())
						.add(new Step(Part.valueOf(parts[1]), Kind.valueOf(parts[2].toUpperCase(Locale.ROOT)), parts[3], parts[4],
								parts.length < 6 ? List.of() : List.of(parts[5].split(";"))));
			}
		}
	}

	/** Reads the class of everybody. @param chosen the class from the settings, or null for the one in the tab list */
	void onTabList(List<String> tabList, String player, Role chosen) {
		for (String line : tabList) {
			Matcher found = IN_TAB.matcher(AbilityTracker.clean(line));
			if (found.matches()) classes.put(found.group(1), Role.valueOf(found.group(2).toUpperCase(Locale.ROOT)));
		}
		Role now = chosen == null ? classes.get(player) : chosen;
		if (now != null) setRole(now);
	}

	void setRole(Role now) {
		if (now == role) return;
		role = now;
		if (part != null) start(List.of());
	}

	/** Before the boss. The rooms are where both coordinates are negative, the boss is not, so coming back into the boss does not start this. */
	void onSidebar(List<String> sidebar, Vec3 player, long now) {
		if (part == null && role != null && player.x < 0 && player.z < 0 && sidebar.stream().anyMatch(line -> AbilityTracker.clean(line).contains("The Catacombs (F7)"))) begin(Part.CLEAR, now);
	}

	/** On changing the world. */
	void leave() {
		role = null;
		part = null;
		next = 0;
		steps = List.of();
		here.clear();
		done.clear();
		classes.clear();
	}

	/** @param where where another player is, or null if they are not in sight */
	void onChat(String message, String player, Function<String, Vec3> where, long now) {
		String text = AbilityTracker.clean(message), plain = text.replace("!", "");
		Part begins = LINES.get(plain);
		if (begins != null) {
			if (begins == Part.MAXOR) done.clear();
			begin(begins, now);
			return;
		}
		if (part == null) return;
		if (plain.equals(GATE)) {
			gateBroke();
			return;
		}
		Matcher found = DONE.matcher(text);
		if (found.matches()) {
			String what = found.group(2) == null ? found.group(3) : found.group(2);
			String nearest = nearest(what, where.apply(found.group(1)));
			if (nearest != null) done.add(nearest);
			if (nearest != null && found.group(1).equals(player)) did(nearest);
			// The last one opens the next section. After the fourth, the core opens with a line of its own.
			// A device done early says the full number of the section before once more, so the number has to fit.
			if (found.group(4).equals(found.group(5)) && found.group(5).equals(part == Part.S2 ? "8" : "7") && part.compareTo(Part.S1) >= 0 && part.compareTo(Part.S4) < 0) begin(Part.values()[part.ordinal() + 1], now);
			else moveOn();
			return;
		}
		Step step = step();
		if (step == null) return;
		if (step.until.contains(plain)) {
			advance();
			return;
		}
		found = PICKED_UP.matcher(text);
		if (found.matches() && found.group(1).equals(player) && step.kind == Kind.CRYSTAL) advance();
		else if (step.kind == Kind.PLACE && PLACED.matcher(text).matches()) advance();
		else {
			found = LEAPED.matcher(text);
			if (found.matches()) leaped(classes.get(found.group(1)));
		}
	}

	private void begin(Part begins, long now) {
		// A section ends with the last terminal, but the leap, the gate or the waiting after it is still to do.
		List<Step> left = begins.compareTo(Part.S2) < 0 || begins.compareTo(Part.GOLDOR) > 0 || part == null ? List.of()
				: steps.stream().skip(next).filter(step -> step.part == part && !step.place.startsWith(part.name() + ".") && (step.kind != Kind.DO || !step.waitsFor().isEmpty())).toList();
		part = begins;
		partSince = now;
		start(left);
	}

	private void start(List<Step> left) {
		steps = Stream.concat(left.stream(), role == null ? Stream.of() : ways.get(role).stream().filter(step -> step.part == part)).toList();
		next = 0;
		here.clear();
		moveOn();
	}

	/** A gate also breaks by itself some seconds after its section, so it can be the one of the section before. */
	private void gateBroke() {
		int section = part.ordinal() - Part.S1.ordinal() + 1;
		if (section < 1 || section > 4) return;
		done.add("gate." + (section > 1 && !done.contains("gate." + (section - 1)) ? section - 1 : section));
		moveOn();
	}

	/** Whoever does a job is past everything before it, unless another job is still open there. */
	private void did(String job) {
		for (int i = next; i < steps.size(); i++) {
			Step step = steps.get(i);
			if (step.kind != Kind.JOB || done.contains(step.place) && !step.place.equals(job)) continue;
			if (step.place.equals(job)) {
				next = i;
				here.clear();
			}
			return;
		}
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

	/**
	 * Whatever was before the leap is over then, even if the mod missed it. A leap to somebody else, like to help with a terminal, changes nothing.
	 * @param to null if the class is not known, then only a leap that is next counts
	 */
	private void leaped(Role to) {
		for (int i = next; i < (to == null ? next + 1 : steps.size()); i++) {
			Step step = steps.get(i);
			if (step.kind != Kind.LEAP || to != null && !step.place.equals(to.name())) continue;
			next = i;
			advance();
			return;
		}
	}

	private void advance() {
		next++;
		here.clear();
		moveOn();
	}

	/** Leaves out what is done already. */
	private void moveOn() {
		while (next < steps.size() && steps.get(next).kind == Kind.JOB && done.contains(steps.get(next).place)) next++;
	}

	void tick(Vec3 player, Function<String, Vec3> where, long now) {
		Step step = step();
		if (step == null) return;
		boolean left = step.part != part;
		if (left && (step.kind == Kind.LEAP || step.isGate()) && isIn(part, player)) {
			advance();
			return;
		}
		if (!step.waitsFor().isEmpty()) {
			classes.forEach((name, each) -> {
				Vec3 at = step.waitsFor().contains(each) ? where.apply(name) : null;
				if (at != null && at.distanceTo(player) < HERE) here.add(each);
			});
			if (left && now - partSince > LAST_LEAPS || !coming(step).isEmpty() && here.containsAll(coming(step))) {
				advance();
				return;
			}
		}
		for (String until : step.until) {
			if (!until.matches("[\\d.]+") || now - partSince < Double.parseDouble(until) * 1000) continue;
			advance();
			return;
		}
		if (step.kind == Kind.GO && Vec3.atCenterOf(goal()).distanceTo(player) < ARRIVED) advance();
		else if (step.kind == Kind.LEAP && next == 0 && player.y < BELOW.getOrDefault(part, Integer.MIN_VALUE)) advance();
	}

	/** The classes a step waits for, as far as the party has them. */
	private List<Role> coming(Step step) {
		return step.waitsFor().stream().filter(classes::containsValue).toList();
	}

	/** The gates are the borders of the sections. */
	private static boolean isIn(Part part, Vec3 at) {
		return switch (part) {
			case S2 -> at.z > 121 && at.x > 19;
			case S3 -> at.x < 19 && at.z > 52;
			case S4 -> at.z < 52;
			case GOLDOR -> at.x > 39 && at.x < 71 && at.z > 54 && at.z < 118;
			default -> true;
		};
	}

	/** Goes on by hand. */
	void skip() {
		if (step() != null) advance();
	}

	/** Null if there is nothing left to do in this part, or no floor 7. */
	Step step() {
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

	/** Empty outside of floor 7. */
	List<InfoPanel.Line> lines(Vec3 player, int accent, long now) {
		if (steps.isEmpty()) return List.of();
		List<InfoPanel.Line> lines = new ArrayList<>();
		String name = part.name().startsWith("S") && part != Part.STORM ? part.name() : part.name().charAt(0) + part.name().substring(1).toLowerCase(Locale.ROOT);
		lines.add(new InfoPanel.Line("ADG " + role.label(), name, Look.TEXT));
		Step step = step();
		if (step == null) lines.add(new InfoPanel.Line("Done, help the others", accent));
		else {
			BlockPos goal = goal();
			lines.add(new InfoPanel.Line(step.text, goal == null ? "" : Math.round(Vec3.atCenterOf(goal).distanceTo(player)) + "m", accent));
			if (!coming(step).isEmpty()) lines.add(new InfoPanel.Line("Here already", here.size() + " of " + coming(step).size(), WHITE));
			if (next + 1 < steps.size()) lines.add(new InfoPanel.Line("Then: " + steps.get(next + 1).text, GRAY));
		}
		// Both pads are pressed to the second.
		if (part == Part.STORM) lines.add(new InfoPanel.Line("Storm since", String.format(Locale.ROOT, "%.1f s", (now - partSince) / 1000.0), WHITE));
		return lines;
	}
}
