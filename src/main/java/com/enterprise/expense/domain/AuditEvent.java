package com.enterprise.expense.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** Immutable audit record of a state-changing action. */
@Entity
@Table(name = "audit_events")
public class AuditEvent {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "claim_id")
  private Long claimId;

  @Column(name = "actor_email", nullable = false, length = 180)
  private String actorEmail;

  @Column(nullable = false, length = 60)
  private String action;

  @Column(length = 1000)
  private String detail;

  @Column(name = "occurred_at", nullable = false)
  private Instant occurredAt = Instant.now();

  protected AuditEvent() {
    // JPA
  }

  public AuditEvent(Long claimId, String actorEmail, String action, String detail) {
    this.claimId = claimId;
    this.actorEmail = actorEmail;
    this.action = action;
    this.detail = detail;
    this.occurredAt = Instant.now();
  }

  public Long getId() {
    return id;
  }

  public Long getClaimId() {
    return claimId;
  }

  public String getActorEmail() {
    return actorEmail;
  }

  public String getAction() {
    return action;
  }

  public String getDetail() {
    return detail;
  }

  public Instant getOccurredAt() {
    return occurredAt;
  }
}
