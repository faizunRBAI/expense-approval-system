package com.enterprise.expense.api.dto;

import com.enterprise.expense.domain.ApprovalDecision;
import com.enterprise.expense.domain.ClaimStatus;
import com.enterprise.expense.domain.ExpenseCategory;
import com.enterprise.expense.domain.Role;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Expense claim request and response payloads. */
public final class ClaimDtos {

  private ClaimDtos() {}

  /** A single line item on a claim submission. */
  public record ItemRequest(
      @NotNull ExpenseCategory category,
      @NotBlank @Size(max = 255) String description,
      @NotNull
          @DecimalMin(value = "0.01", message = "amount must be greater than zero")
          @DecimalMax(value = "1000000.00", message = "amount exceeds the per-item limit")
          @Digits(integer = 10, fraction = 2)
          BigDecimal amount,
      @NotNull @PastOrPresent LocalDate spentOn,
      @Size(max = 200) String receiptReference) {}

  /** Payload used to create or edit a claim. */
  public record ClaimRequest(
      @NotBlank @Size(max = 200) String title,
      @Size(max = 2000) String justification,
      @Pattern(regexp = "^[A-Z]{3}$", message = "currency must be a 3-letter ISO code")
          String currency,
      @NotEmpty(message = "a claim needs at least one expense item")
          @Size(max = 50, message = "a claim cannot exceed 50 items")
          @Valid
          List<ItemRequest> items) {}

  /** Approval or rejection payload. */
  public record DecisionRequest(@NotNull Boolean approve, @Size(max = 1000) String comment) {}

  /** A line item as returned by the API. */
  public record ItemResponse(
      Long id,
      ExpenseCategory category,
      String description,
      BigDecimal amount,
      LocalDate spentOn,
      String receiptReference) {}

  /** One approval stage as returned by the API. */
  public record ApprovalStepResponse(
      int stageOrder,
      Role requiredRole,
      ApprovalDecision decision,
      String decidedBy,
      Instant decidedAt,
      String comment) {}

  /** Full claim representation. */
  public record ClaimResponse(
      Long id,
      String reference,
      String title,
      String justification,
      ClaimStatus status,
      BigDecimal totalAmount,
      String currency,
      String employeeEmail,
      String employeeName,
      Instant submittedAt,
      Instant decidedAt,
      Instant createdAt,
      List<ItemResponse> items,
      List<ApprovalStepResponse> approvals) {}

  /** Compact claim representation for lists. */
  public record ClaimSummaryResponse(
      Long id,
      String reference,
      String title,
      ClaimStatus status,
      BigDecimal totalAmount,
      String currency,
      String employeeEmail,
      Instant submittedAt) {}
}
