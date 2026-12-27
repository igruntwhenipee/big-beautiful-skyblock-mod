package bbsm;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class WordsTest {
	@Test
	void everyWordIsExplainedOnce() {
		Set<String> names = new HashSet<>();
		assertTrue(Words.ALL.size() > 100);
		for (Words.Word word : Words.ALL) {
			assertTrue(names.add(word.name()), word.name());
			assertFalse(word.group().isEmpty(), word.name());
			assertFalse(word.meaning().contains("|"), word.name());
			// Short enough to read at a glance.
			assertTrue(word.meaning().split(" ").length <= 26, word.name());
		}
	}

	@Test
	void findsEveryForm() {
		assertSame(Words.find("commission"), Words.find("Commissions"));
		assertNotSame(Words.find("Mining Speed"), Words.find("Mining Speed Boost"));
		// "cold" is just a word, "Cold" is the bar.
		assertNull(Words.find("cold"));
		assertNull(Words.find(null));
	}

	@Test
	void marksAWordOnlyOnce() {
		Set<Words.Word> explained = new HashSet<>();
		assertEquals("Do commissions for powder", Words.marked("Do commissions for powder", explained, Component::literal).getString());
		assertEquals(Set.of(Words.find("commission"), Words.find("powder")), explained);
		// The longer word wins, and nothing in the middle of a word counts.
		explained.clear();
		Words.marked("Mining Speed Boost, fine leaped", explained, Component::literal);
		assertEquals(Set.of(Words.find("Mining Speed Boost")), explained);
	}
}
