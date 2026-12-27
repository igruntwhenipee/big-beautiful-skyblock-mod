package bbsm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bbsm.Terminal.Cell;
import bbsm.Terminal.Mark;
import bbsm.Terminal.Show;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TerminalTest {
	private static Cell pane(String color, int count) {
		return new Cell(color + "_stained_glass_pane", " ", count, false, false);
	}

	private static Cell named(String name, boolean shining, boolean always) {
		return new Cell("stone", name, 1, shining, always);
	}

	private static List<Cell> panes(String... colors) {
		return new ArrayList<>(java.util.stream.Stream.of(colors).map(color -> pane(color, 1)).toList());
	}

	@Test
	void knowsTheTitles() {
		assertNull(Terminal.of("Large Chest"));
		assertNull(Terminal.of("Click in order! 2"));
		assertEquals(Terminal.Kind.LETTER, Terminal.of("What starts with: 'B'?").kind);
		assertEquals(Terminal.Kind.COLOR, Terminal.of("Select all the LIGHT BLUE items!").kind);
	}

	@Test
	void panesAndOrder() {
		assertEquals(Set.of(1), Terminal.of("Correct all the panes!").show(panes("black", "red", "lime"), 0).keySet());
		Terminal order = Terminal.of("Click in order!");
		List<Cell> cells = List.of(pane("red", 3), pane("lime", 1), pane("red", 2), pane("red", 4));
		assertEquals(Map.of(2, new Show(Mark.NOW, "2"), 0, new Show(Mark.SOON, "3"), 3, new Show(Mark.LATER, "4")), order.show(cells, 0));
		// The next one is green right after the click, and it comes back if the server did not take it.
		order.clicked(2, false, 1000);
		assertEquals(Mark.NOW, order.show(cells, 1100).get(0).mark());
		assertEquals(Mark.NOW, order.show(cells, 1500).get(2).mark());
	}

	@Test
	void sameColorTakesTheFewestClicksAndKeepsItsColor() {
		Terminal same = Terminal.of("Change all to same color!");
		List<Cell> cells = panes("orange", "yellow", "green", "blue", "red", "green", "green", "green", "green", "black");
		assertEquals(Map.of(0, new Show(Mark.NOW, "2"), 1, new Show(Mark.NOW, "1"), 3, new Show(Mark.RIGHT, "R1"), 4, new Show(Mark.RIGHT, "R2")), same.show(cells, 0));
		same.clicked(0, false, 1000);
		same.clicked(4, true, 1000);
		assertEquals("1", same.show(cells, 1100).get(0).text());
		assertEquals("R1", same.show(cells, 1100).get(4).text());
		// The server has not taken it, so the old color counts again.
		assertEquals("2", same.show(cells, 1500).get(0).text());
		for (int i : new int[] {0, 1, 2, 3, 4}) cells.set(i, pane("yellow", 1));
		assertEquals(5, same.show(cells, 3000).size());
		assertTrue(Terminal.of("Change all to same color!").show(panes("red", "blue"), 0).isEmpty());
	}

	@Test
	void letters() {
		Terminal letter = Terminal.of("What starts with: 'N'?");
		List<Cell> cells = List.of(named("Nether Star", true, true), named("Netherrack", false, false), named("Name Tag", true, false), named("Stone", false, false));
		assertEquals(Set.of(0, 1), letter.show(cells, 0).keySet());
		letter.clicked(0, false, 1000);
		assertEquals(Set.of(1), letter.show(cells, 5000).keySet());
		List<Cell> rest = List.of(cells.get(0), named("Netherrack", true, false));
		assertEquals(Set.of(), letter.show(rest, 1900).keySet());
		assertEquals(Set.of(0), letter.show(rest, 2100).keySet());
	}

	@Test
	void colors() {
		List<Cell> cells = List.of(named("Blue Wool", false, false), named("Light Blue Wool", false, false), named("Lapis Lazuli", false, false), named("Blue Dye", true, false),
				named("Light Gray Wool", false, false), named("Gray Dye", false, false), named("Bone Meal", false, false));
		assertEquals(Set.of(0, 2), Terminal.of("Select all the BLUE items!").show(cells, 0).keySet());
		assertEquals(Set.of(1), Terminal.of("Select all the LIGHT BLUE items!").show(cells, 0).keySet());
		assertEquals(Set.of(4), Terminal.of("Select all the SILVER items!").show(cells, 0).keySet());
		assertEquals(Set.of(5), Terminal.of("Select all the GRAY items!").show(cells, 0).keySet());
		assertEquals(Set.of(6), Terminal.of("Select all the WHITE items!").show(cells, 0).keySet());
	}

	@Test
	void theMelodyButtonIsGreenOnlyInTime() {
		Terminal melody = Terminal.of("Click the button on time!");
		for (int moving = 1; moving <= 5; moving++) {
			List<Cell> cells = new ArrayList<>(java.util.Collections.nCopies(54, pane("black", 1)));
			cells.set(3, pane("magenta", 1));
			cells.set(39, pane("magenta", 1));
			for (int i = 1; i <= 5; i++) cells.set(9 + i, pane(i == moving ? "lime" : "red", 1));
			cells.set(16, new Cell("lime_terracotta", "", 1, false, false));
			cells.set(25, new Cell("red_terracotta", "", 1, false, false));
			Map<Integer, Show> shown = melody.show(cells, 0);
			assertEquals(moving == 3 ? Mark.NOW : Mark.FIELD, shown.get(16).mark());
			assertEquals(moving == 3 ? Mark.NOW : Mark.TARGET, shown.get(12).mark());
			assertEquals(Mark.FIELD, shown.get(25).mark());
		}
	}
}
