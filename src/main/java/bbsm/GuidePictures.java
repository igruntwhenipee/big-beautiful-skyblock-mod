package bbsm;

import bbsm.GuideFolder.Picture;
import com.mojang.blaze3d.platform.NativeImage;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;

/** The guide's pictures. Each is made in exactly the size it has on screen, so small writing in it stays readable. */
final class GuidePictures {
	/** Pictures that were not shown for this many frames are thrown away. */
	private static final int KEEP_FRAMES = 300;
	private static int made;

	/** @param width in screen pixels, like the height */
	private record Key(Picture picture, int width, int height) {}

	private static final class Entry {
		/** The colors, being worked out in the background. */
		final CompletableFuture<int[]> colors;
		/** Null until it is ready. */
		Identifier texture;
		long shown;

		Entry(Key key) {
			colors = CompletableFuture.supplyAsync(() -> read(key), Util.ioPool());
		}
	}

	private final Map<Key, Entry> entries = new HashMap<>();
	private long frame;

	/** Call this once per frame. */
	void tidy() {
		frame++;
		entries.values().removeIf(entry -> {
			if (frame - entry.shown <= KEEP_FRAMES) return false;
			release(entry);
			return true;
		});
	}

	void close() {
		entries.values().forEach(GuidePictures::release);
		entries.clear();
	}

	private static void release(Entry entry) {
		if (entry.texture != null) Minecraft.getInstance().getTextureManager().release(entry.texture);
	}

	void draw(GuiGraphicsExtractor graphics, Picture picture, int x, int y, int width, int height) {
		int scale = Minecraft.getInstance().getWindow().getGuiScale();
		Key key = new Key(picture, width * scale, height * scale);
		Entry entry = entries.computeIfAbsent(key, Entry::new);
		entry.shown = frame;
		boolean failed = entry.colors.isCompletedExceptionally();
		if (entry.texture == null && entry.colors.isDone() && !failed) entry.texture = upload(key, entry.colors.join());
		if (entry.texture != null) {
			graphics.blit(RenderPipelines.GUI_TEXTURED, entry.texture, x, y, 0, 0, width, height, width, height);
			return;
		}
		Look.box(graphics, x, y, width, height, Look.MEDIUM, Look.CARD);
		Look.centered(graphics, failed ? "This picture can't be read" : "...", x + width / 2, y + height / 2 - 4, Look.SOFT, false);
	}

	private static Identifier upload(Key key, int[] colors) {
		NativeImage image = new NativeImage(key.width, key.height, false);
		for (int i = 0; i < colors.length; i++) image.setPixel(i % key.width, i / key.width, colors[i]);
		Identifier texture = Look.id("guide/" + made++);
		// The texture owns the image from here on, and both go when it is released.
		Minecraft.getInstance().getTextureManager().register(texture, new DynamicTexture(texture::toString, image));
		return texture;
	}

	private static int[] read(Key key) {
		try (InputStream file = Files.newInputStream(key.picture.file())) {
			BufferedImage image = ImageIO.read(new MemoryCacheImageInputStream(file));
			if (image == null) throw new IOException("Not a picture: " + key.picture.file());
			int width = image.getWidth(), height = image.getHeight();
			return resize(image.getRGB(0, 0, width, height, null, 0, width), width, height, key.width, key.height, Look.INK);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Which pixels of the original end up in one new pixel, and how much each of them counts. */
	private record Mix(int first, float[] parts) {}

	/** Smooth resizing that keeps edges sharp (Catmull-Rom). See-through parts get the background's color. */
	static int[] resize(int[] colors, int width, int height, int newWidth, int newHeight, int background) {
		Mix[] across = mixes(width, newWidth), down = mixes(height, newHeight);
		int[] result = new int[newWidth * newHeight];
		float[] rows = new float[newWidth * height];
		for (int shift = 0; shift <= 16; shift += 8) {
			int behind = background >> shift & 255;
			for (int y = 0; y < height; y++) {
				for (int x = 0; x < newWidth; x++) {
					Mix mix = across[x];
					float sum = 0;
					for (int i = 0; i < mix.parts.length; i++) {
						int color = colors[y * width + mix.first + i], alpha = color >>> 24;
						sum += mix.parts[i] * ((color >> shift & 255) * alpha + behind * (255 - alpha)) / 255;
					}
					rows[y * newWidth + x] = sum;
				}
			}
			for (int y = 0; y < newHeight; y++) {
				Mix mix = down[y];
				for (int x = 0; x < newWidth; x++) {
					float sum = 0;
					for (int i = 0; i < mix.parts.length; i++) sum += mix.parts[i] * rows[(mix.first + i) * newWidth + x];
					result[y * newWidth + x] |= 0xFF000000 | Math.clamp(Math.round(sum), 0, 255) << shift;
				}
			}
		}
		return result;
	}

	private static Mix[] mixes(int from, int to) {
		double step = (double) from / to, spread = Math.max(1, step);
		Mix[] mixes = new Mix[to];
		for (int i = 0; i < to; i++) {
			double middle = (i + 0.5) * step - 0.5;
			int first = Math.max(0, (int) Math.ceil(middle - 2 * spread)), last = Math.min(from - 1, (int) Math.floor(middle + 2 * spread));
			float[] parts = new float[last - first + 1];
			float sum = 0;
			for (int j = 0; j < parts.length; j++) sum += parts[j] = (float) weight(Math.abs(first + j - middle) / spread);
			for (int j = 0; j < parts.length; j++) parts[j] /= sum;
			mixes[i] = new Mix(first, parts);
		}
		return mixes;
	}

	private static double weight(double away) {
		if (away < 1) return (1.5 * away - 2.5) * away * away + 1;
		return away < 2 ? ((2.5 - 0.5 * away) * away - 4) * away + 2 : 0;
	}
}
