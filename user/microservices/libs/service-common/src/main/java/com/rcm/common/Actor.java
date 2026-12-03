package com.rcm.common;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

import jakarta.servlet.http.HttpServletRequest;

/**
 * The user an admin-API request acts as. The gateway resolves it from the UI's {@code X-User-Id} and
 * forwards it in the {@code X-Actor-*} headers, after stripping any the caller sent. Services trust
 * these headers only because every request must also carry the internal token.
 *
 * @param permissions the actor's effective permission IDs
 * @param allClients  whether the actor may access every client
 * @param clients     client codes the actor may access when {@code allClients} is false
 */
public record Actor(String id, String name, Set<String> permissions, boolean allClients, List<String> clients) {

	public static final String ID = "X-Actor-Id";
	public static final String NAME = "X-Actor-Name";
	public static final String PERMISSIONS = "X-Actor-Permissions";
	public static final String ALL_CLIENTS = "X-Actor-All-Clients";
	public static final String CLIENTS = "X-Actor-Clients";

	/** Headers a caller outside the platform must never be able to set. */
	public static final List<String> HEADERS = List.of(ID, NAME, PERMISSIONS, ALL_CLIENTS, CLIENTS);

	public boolean can(String permission) {
		return permissions.contains(permission);
	}

	/** Throws 403 unless the actor holds the permission. */
	public Actor require(String permission, String permissionLabel) {
		if (!can(permission)) {
			throw ApiException.forbidden("Your role does not include the " + permissionLabel + " permission.");
		}
		return this;
	}

	/** The actor of this request, or null when the gateway forwarded none (no or unknown X-User-Id). */
	public static Actor from(HttpServletRequest request) {
		String id = request.getHeader(ID);
		if (id == null || id.isBlank()) {
			return null;
		}
		return new Actor(id,
				decode(request.getHeader(NAME)),
				Set.copyOf(split(request.getHeader(PERMISSIONS))),
				Boolean.parseBoolean(request.getHeader(ALL_CLIENTS)),
				split(request.getHeader(CLIENTS)));
	}

	/** The actor of this request; 401 when there is none. Mutations always need one. */
	public static Actor required(HttpServletRequest request) {
		Actor actor = from(request);
		if (actor == null) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "Missing X-User-Id header.");
		}
		return actor;
	}

	/** Writes this actor as headers (used by the gateway and by service-to-service calls). */
	public void writeTo(HttpHeaders headers) {
		headers.set(ID, id);
		headers.set(NAME, encode(name));
		headers.set(PERMISSIONS, String.join(",", permissions));
		headers.set(ALL_CLIENTS, Boolean.toString(allClients));
		headers.set(CLIENTS, String.join(",", clients));
	}

	/** Header values must be ASCII; names such as "José" are URL-encoded. */
	public static String encode(String value) {
		return value == null ? "" : URLEncoder.encode(value, StandardCharsets.UTF_8);
	}

	public static String decode(String value) {
		return value == null ? "" : URLDecoder.decode(value, StandardCharsets.UTF_8);
	}

	private static List<String> split(String header) {
		if (header == null || header.isBlank()) {
			return List.of();
		}
		return Arrays.stream(header.split(",")).map(String::trim).filter(s -> !s.isEmpty()).collect(Collectors.toList());
	}
}
