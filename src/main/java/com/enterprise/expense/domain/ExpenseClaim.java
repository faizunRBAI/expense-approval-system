package com.enterprise.expense.domain;

import jakarta.persistence.CascadeType;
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
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * An expense claim submitted by an employee and routed through the approval workflow.
 *
 * <p>The child collections are {@link Set}s rather than {@link List}s so a single query may
 * fetch-join both without Hibernate's MultipleBagFetchException; ordering is applied on read.
 */
@Entity
@Table(name = "expense_claims")
public class ExpenseClaim {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "reference", nullable = false, unique = true, length = 40)
  private String reference;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "employee_id", nullable = false)
  private User employee;

  @Column(nullable = false, length = 200)
  private String title;

  @Column(length = 2000)
  private String justification;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 30)
  private ClaimStatus status = ClaimStatus.DRAFT;

  @Column(name = "total_amount", nullable = false, precision = 12, scale = 2)
  private BigDecimal totalAmount = BigDecimal.ZERO;

  @Column(nullable = false, length = 3)
  private String currency = "USD";

  @OneToMany(
      mappedBy = "claim",
      cascade = CascadeType.ALL,
      orphanRemoval = true,
      fetch = FetchType.LAZY)
  private Set<ExpenseItem> items = new LinkedHashSet<>();

  @OneToMany(
      mappedBy = "claim",
      cascade = CascadeType.ALL,
      orphanRemoval = true,
      fetch = FetchType.LAZY)
  private Set<ApprovalStep> approvalSteps = new LinkedHashSet<>();

  @Column(name = "submitted_at")
  private Instant submittedAt;

  @Column(name = "decided_at")
  private Instant decidedAt;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt = Instant.now();

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt = Instant.now();

  @Version
  @Column(nullable = false)
  private long version;

  protected ExpenseClaim() {
    // JPA
  }

  public ExpenseClaim(String reference, User employee, String title, String justification) {
    this.reference = reference;
    this.employee = employee;
    this.title = title;
    this.justification = justification;
    this.status = ClaimStatus.DRAFT;
    this.createdAt = Instant.now();
    this.updatedAt = this.createdAt;
  }

  /** Replaces all line items and recalculates the claim total. */
  public void replaceItems(List<ExpenseItem> newItems) {
    this.items.clear();
    for (ExpenseItem item : newItems) {
      item.setClaim(this);
      this.items.add(item);
    }
    recalculateTotal();
  }

  /** Recomputes the total from the current line items. */
  public void recalculateTotal() {
    this.totalAmount =
        this.items.stream()
            .map(ExpenseItem::getAmount)
            .reduce(BigDecimal.ZERO, BigDecimal::add)
            .setScale(2, RoundingMode.HALF_UP);
  }

  /** Adds an approval step to the workflow. */
  public void addApprovalStep(ApprovalStep step) {
    step.setClaim(this);
    this.approvalSteps.add(step);
  }

  public void touch() {
    this.updatedAt = Instant.now();
  }

  public Long getId() {
    return id;
  }

  public String getReference() {
    return reference;
  }

  public User getEmployee() {
    return employee;
  }

  public String getTitle() {
    return title;
  }

  public void setTitle(String title) {
    this.title = title;
  }

  public String getJustification() {
    return justification;
  }

  public void setJustification(String justification) {
    this.justification = justification;
  }

  public ClaimStatus getStatus() {
    return status;
  }

  public void setStatus(ClaimStatus status) {
    this.status = status;
  }

  public BigDecimal getTotalAmount() {
    return totalAmount;
  }

  public String getCurrency() {
    return currency;
  }

  public void setCurrency(String currency) {
    this.currency = currency;
  }

  /** Line items ordered by the date they were spent on. */
  public List<ExpenseItem> getItems() {
    return this.items.stream()
        .sorted(
            Comparator.comparing(
                ExpenseItem::getSpentOn, Comparator.nullsLast(Comparator.naturalOrder())))
        .toList();
  }

  /** Approval stages ordered by their position in the workflow. */
  public List<ApprovalStep> getApprovalSteps() {
    return this.approvalSteps.stream()
        .sorted(Comparator.comparingInt(ApprovalStep::getStageOrder))
        .toList();
  }

  /** True when the claim currently carries no line items. */
  public boolean hasNoItems() {
    return this.items.isEmpty();
  }

  public Instant getSubmittedAt() {
    return submittedAt;
  }

  public void setSubmittedAt(Instant submittedAt) {
    this.submittedAt = submittedAt;
  }

  public Instant getDecidedAt() {
    return decidedAt;
  }

  public void setDecidedAt(Instant decidedAt) {
    this.decidedAt = decidedAt;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getUpdatedAt() {
    return updatedAt;
  }

  public long getVersion() {
    return version;
  }

  /** Mutable view used internally by the workflow engine. */
  List<ApprovalStep> mutableApprovalSteps() {
    return new ArrayList<>(this.approvalSteps);
  }
}
