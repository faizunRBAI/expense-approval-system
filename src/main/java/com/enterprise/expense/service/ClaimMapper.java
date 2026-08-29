package com.enterprise.expense.service;

import com.enterprise.expense.api.dto.ClaimDtos.ApprovalStepResponse;
import com.enterprise.expense.api.dto.ClaimDtos.ClaimResponse;
import com.enterprise.expense.api.dto.ClaimDtos.ClaimSummaryResponse;
import com.enterprise.expense.api.dto.ClaimDtos.ItemResponse;
import com.enterprise.expense.domain.ExpenseClaim;
import java.util.List;
import org.springframework.stereotype.Component;

/** Converts domain entities into API representations. */
@Component
public class ClaimMapper {

  /** Maps a claim to its full API representation. */
  public ClaimResponse toResponse(ExpenseClaim claim) {
    List<ItemResponse> items =
        claim.getItems().stream()
            .map(
                item ->
                    new ItemResponse(
                        item.getId(),
                        item.getCategory(),
                        item.getDescription(),
                        item.getAmount(),
                        item.getSpentOn(),
                        item.getReceiptReference()))
            .toList();

    List<ApprovalStepResponse> approvals =
        claim.getApprovalSteps().stream()
            .map(
                step ->
                    new ApprovalStepResponse(
                        step.getStageOrder(),
                        step.getRequiredRole(),
                        step.getDecision(),
                        step.getDecidedBy() == null ? null : step.getDecidedBy().getEmail(),
                        step.getDecidedAt(),
                        step.getComment()))
            .toList();

    return new ClaimResponse(
        claim.getId(),
        claim.getReference(),
        claim.getTitle(),
        claim.getJustification(),
        claim.getStatus(),
        claim.getTotalAmount(),
        claim.getCurrency(),
        claim.getEmployee().getEmail(),
        claim.getEmployee().getFullName(),
        claim.getSubmittedAt(),
        claim.getDecidedAt(),
        claim.getCreatedAt(),
        items,
        approvals);
  }

  /** Maps a claim to its compact list representation. */
  public ClaimSummaryResponse toSummary(ExpenseClaim claim) {
    return new ClaimSummaryResponse(
        claim.getId(),
        claim.getReference(),
        claim.getTitle(),
        claim.getStatus(),
        claim.getTotalAmount(),
        claim.getCurrency(),
        claim.getEmployee().getEmail(),
        claim.getSubmittedAt());
  }
}
