package com.rcm.user.web;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.rcm.user.model.AccessState;
import com.rcm.user.model.ClientDirectory;
import com.rcm.user.model.PasswordRequest;
import com.rcm.user.model.UserRequest;
import com.rcm.user.service.AccessService;

/**
 * API used by the admin UI. Every mutation returns the full {@link AccessState}.
 *
 * <p>The acting user is identified by the {@code X-User-Id} header and must hold the required
 * permission. This is not authentication: it trusts the caller's claim and stands in until a
 * real sign-in (e.g. OIDC) is added.
 */
@RestController
@RequestMapping("/api")
public class AdminApiController {

	static final String USER_HEADER = "X-User-Id";

	private final AccessService service;

	public AdminApiController(AccessService service) {
		this.service = service;
	}

	@GetMapping("/state")
	public AccessState state() {
		return service.state();
	}

	/** Clients that can be granted, read from RCM Charge. {@code available} is false when Charge is unreachable. */
	@GetMapping("/clients")
	public ClientDirectory clients() {
		return service.clients();
	}

	@PostMapping("/users")
	@ResponseStatus(HttpStatus.CREATED)
	public AccessState createUser(@RequestHeader(name = USER_HEADER, required = false) String actor,
			@RequestBody UserRequest body) {
		return service.createUser(actor, body);
	}

	@PutMapping("/users/{id}")
	public AccessState updateUser(@RequestHeader(name = USER_HEADER, required = false) String actor,
			@PathVariable String id, @RequestBody UserRequest body) {
		return service.updateUser(actor, id, body);
	}

	/** Body: {@code {"password": "..."}}. Stores only a BCrypt hash; responses never include it. */
	@PutMapping("/users/{id}/password")
	public AccessState setPassword(@RequestHeader(name = USER_HEADER, required = false) String actor,
			@PathVariable String id, @RequestBody PasswordRequest body) {
		return service.setPassword(actor, id, body);
	}

		@DeleteMapping("/users/{id}")
	public AccessState deleteUser(@RequestHeader(name = USER_HEADER, required = false) String actor,
			@PathVariable String id) {
		return service.deleteUser(actor, id);
	}

	@PostMapping("/users/{id}/toggle-status")
	public AccessState toggleStatus(@RequestHeader(name = USER_HEADER, required = false) String actor,
			@PathVariable String id) {
		return service.toggleStatus(actor, id);
	}

	/** Body: {@code {"roleId": ["permission.id", ...], ...}} with the complete new set for each changed role. */
	@PutMapping("/roles/permissions")
	public AccessState updateRolePermissions(@RequestHeader(name = USER_HEADER, required = false) String actor,
			@RequestBody Map<String, List<String>> changes) {
		return service.updateRolePermissions(actor, changes);
	}

	@PostMapping("/reset")
	public AccessState reset(@RequestHeader(name = USER_HEADER, required = false) String actor) {
		return service.reset(actor);
	}
}
