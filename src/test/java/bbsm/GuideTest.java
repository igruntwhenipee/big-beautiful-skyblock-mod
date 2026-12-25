package bbsm;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bbsm.GuideFolder.Content;
import bbsm.GuideFolder.Page;
import bbsm.GuideText.Block;
import bbsm.GuideText.Box;
import bbsm.GuideText.Heading;
import bbsm.GuideText.Picture;
import bbsm.GuideText.Span;
import bbsm.GuideText.Table;
import bbsm.GuideText.Text;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GuideTest {
	private static List<Span> plain(String text) {
		return List.of(new Span(text, false));
	}

	private static List<Span> bold(String text) {
		return List.of(new Span(text, true));
	}

	/** Reads a note with only one line of text. */
	private static List<Span> line(String note) {
		return ((Text) GuideText.read(note).getFirst()).text();
	}

	@Test
	void readsNotes() {
		assertEquals(List.of(
				new Heading(1, plain("Money")),
				new Text(List.of(new Span("Mine ", false), new Span("jasper", true), new Span(" first.", false)), "", 0),
				new Text(plain("one"), "\u2022", 0),
				new Text(plain("below it"), "\u2022", 1),
				new Text(plain("done"), "\u2714", 0),
				new Text(plain("open"), "\u2022", 0),
				new Text(plain("step"), "2.", 0),
				new Box(List.of(new Text(bold("Careful"), "", 0), new Text(plain("a"), "", 0), new Text(List.of(), "", 0),
						new Text(plain("b"), "\u2022", 0))),
				new Box(List.of(new Text(bold("Tip"), "", 0))),
				new Table(List.of(List.of(plain("Tool"), plain("Price")), List.of(bold("Drill"), plain("5|6")), List.of(plain("-"), plain("-")))),
				new Picture("HOTM Tree 1.png"),
				new Picture("my tree.JPG"),
				new Box(List.of(new Text(plain("  # code"), "", 0)))),
				GuideText.read("""
						---
						tags: [mining]
						---
						# Money #

						Mine **jasper** first.
						- one
						\t- below it
						- [x] done
						- [ ] open
						2. step

						> [!warning] Careful
						> a
						>
						> - b

						> [!tip]

						---
						| Tool | Price |
						|---|:--:|
						| **Drill** | 5\\|6 |
						| - | - |
						![[Pictures/HOTM Tree 1.png|600]]
						![tree](images/my%20tree.JPG)
						```
						  # code
						```
						"""));
	}

	@Test
	void readsMarksInsideText() {
		assertEquals(plain("See Mining Answers and the tree."), line("See [[Mining Answers]] and [[HOTM#Tree 2|the tree]]."));
		assertEquals(plain("See Powder and wiki"), line("See [[Powder#Gemstone]] and [wiki](https://example.com)"));
		assertEquals(plain("5 * 3 * 2 and gem_dust_x and /warp camp"), line("5 * 3 * 2 and gem_dust_x and `/warp camp`"));
		assertEquals(plain("slow and old"), line("*slow* and ~~old~~"));
		assertEquals(bold("all of it is bold"), line("**all of *it* is bold**"));
		assertEquals(plain("*not a list"), line("\\*not a list"));
		assertEquals(plain("a b"), line("a<br>b"));
	}

	@Test
	void oddNotesDoNoHarm() {
		assertEquals(List.of(), GuideText.read(""));
		assertEquals(List.of(), GuideText.read("---"));
		assertEquals(List.of(new Box(List.of())), GuideText.read("```"));
		assertEquals(List.of(new Heading(2, plain("Never closed"))), GuideText.read("---\r\n## Never closed\r\n"));
		assertEquals(1, GuideText.read("|").size());
		assertEquals(1, GuideText.read(">").size());
		assertEquals(List.of(new Text(plain("[[Note.md]]"), "", 0)), GuideText.read("\\[\\[Note.md\\]\\]"));
	}

	private static void write(Path file, String text, long time) throws IOException {
		Files.createDirectories(file.getParent());
		Files.writeString(file, text);
		Files.setLastModifiedTime(file, FileTime.fromMillis(time));
	}

	private static void picture(Path file, int width, int height) throws IOException {
		ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", file.toFile());
	}

	private static List<String> names(Content content) {
		return names(content.pages());
	}

	private static List<String> names(List<Page> pages) {
		return pages.stream().map(Page::name).toList();
	}

	@Test
	void folderChangesShowUp(@TempDir Path folder) throws IOException {
		GuideFolder guide = new GuideFolder(folder.resolve("guide"), Runnable::run);
		Content none = guide.look(Content.EMPTY);
		assertSame(Content.EMPTY, none);

		write(folder.resolve("guide/Page 10.md"), "# Ten", 1000);
		write(folder.resolve("guide/Page 2.md"), "# Two", 1000);
		write(folder.resolve("guide/more/page 3.MD"), "# Three", 1000);
		write(folder.resolve("guide/.obsidian/Hidden.md"), "# Hidden", 1000);
		write(folder.resolve("guide/list.txt"), "Not for the guide", 1000);
		Content first = guide.look(none);
		assertEquals(List.of("Page 2", "page 3", "Page 10"), names(first));
		assertEquals("# Two", first.page("Page 2").text());
		assertSame(first, guide.look(first));

		write(folder.resolve("guide/Page 2.md"), "# New", 2000);
		Content changed = guide.look(first);
		assertEquals("# New", changed.page("Page 2").text());
		assertSame(first.page("Page 10"), changed.page("Page 10"));

		Files.delete(folder.resolve("guide/Page 10.md"));
		assertNull(guide.look(changed).page("Page 10"));
	}

	@Test
	void normalAndIronmanHaveTheirOwnPages(@TempDir Path folder) throws IOException {
		for (String file : List.of("Normal/1 Buy.md", "Ironman/1 Farm.md", "2 Trees.md", "Ironman tips.md", "More/Ironman/3 Deep.md")) {
			write(folder.resolve(file), "text", 1000);
		}
		List<Page> pages = new GuideFolder(folder, Runnable::run).look(Content.EMPTY).pages();
		assertEquals(List.of("1 Buy", "2 Trees", "3 Deep", "Ironman tips"), names(GuideView.shown(pages, folder, Config.GUIDE, false)));
		assertEquals(List.of("1 Farm", "2 Trees", "3 Deep", "Ironman tips"), names(GuideView.shown(pages, folder, Config.GUIDE, true)));
	}

	@Test
	void stepsComeBeforeExtras(@TempDir Path folder) throws IOException {
		for (String file : List.of("Extra - Money.md", "Step 10 - End.md", "Normal/Step 2 - Drill.md", "Step 1 - Start.md", "Steps.md")) {
			write(folder.resolve(file), "text", 1000);
		}
		List<Page> pages = new GuideFolder(folder, Runnable::run).look(Content.EMPTY).pages();
		assertEquals(List.of("Step 1 - Start", "Step 2 - Drill", "Step 10 - End", "Extra - Money", "Steps"), names(pages));
		assertEquals("Step 10", pages.get(2).step());
		assertNull(pages.get(4).step());
	}

	@Test
	void treesHaveTheirOwnTab(@TempDir Path folder) throws IOException {
		write(folder.resolve("1 Money.md"), "Take the Coal tree.", 1000);
		write(folder.resolve("HOTM Trees/2 Coal.md"), "![[Coal.png]]", 1000);
		Files.createDirectories(folder.resolve("HOTM Trees/Pictures"));
		picture(folder.resolve("HOTM Trees/Pictures/Coal.png"), 3, 2);
		picture(folder.resolve("HOTM Trees/Pictures/On no page.png"), 3, 2);
		List<Page> pages = new GuideFolder(folder, Runnable::run).look(Content.EMPTY).pages();
		assertEquals(List.of("1 Money"), names(GuideView.shown(pages, folder, Config.GUIDE, false)));
		assertEquals(List.of("2 Coal", "On no page"), names(GuideView.shown(pages, folder, Config.TREES, false)));
	}

	@Test
	void keepsTheOldPictureUntilTheNewOneIsWhole(@TempDir Path folder) throws IOException {
		GuideFolder guide = new GuideFolder(folder, Runnable::run);
		Path tree = folder.resolve("Tree.png");
		picture(tree, 30, 20);
		Content before = guide.look(Content.EMPTY);
		assertEquals(30, before.picture("tree.PNG").width());
		assertEquals("Tree.png", before.page("Tree").picture());

		byte[] whole = Files.readAllBytes(tree);
		Files.write(tree, Arrays.copyOf(whole, 12));
		assertEquals(20, guide.look(before).picture("Tree.png").height());

		picture(tree, 60, 40);
		assertEquals(60, guide.look(before).picture("Tree.png").width());
		// Something that never was a picture is left out.
		Files.writeString(folder.resolve("broken.png"), "text");
		assertEquals(List.of("Tree"), names(guide.look(before)));
	}

	@Test
	void looksAboutOnceASecond(@TempDir Path folder) throws IOException {
		GuideFolder guide = new GuideFolder(folder, Runnable::run);
		write(folder.resolve("A.md"), "a", 1000);
		guide.update(5000);
		assertEquals(List.of("A"), names(guide.content()));
		write(folder.resolve("B.md"), "b", 1000);
		guide.update(5500);
		assertEquals(List.of("A"), names(guide.content()));
		guide.update(6000);
		assertEquals(List.of("A", "B"), names(guide.content()));
	}

	private static String product(String id, double sell, double buy) {
		return "\"" + id + "\":{\"quick_status\":{\"sellPrice\":" + sell + ",\"buyPrice\":" + buy + "}}";
	}

	@Test
	void notesGetLivePrices() {
		String note = """
				Refined **420k%%=sell:REFINED_UMBER - 160 * sell:ENCHANTED_UMBER%%** on top.
				| Key | -0.8M%%=loot - buy:UMBER_KEY%% |
				A Scatha is 140M%%=bin:PET-SCATHA-COMMON-100%%.%% only for Obsidian %%
				> Loot is a guess.
				> %%
				> roll = 0.5 * sell:UMBER_KEY + 1000
				> loot = 4 * roll
				> %%
				loot = 12:30
				""";
		String end = "\n> Loot is a guess.\nloot = 12:30\n";
		Prices prices = new Prices();
		LiveNote saved = new LiveNote(note, prices);
		assertEquals("Refined **420k** on top.\n| Key | -0.8M |\nA Scatha is 140M." + end, saved.text);
		assertEquals(0, saved.since);

		prices.readBazaar("{\"success\":true,\"products\":{" + String.join(",", product("REFINED_UMBER", 2_000_000, 1),
				product("ENCHANTED_UMBER", 10_000, 1), product("UMBER_KEY", 1_000_000, 3_004_000)) + "}}");
		LiveNote half = new LiveNote(note, prices);
		// After the Bazaar's 1.25%: 400,000 * 0.9875, and 4 * (987,500 / 2 + 1,000) - 3,004,000.
		assertEquals("Refined **395k** on top.\n| Key | -1.0M |\nA Scatha is 140M." + end, half.text);
		assertEquals(0, half.since);

		prices.readAuctions("{\"PET-SCATHA-COMMON-100\":152000000.0}");
		LiveNote live = new LiveNote(note, prices);
		assertEquals("Refined **395k** on top.\n| Key | -1.0M |\nA Scatha is 152.0M." + end, live.text);
		assertEquals(prices.time("sell"), live.since);
		assertEquals(0, new LiveNote("Reset = 12:30, 100% sure", prices).since);
		assertEquals("Reset = 12:30, 100% sure", new LiveNote("Reset = 12:30, 100% sure", prices).text);
	}

	@Test
	void longHiddenPartsAreFine() {
		assertEquals("Text\nEnd", new LiveNote("Text\n%%\n" + "\uD83D\uDC8E hidden\n".repeat(100_000) + "%%\nEnd", new Prices()).text);
	}

	@Test
	void everyMethodSaysWhatToMine() {
		String note = "| Saved%%=methods%% |\n| Saved%%end%% |\n\n%%mine:Saved\n1. First\n%%\n%%mine:Sludge, Scatha\n1. Hard Stone\n%%\nMore";
		Prices prices = new Prices();
		LiveNote saved = new LiveNote(note, prices);
		assertEquals("| Saved |\n| Saved |\n\nMore", saved.text);
		assertEquals(Map.of("Saved", "1. First\n", "Sludge", "1. Hard Stone\n", "Scatha", "1. Hard Stone\n"), saved.details);
		// All forms of a gemstone count together. Corpse keys, losses and crumbs are left out.
		String drops = String.join(",", drop("FINE_PERIDOT_GEM", "Fine Peridot Gemstone", 5e6), drop("FLAWED_PERIDOT_GEM", "Flawed Peridot Gemstone", 2e6),
				drop("WORM_MEMBRANE", "Worm Membrane", 9e6), drop("SKELETON_KEY", "Skeleton Key", 4e6), drop("COAL", "Coal", -1e6), drop("GOLD_INGOT", "Gold", 1e5));
		prices.readMethods("[" + method("Scatha Mining", "Mining", 20e6, 90, "[],\"drops\":[" + drops + "]") + "," + method("Amber Mining", "Mining", 9e6, 90, "[]") + "]");
		LiveNote live = new LiveNote(note, prices);
		assertEquals("**Coins an hour from:** Worm Membrane 9.0M, Peridot 7.0M\n\n1. Hard Stone\n", live.details.get("Scatha"));
		assertFalse(live.details.containsKey("Amber"));
		assertTrue(live.text.endsWith("|\n\n\nMore"));
		// Only the page with the methods needs them.
		assertTrue(new LiveNote("More", prices).details.isEmpty());
	}

	private static String drop(String tag, String name, double coins) {
		return "{\"itemTag\":\"" + tag + "\",\"itemName\":\"" + name + "\",\"contributionPerHour\":" + coins + "}";
	}
	@Test
	void updateLogStartsWithThisVersion() throws java.io.IOException {
		String version = java.nio.file.Files.readString(java.nio.file.Path.of("gradle.properties")).lines()
				.filter(line -> line.startsWith("version=")).findFirst().orElseThrow();
		assertTrue(GuideView.updates().startsWith("## " + version.substring(8)), "No notes for " + version);
	}

	private static String method(String name, String category, double coins, double hours, String needs) {
		return "{\"name\":\"" + name + "\",\"category\":\"" + category + "\",\"where\":null,\"coinsPerHour\":" + coins
				+ ",\"communityTrackedHours\":" + hours + ",\"contributors\":12,\"requirements\":" + needs + "}";
	}

	@Test
	void bestMethodsComeFirst() {
		String note = "First\n> [!tip] Saved%%=methods%%\n> Text\n\n| Method |\n| --- |\n| Saved%%end%% |\nMore";
		Prices prices = new Prices();
		assertEquals("First\n> [!tip] Saved\n> Text\n\n| Method |\n| --- |\n| Saved |\nMore", new LiveNote(note, prices).text);
		prices.readMethods("[" + String.join(",", method("Umber Mining", "Mining", 26e6, 200, "[{\"label\":\"Mining 12\"},{\"label\":\"Heart of the Mountain 7\"}]"),
				method("Bad | **Luck**", "Mining", 47.3e6, 90.6, "[]"), method("Hardly measured", "Mining", 900e6, 2, "[]"),
				method("Slayer", "Combat", 99e6, 500, "null")) + "]");
		LiveNote live = new LiveNote(note, prices);
		assertEquals("""
				First
				> [!tip] Bad  Luck
				> About **47.3M an hour** on average, measured by SkyCofl from 12 players.
				> Click a method to see what to mine.

				| Method | An hour | Where | You need | Tracked |
				| --- | --- | --- | --- | --- |
				| Bad  Luck | 47.3M |  |  | 91 h |
				| Umber | 26.0M |  | HOTM 7 | 200 h |

				More""", live.text);
		assertEquals(prices.time("methods"), live.since);
	}

	@Test
	void settingsKeepTheGuide(@TempDir Path folder) throws IOException {
		Settings settings = new Settings(folder.resolve("settings.properties"));
		settings.guideFolder = "E:\\my notes\\Mining Guide";
		settings.guideIronman = true;
		settings.save();
		Settings loaded = new Settings(folder.resolve("settings.properties"));
		loaded.load();
		assertEquals(settings.guideFolder, loaded.guideFolder);
		assertTrue(loaded.guideIronman);
	}

	@Test
	void picturesAreResizedSmoothly() {
		int gold = 0xFFFFC94D, dark = 0xFF0F1526;
		int[] flat = new int[90 * 60];
		Arrays.fill(flat, gold);
		int[] small = GuidePictures.resize(flat, 90, 60, 31, 17, dark);
		assertEquals(31 * 17, small.length);
		for (int color : small) assertEquals(gold, color);
		for (int color : GuidePictures.resize(flat, 90, 60, 120, 77, dark)) assertEquals(gold, color);

		int[] clear = new int[90 * 60];
		for (int color : GuidePictures.resize(clear, 90, 60, 30, 20, dark)) assertEquals(dark, color);

		// At its own size a picture stays exactly the same.
		int[] own = new int[20 * 20];
		for (int i = 0; i < own.length; i++) own[i] = 0xFF000000 | i * 7919 & 0xFFFFFF;
		assertArrayEquals(own, GuidePictures.resize(own, 20, 20, 20, 20, dark));

		// Thin black and white lines turn gray instead of some of them vanishing.
		int[] lines = new int[80 * 80];
		for (int i = 0; i < lines.length; i++) lines[i] = i % 2 == 0 ? 0xFFFFFFFF : 0xFF000000;
		int middle = GuidePictures.resize(lines, 80, 80, 20, 20, dark)[20 * 10 + 10] & 255;
		assertEquals(128, middle, 12);
	}

	@Test
	void columnsShareTheRoom() {
		assertArrayEquals(new int[] {45, 65}, GuideView.share(new int[] {10, 20}, new int[] {40, 60}, 110));
		assertArrayEquals(new int[] {25, 75}, GuideView.share(new int[] {20, 30}, new int[] {30, 120}, 100));
		assertArrayEquals(new int[] {30, 20}, GuideView.share(new int[] {60, 40}, new int[] {90, 90}, 50));
		assertNotNull(GuideView.share(new int[0], new int[0], 50));
	}
}
