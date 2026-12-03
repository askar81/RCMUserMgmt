package com.rcm.common;

import java.util.Map;

import org.springframework.http.HttpStatus;

/** A business-rule or validation failure that maps directly to an HTTP error response. */
public class ApiException extends RuntimeException {

	private final HttpStatus status;
	private final Map<String, String> fieldErrors;

	public ApiException(HttpStatus status, String message) {
		this(status, message, Map.of());
	}

	public ApiException(HttpStatus status, String message, Map<String, String> fieldErrors) {
		super(message);
		this.status = status;
		this.fieldErrors = fieldErrors;
	}

	public HttpStatus status() {
		return status;
	}

	public Map<String, String> fieldErrors() {
		return fieldErrors;
	}

	public static ApiException notFound(String message) {
		return new ApiException(HttpStatus.NOT_FOUND, message);
	}

	public static ApiException forbidden(String message) {
		return new ApiException(HttpStatus.FORBIDDEN, message);
	}

	public static ApiException conflict(String message) {
		return new ApiException(HttpStatus.CONFLICT, message);
	}

	public static ApiException badRequest(String message) {
		return new ApiException(HttpStatus.BAD_REQUEST, message);
	}

	public static ApiException unavailable(String message) {
		return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, message);
	}
}
