package com.enterprise.expense.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.enterprise.expense.AbstractPostgresIT;
import com.enterprise.expense.api.dto.ClaimDtos.ClaimRequest;
import com.enterprise.expense.api.dto.ClaimDtos.ClaimResponse;
import com.enterprise.expense.api.dto.ClaimDtos.ItemRequest;
import com.enterprise.expense.domain.ApprovalDecision;
import com.enterprise.expense.domain.ClaimStatus;
import com.enterprise.expense.domain.ExpenseCategory;
import com.enterprise.expense.service.exception.AccessDeniedForClaimException;
import com.enterprise.expense.service.exception.WorkflowViolationException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;

/** Integration tests exercising the workflow against a real PostgreSQL database. */
@EnabledIf(
    value = AbstractPostgresIT.DOCKER_CHECK,
    disabledReason = "Docker is unavailable — Testcontainers integration tests cannot run here")
class ApprovalWorkflowIT extends AbstractPostgresIT {

  private static final String EMPLOYEE = "employee@enterprise.test";
  private static final String MANAGER = "manager@enterprise.test";
  private static final String FINANCE = "finance@enterprise.test";

  @Autowired private ExpenseClaimService claimService;
  @Autowired private ApprovalWorkflowService workflowService;

  private ClaimRequest request(String amount) {
    return new ClaimRequest(
        "Client visit",
        "Quarterly account review",
        "USD",
        List.of(
            new ItemRequest(
                ExpenseCategory.TRAVEL,
                "Return flight",
                new BigDecimal(amount),
                LocalDate.now().minusDays(2),
                "RCP-1")));
  }

  @Test
  @DisplayName("a small claim is fully approved by the manager alone")
  void smallClaimNeedsManagerOnly() {
    ClaimResponse draft = claimService.createDraft(EMPLOYEE, request("120.00"));
    ClaimResponse submitted = claimService.submit(draft.id(), EMPLOYEE);

    assertThat(submitted.approvals()).hasSize(1);

    ClaimResponse decided = workflowService.decide(draft.id(), MANAGER, true, "ok");

    assertThat(decided.status()).isEqualTo(ClaimStatus.FINANCE_APPROVED);
    assertThat(decided.decidedAt()).isNotNull();
  }

  @Test
  @DisplayName("a large claim requires manager then finance approval, in order")
  void largeClaimNeedsBothStages() {
    ClaimResponse draft = claimService.createDraft(EMPLOYEE, request("2500.00"));
    ClaimResponse submitted = claimService.submit(draft.id(), EMPLOYEE);

    assertThat(submitted.approvals()).hasSize(2);
    assertThat(submitted.totalAmount()).isEqualByComparingTo("2500.00");

    ClaimResponse afterManager = workflowService.decide(draft.id(), MANAGER, true, "approved");
    assertThat(afterManager.status()).isEqualTo(ClaimStatus.MANAGER_APPROVED);

    ClaimResponse afterFinance = workflowService.decide(draft.id(), FINANCE, true, "budget ok");
    assertThat(afterFinance.status()).isEqualTo(ClaimStatus.FINANCE_APPROVED);

    ClaimResponse reimbursed = workflowService.markReimbursed(draft.id(), FINANCE);
    assertThat(reimbursed.status()).isEqualTo(ClaimStatus.REIMBURSED);
  }

  @Test
  @DisplayName("finance cannot approve before the manager stage is decided")
  void stageOrderIsEnforced() {
    ClaimResponse draft = claimService.createDraft(EMPLOYEE, request("3000.00"));
    claimService.submit(draft.id(), EMPLOYEE);

    assertThatThrownBy(() -> workflowService.decide(draft.id(), FINANCE, true, "early"))
        .isInstanceOf(AccessDeniedForClaimException.class)
        .hasMessageContaining("requires role MANAGER");
  }

  @Test
  @DisplayName("a rejection ends the workflow and skips remaining stages")
  void rejectionSkipsRemainingStages() {
    ClaimResponse draft = claimService.createDraft(EMPLOYEE, request("4000.00"));
    claimService.submit(draft.id(), EMPLOYEE);

    ClaimResponse rejected = workflowService.decide(draft.id(), MANAGER, false, "not justified");

    assertThat(rejected.status()).isEqualTo(ClaimStatus.REJECTED);
    assertThat(rejected.approvals()).noneMatch(step -> step.decision() == ApprovalDecision.PENDING);
  }

  @Test
  @DisplayName("a submitted claim can no longer be edited")
  void submittedClaimIsImmutable() {
    ClaimResponse draft = claimService.createDraft(EMPLOYEE, request("100.00"));
    claimService.submit(draft.id(), EMPLOYEE);

    assertThatThrownBy(() -> claimService.edit(draft.id(), EMPLOYEE, request("200.00")))
        .isInstanceOf(WorkflowViolationException.class);
  }

  @Test
  @DisplayName("the owner can cancel a submitted claim")
  void ownerCanCancelSubmittedClaim() {
    ClaimResponse draft = claimService.createDraft(EMPLOYEE, request("100.00"));
    claimService.submit(draft.id(), EMPLOYEE);

    ClaimResponse cancelled = claimService.cancel(draft.id(), EMPLOYEE, "EMPLOYEE");

    assertThat(cancelled.status()).isEqualTo(ClaimStatus.CANCELLED);
  }

  @Test
  @DisplayName("a decided claim cannot be decided twice")
  void doubleDecisionRejected() {
    ClaimResponse draft = claimService.createDraft(EMPLOYEE, request("150.00"));
    claimService.submit(draft.id(), EMPLOYEE);
    workflowService.decide(draft.id(), MANAGER, true, "ok");

    assertThatThrownBy(() -> workflowService.decide(draft.id(), MANAGER, true, "again"))
        .isInstanceOf(WorkflowViolationException.class);
  }

  @Test
  @DisplayName("the claim total is computed from its line items")
  void totalIsDerivedFromItems() {
    ClaimRequest multi =
        new ClaimRequest(
            "Conference",
            "Annual summit",
            "USD",
            List.of(
                new ItemRequest(
                    ExpenseCategory.TRAVEL,
                    "Flight",
                    new BigDecimal("410.55"),
                    LocalDate.now().minusDays(5),
                    null),
                new ItemRequest(
                    ExpenseCategory.ACCOMMODATION,
                    "Hotel",
                    new BigDecimal("289.45"),
                    LocalDate.now().minusDays(4),
                    null)));

    ClaimResponse claim = claimService.createDraft(EMPLOYEE, multi);

    assertThat(claim.totalAmount()).isEqualByComparingTo("700.00");
  }

  @Test
  @DisplayName("the approval trail records who decided each stage")
  void approvalTrailRecordsDecider() {
    ClaimResponse draft = claimService.createDraft(EMPLOYEE, request("900.00"));
    claimService.submit(draft.id(), EMPLOYEE);

    ClaimResponse afterManager = workflowService.decide(draft.id(), MANAGER, true, "looks fine");

    assertThat(afterManager.approvals().get(0).decidedBy()).isEqualTo(MANAGER);
    assertThat(afterManager.approvals().get(0).decision()).isEqualTo(ApprovalDecision.APPROVED);
    assertThat(afterManager.approvals().get(1).decision()).isEqualTo(ApprovalDecision.PENDING);
  }
}
