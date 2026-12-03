package com.rcm.identity;

import java.util.List;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.rcm.common.Actor;
import com.rcm.common.ApiException;
import com.rcm.identity.Model.ActorView;
import com.rcm.identity.Model.AuthenticateRequest;
import com.rcm.identity.Model.ClientDirectory;
import com.rcm.identity.Model.PasswordRequest;
import com.rcm.identity.Model.UserAccess;
import com.rcm.identity.Model.UserRequest;
import com.rcm.identity.Model.UserView;

import jakarta.servlet.http.HttpServletRequest;

/** HTTP endpoints of identity-service. The gateway exposes {@code /api/**}; {@code /internal/**} is service-to-service. */
final class IdentityControllers {

	private IdentityControllers() {
	}

	/** Admin UI: users, departments, clients and "Reset demo data". */
	@RestController
	static class UserController {

		private final UserService service;

		UserController(UserService service) {
			this.service = service;
		}

		@GetMapping("/api/users")
		List<UserView> users() {
			return service.list();
		}

		@GetMapping("/api/departments")
		List<String> departments() {
			return UserService.DEPARTMENTS;
		}

		@GetMapping("/api/clients")
		ClientDirectory clients() {
			return service.clients();
		}

		@PostMapping("/api/users")
		@ResponseStatus(HttpStatus.CREATED)
		UserView create(HttpServletRequest request, @RequestBody UserRequest body) {
			return service.create(Actor.required(request), body);
		}

		@PutMapping("/api/users/{id}")
		UserView update(HttpServletRequest request, @PathVariable String id, @RequestBody UserRequest body) {
			return service.update(Actor.required(request), id, body);
		}

		@DeleteMapping("/api/users/{id}")
		@ResponseStatus(HttpStatus.NO_CONTENT)
		void delete(HttpServletRequest request, @PathVariable String id) {
			service.delete(Actor.required(request), id);
		}

		@PostMapping("/api/users/{id}/toggle-status")
		UserView toggleStatus(HttpServletRequest request, @PathVariable String id) {
			return service.toggleStatus(Actor.required(request), id);
		}

		/** Body: {@code {"password": "..."}}. Stores only a BCrypt hash; responses never include it. */
		@PutMapping("/api/users/{id}/password")
		UserView setPassword(HttpServletRequest request, @PathVariable String id, @RequestBody PasswordRequest body) {
			return service.setPassword(Actor.required(request), id, body);
		}

		@PostMapping("/api/reset")
		@ResponseStatus(HttpStatus.NO_CONTENT)
		void reset(HttpServletRequest request) {
			service.reset(Actor.required(request));
		}
	}

	/**
	 * For other RCM services (e.g. RCM Charge). The gateway checks their {@code X-API-Key} before forwarding.
	 */
	@RestController
	static class AccessController {

		private final UserService service;

		AccessController(UserService service) {
			this.service = service;
		}

		@GetMapping("/api/access/users/{username}")
		UserAccess user(@PathVariable String username) {
			return service.accessFor(username).orElseThrow(() -> ApiException.notFound("Unknown user: " + username));
		}

		/**
		 * 200 with the user's access; 401 {@code {"message","code"}} with code invalid_credentials, no_password
		 * or inactive; 429 code locked with {@code Retry-After}.
		 */
		@PostMapping("/api/access/authenticate")
		UserAccess authenticate(@RequestBody AuthenticateRequest body) {
			return service.authenticate(body.username(), body.password());
		}
	}

	/** Used by the gateway to resolve the UI's {@code X-User-Id} into actor headers. */
	@RestController
	static class InternalController {

		private final UserService service;

		InternalController(UserService service) {
			this.service = service;
		}

		@GetMapping("/internal/actors/{id}")
		ActorView actor(@PathVariable String id) {
			return service.actor(id).orElseThrow(() -> ApiException.notFound("Unknown user."));
		}
	}

	/** Sign-in failure body: {@code {"message": "...", "code": "invalid_credentials"}}. */
	@RestControllerAdvice
	static class AuthErrorHandler {

		record AuthErrorBody(String message, String code) {
		}

		@ExceptionHandler(AuthenticationFailedException.class)
		ResponseEntity<AuthErrorBody> authFailed(AuthenticationFailedException e) {
			var response = ResponseEntity.status(e.status());
			if (e.retryAfterSeconds() > 0) {
				response.header(HttpHeaders.RETRY_AFTER, Long.toString(e.retryAfterSeconds()));
			}
			return response.body(new AuthErrorBody(e.getMessage(), e.reason().code()));
		}
	}
}
