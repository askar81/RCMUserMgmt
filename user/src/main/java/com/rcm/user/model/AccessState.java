package com.rcm.user.model;

import java.util.List;

/** Full snapshot returned to the admin UI after every read or mutation. Users never include password hashes. */
public record AccessState(
		List<UserView> users,
		List<Role> roles,
		List<Permission> permissions,
		List<String> departments,
		List<ActivityEntry> activity) {
}
