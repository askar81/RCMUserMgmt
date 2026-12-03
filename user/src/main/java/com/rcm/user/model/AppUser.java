package com.rcm.user.model;

import java.time.Instant;
import java.util.List;

/**
 * A user account as persisted. Contains the password hash, so it is never sent to clients: the API
 * returns {@link UserView} instead.
 *
 * @param username          unique login name (lowercase), used by other RCM services to look up access
 * @param status            "Active" or "Inactive"
 * @param online            simulated session flag used for the "Active Sessions" metric
 * @param allClients        true grants every client, including clients created later
 * @param clientCodes       the RCM Charge client codes this user may access when {@code allClients} is false
 * @param passwordHash      BCrypt hash ({@code {bcrypt}$2a$...}), or null when no password has been set
 * @param passwordChangedAt when the password was last set, or null
 */
public record AppUser(
		String id,
		String username,
		String firstName,
		String lastName,
		String email,
		String employeeId,
		String department,
		String roleId,
		String status,
		Instant createdAt,
		boolean online,
		boolean allClients,
		List<String> clientCodes,
		String passwordHash,
		Instant passwordChangedAt) {

	public static final String ACTIVE = "Active";
	public static final String INACTIVE = "Inactive";

	public boolean isActive() {
		return ACTIVE.equals(status);
	}

	public String fullName() {
		return firstName + " " + lastName;
	}

	/** Human-readable client scope for the audit log, e.g. "all clients" or "DEMO, DEMO2". */
	public String clientScope() {
		if (allClients) return "all clients";
		return clientCodes.isEmpty() ? "no clients" : String.join(", ", clientCodes);
	}

	public AppUser withStatus(String newStatus) {
		return new AppUser(id, username, firstName, lastName, email, employeeId, department, roleId, newStatus, createdAt,
				ACTIVE.equals(newStatus) && online, allClients, clientCodes, passwordHash, passwordChangedAt);
	}

	public AppUser withProfile(UserRequest r) {
		return new AppUser(id, r.username(), r.firstName(), r.lastName(), r.email(), r.employeeId(), r.department(),
				r.roleId(), status, createdAt, online, r.grantsAllClients(), r.clientCodes(), passwordHash, passwordChangedAt);
	}

	public AppUser withPassword(String newHash, Instant changedAt) {
		return new AppUser(id, username, firstName, lastName, email, employeeId, department, roleId, status, createdAt,
				online, allClients, clientCodes, newHash, changedAt);
	}

	/** Same client access as {@code other}. */
	public boolean sameClientScope(AppUser other) {
		return allClients == other.allClients && clientCodes.equals(other.clientCodes);
	}
}
