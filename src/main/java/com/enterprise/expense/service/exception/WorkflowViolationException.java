package com.enterprise.expense.service.exception;

/** Raised when a requested transition is not legal for the claim's current state. */
public class WorkflowViolationException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  public WorkflowViolationException(String message) {
    super(message);
  }
}
