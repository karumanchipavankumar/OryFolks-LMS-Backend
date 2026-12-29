package com.oryfolks.lms_backend.exception;

import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.HashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidationExceptions(MethodArgumentNotValidException ex) {
        Map<String, String> errors = new HashMap<>();
        ex.getBindingResult().getAllErrors().forEach((error) -> {
            String fieldName = ((FieldError) error).getField();
            String errorMessage = error.getDefaultMessage();
            errors.put(fieldName, errorMessage);
        });

        Map<String, Object> response = new HashMap<>();
        response.put("status", 400);
        response.put("errors", errors);
        if (!errors.isEmpty()) {
            response.put("error", errors.values().iterator().next());
        }
        
        return ResponseEntity.badRequest().body(response);
    }

    @ExceptionHandler(org.springframework.web.bind.MissingServletRequestParameterException.class)
    public ResponseEntity<Map<String, Object>> handleMissingParams(org.springframework.web.bind.MissingServletRequestParameterException ex) {
        Map<String, Object> response = new HashMap<>();
        response.put("status", 400);
        response.put("error", "Missing parameter: " + ex.getParameterName());
        return ResponseEntity.badRequest().body(response);
    }

    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> handleMalformedJson(org.springframework.http.converter.HttpMessageNotReadableException ex) {
        Map<String, Object> response = new HashMap<>();
        response.put("status", 400);
        response.put("error", "Malformed JSON request");
        return ResponseEntity.badRequest().body(response);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleIllegalArgument(IllegalArgumentException ex) {
        Map<String, Object> response = new HashMap<>();
        response.put("status", 400);
        response.put("error", ex.getMessage() != null ? ex.getMessage() : "Invalid input provided");
        return ResponseEntity.badRequest().body(response);
    }

    @ExceptionHandler(org.springframework.security.core.AuthenticationException.class)
    public ResponseEntity<Map<String, Object>> handleAuthException(org.springframework.security.core.AuthenticationException ex) {
        Map<String, Object> response = new HashMap<>();
        response.put("status", 401);
        response.put("error", "Invalid credentials");
        return ResponseEntity.status(401).body(response);
    }

    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, Object>> handleDataIntegrityViolation(org.springframework.dao.DataIntegrityViolationException ex) {
        Map<String, Object> response = new HashMap<>();
        response.put("status", 400);

        String msg = ex.getMessage();
        if (msg == null) msg = "";
        String lowerMsg = msg.toLowerCase();

        String userFriendlyError = "A record with this information already exists.";
        if (lowerMsg.contains("username") || lowerMsg.contains("lms_users") || lowerMsg.contains("uk_6o2iurgamgt9uslucacp2bhbx")) {
            userFriendlyError = "Username already exists. Please choose a different username.";
        } else if (lowerMsg.contains("email")) {
            userFriendlyError = "Email address already registered. Please use a different email.";
        } else if (lowerMsg.contains("employee_id") || lowerMsg.contains("employeeid")) {
            userFriendlyError = "Employee ID already exists. Please check the ID.";
        }

        response.put("error", userFriendlyError);
        return ResponseEntity.badRequest().body(response);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleGeneralExceptions(Exception ex) {
        Map<String, Object> response = new HashMap<>();

        String rawMsg = ex.getMessage() != null ? ex.getMessage() : "An unexpected error occurred";
        String lower = rawMsg.toLowerCase();

        // Sanitize raw SQL or constraint error messages from database
        if (lower.contains("could not execute statement") || lower.contains("duplicate key") || lower.contains("violates unique constraint")) {
            String cleanMsg = "A record with this information already exists.";
            if (lower.contains("username")) {
                cleanMsg = "Username already exists. Please choose a different username.";
            } else if (lower.contains("email")) {
                cleanMsg = "Email address already registered. Please use a different email.";
            } else if (lower.contains("employee")) {
                cleanMsg = "Employee ID already exists. Please check the ID.";
            }
            response.put("status", 400);
            response.put("error", cleanMsg);
            return ResponseEntity.badRequest().body(response);
        }

        response.put("status", 500);
        response.put("error", rawMsg);
        // Print stack trace for debugging
        ex.printStackTrace();
        return ResponseEntity.internalServerError().body(response);
    }
}
