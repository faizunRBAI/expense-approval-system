package com.enterprise.expense.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * One stage of the multi-stage approval workflow attached to a claim.
 *
 * <p>Identity is deliberately left as Java's default (object identity). Within a persistence
 * context Hibernate guarantees one instance per row, which is exactly the semantics a set of
 * managed entities needs; a natural-key equals would break for unsaved instances with no id yet.
 */
@Entity
@Table(name = "approval_steps")
public class ApprovalStep {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "claim_id", nullable = false)
  private ExpenseClaim claim;

  @Column(name = "stage_order", nullable = false)
  private int stageOrder;

  @Enumerated(EnumType.STRING)
  @Column(name = "required_role", nullable = false, length = 20)
  private Role requiredRole;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private ApprovalDecision decision = ApprovalDecision.PENDING;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "decided_by_id")
  private User decidedBy;

  @Column(name = "decided_at")
  private Instant decidedAt;

  @Column(length = 1000)
  private String comment;

  protected ApprovalStep() {
    // JPA
  }

  public ApprovalStep(int stageOrder, Role requiredRole) {
    this.stageOrder = stageOrder;
    this.requiredRole = requiredRole;
    this.decision = ApprovalDecision.PENDING;
  }

  /** Records a decision on this step. */
  public void decide(ApprovalDecision newDecision, User actor, String decisionComment) {
    this.decision = newDecision;
    this.decidedBy = actor;
    this.decidedAt = Instant.now();
    this.comment = decisionComment;
  }

  public boolean isPending() {
    return this.decision == ApprovalDecision.PENDING;
  }

  public Long getId() {
    return id;
  }

  public ExpenseClaim getClaim() {
    return claim;
  }

  public void setClaim(ExpenseClaim claim) {
    this.claim = claim;
  }

  public int getStageOrder() {
    return stageOrder;
  }

  public Role getRequiredRole() {
    return requiredRole;
  }

  public ApprovalDecision getDecision() {
    return decision;
  }

  public User getDecidedBy() {
    return decidedBy;
  }

  public Instant getDecidedAt() {
    return decidedAt;
  }

  public String getComment() {
    return comment;
  }
}
