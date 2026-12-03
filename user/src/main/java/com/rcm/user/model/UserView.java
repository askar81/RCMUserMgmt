package com.rcm.user.model;

import java.time.Instant;
import java.util.List;

/**
 * A user as returned by the admin API. Omits the password hash; exposes only whether one is set.
 */
public record UserView(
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
		boolean hasPassword,
		Instant passwordChangedAt) {

	public static UserView of(AppUser u) {
		return new UserView(u.id(), u.username(), u.firstName(), u.lastName(), u.email(), u.employeeId(), u.department(),
				u.roleId(), u.status(), u.createdAt(), u.online(), u.allClients(), u.clientCodes(),
				u.passwordHash() != null, u.passwordChangedAt());
	}
}
