package bbsm;

import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** A small window for choosing a color: a field, a rainbow strip, a few ready ones, and a box to type a code. */
final class ColorPicker {
	static final int WIDTH = 136, HEIGHT = 124;
	private static final int PADDING = 8, FIELD_WIDTH = 104, FIELD_HEIGHT = 60, STRIP_WIDTH = 10, STEP = 2;
	private static final int SWATCH = 12, SWATCH_GAP = 3;
	private static final List<Integer> SWATCHES = List.of(0xFFFFC94D, 0xFFFF7A45, 0xFFFF5C6C, 0xFFFF6BD6, 0xFFB79CFF, 0xFF5CE1FF,
			0xFF4FE08A, 0xFFFFFFFF);

	private enum Part { NONE, FIELD, STRIP }

	final Config.Color option;
	final EditBox code;
	final int x, y;
	private float hue, saturation, brightness;
	private Part held = Part.NONE;
	/** Set while the box is filled in by the picker itself. */
	private boolean filling;

	ColorPicker(Config.Color option, int x, int y) {
		this.option = option;
		this.x = x;
		this.y = y;
		code = new EditBox(Look.font(), x + PADDING + 12, codeTop() + 3, 50, 10, Component.literal("Color code"));
		code.setBordered(false);
		code.setMaxLength(7);
		code.setResponder(text -> {
			Integer color = filling ? null : parse(text);
			if (color == null) return;
			option.change().accept(color);
			read(color);
		});
		read(option.value().getAsInt());
		fillCode();
	}

	/** Null if it is not a color code like #FFC94D. */
	static Integer parse(String code) {
		String digits = code.trim().replaceFirst("^#", "");
		return digits.matches("[0-9a-fA-F]{6}") ? 0xFF000000 | Integer.parseInt(digits, 16) : null;
	}

	static String code(int color) {
		return String.format(Locale.ROOT, "#%06X", color & 0xFFFFFF);
	}

	/** Hue, saturation and brightness, each from 0 to 1. */
	static float[] split(int color) {
		int red = color >> 16 & 255, green = color >> 8 & 255, blue = color & 255;
		int most = Math.max(red, Math.max(green, blue)), least = Math.min(red, Math.min(green, blue));
		float range = most - least, hue;
		if (range == 0) hue = 0;
		else if (most == red) hue = (green - blue) / range;
		else if (most == green) hue = 2 + (blue - red) / range;
		else hue = 4 + (red - green) / range;
		return new float[] {(hue < 0 ? hue + 6 : hue) / 6, most == 0 ? 0 : range / most, most / 255f};
	}

	private void read(int color) {
		float[] parts = split(color);
		// Gray has no hue of its own, so the strip stays where it was.
		if (parts[1] > 0) hue = parts[0];
		saturation = parts[1];
		brightness = parts[2];
	}

	private void fillCode() {
		filling = true;
		code.setValue(code(option.value().getAsInt()));
		filling = false;
	}

	private int fieldLeft() {
		return x + PADDING;
	}

	private int stripLeft() {
		return x + WIDTH - PADDING - STRIP_WIDTH;
	}

	private int fieldTop() {
		return y + PADDING;
	}

	private int swatchTop() {
		return fieldTop() + FIELD_HEIGHT + 7;
	}

	private int swatchLeft(int index) {
		return x + PADDING + index * (SWATCH + SWATCH_GAP);
	}

	private int codeTop() {
		return y + HEIGHT - PADDING - 16;
	}

	int[] done() {
		return new int[] {x + WIDTH - PADDING - 20, codeTop() + 8};
	}

	void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		Look.box(graphics, x - 1, y - 1, WIDTH + 2, HEIGHT + 2, Look.LARGE, Look.CONTROL_HOVER);
		Look.box(graphics, x, y, WIDTH, HEIGHT, Look.LARGE, Look.INK);
		for (int i = 0; i < FIELD_WIDTH; i += STEP) {
			int color = Mth.hsvToArgb(hue, (float) i / (FIELD_WIDTH - STEP), 1, 255);
			graphics.fillGradient(fieldLeft() + i, fieldTop(), fieldLeft() + i + STEP, fieldTop() + FIELD_HEIGHT, color, 0xFF000000);
		}
		for (int i = 0; i < FIELD_HEIGHT; i += STEP) {
			graphics.fill(stripLeft(), fieldTop() + i, stripLeft() + STRIP_WIDTH, fieldTop() + i + STEP,
					Mth.hsvToArgb((float) i / FIELD_HEIGHT, 1, 1, 255));
		}
		int color = option.value().getAsInt();
		int atX = fieldLeft() + Math.round(saturation * FIELD_WIDTH), atY = fieldTop() + Math.round((1 - brightness) * FIELD_HEIGHT);
		Look.box(graphics, atX - 4, atY - 4, 8, 8, Look.MEDIUM, 0xFFFFFFFF);
		Look.box(graphics, atX - 3, atY - 3, 6, 6, Look.SMALL, color);
		int hueY = fieldTop() + Math.round(hue * FIELD_HEIGHT);
		Look.box(graphics, stripLeft() - 2, hueY - 2, STRIP_WIDTH + 4, 4, Look.SMALL, 0xFFFFFFFF);

		for (int i = 0; i < SWATCHES.size(); i++) {
			if (SWATCHES.get(i) == color) Look.box(graphics, swatchLeft(i) - 1, swatchTop() - 1, SWATCH + 2, SWATCH + 2, Look.MEDIUM, 0xFFFFFFFF);
			Look.box(graphics, swatchLeft(i), swatchTop(), SWATCH, SWATCH, Look.MEDIUM, SWATCHES.get(i));
		}

		Look.box(graphics, x + PADDING, codeTop(), 70, 16, Look.MEDIUM, Look.CARD);
		Look.box(graphics, x + PADDING + 4, codeTop() + 5, 6, 6, Look.SMALL, color);
		Look.text(graphics, code.getValue(), x + PADDING + 14, codeTop() + 4, Look.TEXT, false);
		if (code.isFocused()) cursor(graphics, code, x + PADDING + 14, codeTop() + 4);
		boolean onDone = mouseX >= x + WIDTH - PADDING - 42 && mouseX < x + WIDTH - PADDING && mouseY >= codeTop() && mouseY < codeTop() + 16;
		Look.box(graphics, x + WIDTH - PADDING - 42, codeTop(), 42, 16, Look.MEDIUM, onDone ? Look.CONTROL_HOVER : Look.CONTROL);
		Look.centered(graphics, "Done", x + WIDTH - PADDING - 21, codeTop() + 4, onDone ? Look.first() : Look.TEXT, true);
	}

	/** The blinking line where typing goes. */
	static void cursor(GuiGraphicsExtractor graphics, EditBox box, int x, int y) {
		if (System.currentTimeMillis() / 500 % 2 != 0) return;
		int at = x + Look.width(box.getValue().substring(0, Math.min(box.getCursorPosition(), box.getValue().length())), false);
		graphics.fill(at, y - 1, at + 1, y + 9, Look.first());
	}

	boolean contains(double atX, double atY) {
		return atX >= x && atX < x + WIDTH && atY >= y && atY < y + HEIGHT;
	}

	/** @return whether the picker is done */
	boolean click(double atX, double atY) {
		held = Part.NONE;
		if (atY >= fieldTop() - 3 && atY < fieldTop() + FIELD_HEIGHT + 3) {
			held = atX >= stripLeft() - 3 ? Part.STRIP : Part.FIELD;
			drag(atX, atY);
		} else if (atY >= swatchTop() && atY < swatchTop() + SWATCH) {
			for (int i = 0; i < SWATCHES.size(); i++) {
				if (atX < swatchLeft(i) || atX >= swatchLeft(i) + SWATCH) continue;
				option.change().accept(SWATCHES.get(i));
				read(SWATCHES.get(i));
				fillCode();
			}
		} else return atY >= codeTop() && atX >= x + WIDTH - PADDING - 42;
		return false;
	}

	void drag(double atX, double atY) {
		if (held == Part.NONE) return;
		double down = Math.clamp((atY - fieldTop()) / FIELD_HEIGHT, 0, 1);
		if (held == Part.STRIP) hue = (float) Math.min(down, 0.999);
		else {
			saturation = (float) Math.clamp((atX - fieldLeft()) / FIELD_WIDTH, 0, 1);
			brightness = (float) (1 - down);
		}
		option.change().accept(Mth.hsvToArgb(hue, saturation, brightness, 255));
		fillCode();
	}

	void release() {
		held = Part.NONE;
	}
}
