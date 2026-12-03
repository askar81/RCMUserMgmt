package com.rcm.user.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Locks a username after repeated failed sign-ins. Keyed by the attempted username whether or not it
 * exists, so lockouts don't reveal which usernames are real. In memory: counters reset on restart.
 */
class LoginThrottle {

	static final int MAX_FAILURES = 5;
	static final Duration LOCK_DURATION = Duration.ofMinutes(15);
	private static final int MAX_TRACKED = 10_000;

	private record Attempts(int failures, Instant lockedUntil) {
	}

	private final ConcurrentHashMap<String, Attempts> attempts = new ConcurrentHashMap<>();
	private final Clock clock;

	LoginThrottle(Clock clock) {
		this.clock = clock;
	}

	/**
	 * Throws {@link AuthenticationFailedException.Reason#LOCKED} while the username is locked. Attempts
	 * refused here are not counted, so retrying during a lock never extends it.
	 */
	void checkNotLocked(String username) {
		Attempts a = attempts.get(key(username));
		if (a != null && a.lockedUntil() != null) {
			Instant now = clock.instant();
			if (now.isBefore(a.lockedUntil())) {
				long seconds = Math.max(1, Duration.between(now, a.lockedUntil()).toSeconds());
				throw new AuthenticationFailedException(AuthenticationFailedException.Reason.LOCKED, seconds);
			}
			attempts.remove(key(username), a);
		}
	}

	void recordFailure(String username) {
		// Bound memory under username spraying: drop unlocked counters, keep active locks.
		if (attempts.size() > MAX_TRACKED) {
			attempts.values().removeIf(a -> a.lockedUntil() == null);
		}
		attempts.compute(key(username), (k, a) -> {
			int failures = (a == null || a.lockedUntil() != null ? 0 : a.failures()) + 1;
			return failures >= MAX_FAILURES
					? new Attempts(failures, clock.instant().plus(LOCK_DURATION))
					: new Attempts(failures, null);
		});
	}

	/** Clears failures and any lock, after a successful sign-in or a password change. */
	void reset(String username) {
		attempts.remove(key(username));
	}

	private static String key(String username) {
		return username == null ? "" : username.trim().toLowerCase();
	}
}
