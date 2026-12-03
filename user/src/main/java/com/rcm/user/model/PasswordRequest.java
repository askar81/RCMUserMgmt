package com.rcm.user.model;

/** Body for {@code PUT /api/users/{id}/password}. The plain-text password is hashed and then discarded. */
public record PasswordRequest(String password) {

	/** Keeps the password out of logs and error messages if this record is ever printed. */
	@Override
	public String toString() {
		return "PasswordRequest[password=****]";
	}
}
