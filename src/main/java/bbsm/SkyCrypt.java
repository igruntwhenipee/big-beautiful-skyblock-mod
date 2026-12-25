package bbsm;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Gets the player's own profile from SkyCrypt, with the player's own key. It asks only while the calculator is open and at most
 * every five minutes, as SkyCrypt's rules want (https://sky.shiiyu.moe/api-policy). The profile is never saved.
 */
final class SkyCrypt {
	private static final Logger LOGGER = LoggerFactory.getLogger(Look.ID);
	private static final String API = "https://api.shiiyu.moe/api/";
	private static final Pattern KEY = Pattern.compile("skycrypt_[\\w-]{8,200}");
	private static final long EVERY = 5 * 60_000, RETRY_AFTER = 60_000;

	/** An answer that is not a profile. The message is for the player. */
	private static final class Refused extends RuntimeException {
		Refused(String message) {
			super(message);
		}
	}

	private HttpClient client;
	private volatile Profile profile;
	/** Why there is nothing new, or null. */
	private volatile String problem;
	private volatile long readAt, version;
	private long next;

	static boolean isKey(String text) {
		return KEY.matcher(text).matches();
	}

	/** Null until it was read. */
	Profile profile() {
		return profile;
	}

	String problem() {
		return problem;
	}

	long readAt() {
		return readAt;
	}

	/** Another number whenever there is something new to show. */
	long version() {
		return version;
	}

	/** After the key was changed. */
	void restart() {
		profile = null;
		problem = null;
		next = 0;
		version++;
	}

	/** Call this often while the calculator is open. */
	void update(String key, UUID player, long now) {
		if (key.isEmpty() || now < next) return;
		next = now + EVERY;
		if (client == null) client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
		get("stats/" + player, key).thenCompose(stats -> {
			String id = new com.google.gson.Gson().fromJson(stats, com.google.gson.JsonObject.class).get("profile_id").getAsString();
			return get("combined/" + player + "/" + UUID.fromString(id), key).thenAccept(combined -> read(stats, combined));
		}).exceptionally(error -> {
			Throwable cause = error.getCause() == null ? error : error.getCause();
			problem = cause instanceof Refused ? cause.getMessage() : "SkyCrypt did not answer, or it answers differently now.";
			// Never the key: it is only in the request's header.
			LOGGER.warn("Could not read the profile from SkyCrypt: {}", cause.toString());
			next = System.currentTimeMillis() + RETRY_AFTER;
			version++;
			return null;
		});
	}

	void read(String stats, String combined) {
		profile = new Profile(stats, combined);
		problem = null;
		readAt = System.currentTimeMillis();
		next = readAt + EVERY;
		version++;
	}

	private CompletableFuture<String> get(String path, String key) {
		HttpRequest request = HttpRequest.newBuilder(URI.create(API + path)).timeout(Duration.ofSeconds(30)).header("x-api-key", key).build();
		return client.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenApply(response -> {
			if (response.statusCode() != 200) throw new Refused(reason(response.statusCode()));
			return response.body();
		});
	}

	static String reason(int status) {
		return switch (status) {
			case 401 -> "SkyCrypt does not know this key. Remove it and paste a new one.";
			case 404 -> "SkyCrypt has no fresh data about you. Open your own page on sky.shiiyu.moe once.";
			case 429 -> "SkyCrypt wants a break, you asked too often.";
			default -> "SkyCrypt has a problem right now (" + status + ").";
		};
	}
}
