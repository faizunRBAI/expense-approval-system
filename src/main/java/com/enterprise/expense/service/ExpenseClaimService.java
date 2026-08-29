package com.enterprise.expense.service;

import com.enterprise.expense.api.dto.ClaimDtos.ClaimRequest;
import com.enterprise.expense.api.dto.ClaimDtos.ClaimResponse;
import com.enterprise.expense.api.dto.ClaimDtos.ClaimSummaryResponse;
import com.enterprise.expense.api.dto.ClaimDtos.ItemRequest;
import com.enterprise.expense.domain.ClaimStatus;
import com.enterprise.expense.domain.ExpenseClaim;
import com.enterprise.expense.domain.ExpenseItem;
import com.enterprise.expense.domain.Role;
import com.enterprise.expense.domain.User;
import com.enterprise.expense.repository.ExpenseClaimRepository;
import com.enterprise.expense.repository.UserRepository;
import com.enterprise.expense.service.exception.AccessDeniedForClaimException;
import com.enterprise.expense.service.exception.NotFoundException;
import com.enterprise.expense.service.exception.WorkflowViolationException;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creation, editing, cancellation and retrieval of expense claims.
 *
 * <p>Every public method returns a DTO mapped INSIDE its own transaction. Returning managed
 * entities to the web layer would expose lazy collections after the persistence context closed,
 * which is a LazyInitializationException waiting to happen.
 */
@Service
public class ExpenseClaimService {

  private final ExpenseClaimRepository claimRepository;
  private final UserRepository userRepository;
  private final ApprovalRoutingPolicy routingPolicy;
  private final AuditService auditService;
  private final ClaimMapper claimMapper;

  public ExpenseClaimService(
      ExpenseClaimRepository claimRepository,
      UserRepository userRepository,
      ApprovalRoutingPolicy routingPolicy,
      AuditService auditService,
      ClaimMapper claimMapper) {
    this.claimRepository = claimRepository;
    this.userRepository = userRepository;
    this.routingPolicy = routingPolicy;
    this.auditService = auditService;
    this.claimMapper = claimMapper;
  }

  /** Creates a new claim in DRAFT state for the given employee. */
  @Transactional
  public ClaimResponse createDraft(String employeeEmail, ClaimRequest request) {
    User employee = requireUser(employeeEmail);
    ExpenseClaim claim =
        new ExpenseClaim(generateReference(), employee, request.title(), request.justification());
    if (request.currency() != null && !request.currency().isBlank()) {
      claim.setCurrency(request.currency());
    }
    claim.replaceItems(toItems(request.items()));
    ExpenseClaim saved = claimRepository.save(claim);
    auditService.record(
        saved.getId(), employeeEmail, "CLAIM_CREATED", "Draft created: " + saved.getReference());
    return claimMapper.toResponse(saved);
  }

  /** Replaces the content of a DRAFT claim owned by the caller. */
  @Transactional
  public ClaimResponse edit(Long claimId, String actorEmail, ClaimRequest request) {
    ExpenseClaim claim = requireClaim(claimId);
    requireOwner(claim, actorEmail);

    if (!claim.getStatus().isEditableByOwner()) {
      throw new WorkflowViolationException(
          "Claim in state " + claim.getStatus() + " can no longer be edited");
    }

    claim.setTitle(request.title());
    claim.setJustification(request.justification());
    if (request.currency() != null && !request.currency().isBlank()) {
      claim.setCurrency(request.currency());
    }
    claim.replaceItems(toItems(request.items()));
    claim.touch();

    auditService.record(claimId, actorEmail, "CLAIM_EDITED", "Draft content replaced");
    return claimMapper.toResponse(claim);
  }

  /** Submits a DRAFT claim into the approval workflow. */
  @Transactional
  public ClaimResponse submit(Long claimId, String actorEmail) {
    ExpenseClaim claim = requireClaim(claimId);
    requireOwner(claim, actorEmail);

    if (!claim.getStatus().canTransitionTo(ClaimStatus.SUBMITTED)) {
      throw new WorkflowViolationException(
          "Claim in state " + claim.getStatus() + " cannot be submitted");
    }
    if (claim.hasNoItems()) {
      throw new WorkflowViolationException("A claim needs at least one expense item");
    }

    claim.recalculateTotal();
    routingPolicy.buildChain(claim.getTotalAmount()).forEach(claim::addApprovalStep);
    claim.setStatus(ClaimStatus.SUBMITTED);
    claim.setSubmittedAt(Instant.now());
    claim.touch();

    auditService.record(
        claimId,
        actorEmail,
        "CLAIM_SUBMITTED",
        "Submitted for approval, total " + claim.getTotalAmount() + " " + claim.getCurrency());
    return claimMapper.toResponse(claim);
  }

  /** Cancels a claim that has not yet been decided. */
  @Transactional
  public ClaimResponse cancel(Long claimId, String actorEmail, String actorRole) {
    ExpenseClaim claim = requireClaim(claimId);

    boolean isOwner = claim.getEmployee().getEmail().equalsIgnoreCase(actorEmail);
    boolean isAdmin = Role.ADMIN.name().equals(actorRole);
    if (!isOwner && !isAdmin) {
      throw new AccessDeniedForClaimException("Only the claim owner or an admin may cancel it");
    }
    if (claim.getStatus().isTerminal()) {
      throw new WorkflowViolationException(
          "Claim in terminal state " + claim.getStatus() + " cannot be cancelled");
    }
    if (!claim.getStatus().isCancellableByOwner() && !isAdmin) {
      throw new WorkflowViolationException(
          "Claim in state " + claim.getStatus() + " can no longer be cancelled");
    }

    claim.setStatus(ClaimStatus.CANCELLED);
    claim.setDecidedAt(Instant.now());
    claim.touch();

    auditService.record(claimId, actorEmail, "CLAIM_CANCELLED", "Claim cancelled");
    return claimMapper.toResponse(claim);
  }

  /** Returns a claim the caller is entitled to see, including its approval trail. */
  @Transactional(readOnly = true)
  public ClaimResponse getVisibleClaim(Long claimId, String actorEmail, String actorRole) {
    ExpenseClaim claim = requireClaim(claimId);
    if (!canView(claim, actorEmail, actorRole)) {
      throw new AccessDeniedForClaimException("You are not entitled to view this claim");
    }
    return claimMapper.toResponse(claim);
  }

  /** Lists the caller's own claims. */
  @Transactional(readOnly = true)
  public List<ClaimSummaryResponse> listOwnClaims(
      String actorEmail, ClaimStatus status, Pageable pageable) {
    User user = requireUser(actorEmail);
    if (status == null) {
      return claimRepository
          .findByEmployeeIdOrderByCreatedAtDesc(user.getId(), pageable)
          .map(claimMapper::toSummary)
          .getContent();
    }
    return claimRepository
        .findByEmployeeIdAndStatusOrderByCreatedAtDesc(user.getId(), status, pageable)
        .map(claimMapper::toSummary)
        .getContent();
  }

  /** Lists every claim — finance and admin only. */
  @Transactional(readOnly = true)
  public List<ClaimSummaryResponse> listAllClaims(ClaimStatus status, Pageable pageable) {
    List<ClaimStatus> statuses = status == null ? List.of(ClaimStatus.values()) : List.of(status);
    return claimRepository
        .findByStatusInOrderByCreatedAtDesc(statuses, pageable)
        .map(claimMapper::toSummary)
        .getContent();
  }

  /** True when the actor may view the claim under the RBAC rules. */
  public boolean canView(ExpenseClaim claim, String actorEmail, String actorRole) {
    if (claim.getEmployee().getEmail().equalsIgnoreCase(actorEmail)) {
      return true;
    }
    if (Role.ADMIN.name().equals(actorRole) || Role.FINANCE.name().equals(actorRole)) {
      return true;
    }
    if (Role.MANAGER.name().equals(actorRole)) {
      User manager = claim.getEmployee().getManager();
      return manager != null && manager.getEmail().equalsIgnoreCase(actorEmail);
    }
    return false;
  }

  private List<ExpenseItem> toItems(List<ItemRequest> requests) {
    return requests.stream()
        .map(
            item ->
                new ExpenseItem(
                    item.category(),
                    item.description(),
                    item.amount(),
                    item.spentOn(),
                    item.receiptReference()))
        .toList();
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

  private void requireOwner(ExpenseClaim claim, String actorEmail) {
    if (!claim.getEmployee().getEmail().equalsIgnoreCase(actorEmail)) {
      throw new AccessDeniedForClaimException("Only the claim owner may perform this action");
    }
  }

  private String generateReference() {
    return "EXP-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
  }
}
