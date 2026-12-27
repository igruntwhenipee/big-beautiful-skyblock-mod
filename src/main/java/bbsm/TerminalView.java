package bbsm;

import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.ARGB;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Paints a terminal all black, with only what is left to click in green. It is paint and nothing more: the slots under it stay
 * where they are, and the game handles every click by itself.
 */
final class TerminalView {
	private static final int BLACK = 0xFF000000, SLOT = 16;
	/** The size of Minecraft's chest window. */
	private static final int WIDTH = 176, REST = 114;
	/** If the server opens the same terminal again after a click, it goes on where it was. */
	private static final long SAME = 500;

	private final Settings settings;
	private Terminal terminal;
	private String title = "";
	private long seen;

	TerminalView(Settings settings) {
		this.settings = settings;
	}

	void register() {
		hideNames();
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (settings.terminals && screen instanceof ContainerScreen chest) open(chest);
		});
	}

	private void hideNames() {
		ItemTooltipCallback.EVENT.register((stack, context, type, lines) -> {
			if (settings.terminals && Minecraft.getInstance().gui.screen() instanceof ContainerScreen chest && Terminal.of(chest.getTitle().getString()) != null) lines.clear();
		});
	}

	private void open(ContainerScreen chest) {
		String name = chest.getTitle().getString();
		Terminal found = Terminal.of(name);
		if (found == null) return;
		if (terminal == null || !name.equals(title) || now() - seen > SAME) terminal = found;
		title = name;
		seen = now();
		ScreenEvents.afterExtract(chest).register((screen, graphics, mouseX, mouseY, delta) -> draw(chest, graphics));
		ScreenMouseEvents.beforeMouseClick(chest).register((screen, click) -> {
			Slot slot = slotAt(chest, click.x(), click.y());
			if (slot != null) terminal.clicked(slot.index, click.button() == 1, now());
		});
	}

	private static long now() {
		return System.nanoTime() / 1_000_000;
	}

	private static List<Slot> slots(ContainerScreen chest) {
		return chest.getMenu().slots.subList(0, chest.getMenu().getRowCount() * Terminal.ROW);
	}

	private static int height(ContainerScreen chest) {
		return REST + chest.getMenu().getRowCount() * 18;
	}

	private static int left(Screen chest) {
		return (chest.width - WIDTH) / 2;
	}

	private static int top(ContainerScreen chest) {
		return (chest.height - height(chest)) / 2;
	}

	private static Slot slotAt(ContainerScreen chest, double x, double y) {
		double inX = x - left(chest), inY = y - top(chest);
		return slots(chest).stream().filter(slot -> inX >= slot.x - 1 && inX < slot.x + SLOT + 1 && inY >= slot.y - 1 && inY < slot.y + SLOT + 1)
				.findFirst().orElse(null);
	}

	private static Terminal.Cell read(ItemStack stack) {
		return new Terminal.Cell(BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath(), stack.getHoverName().getString(), stack.getCount(), stack.hasFoil(),
				stack.getItem().components().has(DataComponents.ENCHANTMENT_GLINT_OVERRIDE) || stack.is(Items.GOLDEN_APPLE));
	}

	private void draw(ContainerScreen chest, GuiGraphicsExtractor graphics) {
		seen = now();
		List<Slot> slots = slots(chest);
		Map<Integer, Terminal.Show> shown = terminal.show(slots.stream().map(slot -> read(slot.getItem())).toList(), now());
		int left = left(chest), top = top(chest);
		// Above the items and their names.
		graphics.nextStratum();
		graphics.fill(left, top, left + WIDTH, top + height(chest), BLACK);
		Look.edge(graphics, left, top, WIDTH, height(chest), Look.MEDIUM, ARGB.color(120, settings.terminalColor));
		Look.centered(graphics, title, left + WIDTH / 2, top + 5, Look.SOFT, false);
		shown.forEach((slot, show) -> {
			int x = left + slots.get(slot).x, y = top + slots.get(slot).y;
			Look.box(graphics, x, y, SLOT, SLOT, Look.SMALL, color(show.mark()));
			if (!show.text().isEmpty()) Look.shadowed(graphics, show.text(), x + SLOT / 2, y + 4, 0xFFFFFFFF, true);
		});
		if (terminal.kind == Terminal.Kind.SAME_COLOR && shown.values().stream().anyMatch(show -> show.mark() == Terminal.Mark.RIGHT)) {
			Look.centered(graphics, "R = right click", left + WIDTH / 2, top + height(chest) - 90, Look.SOFT, false);
		}
	}

	private int color(Terminal.Mark mark) {
		int color = settings.terminalColor;
		return switch (mark) {
			case NOW -> color;
			case RIGHT -> 0xFF2F7BFF;
			case SOON -> ARGB.srgbLerp(0.55f, color, BLACK);
			case LATER -> ARGB.srgbLerp(0.85f, color, BLACK);
			case TARGET -> 0xFF5A5A5A;
			case MOVING -> 0xFFFFFFFF;
			case FIELD -> 0xFF1E1E1E;
		};
	}
}
