package bbsm;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Gets prices in the background, from public lists that need no key. It sends nothing about the player. */
final class PriceFetcher {
	private static final Logger LOGGER = LoggerFactory.getLogger(Look.ID);
	private static final long BAZAAR_EVERY = 60_000;
	private static final long RETRY_AFTER = 60_000;
	private static final long GUIDE_EVERY = 5 * 60_000;
	private static final long USUAL_EVERY = 60 * 60_000;

	private final Prices prices;
	private HttpClient client;
	private long nextBazaar, nextItems, nextGuide;
	private final Map<String, Long> nextUsual = new HashMap<>();
	private volatile boolean failed;

	PriceFetcher(Prices prices) {
		this.prices = prices;
	}

	/** Call this often while prices are wanted. */
	void update(long now) {
		if (now >= nextBazaar) {
			nextBazaar = now + BAZAAR_EVERY;
			get("https://api.hypixel.net/v2/skyblock/bazaar", prices::readBazaar);
		}
		if (!prices.hasItems() && now >= nextItems) {
			nextItems = now + RETRY_AFTER;
			get("https://api.hypixel.net/v2/resources/skyblock/items", prices::readItems);
		}
	}

	/** Call this often while the mining guide is open. It shows more than the money panel needs. */
	void updateGuide(long now) {
		update(now);
		if (now < nextGuide) return;
		boolean complete = prices.time("bin") > 0 && prices.time("methods") > 0;
		nextGuide = now + (complete ? GUIDE_EVERY : RETRY_AFTER);
		get("https://lb.tricked.pro/lowestbins.json", prices::readAuctions);
		get("https://sky.coflnet.com/api/tasks", prices::readMethods);
	}

	/** Call this often while the usual price of this item is wanted. */
	void updateUsual(String id, long now) {
		if (now < nextUsual.getOrDefault(id, 0L)) return;
		nextUsual.put(id, now + (prices.usual(id) == null ? RETRY_AFTER : USUAL_EVERY));
		Instant end = Instant.ofEpochMilli(now).truncatedTo(ChronoUnit.HOURS);
		get("https://sky.coflnet.com/api/bazaar/" + id + "/history?start=" + end.minus(7, ChronoUnit.DAYS) + "&end=" + end, json -> prices.readUsual(id, json));
	}

	/** Whether the last try went wrong. Older prices stay in use. */
	boolean failed() {
		return failed;
	}

	private void get(String url, Consumer<String> reader) {
		if (client == null) client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
		HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30)).build();
		CompletableFuture<HttpResponse<String>> answer = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
		answer.thenAccept(response -> {
			if (response.statusCode() != 200) throw new java.io.UncheckedIOException(new IOException("Status " + response.statusCode()));
			reader.accept(response.body());
			failed = false;
		}).exceptionally(error -> {
			failed = true;
			LOGGER.warn("Could not get prices from {}: {}", url, error.toString());
			return null;
		});
	}
}