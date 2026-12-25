package bbsm;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Everything that can be mined for money, with the forms it is sold in. */
public enum Material {
	// Block strengths are from the SkyBlock wiki's Mining page.
	RUBY("Ruby", 2500, 0xFFFF5C6C, gem("RUBY"), "red"),
	AMBER("Amber", 3000, 0xFFFFA63D, gem("AMBER"), "orange"),
	AMETHYST("Amethyst", 3000, 0xFFC77DFF, gem("AMETHYST"), "purple"),
	JADE("Jade", 3000, 0xFF7DEB6A, gem("JADE"), "lime"),
	SAPPHIRE("Sapphire", 3000, 0xFF6BC8FF, gem("SAPPHIRE"), "light_blue"),
	OPAL("Opal", 3000, 0xFFFFFFFF, gem("OPAL"), "white"),
	TOPAZ("Topaz", 3500, 0xFFFFE75C, gem("TOPAZ"), "yellow"),
	JASPER("Jasper", 4000, 0xFFFF6BD6, gem("JASPER"), "magenta"),
	AQUAMARINE("Aquamarine", 4000, 0xFF6F8CFF, gem("AQUAMARINE"), "blue"),
	CITRINE("Citrine", 4000, 0xFFC98A5A, gem("CITRINE"), "brown"),
	ONYX("Onyx", 4000, 0xFFA0A0B0, gem("ONYX"), "black"),
	PERIDOT("Peridot", 4000, 0xFF5FBF5F, gem("PERIDOT"), "green"),
	TUNGSTEN("Tungsten", 5600, 0xFFFFC04D, metal("TUNGSTEN", "ENCHANTED_TUNGSTEN")),
	UMBER("Umber", 5600, 0xFFE08A5A, metal("UMBER", "ENCHANTED_UMBER")),
	GLACITE("Glacite", 6000, 0xFF5CE1FF, metal("GLACITE", "ENCHANTED_GLACITE")),
	MITHRIL("Mithril", 0, 0xFF7FD6C8, metal("MITHRIL_ORE", "ENCHANTED_MITHRIL")),
	TITANIUM("Titanium", 2000, 0xFFE6E6F0, metal("TITANIUM_ORE", "ENCHANTED_TITANIUM")),
	HARD_STONE("Hard Stone", 50, 0xFFB0B0B0, List.of(new Form("HARD_STONE", 1), new Form("ENCHANTED_HARD_STONE", 576))),
	COAL("Coal", 0, 0xFF909090, ore("COAL", "ENCHANTED_COAL", "ENCHANTED_COAL_BLOCK")),
	IRON("Iron", 0, 0xFFE0D0C0, ore("IRON_INGOT", "ENCHANTED_IRON", "ENCHANTED_IRON_BLOCK")),
	GOLD("Gold", 0, 0xFFFFE066, ore("GOLD_INGOT", "ENCHANTED_GOLD", "ENCHANTED_GOLD_BLOCK")),
	LAPIS("Lapis", 0, 0xFF5C7CFF, ore("INK_SACK:4", "ENCHANTED_LAPIS_LAZULI", "ENCHANTED_LAPIS_LAZULI_BLOCK")),
	REDSTONE("Redstone", 0, 0xFFFF5555, ore("REDSTONE", "ENCHANTED_REDSTONE", "ENCHANTED_REDSTONE_BLOCK")),
	EMERALD("Emerald", 0, 0xFF55E07A, ore("EMERALD", "ENCHANTED_EMERALD", "ENCHANTED_EMERALD_BLOCK")),
	DIAMOND("Diamond", 0, 0xFF6BEBE6, ore("DIAMOND", "ENCHANTED_DIAMOND", "ENCHANTED_DIAMOND_BLOCK")),
	QUARTZ("Quartz", 0, 0xFFF0E8E0, ore("QUARTZ", "ENCHANTED_QUARTZ", "ENCHANTED_QUARTZ_BLOCK"));

	/** One way to sell it, and how much raw material that takes. */
	public record Form(String id, int raw) {}

	private static final Map<String, Material> BY_ITEM = new HashMap<>();
	private static final Map<String, Integer> RAW = new HashMap<>();

	static {
		for (Material material : values()) {
			for (Form form : material.forms) {
				BY_ITEM.put(form.id, material);
				RAW.put(form.id, form.raw);
			}
		}
	}

	public final String label;
	/** 0 if its blocks differ. */
	public final int strength;
	public final int color;
	public final List<Form> forms;
	/** The colour of its glass, or null if it is not a gemstone. */
	private final String glass;

	Material(String label, int strength, int color, List<Form> forms) {
		this(label, strength, color, forms, null);
	}

	Material(String label, int strength, int color, List<Form> forms, String glass) {
		this.label = label;
		this.strength = strength;
		this.color = color;
		this.forms = forms;
		this.glass = glass;
	}

	private static List<Form> gem(String name) {
		return List.of(new Form("ROUGH_" + name + "_GEM", 1), new Form("FLAWED_" + name + "_GEM", 80),
				new Form("FINE_" + name + "_GEM", 6400), new Form("FLAWLESS_" + name + "_GEM", 512_000));
	}

	private static List<Form> metal(String raw, String enchanted) {
		return List.of(new Form(raw, 1), new Form(enchanted, 160));
	}

	private static List<Form> ore(String raw, String enchanted, String block) {
		return List.of(new Form(raw, 1), new Form(enchanted, 160), new Form(block, 25_600));
	}

	public boolean isGem() {
		return glass != null;
	}

	/** The material an item is made of, or null. */
	public static Material ofItem(String id) {
		return BY_ITEM.get(id);
	}

	/** How much raw material is in an item of a material. */
	public static int rawIn(String id) {
		return RAW.get(id);
	}

	/** What a block gives, by its name in the game, or null. Cobblestone and the like only count where glacite is mined. */
	public static Material ofBlock(String block, boolean glaciteArea) {
		for (Material material : values()) {
			if (material.glass != null && (block.equals(material.glass + "_stained_glass")
					|| block.equals(material.glass + "_stained_glass_pane"))) return material;
		}
		if (glaciteArea) {
			switch (block) {
				case "clay", "cobblestone", "cobblestone_slab", "cobblestone_stairs", "infested_cobblestone" -> {
					return TUNGSTEN;
				}
				case "brown_terracotta", "terracotta", "red_sandstone", "smooth_red_sandstone", "red_sandstone_slab",
						"red_sandstone_stairs", "smooth_red_sandstone_slab", "smooth_red_sandstone_stairs" -> {
					return UMBER;
				}
				case "packed_ice" -> {
					return GLACITE;
				}
				default -> { }
			}
		}
		return switch (block) {
			case "light_blue_wool", "gray_wool", "prismarine", "prismarine_bricks", "dark_prismarine", "cyan_terracotta" -> MITHRIL;
			case "polished_diorite" -> TITANIUM;
			case "coal_ore", "coal_block" -> COAL;
			case "iron_ore", "iron_block" -> IRON;
			case "gold_ore", "gold_block" -> GOLD;
			case "lapis_ore", "lapis_block" -> LAPIS;
			case "redstone_ore", "redstone_block" -> REDSTONE;
			case "emerald_ore", "emerald_block" -> EMERALD;
			case "diamond_ore", "diamond_block" -> DIAMOND;
			case "nether_quartz_ore", "quartz_block" -> QUARTZ;
			default -> null;
		};
	}
}