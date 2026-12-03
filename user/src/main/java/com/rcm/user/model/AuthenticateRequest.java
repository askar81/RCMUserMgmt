package com.rcm.user.model;

/** Body for {@code POST /api/access/authenticate}. */
public record AuthenticateRequest(String username, String password) {

	/** Keeps the password out of logs and error messages if this record is ever printed. */
	@Override
	public String toString() {
		return "AuthenticateRequest[username=" + username + ", password=****]";
	}
}
