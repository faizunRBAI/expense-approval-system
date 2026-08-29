package com.enterprise.expense.service;

import com.enterprise.expense.api.dto.ClaimDtos.ClaimResponse;
import com.enterprise.expense.api.dto.ClaimDtos.ClaimSummaryResponse;
import com.enterprise.expense.domain.ApprovalDecision;
import com.enterprise.expense.domain.ApprovalStep;
import com.enterprise.expense.domain.ClaimStatus;
import com.enterprise.expense.domain.ExpenseClaim;
import com.enterprise.expense.domain.Role;
import com.enterprise.expense.domain.User;
import com.enterprise.expense.repository.ExpenseClaimRepository;
import com.enterprise.expense.repository.UserRepository;
import com.enterprise.expense.service.exception.AccessDeniedForClaimException;
import com.enterprise.expense.service.exception.NotFoundException;
import com.enterprise.expense.service.exception.WorkflowViolationException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Drives the multi-stage approval workflow.
 *
 * <p>Stages are decided strictly in order. A stage may only be decided by a user holding the role
 * the stage requires, and a manager may only decide claims from their own reports. Results are
 * mapped to DTOs inside the transaction that loaded them.
 */
@Service
public class ApprovalWorkflowService {

  private final ExpenseClaimRepository claimRepository;
  private final UserRepository userRepository;
  private final AuditService auditService;
  private final ClaimMapper claimMapper;

  public ApprovalWorkflowService(
      ExpenseClaimRepository claimRepository,
      UserRepository userRepository,
      AuditService auditService,
      ClaimMapper claimMapper) {
    this.claimRepository = claimRepository;
    this.userRepository = userRepository;
    this.auditService = auditService;
    this.claimMapper = claimMapper;
  }

  /** Approves or rejects the current pending stage of a claim. */
  @Transactional
  public ClaimResponse decide(Long claimId, String actorEmail, boolean approve, String comment) {
    ExpenseClaim claim = requireClaim(claimId);
    User actor = requireUser(actorEmail);

    if (claim.getStatus().isTerminal()) {
      throw new WorkflowViolationException(
          "Claim in terminal state " + claim.getStatus() + " cannot be decided");
    }
    if (claim.getStatus() == ClaimStatus.DRAFT) {
      throw new WorkflowViolationException("Claim has not been submitted yet");
    }

    ApprovalStep step =
        currentPendingStep(claim)
            .orElseThrow(
                () -> new WorkflowViolationException("Claim has no pending approval stage"));

    assertActorMayDecide(claim, step, actor);

    if (approve) {
      step.decide(ApprovalDecision.APPROVED, actor, comment);
      advanceAfterApproval(claim, step);
      auditService.record(
          claimId,
          actorEmail,
          "STAGE_APPROVED",
          "Stage " + step.getStageOrder() + " (" + step.getRequiredRole() + ") approved");
    } else {
      step.decide(ApprovalDecision.REJECTED, actor, comment);
      claim.getApprovalSteps().stream()
          .filter(ApprovalStep::isPending)
          .forEach(pending -> pending.decide(ApprovalDecision.SKIPPED, actor, "Claim rejected"));
      claim.setStatus(ClaimStatus.REJECTED);
      claim.setDecidedAt(Instant.now());
      auditService.record(
          claimId,
          actorEmail,
          "STAGE_REJECTED",
          "Stage " + step.getStageOrder() + " (" + step.getRequiredRole() + ") rejected");
    }

    claim.touch();
    return claimMapper.toResponse(claim);
  }

  /** Marks a finance-approved claim as reimbursed. */
  @Transactional
  public ClaimResponse markReimbursed(Long claimId, String actorEmail) {
    ExpenseClaim claim = requireClaim(claimId);

    if (!claim.getStatus().canTransitionTo(ClaimStatus.REIMBURSED)) {
      throw new WorkflowViolationException(
          "Claim in state " + claim.getStatus() + " cannot be marked reimbursed");
    }

    claim.setStatus(ClaimStatus.REIMBURSED);
    claim.setDecidedAt(Instant.now());
    claim.touch();
    auditService.record(claimId, actorEmail, "CLAIM_REIMBURSED", "Payment recorded");
    return claimMapper.toResponse(claim);
  }

  /** Returns the claims awaiting a decision from the given approver. */
  @Transactional(readOnly = true)
  public List<ClaimSummaryResponse> pendingFor(String actorEmail, String actorRole) {
    return pendingClaimsFor(actorEmail, actorRole).stream().map(claimMapper::toSummary).toList();
  }

  /** Counts the claims awaiting a decision from the given approver. */
  @Transactional(readOnly = true)
  public int pendingCountFor(String actorEmail, String actorRole) {
    return pendingClaimsFor(actorEmail, actorRole).size();
  }

  private List<ExpenseClaim> pendingClaimsFor(String actorEmail, String actorRole) {
    User actor = requireUser(actorEmail);

    if (Role.MANAGER.name().equals(actorRole)) {
      return claimRepository.findPendingForManager(actor.getId(), ClaimStatus.SUBMITTED);
    }
    if (Role.FINANCE.name().equals(actorRole) || Role.ADMIN.name().equals(actorRole)) {
      return claimRepository
          .findByStatusInOrderByCreatedAtDesc(
              List.of(ClaimStatus.MANAGER_APPROVED), Pageable.unpaged())
          .getContent();
    }
    return List.of();
  }

  /** Returns the first stage still awaiting a decision. */
  public Optional<ApprovalStep> currentPendingStep(ExpenseClaim claim) {
    return claim.getApprovalSteps().stream()
        .filter(ApprovalStep::isPending)
        .min((a, b) -> Integer.compare(a.getStageOrder(), b.getStageOrder()));
  }

  private void assertActorMayDecide(ExpenseClaim claim, ApprovalStep step, User actor) {
    boolean roleMatches =
        actor.getRole() == step.getRequiredRole() || actor.getRole() == Role.ADMIN;
    if (!roleMatches) {
      throw new AccessDeniedForClaimException(
          "Stage " + step.getStageOrder() + " requires role " + step.getRequiredRole());
    }
    if (claim.getEmployee().getEmail().equalsIgnoreCase(actor.getEmail())) {
      throw new AccessDeniedForClaimException("You cannot approve your own claim");
    }
    if (actor.getRole() == Role.MANAGER) {
      User manager = claim.getEmployee().getManager();
      if (manager == null || !manager.getId().equals(actor.getId())) {
        throw new AccessDeniedForClaimException(
            "Managers may only decide claims from their own reports");
      }
    }
  }

  private void advanceAfterApproval(ExpenseClaim claim, ApprovalStep approvedStep) {
    ClaimStatus next =
        approvedStep.getRequiredRole() == Role.MANAGER
            ? ClaimStatus.MANAGER_APPROVED
            : ClaimStatus.FINANCE_APPROVED;

    if (!claim.getStatus().canTransitionTo(next)) {
      throw new WorkflowViolationException(
          "Illegal transition " + claim.getStatus() + " -> " + next);
    }
    claim.setStatus(next);

    boolean noneRemaining = currentPendingStep(claim).isEmpty();
    if (noneRemaining && next == ClaimStatus.MANAGER_APPROVED) {
      // Below the finance threshold the manager approval is final.
      claim.setStatus(ClaimStatus.FINANCE_APPROVED);
    }
    if (currentPendingStep(claim).isEmpty()) {
      claim.setDecidedAt(Instant.now());
    }
  }

  private ExpenseClaim requireClaim(Long claimId) {
    return claimRepository
        .findById(claimId)
        .orElseThrow(() -> new NotFoundException("No claim with id " + claimId));
  }

  private User requireUser(String email) {
    return userRepository
        .findByEmailIgnoreCase(email)
        .orElseThrow(() -> new NotFoundException("No user with email " + email));
  }
}
