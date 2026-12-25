package bbsm;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Works out whether the pickaxe ability is ready, from the tab list widget or, without it, from chat. */
public final class AbilityTracker {
	private static final String NAMES = "Pickobulus|Mining Speed Boost|Maniac Miner|Gemstone Infusion|Sheer Force"
			+ "|Anomalous Desire|Hazardous Miner|Tunnel Vision|Vein Seeker";
	/** Chat mods may add a counter such as "(2)" to repeated messages. */
	private static final String REPEAT = "(?: \\(\\d+\\))?$";
	private static final Pattern SWEEP = Pattern.compile("^Sweep(?: Details)?: \\D*([\\d,]+).*$");
	private static final Pattern SPREAD = Pattern.compile("^Mining Spread: \\D*([\\d,]+).*$");
	private static final Pattern TAB = Pattern.compile("^(?:" + NAMES + "): (.+)$");
	private static final Pattern USED = Pattern.compile("^You used your .+ Pickaxe Ability!" + REPEAT);
	private static final Pattern READY = Pattern.compile("^(?:" + NAMES + ") is now available!" + REPEAT);

	/** Pressing the key too early tells how long it still takes. */
	private static final Pattern WAIT = Pattern.compile("^Your Pickaxe ability is on cooldown for (?:(\\d+)m ?)?(?:(\\d+)s)?\\." + REPEAT);
	private static final Pattern TIME = Pattern.compile("^(?:(\\d+)m ?)?(?:(\\d+)s)?$");
	/** The game counts in whole seconds, so smaller differences mean nothing. */
	private static final long ROUNDING = 1500;
	/** Without a word from the game, it is taken to be ready this long after the time is up. */
	private static final long GRACE = 2500;
	private static final long LONGEST = 5 * 60_000;
	private static final long JUST_USED = 3000;

	// Until the game says otherwise, assume it is ready.
	private boolean ready = true;
	private boolean known;
	/** How long the ability takes to recharge. Measured, as perks and gear change it. */
	private long cooldown = 40_000;
	/** How long it takes this time. */
	private long total = cooldown;
	private long usedAt, readyAt, readySince;
	private long lastMeasured;

	/** Whether the game said anything about the ability yet. */
	public boolean known() {
		return known;
	}

	public long cooldown() {
		return cooldown;
	}

	public void setCooldown(long millis) {
		cooldown = total = millis;
	}

	public long millisLeft(long now) {
		return ready ? 0 : Math.max(0, readyAt - now);
	}

	/** How far it has recharged, from 0 to 1. Only 1 once it is ready. */
	public double progress(long now) {
		return ready ? 1 : Math.clamp(1 - (double) millisLeft(now) / total, 0, 0.99);
	}

	/** How long ago it became ready. Very long if it was from the start. */
	public long millisReady(long now) {
		return ready && readySince > 0 ? now - readySince : Long.MAX_VALUE;
	}

	/** Changing servers can swallow the message that it is ready. */
	public void update(long now) {
		if (!ready && lastTabValue == null && now - readyAt > GRACE) becomeReady(now);
	}

	private void becomeReady(long now) {
		if (!ready) readySince = now;
		ready = true;
	}

	private void use(long now) {
		ready = false;
		usedAt = now;
		total = cooldown;
		readyAt = now + total;
	}

	/** The game shows this much time left. */
	private void sync(long left, long now) {
		if (usedAt > 0 && now - usedAt < JUST_USED) learn(left + now - usedAt);
		if (Math.abs(readyAt - now - left) > ROUNDING) readyAt = now + left;
		total = Math.max(cooldown, left);
	}

	private void learn(long measured) {
		if (measured <= LONGEST && Math.abs(measured - cooldown) > ROUNDING) cooldown = measured;
	}

	private static long millis(Matcher time) {
		long minutes = time.group(1) == null ? 0 : Long.parseLong(time.group(1));
		return 1000 * (minutes * 60 + (time.group(2) == null ? 0 : Long.parseLong(time.group(2))));
	}
	public boolean isReady() {
		return ready;
	}

	/** For example "in 37s", if the tab list shows it. */
	public String timeLeft() {
		if (lastTabValue != null && lastTabValue.matches(".*\\d.*")) return "in " + lastTabValue;
		long left = millisLeft(System.currentTimeMillis());
		return left > 0 ? "in " + (left + 999) / 1000 + "s" : "recharging";
	}

	public void onChat(String message) {
		onChat(message, System.currentTimeMillis());
	}

	void onChat(String message, long now) {
		String text = clean(message);
		Matcher wait = WAIT.matcher(text);
		if (USED.matcher(text).matches()) {
			known = true;
			use(now);
		} else if (wait.matches()) {
			known = true;
			ready = false;
			sync(millis(wait), now);
		} else if (READY.matcher(text).matches()) {
			known = true;
			if (!ready && usedAt > 0) {
				// Perks and changing servers cut it short now and then, so only believe the same time twice.
				long measured = now - usedAt;
				if (Math.abs(measured - lastMeasured) < ROUNDING) learn(measured);
				lastMeasured = measured;
			}
			becomeReady(now);
		}
	}

	/** The tab list only refreshes about once a second, so it overrules chat only when its value changes. */
	public void onTabList(List<String> lines) {
		onTabList(lines, System.currentTimeMillis());
	}

	void onTabList(List<String> lines, long now) {
		for (String line : lines) {
			Matcher matcher = TAB.matcher(clean(line));
			if (!matcher.matches()) continue;
			String value = matcher.group(1);
			boolean available = value.equalsIgnoreCase("Available");
			if (!available && !value.matches(".*\\d.*")) return;
			if (!value.equals(lastTabValue)) {
				lastTabValue = value;
				known = true;
				if (available) becomeReady(now);
				else {
					ready = false;
					Matcher time = TIME.matcher(value);
					if (time.matches()) sync(millis(time), now);
				}
			}
			return;
		}
		lastTabValue = null;
	}

	/** The Mining Spread shown in the tab list, or -1. */
	static int miningSpread(List<String> lines) {
		return stat(SPREAD, lines);
	}

	/** The Sweep shown in the tab list, or in the chat line about a cut, or -1. */
	static int sweep(List<String> lines) {
		return stat(SWEEP, lines);
	}

	private static int stat(Pattern pattern, List<String> lines) {
		for (String line : lines) {
			Matcher matcher = pattern.matcher(clean(line));
			if (matcher.matches()) return (int) Math.min(10_000, Long.parseLong(matcher.group(1).replace(",", "")));
		}
		return -1;
	}

	private String lastTabValue;

	/** Removes colour codes and icons. */
	static String clean(String text) {
		return text.replaceAll("\u00a7.", "").replaceAll("[^\\x20-\\x7e]", "").trim();
	}
}
