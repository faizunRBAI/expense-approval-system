package com.enterprise.expense.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Unit tests for the claim state machine. */
@Tag("unit")
class ClaimStatusTest {

  @Test
  @DisplayName("draft may be submitted or cancelled only")
  void draftTransitions() {
    assertThat(ClaimStatus.DRAFT.canTransitionTo(ClaimStatus.SUBMITTED)).isTrue();
    assertThat(ClaimStatus.DRAFT.canTransitionTo(ClaimStatus.CANCELLED)).isTrue();
    assertThat(ClaimStatus.DRAFT.canTransitionTo(ClaimStatus.MANAGER_APPROVED)).isFalse();
    assertThat(ClaimStatus.DRAFT.canTransitionTo(ClaimStatus.REIMBURSED)).isFalse();
  }

  @Test
  @DisplayName("approval progresses manager -> finance -> reimbursed")
  void approvalChain() {
    assertThat(ClaimStatus.SUBMITTED.canTransitionTo(ClaimStatus.MANAGER_APPROVED)).isTrue();
    assertThat(ClaimStatus.MANAGER_APPROVED.canTransitionTo(ClaimStatus.FINANCE_APPROVED)).isTrue();
    assertThat(ClaimStatus.FINANCE_APPROVED.canTransitionTo(ClaimStatus.REIMBURSED)).isTrue();
    assertThat(ClaimStatus.SUBMITTED.canTransitionTo(ClaimStatus.REIMBURSED)).isFalse();
  }

  @Test
  @DisplayName("a claim may be rejected at any pending stage")
  void rejectionIsAlwaysAvailableWhilePending() {
    assertThat(ClaimStatus.SUBMITTED.canTransitionTo(ClaimStatus.REJECTED)).isTrue();
    assertThat(ClaimStatus.MANAGER_APPROVED.canTransitionTo(ClaimStatus.REJECTED)).isTrue();
    assertThat(ClaimStatus.FINANCE_APPROVED.canTransitionTo(ClaimStatus.REJECTED)).isTrue();
  }

  @ParameterizedTest
  @EnumSource(
      value = ClaimStatus.class,
      names = {"REIMBURSED", "REJECTED", "CANCELLED"})
  @DisplayName("terminal states have no outgoing transitions")
  void terminalStatesAreFinal(ClaimStatus status) {
    assertThat(status.isTerminal()).isTrue();
    assertThat(status.allowedTransitions()).isEmpty();
  }

  @Test
  @DisplayName("only drafts are editable, drafts and submitted are cancellable")
  void editAndCancelWindows() {
    assertThat(ClaimStatus.DRAFT.isEditableByOwner()).isTrue();
    assertThat(ClaimStatus.SUBMITTED.isEditableByOwner()).isFalse();
    assertThat(ClaimStatus.DRAFT.isCancellableByOwner()).isTrue();
    assertThat(ClaimStatus.SUBMITTED.isCancellableByOwner()).isTrue();
    assertThat(ClaimStatus.MANAGER_APPROVED.isCancellableByOwner()).isFalse();
  }
}
