package bbsm;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** The hard words of SkyBlock and what they mean. They have a line below them in the guides, and pointing at one explains it. */
final class Words {
	/** @param group the heading it is under in the word list */
	record Word(String name, String meaning, String group) {}

	static final List<Word> ALL = new ArrayList<>();
	/** Every form of a word. */
	private static final Map<String, Word> FORMS = new HashMap<>();
	private static final Pattern ANY;

	static {
		try (BufferedReader file = new BufferedReader(new InputStreamReader(Words.class.getResourceAsStream("/glacite/words.txt"), StandardCharsets.UTF_8))) {
			String group = "";
			for (String line : file.lines().filter(line -> !line.isBlank() && !line.startsWith("#")).toList()) {
				int bar = line.indexOf('|');
				if (bar < 0) {
					group = line;
					continue;
				}
				String[] forms = line.substring(0, bar).split(",");
				Word word = new Word(Character.toUpperCase(forms[0].charAt(0)) + forms[0].substring(1), line.substring(bar + 1), group);
				ALL.add(word);
				for (String form : forms) {
					FORMS.put(form, word);
					FORMS.putIfAbsent(Character.toUpperCase(form.charAt(0)) + form.substring(1), word);
				}
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		// "Mining Speed Boost" before "Mining Speed".
		ANY = Pattern.compile("(?<![\\w-])(?:" + FORMS.keySet().stream().sorted(Comparator.comparing(String::length).reversed())
				.map(Pattern::quote).collect(Collectors.joining("|")) + ")(?![\\w-])");
	}

	private Words() {}

	/** The word written like this, or null. */
	static Word find(String form) {
		return form == null ? null : FORMS.get(form);
	}

	/**
	 * Text whose hard words carry their own name, so {@link GuideView#drawLines} finds them.
	 *
	 * @param explained the words that were marked before. They are not marked again, or a page would be full of lines
	 * @param style how to write a piece of it
	 */
	static Component marked(String text, Set<Word> explained, Function<String, MutableComponent> style) {
		MutableComponent result = Component.empty();
		Matcher found = ANY.matcher(text);
		int at = 0;
		while (found.find()) {
			if (!explained.add(FORMS.get(found.group()))) continue;
			result.append(style.apply(text.substring(at, found.start())));
			result.append(style.apply(found.group()).withStyle(plain -> plain.withInsertion(found.group())));
			at = found.end();
		}
		return result.append(style.apply(text.substring(at)));
	}

	/** The word list, written like a note. */
	static String page() {
		StringBuilder page = new StringBuilder("In the guides, hard words have a line below them. **Point at one with your mouse** and it is explained right there. Here are all of them.\n\n**Big numbers are short:** 10k is 10 thousand, 1.5M is one and a half million, 2B is 2 billion.\n\n");
		String group = "";
		for (Word word : ALL) {
			if (!word.group.equals(group)) page.append("\n## ").append(group = word.group).append("\n\n| Word | What it means |\n| --- | --- |\n");
			page.append("| **").append(word.name).append("** | ").append(word.meaning).append(" |\n");
		}
		return page.toString();
	}
}
