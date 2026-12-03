package com.rcm.user.model;

import java.util.List;

/**
 * Effective access for one user, consumed by other RCM services (e.g. RCM Charge).
 * Inactive users always have no permissions and no clients.
 *
 * @param allClients true when the user may access every client, including ones created later
 * @param clients    client codes the user may access when {@code allClients} is false; empty means none
 */
public record UserAccess(
		String username,
		boolean active,
		String roleId,
		String roleName,
		List<String> permissions,
		boolean allClients,
		List<String> clients) {
}
