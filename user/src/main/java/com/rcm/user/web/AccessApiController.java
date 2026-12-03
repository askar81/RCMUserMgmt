package com.rcm.user.web;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.rcm.user.config.AccessProperties;
import com.rcm.user.model.AuthenticateRequest;
import com.rcm.user.model.UserAccess;
import com.rcm.user.service.AccessService;
import com.rcm.user.service.ApiException;

/**
 * Service-to-service API for other RCM applications (e.g. RCM Charge) to read a user's effective
 * permissions. Callers authenticate with the shared key in the {@code X-API-Key} header.
 */
@RestController
@RequestMapping("/api/access")
public class AccessApiController {

	private final AccessService service;
	private final byte[] apiKey;

	public AccessApiController(AccessService service, AccessProperties props) {
		this.service = service;
		if (props.apiKey() == null || props.apiKey().isBlank()) {
			throw new IllegalStateException("rcm.access.api-key (RCM_ACCESS_API_KEY) must be set");
		}
		this.apiKey = props.apiKey().getBytes(StandardCharsets.UTF_8);
	}

	@GetMapping("/users/{username}")
	public UserAccess user(@RequestHeader(name = "X-API-Key", required = false) String key,
			@PathVariable String username) {
		requireApiKey(key);
		return service.accessFor(username).orElseThrow(() -> ApiException.notFound("Unknown user: " + username));
	}

	/**
	 * Verifies a sign-in for another RCM service. Body: {@code {"username": "...", "password": "..."}}.
	 * <ul>
	 * <li>200: the user's access (same shape as {@code GET /users/{username}})</li>
	 * <li>401 {@code {"message", "code"}}: code is invalid_credentials, no_password or inactive</li>
	 * <li>429 with {@code Retry-After}: code locked, after 5 failures for the username (15 minutes)</li>
	 * </ul>
	 */
	@PostMapping("/authenticate")
	public UserAccess authenticate(@RequestHeader(name = "X-API-Key", required = false) String key,
			@RequestBody AuthenticateRequest body) {
		requireApiKey(key);
		return service.authenticate(body.username(), body.password());
	}

	private void requireApiKey(String key) {
		if (key == null || !MessageDigest.isEqual(apiKey, key.getBytes(StandardCharsets.UTF_8))) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "Missing or invalid API key.");
		}
	}
}
