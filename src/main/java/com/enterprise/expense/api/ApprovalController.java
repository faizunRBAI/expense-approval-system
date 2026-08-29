package com.enterprise.expense.api;

import com.enterprise.expense.api.dto.ClaimDtos.ClaimResponse;
import com.enterprise.expense.api.dto.ClaimDtos.ClaimSummaryResponse;
import com.enterprise.expense.api.dto.ClaimDtos.DecisionRequest;
import com.enterprise.expense.security.AppUserPrincipal;
import com.enterprise.expense.service.ApprovalWorkflowService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Multi-stage approval endpoints. */
@RestController
@RequestMapping("/api/v1/approvals")
@Tag(name = "Approvals", description = "Multi-stage approval workflow")
@SecurityRequirement(name = "bearerAuth")
public class ApprovalController {

  private final ApprovalWorkflowService workflowService;

  public ApprovalController(ApprovalWorkflowService workflowService) {
    this.workflowService = workflowService;
  }

  /** Lists claims awaiting the caller's decision. */
  @GetMapping("/pending")
  @PreAuthorize("hasAnyRole('MANAGER','FINANCE','ADMIN')")
  @Operation(summary = "List claims awaiting my approval")
  public ResponseEntity<List<ClaimSummaryResponse>> pending(
      @AuthenticationPrincipal AppUserPrincipal principal) {
    return ResponseEntity.ok(
        workflowService.pendingFor(principal.getUsername(), principal.getRole()));
  }

  /** Approves or rejects the current pending stage of a claim. */
  @PostMapping("/{claimId}/decision")
  @PreAuthorize("hasAnyRole('MANAGER','FINANCE','ADMIN')")
  @Operation(summary = "Approve or reject the current approval stage")
  public ResponseEntity<ClaimResponse> decide(
      @AuthenticationPrincipal AppUserPrincipal principal,
      @PathVariable Long claimId,
      @Valid @RequestBody DecisionRequest request) {
    return ResponseEntity.ok(
        workflowService.decide(
            claimId, principal.getUsername(), request.approve(), request.comment()));
  }

  /** Marks a fully approved claim as reimbursed. */
  @PostMapping("/{claimId}/reimburse")
  @PreAuthorize("hasAnyRole('FINANCE','ADMIN')")
  @Operation(summary = "Record reimbursement of an approved claim")
  public ResponseEntity<ClaimResponse> reimburse(
      @AuthenticationPrincipal AppUserPrincipal principal, @PathVariable Long claimId) {
    return ResponseEntity.ok(workflowService.markReimbursed(claimId, principal.getUsername()));
  }
}
