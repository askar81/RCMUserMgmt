package com.rcm.identity;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.rcm.identity.AuthenticationFailedException.Reason;

/**
 * Locks a username after repeated failed sign-ins. Keyed by the attempted username whether or not it
 * exists, so lockouts don't reveal which usernames are real. Stored in Postgres, so every instance of
 * identity-service shares the counts and they survive restarts.
 */
@Component
class LoginThrottle {

	static final int MAX_FAILURES = 5;
	static final Duration LOCK_DURATION = Duration.ofMinutes(15);

	private final JdbcClient jdbc;
	private final Clock clock;

	LoginThrottle(JdbcClient jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	/** Throws LOCKED while the username is locked. Refused attempts aren't counted, so they never extend a lock. */
	void checkNotLocked(String username) {
		Instant now = clock.instant();
		jdbc.sql("select locked_until from login_throttle where username = ? and locked_until > ?")
				.params(key(username), Timestamp.from(now))
				.query(Timestamp.class)
				.optional()
				.ifPresent(until -> {
					long seconds = Math.max(1, Duration.between(now, until.toInstant()).toSeconds());
					throw new AuthenticationFailedException(Reason.LOCKED, seconds);
				});
	}

	/** Counts a failure atomically; the MAX_FAILURES-th consecutive failure locks the username. */
	void recordFailure(String username) {
		Instant now = clock.instant();
		jdbc.sql("""
				insert into login_throttle as t (username, failures, locked_until, updated_at) values (:u, 1, null, :now)
				on conflict (username) do update set
				    failures = case when t.locked_until is not null then 1 else t.failures + 1 end,
				    locked_until = case
				        when (case when t.locked_until is not null then 1 else t.failures + 1 end) >= :max then cast(:lockUntil as timestamptz)
				        else null end,
				    updated_at = :now""")
				.param("u", key(username))
				.param("now", Timestamp.from(now))
				.param("max", MAX_FAILURES)
				.param("lockUntil", Timestamp.from(now.plus(LOCK_DURATION)))
				.update();
	}

	/** Clears failures and any lock, after a successful sign-in or a password change. */
	void reset(String username) {
		jdbc.sql("delete from login_throttle where username = ?").param(key(username)).update();
	}

	void resetAll() {
		jdbc.sql("delete from login_throttle").update();
	}

	/** Drops stale counters (e.g. from sprayed usernames) once they no longer matter. */
	@Scheduled(fixedDelay = 3_600_000)
	void cleanUp() {
		Timestamp dayAgo = Timestamp.from(clock.instant().minus(Duration.ofDays(1)));
		jdbc.sql("delete from login_throttle where updated_at < ? and (locked_until is null or locked_until < ?)")
				.params(dayAgo, dayAgo)
				.update();
	}

	private static String key(String username) {
		String k = username == null ? "" : username.trim().toLowerCase();
		return k.length() > 64 ? k.substring(0, 64) : k;
	}
}
