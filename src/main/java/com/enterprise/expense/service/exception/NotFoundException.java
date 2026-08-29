package com.enterprise.expense.service.exception;

/** Raised when a referenced resource does not exist. */
public class NotFoundException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  public NotFoundException(String message) {
    super(message);
  }
}
