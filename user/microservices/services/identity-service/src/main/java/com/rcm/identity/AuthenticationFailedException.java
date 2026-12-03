package com.rcm.identity;

import org.springframework.http.HttpStatus;

/**
 * A failed sign-in. {@link #reason()} tells the calling service why, for its logs; the message is
 * generic enough to show the person signing in without revealing whether the username exists.
 */
public class AuthenticationFailedException extends RuntimeException {

	public enum Reason {
		/** Unknown username or wrong password (never distinguished). */
		INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Invalid username or password."),
		/** The user exists but has no password set here. Not counted toward the lockout. */
		NO_PASSWORD(HttpStatus.UNAUTHORIZED, "Invalid username or password."),
		/** Correct password, but the account is deactivated. */
		INACTIVE(HttpStatus.UNAUTHORIZED, "This account is inactive. Contact your administrator."),
		/** Too many failed attempts for this username. */
		LOCKED(HttpStatus.TOO_MANY_REQUESTS, "Too many failed sign-in attempts. Try again later.");

		private final HttpStatus status;
		private final String message;

		Reason(HttpStatus status, String message) {
			this.status = status;
			this.message = message;
		}

		public String code() {
			return name().toLowerCase();
		}
	}

	private final Reason reason;
	private final long retryAfterSeconds;

	public AuthenticationFailedException(Reason reason) {
		this(reason, 0);
	}

	public AuthenticationFailedException(Reason reason, long retryAfterSeconds) {
		super(reason.message);
		this.reason = reason;
		this.retryAfterSeconds = retryAfterSeconds;
	}

	public Reason reason() {
		return reason;
	}

	public HttpStatus status() {
		return reason.status;
	}

	public long retryAfterSeconds() {
		return retryAfterSeconds;
	}
}
