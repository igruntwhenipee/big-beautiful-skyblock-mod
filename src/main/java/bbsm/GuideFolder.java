package bbsm;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The player's mining guide: the notes and pictures in a folder. Changes there show up in the game about a second later.
 * It only reads, and only while the settings are open.
 */
final class GuideFolder {
	private static final Logger LOGGER = LoggerFactory.getLogger(Look.ID);
	private static final long LOOK_EVERY = 1000;
	private static final int DEPTH = 3, MOST_FILES = 200;
	private static final long LARGEST_NOTE = 1_000_000, MOST_PIXELS = 20_000_000;
	private static final Pattern NUMBER = Pattern.compile("\\d+"), STEP = Pattern.compile("Step \\d+\\b");

	/** When a file was changed last, and how big it is. */
	record Version(long time, long size) {}

	/**
	 * @param name the file's name without its ending
	 * @param text empty if it is a picture
	 */
	record Page(String name, Path file, Version version, String text) {
		/** "Step 2" if the name starts like that. Otherwise null. */
		String step() {
			Matcher step = STEP.matcher(name);
			return step.lookingAt() ? step.group() : null;
		}

		/** The file's name if it is a picture. Otherwise null. */
		String picture() {
			String name = file.getFileName().toString();
			return GuideText.isPicture(name) ? name : null;
		}
	}

	record Picture(Path file, Version version, int width, int height) {}

	/** @param pictures by their file's name in small letters */
	record Content(List<Page> pages, Map<String, Picture> pictures) {
		static final Content EMPTY = new Content(List.of(), Map.of());

		/** Null if there is none. */
		Page page(String name) {
			for (Page page : pages) if (page.name.equals(name)) return page;
			return null;
		}

		/** Null if there is none. */
		Picture picture(String file) {
			return pictures.get(file.toLowerCase(Locale.ROOT));
		}
	}

	private final Path folder;
	private final Executor background;
	/** Replaced as a whole from the background, and only if something is different. */
	private volatile Content content = Content.EMPTY;
	private volatile boolean looking;
	private boolean warned;
	private long nextLook;

	GuideFolder(Path folder, Executor background) {
		this.folder = folder;
		this.background = background;
	}

	Path folder() {
		return folder;
	}

	Content content() {
		return content;
	}

	/** Call this often while the guide is on screen. */
	void update(long now) {
		if (looking || now < nextLook) return;
		looking = true;
		nextLook = now + LOOK_EVERY;
		background.execute(() -> {
			try {
				content = look(content);
			} catch (IOException | RuntimeException e) {
				if (!warned) LOGGER.warn("Could not read the guide in {}", folder, e);
				warned = true;
			} finally {
				looking = false;
			}
		});
	}

	/** @return what is in the folder now. The same object as before if nothing changed. */
	Content look(Content before) throws IOException {
		if (!Files.isDirectory(folder)) return before.pages.isEmpty() ? before : Content.EMPTY;
		List<Path> files;
		try (Stream<Path> found = Files.find(folder, DEPTH, (file, about) -> about.isRegularFile() && wanted(file))) {
			files = found.limit(MOST_FILES).toList();
		}
		List<Page> pages = new ArrayList<>();
		Map<String, Picture> pictures = new HashMap<>();
		for (Path file : files) {
			Page page = null;
			Picture picture = null;
			for (Page each : before.pages) if (each.file.equals(file)) page = each;
			for (Picture each : before.pictures.values()) if (each.file.equals(file)) picture = each;
			try {
				Version version = new Version(Files.getLastModifiedTime(file).toMillis(), Files.size(file));
				if (page == null || !page.version.equals(version)) {
					String name = file.getFileName().toString(), text = "";
					if (GuideText.isPicture(name)) picture = measure(file, version);
					else text = text(file, version);
					page = new Page(name.substring(0, name.lastIndexOf('.')), file, version, text);
				}
			} catch (IOException e) {
				// Damaged, or somebody is still writing it. What was there before stays, and it gets another try next time.
			}
			if (page != null) pages.add(page);
			if (picture != null) pictures.put(file.getFileName().toString().toLowerCase(Locale.ROOT), picture);
		}
		// First the steps, then the rest. Page 2 comes before page 10.
		pages.sort(Comparator.comparing((Page page) -> page.step() == null).thenComparing(page -> NUMBER.matcher(page.name.toLowerCase(Locale.ROOT))
				.replaceAll(number -> "0".repeat(Math.max(0, 9 - number.group().length())) + number.group())));
		Content now = new Content(List.copyOf(pages), Map.copyOf(pictures));
		return now.equals(before) ? before : now;
	}

	private boolean wanted(Path file) {
		// Programs keep their own files in folders like .obsidian.
		for (Path part : folder.relativize(file)) if (part.toString().startsWith(".")) return false;
		String name = file.getFileName().toString();
		return name.toLowerCase(Locale.ROOT).endsWith(".md") || GuideText.isPicture(name);
	}

	private static String text(Path file, Version version) throws IOException {
		if (version.size > LARGEST_NOTE) return "This note is too long to show here.";
		// Unlike Files.readString, this does not give up at a letter it does not know.
		return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
	}

	/** Only reads how big the picture is. */
	private static Picture measure(Path file, Version version) throws IOException {
		// Opened like this, other programs can still replace the file meanwhile.
		try (InputStream opened = Files.newInputStream(file); ImageInputStream input = new MemoryCacheImageInputStream(opened)) {
			Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
			if (!readers.hasNext()) throw new IOException("Not a picture: " + file);
			ImageReader reader = readers.next();
			try {
				reader.setInput(input);
				int width = reader.getWidth(0), height = reader.getHeight(0);
				if ((long) width * height > MOST_PIXELS) throw new IOException("Too big: " + file);
				return new Picture(file, version, width, height);
			} finally {
				reader.dispose();
			}
		}
	}
}
