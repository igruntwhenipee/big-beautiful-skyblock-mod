package bbsm;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;

/** Where the mod keeps its files. */
final class ConfigFiles {
	/** What this mod was called at first. */
	private static final String OLD = "glacite-guide";

	private ConfigFiles() {}

	/** The mod's folder. Copies in what was saved under the old name, and leaves the old files alone. */
	static Path folder(Path config) throws IOException {
		Path folder = config.resolve(Look.ID);
		Files.createDirectories(folder);
		try (DirectoryStream<Path> old = Files.newDirectoryStream(config, OLD + "{.properties,-veins*.txt}")) {
			for (Path file : old) {
				String name = file.getFileName().toString();
				Path copy = folder.resolve(name.endsWith(".properties") ? "settings.properties" : name.substring(OLD.length() + 1));
				if (!Files.exists(copy)) Files.copy(file, copy);
			}
		}
		return folder;
	}
}
