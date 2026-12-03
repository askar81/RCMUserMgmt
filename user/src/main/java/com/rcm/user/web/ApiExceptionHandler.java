package com.rcm.user.web;

import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.rcm.user.service.ApiException;
import com.rcm.user.service.AuthenticationFailedException;

/** Error body: {@code {"message": "...", "fieldErrors": {"email": "..."}}}. */
@RestControllerAdvice
public class ApiExceptionHandler {

	public record ErrorBody(String message, Map<String, String> fieldErrors) {
	}

	@ExceptionHandler(ApiException.class)
	public ResponseEntity<ErrorBody> handle(ApiException e) {
		return ResponseEntity.status(e.status()).body(new ErrorBody(e.getMessage(), e.fieldErrors()));
	}

	/** Sign-in failure body: {@code {"message": "...", "code": "invalid_credentials"}}. */
	public record AuthErrorBody(String message, String code) {
	}

	@ExceptionHandler(AuthenticationFailedException.class)
	public ResponseEntity<AuthErrorBody> authFailed(AuthenticationFailedException e) {
		var response = ResponseEntity.status(e.status());
		if (e.retryAfterSeconds() > 0) {
			response.header(HttpHeaders.RETRY_AFTER, Long.toString(e.retryAfterSeconds()));
		}
		return response.body(new AuthErrorBody(e.getMessage(), e.reason().code()));
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<ErrorBody> unreadable(HttpMessageNotReadableException e) {
		return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ErrorBody("Malformed request body.", Map.of()));
	}
}
