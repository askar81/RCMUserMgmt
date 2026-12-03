package com.rcm.access;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.rcm.access.Role.Permission;
import com.rcm.common.Actor;

import jakarta.servlet.http.HttpServletRequest;

@RestController
class RoleController {

	private final RoleService service;

	RoleController(RoleService service) {
		this.service = service;
	}

	// ---- Public API (through the gateway) ----

	@GetMapping("/api/roles")
	List<Role> roles() {
		return service.list();
	}

	@GetMapping("/api/permissions")
	List<Permission> permissions() {
		return PermissionCatalog.ALL;
	}

	/** Body: {@code {"roleId": ["permission.id", ...]}} with the complete new set for each changed role. */
	@PutMapping("/api/roles/permissions")
	List<Role> updatePermissions(HttpServletRequest request, @RequestBody Map<String, List<String>> changes) {
		return service.updatePermissions(Actor.required(request), changes);
	}

	// ---- Internal API (other services only) ----

	@GetMapping("/internal/roles")
	List<Role> internalRoles() {
		return service.list();
	}

	@PostMapping("/internal/reset")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void reset() {
		service.reset();
	}
}
