package com.rcm.access;

import java.util.List;

/**
 * A role and the permission IDs it grants.
 *
 * @param color        UI identity color key (blue, orange, aqua, yellow, magenta, green)
 * @param restrictions human-readable restrictions shown in the UI permission preview
 * @param locked       locked roles cannot be edited and always hold every permission (prevents admin lock-out)
 */
public record Role(
		String id,
		String name,
		String description,
		String color,
		List<String> permissions,
		List<String> restrictions,
		boolean locked) {

	public Role withPermissions(List<String> newPermissions) {
		return new Role(id, name, description, color, List.copyOf(newPermissions), restrictions, locked);
	}

	/** A single grantable capability. */
	public record Permission(String id, String label, String description, String category) {
	}
}
