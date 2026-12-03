package com.rcm.access;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rcm.common.Actor;
import com.rcm.common.ApiException;
import com.rcm.common.AuditOutbox;

@Service
public class RoleService {

	private final RoleRepository roles;
	private final AuditOutbox audit;

	RoleService(RoleRepository roles, AuditOutbox audit) {
		this.roles = roles;
		this.audit = audit;
	}

	public List<Role> list() {
		return roles.findAll();
	}

	/**
	 * Applies the complete new permission set for each changed role. Locked roles are ignored; unknown
	 * roles or permission IDs reject the whole request. Each changed role is audited.
	 */
	@Transactional
	public List<Role> updatePermissions(Actor actor, Map<String, List<String>> changes) {
		actor.require(PermissionCatalog.ROLES_MANAGE, PermissionCatalog.label(PermissionCatalog.ROLES_MANAGE));
		List<Role> current = roles.findAll();
		changes.forEach((roleId, perms) -> {
			if (current.stream().noneMatch(r -> r.id().equals(roleId))) {
				throw ApiException.badRequest("Unknown role: " + roleId);
			}
			List<String> unknown = perms.stream().filter(p -> !PermissionCatalog.ALL_IDS.contains(p)).toList();
			if (!unknown.isEmpty()) {
				throw ApiException.badRequest("Unknown permissions: " + String.join(", ", unknown));
			}
		});

		for (Role role : current) {
			List<String> requested = changes.get(role.id());
			if (requested == null || role.locked()) {
				continue;
			}
			List<String> ordered = PermissionCatalog.ordered(requested);
			long granted = ordered.stream().filter(p -> !role.permissions().contains(p)).count();
			long revoked = role.permissions().stream().filter(p -> !ordered.contains(p)).count();
			if (granted == 0 && revoked == 0) {
				continue;
			}
			roles.replacePermissions(role.id(), ordered);
			List<String> parts = new ArrayList<>();
			if (granted > 0) parts.add("+" + granted + " granted");
			if (revoked > 0) parts.add("−" + revoked + " revoked");
			audit.record(actor.name(), "permissions_updated",
					"Updated permissions for " + role.name() + " (" + String.join(", ", parts) + ")");
		}
		return roles.findAll();
	}

	/** Restores the default role matrix. Called by identity-service's "Reset demo data", which checks permission. */
	@Transactional
	public void reset() {
		roles.deleteAll();
		roles.insertAll(RoleSeed.roles());
	}

	/** First start: import the given roles (from legacy data) or seed the defaults. */
	@Transactional
	public boolean initializeIfEmpty(List<Role> legacyRoles) {
		if (!roles.isEmpty()) {
			return false;
		}
		roles.insertAll(legacyRoles == null || legacyRoles.isEmpty() ? RoleSeed.roles() : legacyRoles);
		return true;
	}

	/** Locked roles always hold the whole catalog, so permissions added to the catalog later reach admins. */
	@Transactional
	public void syncLockedRoles() {
		for (Role role : roles.findAll()) {
			if (role.locked() && !role.permissions().equals(PermissionCatalog.ALL_IDS)) {
				roles.replacePermissions(role.id(), PermissionCatalog.ALL_IDS);
			}
		}
	}
}
