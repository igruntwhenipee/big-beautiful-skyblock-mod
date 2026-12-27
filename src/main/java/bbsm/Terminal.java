package bbsm;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What is left to click in one of the terminals of floor 7. It only looks at the open chest. It never clicks, and never stops
 * a click: Hypixel doesn't want mods to play for you.
 */
final class Terminal {
	static final int ROW = 9;
	/** So long after a click, what the game shows is only its own guess. Then the server has answered. */
	static final long PENDING = 400;
	private static final long LOST = 1_000;
	private static final String PANE = "_stained_glass_pane";
	/** A left click goes to the next color, a right click to the one before. */
	private static final List<String> CIRCLE = List.of("orange", "yellow", "green", "blue", "red");
	private static final int CIRCLE_PANES = 9;
	/** Hypixel still uses some names from old versions of Minecraft. */
	private static final Map<String, List<String>> OLD_NAMES = Map.of("black", List.of("ink"), "blue", List.of("lapis"), "brown", List.of("cocoa"),
			"white", List.of("bone", "wool"), "green", List.of("cactus"), "red", List.of("rose"), "yellow", List.of("dandelion"),
			"silver", List.of("light gray"), "light gray", List.of("silver"));

	enum Kind {
		PANES("Correct all the panes!"),
		SAME_COLOR("Change all to same color!"),
		ORDER("Click in order!"),
		LETTER("What starts with: '(\\w)'\\?"),
		COLOR("Select all the ([\\w ]+) items!"),
		MELODY("Click the button on time!");

		private final Pattern title;

		Kind(String title) {
			this.title = Pattern.compile(title);
		}
	}

	/**
	 * A slot of the chest.
	 *
	 * @param id of the item, without "minecraft:"
	 * @param shining it was clicked already, if it isn't one that always shines
	 */
	record Cell(String id, String name, int count, boolean shining, boolean alwaysShines) {
		boolean pane(String color) {
			return id.equals(color + PANE);
		}
	}

	/** What a slot looks like: click it, right-click it, click it next or later, and three for the melody. */
	enum Mark { NOW, RIGHT, SOON, LATER, TARGET, MOVING, FIELD }

	record Show(Mark mark, String text) {}

	final Kind kind;
	/** The letter or the color from the title. */
	private final String wanted;
	private final Map<Integer, Long> clicks = new HashMap<>();
	/** Places in {@link #CIRCLE}. */
	private final Map<Integer, Integer> colors = new HashMap<>();
	private int goal = -1;

	private Terminal(Kind kind, String wanted) {
		this.kind = kind;
		this.wanted = wanted;
	}

	/** Null if the title is not one of a terminal. */
	static Terminal of(String title) {
		for (Kind kind : Kind.values()) {
			Matcher found = kind.title.matcher(title.strip());
			if (found.matches()) return new Terminal(kind, found.groupCount() == 0 ? "" : found.group(1).toLowerCase(Locale.ROOT));
		}
		return null;
	}

	/** The player clicked a slot. */
	void clicked(int slot, boolean right, long now) {
		clicks.put(slot, now);
		if (colors.containsKey(slot)) colors.merge(slot, right ? CIRCLE.size() - 1 : 1, (old, step) -> (old + step) % CIRCLE.size());
	}

	private boolean pending(int slot, long now) {
		return now - clicks.getOrDefault(slot, -PENDING) < PENDING;
	}

	/** By slot. What is not in here stays black. */
	Map<Integer, Show> show(List<Cell> cells, long now) {
		return switch (kind) {
			case PANES -> all(cells, now, cell -> cell.pane("red"));
			case COLOR -> all(cells, now, cell -> !cell.shining && isWantedColor(cell.name));
			case LETTER -> letter(cells, now);
			case ORDER -> order(cells, now);
			case SAME_COLOR -> sameColor(cells, now);
			case MELODY -> melody(cells);
		};
	}

	private Map<Integer, Show> all(List<Cell> cells, long now, Predicate<Cell> open) {
		Map<Integer, Show> shown = new HashMap<>();
		for (int i = 0; i < cells.size(); i++) if (!pending(i, now) && open.test(cells.get(i))) shown.put(i, new Show(Mark.NOW, ""));
		return shown;
	}

	private boolean isWantedColor(String name) {
		String lower = name.toLowerCase(Locale.ROOT);
		return lower.startsWith(wanted) || OLD_NAMES.getOrDefault(wanted, List.of()).stream().anyMatch(lower::startsWith);
	}

	private Map<Integer, Show> letter(List<Cell> cells, long now) {
		Map<Integer, Show> shown = new HashMap<>(), unsure = new HashMap<>();
		for (int i = 0; i < cells.size(); i++) {
			Cell cell = cells.get(i);
			if (pending(i, now) || cell.pane("black") || !cell.name.toLowerCase(Locale.ROOT).startsWith(wanted)) continue;
			// Some items shine from the start, so only the click tells that they are done.
			if (cell.alwaysShines && clicks.containsKey(i)) unsure.put(i, new Show(Mark.NOW, ""));
			else if (cell.alwaysShines || !cell.shining) shown.put(i, new Show(Mark.NOW, ""));
		}
		// The terminal would be closed if all of them were done.
		unsure.keySet().removeIf(slot -> now - clicks.get(slot) < LOST);
		return shown.isEmpty() ? unsure : shown;
	}

	private Map<Integer, Show> order(List<Cell> cells, long now) {
		List<Integer> open = new ArrayList<>();
		for (int i = 0; i < cells.size(); i++) if (!pending(i, now) && cells.get(i).pane("red")) open.add(i);
		open.sort(Comparator.comparingInt(slot -> cells.get(slot).count));
		Map<Integer, Show> shown = new HashMap<>();
		for (int i = 0; i < open.size(); i++) {
			shown.put(open.get(i), new Show(i == 0 ? Mark.NOW : i == 1 ? Mark.SOON : Mark.LATER, "" + cells.get(open.get(i)).count));
		}
		return shown;
	}

	private Map<Integer, Show> sameColor(List<Cell> cells, long now) {
		for (int i = 0; i < cells.size(); i++) {
			int color = cells.get(i).id.endsWith(PANE) ? CIRCLE.indexOf(cells.get(i).id.replace(PANE, "")) : -1;
			if (color >= 0 && !pending(i, now)) colors.put(i, color);
		}
		if (colors.size() < CIRCLE_PANES) return Map.of();
		// It stays the same color to the end, or the numbers would jump.
		if (goal < 0) {
			for (int color = 0; color < CIRCLE.size(); color++) if (goal < 0 || clicksTo(color) < clicksTo(goal)) goal = color;
		}
		Map<Integer, Show> shown = new HashMap<>();
		colors.forEach((slot, color) -> {
			int left = left(color, goal), right = (CIRCLE.size() - left) % CIRCLE.size();
			if (left > 0) shown.put(slot, left <= right ? new Show(Mark.NOW, "" + left) : new Show(Mark.RIGHT, "R" + right));
		});
		return shown;
	}

	private static int left(int from, int to) {
		return Math.floorMod(to - from, CIRCLE.size());
	}

	private int clicksTo(int goal) {
		return colors.values().stream().mapToInt(color -> Math.min(left(color, goal), left(goal, color))).sum();
	}

	/** The button is green only while the moving pane is in the right column. */
	private static Map<Integer, Show> melody(List<Cell> cells) {
		int target = -1, moving = -1, button = -1;
		Set<Integer> field = new HashSet<>();
		for (int i = 0; i < cells.size(); i++) {
			Cell cell = cells.get(i);
			if (cell.pane("magenta") && target < 0) target = i % ROW;
			if (cell.pane("lime")) moving = i;
			if (cell.id.equals("lime_terracotta")) button = i;
			if (cell.pane("red") || cell.pane("white") || cell.pane("lime") || cell.id.endsWith("_terracotta")) field.add(i);
		}
		Map<Integer, Show> shown = new HashMap<>();
		for (int slot : field) shown.put(slot, new Show(slot % ROW == target ? Mark.TARGET : Mark.FIELD, ""));
		boolean now = moving >= 0 && moving % ROW == target;
		if (moving >= 0) shown.put(moving, new Show(now ? Mark.NOW : Mark.MOVING, ""));
		if (button >= 0) shown.put(button, new Show(now ? Mark.NOW : Mark.FIELD, now ? "!" : ""));
		return shown;
	}
}
