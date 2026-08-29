package com.enterprise.expense.service.exception;

/** Raised when the caller may not act on the targeted claim. */
public class AccessDeniedForClaimException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  public AccessDeniedForClaimException(String message) {
    super(message);
  }
}
