package com.rcm.common;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Rejects any request without the platform's internal token. Services are reachable only through the
 * gateway (or from each other); this keeps it that way even if a service port is exposed by mistake,
 * which matters because services trust the {@code X-Actor-*} headers.
 */
public class InternalTokenFilter extends OncePerRequestFilter {

	public static final String HEADER = "X-Internal-Token";

	private final byte[] token;

	public InternalTokenFilter(String token) {
		if (token == null || token.isBlank()) {
			throw new IllegalStateException("rcm.internal.token (RCM_INTERNAL_TOKEN) must be set");
		}
		this.token = token.getBytes(StandardCharsets.UTF_8);
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		// Container health checks run without the token.
		return request.getRequestURI().startsWith("/actuator/health");
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String presented = request.getHeader(HEADER);
		if (presented == null || !MessageDigest.isEqual(token, presented.getBytes(StandardCharsets.UTF_8))) {
			response.setStatus(HttpStatus.UNAUTHORIZED.value());
			response.setContentType(MediaType.APPLICATION_JSON_VALUE);
			response.getWriter().write("{\"message\":\"Requests must come through the API gateway.\",\"fieldErrors\":{}}");
			return;
		}
		chain.doFilter(request, response);
	}
}
