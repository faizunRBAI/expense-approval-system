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
import java.math.BigDecimal;
import java.time.LocalDate;

/** A single line item belonging to an expense claim. */
@Entity
@Table(name = "expense_items")
public class ExpenseItem {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "claim_id", nullable = false)
  private ExpenseClaim claim;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 30)
  private ExpenseCategory category;

  @Column(nullable = false, length = 255)
  private String description;

  @Column(nullable = false, precision = 12, scale = 2)
  private BigDecimal amount;

  @Column(name = "spent_on", nullable = false)
  private LocalDate spentOn;

  @Column(name = "receipt_reference", length = 200)
  private String receiptReference;

  protected ExpenseItem() {
    // JPA
  }

  public ExpenseItem(
      ExpenseCategory category,
      String description,
      BigDecimal amount,
      LocalDate spentOn,
      String receiptReference) {
    this.category = category;
    this.description = description;
    this.amount = amount;
    this.spentOn = spentOn;
    this.receiptReference = receiptReference;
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

  public ExpenseCategory getCategory() {
    return category;
  }

  public String getDescription() {
    return description;
  }

  public BigDecimal getAmount() {
    return amount;
  }

  public LocalDate getSpentOn() {
    return spentOn;
  }

  public String getReceiptReference() {
    return receiptReference;
  }
}
