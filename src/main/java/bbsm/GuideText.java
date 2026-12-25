package bbsm;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the guide's notes: the parts of Markdown that notes usually have. Anything else shows up as plain text. */
final class GuideText {
	record Span(String text, boolean bold) {}

	sealed interface Block {}

	record Heading(int level, List<Span> text) implements Block {}

	/** @param marker the dot or number in front of it, or empty */
	record Text(List<Span> text, String marker, int indent) implements Block {}

	/** A callout, a quote or code. */
	record Box(List<Text> lines) implements Block {}

	/** The first row is the header. */
	record Table(List<List<List<Span>>> rows) implements Block {}

	/** @param file the picture's name, without its folder */
	record Picture(String file) implements Block {}

	private static final Pattern PICTURE = Pattern.compile("!\\[\\[([^\\]|#]+)[^\\]]*\\]\\]|!\\[[^\\]]*\\]\\(<?([^)>]+)>?\\)");
	private static final Pattern PICTURE_FILE = Pattern.compile("(?i).+\\.(png|jpe?g)");
	private static final Pattern HEADING = Pattern.compile("(#{1,6})\\s+(.*?)\\s*#*");
	private static final Pattern CALLOUT = Pattern.compile("\\[!(\\w+)\\][+-]?\\s*(.*)");
	private static final Pattern ITEM = Pattern.compile("(\\s*)(?:[-*+]|(\\d+)[.)])\\s+(?:\\[([ xX])\\]\\s+)?(.*)");
	private static final Pattern RULE = Pattern.compile("([-*_])(\\s*\\1){2,}");
	private static final Pattern TABLE_RULE = Pattern.compile("[|:\\s-]*-[|:\\s-]*");
	private static final Pattern INLINE = Pattern.compile("\\\\(?<escaped>\\p{Punct})"
			+ "|`(?<code>[^`]+)`"
			+ "|!?\\[\\[(?<note>[^\\]|]*)(?:\\|(?<alias>[^\\]]*))?\\]\\]"
			+ "|!?\\[(?<link>[^\\]]*)\\]\\([^)]*\\)"
			+ "|(?<mark>\\*\\*|__|==)(?<strong>.+?)\\k<mark>"
			+ "|~~(?<struck>.+?)~~"
			+ "|(?<![\\w*])(?<thin>[*_])(?=\\S)(?<slanted>.+?)(?<=\\S)\\k<thin>(?![\\w*])");

	private GuideText() {}

	static boolean isPicture(String file) {
		return PICTURE_FILE.matcher(file).matches();
	}

	static List<Block> read(String note) {
		List<String> lines = note.replace("\uFEFF", "").replace("\t", "    ").lines().toList();
		List<Block> blocks = new ArrayList<>();
		int at = 0;
		// A note's properties are between two of these at the top.
		if (!lines.isEmpty() && lines.getFirst().equals("---")) at = lines.subList(1, lines.size()).indexOf("---") + 2;
		while (at < lines.size()) {
			String line = lines.get(at), text = line.strip();
			int end = at + 1;
			if (text.startsWith("```")) {
				while (end < lines.size() && !lines.get(end).strip().startsWith("```")) end++;
				blocks.add(new Box(lines.subList(at + 1, end).stream().map(code -> new Text(List.of(new Span(code, false)), "", 0)).toList()));
				end++;
			} else if (text.startsWith(">") || text.startsWith("|")) {
				while (end < lines.size() && lines.get(end).strip().startsWith(text.substring(0, 1))) end++;
				List<String> part = lines.subList(at, end).stream().map(String::strip).toList();
				blocks.add(text.startsWith(">") ? new Box(part.stream().map(GuideText::quoted).toList()) : table(part));
			} else if (!text.isEmpty() && !RULE.matcher(text).matches()) blocks.add(block(line));
			at = end;
		}
		return blocks;
	}

	private static Block block(String line) {
		Matcher picture = PICTURE.matcher(line.strip()), heading = HEADING.matcher(line.strip());
		if (picture.matches()) {
			String file = (picture.group(1) != null ? picture.group(1) : picture.group(2).replace("%20", " ")).strip();
			if (isPicture(file)) return new Picture(file.substring(file.lastIndexOf('/') + 1));
		}
		if (heading.matches()) return new Heading(heading.group(1).length(), spans(heading.group(2), false));
		return text(line);
	}

	private static Text text(String line) {
		int indent = (line.length() - line.stripLeading().length() + 2) / 4;
		Matcher item = ITEM.matcher(line);
		if (!item.matches()) return new Text(spans(line.strip(), false), "", indent);
		boolean done = item.group(3) != null && !item.group(3).isBlank();
		return new Text(spans(item.group(4), false), item.group(2) != null ? item.group(2) + "." : done ? "\u2714" : "\u2022", indent);
	}

	private static Text quoted(String line) {
		line = line.replaceFirst("^>\\s?", "");
		Matcher callout = CALLOUT.matcher(line.strip());
		if (!callout.matches()) return text(line);
		String kind = callout.group(1), title = callout.group(2);
		return new Text(spans(title.isEmpty() ? kind.substring(0, 1).toUpperCase(Locale.ROOT) + kind.substring(1) : title, true), "", 0);
	}

	private static Table table(List<String> lines) {
		List<List<List<Span>>> rows = new ArrayList<>();
		for (int i = 0; i < lines.size(); i++) if (i != 1 || !TABLE_RULE.matcher(lines.get(i)).matches()) rows.add(cells(lines.get(i)));
		return new Table(rows);
	}

	private static List<List<Span>> cells(String row) {
		List<List<Span>> cells = new ArrayList<>();
		// Inside a cell, a line that is meant as a letter has a backslash in front.
		for (String cell : row.replaceFirst("^\\|", "").replaceFirst("(?<!\\\\)\\|$", "").split("(?<!\\\\)\\|", -1)) {
			cells.add(spans(cell.replace("\\|", "|").strip(), false));
		}
		return cells;
	}

	private static List<Span> spans(String text, boolean bold) {
		List<Span> spans = new ArrayList<>();
		read(text.replaceAll("<br\\s*/?>", " "), bold, spans);
		return spans;
	}

	private static void read(String text, boolean bold, List<Span> into) {
		Matcher found = INLINE.matcher(text);
		int at = 0;
		while (found.find()) {
			add(text.substring(at, found.start()), bold, into);
			at = found.end();
			if (found.group("escaped") != null) add(found.group("escaped"), bold, into);
			else if (found.group("code") != null) add(found.group("code"), bold, into);
			else if (found.group("alias") != null) read(found.group("alias"), bold, into);
			else if (found.group("note") != null) add(found.group("note").replaceFirst("(?<=.)#.*", ""), bold, into);
			else if (found.group("link") != null) read(found.group("link"), bold, into);
			else if (found.group("strong") != null) read(found.group("strong"), true, into);
			else read(found.group("struck") != null ? found.group("struck") : found.group("slanted"), bold, into);
		}
		add(text.substring(at), bold, into);
	}

	private static void add(String text, boolean bold, List<Span> into) {
		if (text.isEmpty()) return;
		if (!into.isEmpty() && into.getLast().bold() == bold) into.set(into.size() - 1, new Span(into.getLast().text() + text, bold));
		else into.add(new Span(text, bold));
	}
}
