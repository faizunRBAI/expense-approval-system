package com.enterprise.expense.domain;

/** Outcome of a single approval stage. */
public enum ApprovalDecision {
  PENDING,
  APPROVED,
  REJECTED,
  SKIPPED
}
