package com.tomato.Exception;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;

@RestControllerAdvice
public class GlobalExceptionHandler {

	// Every error goes out in the same format: {"error": "message"}
	private ResponseEntity<Map<String, String>> errorResponse(HttpStatus status, String message) {
		String safeMessage = message;
		if (safeMessage == null || safeMessage.isBlank()) {
			safeMessage = "Something went wrong";
		}
		Map<String, String> body = new HashMap<String, String>();
		body.put("error", safeMessage);
		ResponseEntity<Map<String, String>> response = new ResponseEntity<Map<String, String>>(body, status);
		return response;
	}

	@ExceptionHandler(ApiException.class)
	public ResponseEntity<Map<String, String>> handleApiException(ApiException ex) {
		return errorResponse(ex.getStatus(), ex.getMessage());
	}

	// Handles @Valid DTO validation errors
	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<Map<String, String>> handleValidationErrors(MethodArgumentNotValidException ex) {
		StringBuilder message = new StringBuilder();

		for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
			if (message.length() > 0) {
				message.append(", ");
			}
			message.append(fieldError.getDefaultMessage());
		}

		return errorResponse(HttpStatus.BAD_REQUEST, message.toString());
	}

	// Handles entity level validation errors
	@ExceptionHandler(ConstraintViolationException.class)
	public ResponseEntity<Map<String, String>> handleConstraintViolation(ConstraintViolationException ex) {
		StringBuilder message = new StringBuilder();

		Set<ConstraintViolation<?>> violations = ex.getConstraintViolations();
		for (ConstraintViolation<?> violation : violations) {
			if (message.length() > 0) {
				message.append(", ");
			}
			message.append(violation.getMessage());
		}

		return errorResponse(HttpStatus.BAD_REQUEST, message.toString());
	}

	// Handles validation errors that come at transaction commit time
	@ExceptionHandler(TransactionSystemException.class)
	public ResponseEntity<Map<String, String>> handleTransactionException(TransactionSystemException ex) {
		Throwable cause = ex.getRootCause();

		if (cause instanceof ConstraintViolationException) {
			ConstraintViolationException constraintError = (ConstraintViolationException) cause;
			StringBuilder message = new StringBuilder();

			Set<ConstraintViolation<?>> violations = constraintError.getConstraintViolations();
			for (ConstraintViolation<?> violation : violations) {
				if (message.length() > 0) {
					message.append(", ");
				}
				message.append(violation.getMessage());
			}

			return errorResponse(HttpStatus.BAD_REQUEST, message.toString());
		}

		return errorResponse(HttpStatus.INTERNAL_SERVER_ERROR, "Transaction error");
	}

	// Handles broken JSON, wrong role value, and unknown fields
	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<Map<String, String>> handleJsonParseError(HttpMessageNotReadableException ex) {
		Throwable cause = ex.getMostSpecificCause();

		String rawMessage = "";
		if (cause != null && cause.getMessage() != null) {
			rawMessage = cause.getMessage();
		}

		String customMessage = "Invalid JSON input or data type mismatch";

		if (rawMessage.contains("Leading zeroes not allowed")) {
			customMessage = "Longitude and latitude cannot contain leading zeroes";

		} else if (cause instanceof UnrecognizedPropertyException) {
			UnrecognizedPropertyException unknownField = (UnrecognizedPropertyException) cause;
			if ("capacity".equalsIgnoreCase(unknownField.getPropertyName())) {
				customMessage = "Field 'capacity' is not allowed during registration";
			} else {
				customMessage = "Field '" + unknownField.getPropertyName() + "' is not allowed in this request";
			}

		} else if (cause instanceof InvalidFormatException) {
			InvalidFormatException invalidValue = (InvalidFormatException) cause;

			String fieldName = "field";
			if (invalidValue.getPath().isEmpty() == false) {
				fieldName = invalidValue.getPath().get(0).getFieldName();
			}

			if ("role".equalsIgnoreCase(fieldName)) {
				customMessage = "Invalid role '" + invalidValue.getValue()
						+ "'. Valid roles are: CUSTOMER, RESTAURANT, RIDER";
			} else {
				customMessage = "Invalid value '" + invalidValue.getValue() + "' for field '" + fieldName + "'";
			}
		}

		return errorResponse(HttpStatus.BAD_REQUEST, customMessage);
	}

	@ExceptionHandler(IllegalArgumentException.class)
	public ResponseEntity<Map<String, String>> handleIllegalArg(IllegalArgumentException ex) {
		return errorResponse(HttpStatus.BAD_REQUEST, ex.getMessage());
	}

	@ExceptionHandler(NoResourceFoundException.class)
	public ResponseEntity<Map<String, String>> handleNotFound(NoResourceFoundException ex) {
		return errorResponse(HttpStatus.NOT_FOUND, "Endpoint not found");
	}

	@ExceptionHandler(HttpRequestMethodNotSupportedException.class)
	public ResponseEntity<Map<String, String>> handleMethod(HttpRequestMethodNotSupportedException ex) {
		return errorResponse(HttpStatus.METHOD_NOT_ALLOWED, "Method not allowed");
	}

	@ExceptionHandler(DataIntegrityViolationException.class)
	public ResponseEntity<Map<String, String>> handleDuplicate(DataIntegrityViolationException ex) {
		return errorResponse(HttpStatus.CONFLICT, "Resource already exists");
	}

	// Last handler, anything left over comes here
	@ExceptionHandler(Exception.class)
	public ResponseEntity<Map<String, String>> handleGenericException(Exception ex) {
		return errorResponse(HttpStatus.INTERNAL_SERVER_ERROR, "Internal server error");
	}
}