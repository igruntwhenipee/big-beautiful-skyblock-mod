package bbsm;

import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Lets the player drag the on-screen panels around. */
final class MovePanelsScreen extends Screen {
	private enum Panel { INFO, MONEY, SLAYER, BOSS, BAR }

	/** Where something is drawn, which differs from its setting if that would stick out of the window. */
	private record Box(int x, int y, int width, int height) {
		boolean contains(double atX, double atY) {
			return atX >= x && atX < x + width && atY >= y && atY < y + height;
		}
	}

	private final GlaciteGuide guide;
	private final Settings settings;
	private final Screen parent;
	private Panel dragging;
	private double grabX, grabY;

	MovePanelsScreen(GlaciteGuide guide, Screen parent) {
		super(Component.literal("Move panels"));
		this.guide = guide;
		this.parent = parent;
		settings = guide.settings();
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		graphics.fill(0, 0, width, height, 0x60000000);
		Look.shadowed(graphics, "Hold the mouse on a box and drag it", width / 2, height / 2 - 10, Look.TEXT, true);
		Look.shadowed(graphics, "Press Esc when you are done", width / 2, height / 2 + 2, Look.SOFT, false);
		for (Panel panel : Panel.values()) {
			Box box = box(panel);
			if (box == null || !(dragging == panel || dragging == null && box.contains(mouseX, mouseY))) continue;
			Look.box(graphics, box.x - 2, box.y - 2, box.width + 4, box.height + 4, Look.LARGE, Look.first());
		}
		if (settings.panel) InfoPanel.draw(graphics, settings, infoLines(), settings.panelX, settings.panelY, guide.panelAccent(), guide.panelIcon());
		if (settings.money) {
			InfoPanel.draw(graphics, settings, guide.money().lines(), settings.moneyX, settings.moneyY, guide.money().accent(), "coin");
		}
		if (settings.slayer) InfoPanel.draw(graphics, settings, slayerLines(), settings.slayerX, settings.slayerY, guide.slayer().accent(), "skull");
		if (settings.padTimer || settings.freezeTimer) InfoPanel.draw(graphics, settings, bossLines(), settings.padX, settings.padY, Look.first(), "bolt");
		// An example, so there is something to see while the ability is ready.
		if (settings.abilityBar) AbilityBar.draw(graphics, settings, 0.6, 16_000);
	}

	private List<InfoPanel.Line> infoLines() {
		List<InfoPanel.Line> lines = guide.panelLines();
		return lines.isEmpty() ? List.of(new InfoPanel.Line("Mining Guide", Look.TEXT),
				new InfoPanel.Line("You see this in the tunnels", 0xFFFFFFFF)) : lines;
	}

	private List<InfoPanel.Line> slayerLines() {
		List<InfoPanel.Line> lines = guide.slayer().lines();
		return lines.isEmpty() ? List.of(new InfoPanel.Line("Slayer", Look.TEXT),
				new InfoPanel.Line("You see this in a slayer fight", 0xFFFFFFFF)) : lines;
	}

	private List<InfoPanel.Line> bossLines() {
		List<InfoPanel.Line> lines = guide.bossLines(System.currentTimeMillis());
		return lines.isEmpty() ? List.of(new InfoPanel.Line("Boss Timers", Look.TEXT),
				new InfoPanel.Line("On floors 3 and 7", 0xFFFFFFFF)) : lines;
	}

	/** Null if it is switched off. */
	private Box box(Panel panel) {
		return switch (panel) {
			case INFO -> settings.panel ? box(infoLines(), settings.panelX, settings.panelY) : null;
			case MONEY -> settings.money ? box(guide.money().lines(), settings.moneyX, settings.moneyY) : null;
			case SLAYER -> settings.slayer ? box(slayerLines(), settings.slayerX, settings.slayerY) : null;
			case BOSS -> settings.padTimer || settings.freezeTimer ? box(bossLines(), settings.padX, settings.padY) : null;
			case BAR -> settings.abilityBar ? new Box(AbilityBar.x(settings, width), AbilityBar.y(settings, height),
					AbilityBar.WIDTH * settings.barSize / 100, AbilityBar.HEIGHT * settings.barSize / 100) : null;
		};
	}

	private Box box(List<InfoPanel.Line> lines, int x, int y) {
		int boxWidth = InfoPanel.width(lines, settings), boxHeight = InfoPanel.height(lines, settings);
		return new Box(Math.clamp(x, 0, Math.max(0, width - boxWidth)), Math.clamp(y, 0, Math.max(0, height - boxHeight)),
				boxWidth, boxHeight);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		dragging = null;
		for (Panel panel : Panel.values()) {
			Box box = box(panel);
			if (box == null) continue;
			// The bar is thin, so its number and a bit around it count as well.
			Box target = panel == Panel.BAR ? new Box(box.x, box.y - AbilityBar.NUMBER - 2, box.width, box.height + AbilityBar.NUMBER + 6) : box;
			if (!target.contains(event.x(), event.y())) continue;
			dragging = panel;
			grabX = event.x() - box.x;
			grabY = event.y() - box.y;
		}
		return dragging != null;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		Box box = dragging == null ? null : box(dragging);
		if (box == null) return false;
		int x = Math.clamp(Math.round(event.x() - grabX), 0, Math.max(0, width - box.width));
		int y = Math.clamp(Math.round(event.y() - grabY), 0, Math.max(0, height - box.height));
		switch (dragging) {
			case INFO -> {
				settings.panelX = x;
				settings.panelY = y;
			}
			case MONEY -> {
				settings.moneyX = x;
				settings.moneyY = y;
			}
			case SLAYER -> {
				settings.slayerX = x;
				settings.slayerY = y;
			}
			case BOSS -> {
				settings.padX = x;
				settings.padY = y;
			}
			case BAR -> {
				settings.barX = x;
				settings.barY = y;
			}
		}
		return true;
	}
	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		dragging = null;
		return true;
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void removed() {
		guide.saveSettings();
	}
}