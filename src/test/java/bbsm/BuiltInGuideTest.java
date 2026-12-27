package bbsm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bbsm.GuideFolder.Content;
import bbsm.GuideFolder.Page;
import java.io.IOException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BuiltInGuideTest {
	private static final Pattern LINK = Pattern.compile("\\[\\[([^\\]|\\\\]+)");

	@Test
	void miningGuideIsWhole(@TempDir Path temporary) throws IOException {
		isWholeInsideTheMod(temporary, "guide", Config.GUIDE, 8);
	}

	@Test
	void foragingGuideIsWhole(@TempDir Path temporary) throws IOException {
		isWholeInsideTheMod(temporary, "foraging", Config.FORAGING, 7);
	}

	@Test
	void combatGuideIsWhole(@TempDir Path temporary) throws IOException {
		isWholeInsideTheMod(temporary, "combat", Config.COMBAT_GUIDE, 6);
	}

	@Test
	void dungeonsGuideIsWhole(@TempDir Path temporary) throws IOException {
		isWholeInsideTheMod(temporary, "dungeons", Config.DUNGEON_GUIDE, 7);
	}

	@Test
	void adgIsWhole(@TempDir Path temporary) throws IOException {
		isWholeInsideTheMod(temporary, "adg", Config.ADG, 4);
	}

	/** There is no Auction House and no Bazaar on Ironman. */
	@Test
	void ironmanPagesBuyNothing() throws IOException {
		for (String folder : List.of("guide", "foraging", "combat", "dungeons")) {
			try (Stream<Path> all = Files.walk(Path.of("src/main/resources", folder, "Ironman"))) {
				for (Path file : all.filter(Files::isRegularFile).toList()) {
					String text = Files.readString(file);
					assertTrue(!text.contains("bin:") && !text.contains("buy:"), file + " has a price from the Auction House or Bazaar");
				}
			}
		}
	}

	/** In the mod it is in a jar, which is a zip. */
	private static void isWholeInsideTheMod(Path temporary, String folder, String tab, int steps) throws IOException {
		Path files = Path.of("src/main/resources", folder);
		try (FileSystem jar = FileSystems.newFileSystem(temporary.resolve("mod.jar"), Map.of("create", "true")); Stream<Path> all = Files.walk(files)) {
			List<Path> found = all.filter(Files::isRegularFile).toList();
			for (Path file : found) {
				Path copy = jar.getPath(folder);
				for (Path part : files.relativize(file)) copy = copy.resolve(part.toString());
				Files.createDirectories(copy.getParent());
				Files.copy(file, copy);
			}
			Content guide = new GuideFolder(jar.getPath(folder), Runnable::run).look(Content.EMPTY);
			assertEquals(found.size(), guide.pages().size());
			for (Page page : guide.pages()) {
				Matcher link = LINK.matcher(page.text());
				while (link.find()) {
					String to = link.group(1);
					assertTrue(guide.page(to) != null || guide.picture(to) != null, page.name() + " leads to " + to);
				}
			}
			for (boolean ironman : new boolean[] {false, true}) {
				List<Page> shown = GuideView.shown(guide.pages(), jar.getPath(folder), tab, ironman);
				for (int step = 1; step <= steps; step++) {
					String name = "Step " + step;
					assertTrue(shown.stream().anyMatch(page -> name.equals(page.step())), name + ", Ironman: " + ironman);
				}
			}
		}
	}
}
