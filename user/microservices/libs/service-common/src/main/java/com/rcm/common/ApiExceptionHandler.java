package com.rcm.common;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.RestClientException;

/** Every service answers errors as {@code {"message": "...", "fieldErrors": {"email": "..."}}}. */
@RestControllerAdvice
public class ApiExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

	public record ErrorBody(String message, Map<String, String> fieldErrors) {
	}

	@ExceptionHandler(ApiException.class)
	public ResponseEntity<ErrorBody> handle(ApiException e) {
		return ResponseEntity.status(e.status()).body(new ErrorBody(e.getMessage(), e.fieldErrors()));
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<ErrorBody> unreadable(HttpMessageNotReadableException e) {
		return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ErrorBody("Malformed request body.", Map.of()));
	}

	/** A downstream service call failed; report it as unavailable rather than a generic 500. */
	@ExceptionHandler(RestClientException.class)
	public ResponseEntity<ErrorBody> downstream(RestClientException e) {
		log.warn("Downstream service call failed: {}", e.getMessage());
		return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
				.body(new ErrorBody("A required service is unavailable. Please try again shortly.", Map.of()));
	}
}
