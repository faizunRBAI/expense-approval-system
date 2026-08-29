package com.enterprise.expense.domain;

import java.util.Set;

/** Lifecycle states of an expense claim. */
public enum ClaimStatus {
  DRAFT,
  SUBMITTED,
  MANAGER_APPROVED,
  FINANCE_APPROVED,
  REIMBURSED,
  REJECTED,
  CANCELLED;

  /** Terminal states cannot transition any further. */
  public boolean isTerminal() {
    return this == REIMBURSED || this == REJECTED || this == CANCELLED;
  }

  /** States in which the owner may still edit the claim content. */
  public boolean isEditableByOwner() {
    return this == DRAFT;
  }

  /** States from which the owner may cancel the claim. */
  public boolean isCancellableByOwner() {
    return this == DRAFT || this == SUBMITTED;
  }

  /** Returns the states reachable from this state. */
  public Set<ClaimStatus> allowedTransitions() {
    return switch (this) {
      case DRAFT -> Set.of(SUBMITTED, CANCELLED);
      case SUBMITTED -> Set.of(MANAGER_APPROVED, REJECTED, CANCELLED);
      case MANAGER_APPROVED -> Set.of(FINANCE_APPROVED, REJECTED);
      case FINANCE_APPROVED -> Set.of(REIMBURSED, REJECTED);
      case REIMBURSED, REJECTED, CANCELLED -> Set.of();
    };
  }

  /** True when this state may transition into the target state. */
  public boolean canTransitionTo(ClaimStatus target) {
    return allowedTransitions().contains(target);
  }
}
