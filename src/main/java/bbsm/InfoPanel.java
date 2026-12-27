package bbsm;

import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.ARGB;

/** A small on-screen panel. The first line is its title. */
final class InfoPanel {
	/** The value stands at the right edge. Empty for a line that is only text. */
	record Line(String text, String value, int color) {
		Line(String text, int color) {
			this(text, "", color);
		}
	}

	private static final int PADDING = 7;
	private static final int LINE_HEIGHT = 11;
	/** The title has a thin line below it. */
	private static final int TITLE_SPACE = 5;
	/** The icon in front of the title, and the room it takes. */
	private static final int ICON = 10, ICON_SPACE = 14;
	private static final int COLUMN_GAP = 14;

	private InfoPanel() {}

	private static int plainWidth(List<Line> lines) {
		int width = 0;
		for (int i = 0; i < lines.size(); i++) {
			Line line = lines.get(i);
			width = Math.max(width, (i == 0 ? ICON_SPACE : 0) + Look.width(line.text, true)
					+ (line.value.isEmpty() ? 0 : COLUMN_GAP + Look.width(line.value, true)));
		}
		return width + PADDING * 2;
	}

	private static int plainHeight(List<Line> lines) {
		return lines.size() * LINE_HEIGHT + TITLE_SPACE + PADDING * 2 - 3;
	}

	static int width(List<Line> lines, Settings settings) {
		return plainWidth(lines) * settings.panelSize / 100;
	}

	static int height(List<Line> lines, Settings settings) {
		return plainHeight(lines) * settings.panelSize / 100;
	}

	static void draw(GuiGraphicsExtractor graphics, Settings settings, List<Line> lines, int panelX, int panelY, int accent, String icon) {
		// Stay on screen when the window gets smaller.
		int x = Math.clamp(panelX, 0, Math.max(0, graphics.guiWidth() - width(lines, settings)));
		int y = Math.clamp(panelY, 0, Math.max(0, graphics.guiHeight() - height(lines, settings)));
		Look.scaled(graphics, x, y, settings.panelSize / 100f, () -> {
			int width = plainWidth(lines), textY = PADDING - 1;
			Look.frame(graphics, 0, 0, width, plainHeight(lines), Look.LARGE, Look.panelBackground(), ARGB.color(220, Look.EDGE));
			for (int i = 0; i < lines.size(); i++) {
				Line line = lines.get(i);
				boolean title = i == 0;
				if (title) Look.icon(graphics, icon, PADDING, textY - 1, ICON);
				Look.text(graphics, line.text, PADDING + (title ? ICON_SPACE : 0), textY, title ? Look.TEXT : line.color, true);
				if (!line.value.isEmpty()) {
					Look.text(graphics, line.value, width - PADDING - Look.width(line.value, true), textY, title ? Look.SOFT : line.color, true);
				}
				textY += LINE_HEIGHT;
				if (title) {
					graphics.fill(PADDING, textY, width - PADDING, textY + 1, ARGB.color(110, accent));
					textY += TITLE_SPACE;
				}
			}
		});
	}
}
