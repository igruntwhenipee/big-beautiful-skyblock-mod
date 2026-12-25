package bbsm;

public enum OreKind {
	// Regrow times are from the SkyBlock wiki's Glacite Tunnels page.
	TUNGSTEN("Tungsten", 0xFFFFC04D, 3, 2 * 60_000),
	GLACITE("Glacite", 0xFF5CE1FF, 4, 3 * 60_000),
	// It is not known whether gemstones grow back in a mineshaft. Seeing one again makes it count again.
	GEMSTONE("Gemstone", 0xFFFF6BD6, 1, 60 * 60_000),
	/** Not an ore, but guided to all the same. */
	CORPSE("Corpse", 0xFFB79CFF, 1, 0),
	TREE("Tree", 0xFF8BE36B, 1, 95_000);

	public final String label;
	public final int color;
	/** Smaller groups than this are ignored. */
	public final int minSize;
	public final long regrowMillis;

	OreKind(String label, int color, int minSize, long regrowMillis) {
		this.label = label;
		this.color = color;
		this.minSize = minSize;
		this.regrowMillis = regrowMillis;
	}
}