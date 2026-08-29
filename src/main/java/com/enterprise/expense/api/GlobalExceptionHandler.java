package com.enterprise.expense.api;

import com.enterprise.expense.service.exception.AccessDeniedForClaimException;
import com.enterprise.expense.service.exception.NotFoundException;
import com.enterprise.expense.service.exception.WorkflowViolationException;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Translates exceptions into stable JSON error payloads without leaking internals. */
@RestControllerAdvice
public class GlobalExceptionHandler {

  /** Bean validation failures. */
  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<Map<String, Object>> onValidation(
      MethodArgumentNotValidException ex, HttpServletRequest request) {
    Map<String, String> fieldErrors = new TreeMap<>();
    ex.getBindingResult()
        .getFieldErrors()
        .forEach(error -> fieldErrors.put(error.getField(), error.getDefaultMessage()));

    Map<String, Object> body = base(HttpStatus.BAD_REQUEST, "Validation failed", request);
    body.put("fieldErrors", fieldErrors);
    return ResponseEntity.badRequest().body(body);
  }

  /** Invalid credentials at login. */
  @ExceptionHandler(BadCredentialsException.class)
  public ResponseEntity<Map<String, Object>> onBadCredentials(HttpServletRequest request) {
    return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
        .body(base(HttpStatus.UNAUTHORIZED, "Invalid email or password", request));
  }

  /** Missing resources. */
  @ExceptionHandler(NotFoundException.class)
  public ResponseEntity<Map<String, Object>> onNotFound(
      NotFoundException ex, HttpServletRequest request) {
    return ResponseEntity.status(HttpStatus.NOT_FOUND)
        .body(base(HttpStatus.NOT_FOUND, ex.getMessage(), request));
  }

  /** Illegal workflow transitions. */
  @ExceptionHandler(WorkflowViolationException.class)
  public ResponseEntity<Map<String, Object>> onWorkflow(
      WorkflowViolationException ex, HttpServletRequest request) {
    return ResponseEntity.status(HttpStatus.CONFLICT)
        .body(base(HttpStatus.CONFLICT, ex.getMessage(), request));
  }

  /** Authorization failures. */
  @ExceptionHandler({AccessDeniedForClaimException.class, AccessDeniedException.class})
  public ResponseEntity<Map<String, Object>> onAccessDenied(
      RuntimeException ex, HttpServletRequest request) {
    return ResponseEntity.status(HttpStatus.FORBIDDEN)
        .body(base(HttpStatus.FORBIDDEN, ex.getMessage(), request));
  }

  private Map<String, Object> base(HttpStatus status, String message, HttpServletRequest request) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("timestamp", Instant.now().toString());
    body.put("status", status.value());
    body.put("error", status.getReasonPhrase());
    body.put("message", message);
    body.put("path", request.getRequestURI());
    return body;
  }
}
