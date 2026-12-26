package com.tomato.Exception;

import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;

@RestControllerAdvice
public class GlobalExceptionHandler {

	@ExceptionHandler(ApiException.class)
	public ResponseEntity<Map<String, String>> handleApiException(ApiException ex) {
		return ResponseEntity.status(ex.getStatus()).body(Map.of("error", ex.getMessage()));
	}

	// Handles @Valid DTO validation errors
	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<Map<String, String>> handleValidationErrors(MethodArgumentNotValidException ex) {
		String errorMessage = ex.getBindingResult().getFieldErrors().stream()
				.map(error -> error.getDefaultMessage())
				.collect(Collectors.joining(", "));

		return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", errorMessage));
	}

	// Handles Entity/JPA persist-time validation errors (e.g., User @Email)
	@ExceptionHandler(ConstraintViolationException.class)
	public ResponseEntity<Map<String, String>> handleConstraintViolation(ConstraintViolationException ex) {
		String errorMessage = ex.getConstraintViolations().stream()
				.map(ConstraintViolation::getMessage)
				.collect(Collectors.joining(", "));

		return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", errorMessage));
	}

	// Handles @Transactional JPA commit-time ConstraintViolationException
	@ExceptionHandler(TransactionSystemException.class)
	public ResponseEntity<Map<String, String>> handleTransactionException(TransactionSystemException ex) {
		Throwable cause = ex.getRootCause();
		if (cause instanceof ConstraintViolationException cve) {
			String errorMessage = cve.getConstraintViolations().stream()
					.map(ConstraintViolation::getMessage)
					.collect(Collectors.joining(", "));
			return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", errorMessage));
		}
		return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
				.body(Map.of("error", "Transaction error"));
	}

	// Handles JSON parse, invalid role, unknown field, and leading zero errors
	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<Map<String, String>> handleJsonParseError(HttpMessageNotReadableException ex) {
		Throwable cause = ex.getMostSpecificCause();
		String rawMsg = (cause != null && cause.getMessage() != null) ? cause.getMessage() : "";
		String customMessage = "Invalid JSON input or data type mismatch";

		if (rawMsg.contains("Leading zeroes not allowed")) {
			customMessage = "Longitude and latitude cannot contain leading zeroes";
		} else if (cause instanceof UnrecognizedPropertyException upe) {
			if ("capacity".equalsIgnoreCase(upe.getPropertyName())) {
				customMessage = "Field 'capacity' is not allowed during registration";
			} else {
				customMessage = "Field '" + upe.getPropertyName() + "' is not allowed in this request";
			}
		} else if (cause instanceof InvalidFormatException ife) {
			String fieldName = ife.getPath().isEmpty() ? "field" : ife.getPath().get(0).getFieldName();
			if ("role".equalsIgnoreCase(fieldName)) {
				customMessage = "Invalid role '" + ife.getValue() + "'. Valid roles are: CUSTOMER, RESTAURANT, RIDER";
			} else {
				customMessage = "Invalid value '" + ife.getValue() + "' for field '" + fieldName + "'";
			}
		}

		return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", customMessage));
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<Map<String, String>> handleGenericException(Exception ex) {
		return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
	            .body(Map.of("error", "Internal server error"));
	}
	
	@ExceptionHandler(IllegalArgumentException.class)
	public ResponseEntity<Map<String, String>> handleIllegalArg(IllegalArgumentException ex) {
	    return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", ex.getMessage()));
	}

	@ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
	public ResponseEntity<Map<String, String>> handleNotFound(Exception ex) {
	    return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Endpoint not found"));
	}

	@ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
	public ResponseEntity<Map<String, String>> handleMethod(Exception ex) {
	    return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).body(Map.of("error", "Method not allowed"));
	}
	
	@ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
	public ResponseEntity<Map<String, String>> handleDuplicate(Exception ex) {
	    return ResponseEntity.status(HttpStatus.CONFLICT)
	            .body(Map.of("error", "Resource already exists"));
	}
}
