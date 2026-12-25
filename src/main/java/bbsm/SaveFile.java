package bbsm;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;

/** Keeps the Glacite Tunnels veins between sessions, one "KIND x y z" per line. */
public final class SaveFile {
	/**
	 * Older versions also saved glass panes as GEMSTONE and cobblestone as TUNGSTEN. Lines with those names are not read
	 * any more, so these kinds have other names in the file.
	 */
	private static final Map<OreKind, String> NAMES = Map.of(OreKind.GEMSTONE, "GEM_BLOCK", OreKind.TUNGSTEN, "CLAY");

	private SaveFile() {}

	public static void load(Path file, VeinMemory memory) throws IOException {
		if (!Files.exists(file)) return;
		for (String line : Files.readAllLines(file)) {
			String[] parts = line.split(" ");
			try {
				memory.saw(new BlockPos(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]),
						Integer.parseInt(parts[3])), kind(parts[0]));
			} catch (IllegalArgumentException | ArrayIndexOutOfBoundsException e) {
				// Skip a damaged line, keep the rest.
			}
		}
	}

	private static OreKind kind(String name) {
		for (OreKind kind : OreKind.values()) if (NAMES.getOrDefault(kind, kind.name()).equals(name)) return kind;
		throw new IllegalArgumentException("Unknown or old kind");
	}

	public static void save(Path file, VeinMemory memory) throws IOException {
		List<String> lines = new ArrayList<>();
		memory.all().forEach((pos, kind) ->
				lines.add(NAMES.getOrDefault(kind, kind.name()) + " " + pos.getX() + " " + pos.getY() + " " + pos.getZ()));
		Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
		Files.write(temporary, lines);
		Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
	}
}
