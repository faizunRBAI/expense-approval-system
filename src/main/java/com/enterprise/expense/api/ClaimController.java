package com.enterprise.expense.api;

import com.enterprise.expense.api.dto.ClaimDtos.ClaimRequest;
import com.enterprise.expense.api.dto.ClaimDtos.ClaimResponse;
import com.enterprise.expense.api.dto.ClaimDtos.ClaimSummaryResponse;
import com.enterprise.expense.domain.ClaimStatus;
import com.enterprise.expense.security.AppUserPrincipal;
import com.enterprise.expense.service.ExpenseClaimService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Expense claim lifecycle endpoints. */
@RestController
@RequestMapping("/api/v1/claims")
@Tag(name = "Expense Claims", description = "Submit, edit, cancel and track expense claims")
@SecurityRequirement(name = "bearerAuth")
public class ClaimController {

  private static final int MAX_PAGE_SIZE = 100;

  private final ExpenseClaimService claimService;

  public ClaimController(ExpenseClaimService claimService) {
    this.claimService = claimService;
  }

  /** Creates a new draft claim. */
  @PostMapping
  @PreAuthorize("hasAnyRole('EMPLOYEE','MANAGER','FINANCE','ADMIN')")
  @Operation(summary = "Create a draft expense claim")
  public ResponseEntity<ClaimResponse> create(
      @AuthenticationPrincipal AppUserPrincipal principal,
      @Valid @RequestBody ClaimRequest request) {
    ClaimResponse body = claimService.createDraft(principal.getUsername(), request);
    return ResponseEntity.status(HttpStatus.CREATED).body(body);
  }

  /** Replaces the content of a draft claim. */
  @PutMapping("/{id}")
  @PreAuthorize("hasAnyRole('EMPLOYEE','MANAGER','FINANCE','ADMIN')")
  @Operation(summary = "Edit a draft expense claim")
  public ResponseEntity<ClaimResponse> edit(
      @AuthenticationPrincipal AppUserPrincipal principal,
      @PathVariable Long id,
      @Valid @RequestBody ClaimRequest request) {
    return ResponseEntity.ok(claimService.edit(id, principal.getUsername(), request));
  }

  /** Submits a draft claim into the approval workflow. */
  @PostMapping("/{id}/submit")
  @PreAuthorize("hasAnyRole('EMPLOYEE','MANAGER','FINANCE','ADMIN')")
  @Operation(summary = "Submit a claim for approval")
  public ResponseEntity<ClaimResponse> submit(
      @AuthenticationPrincipal AppUserPrincipal principal, @PathVariable Long id) {
    return ResponseEntity.ok(claimService.submit(id, principal.getUsername()));
  }

  /** Cancels a claim that has not been decided yet. */
  @PostMapping("/{id}/cancel")
  @PreAuthorize("hasAnyRole('EMPLOYEE','MANAGER','FINANCE','ADMIN')")
  @Operation(summary = "Cancel a claim")
  public ResponseEntity<ClaimResponse> cancel(
      @AuthenticationPrincipal AppUserPrincipal principal, @PathVariable Long id) {
    return ResponseEntity.ok(claimService.cancel(id, principal.getUsername(), principal.getRole()));
  }

  /** Returns a single claim the caller is entitled to see. */
  @GetMapping("/{id}")
  @Operation(summary = "Track a single claim, including its approval trail")
  public ResponseEntity<ClaimResponse> get(
      @AuthenticationPrincipal AppUserPrincipal principal, @PathVariable Long id) {
    return ResponseEntity.ok(
        claimService.getVisibleClaim(id, principal.getUsername(), principal.getRole()));
  }

  /** Lists the caller's own claims. */
  @GetMapping
  @Operation(summary = "List my claims")
  public ResponseEntity<List<ClaimSummaryResponse>> listMine(
      @AuthenticationPrincipal AppUserPrincipal principal,
      @RequestParam(required = false) ClaimStatus status,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return ResponseEntity.ok(
        claimService.listOwnClaims(
            principal.getUsername(), status, PageRequest.of(page, Math.min(size, MAX_PAGE_SIZE))));
  }

  /** Lists every claim in the organisation. */
  @GetMapping("/all")
  @PreAuthorize("hasAnyRole('FINANCE','ADMIN')")
  @Operation(summary = "List all claims (finance and admin only)")
  public ResponseEntity<List<ClaimSummaryResponse>> listAll(
      @RequestParam(required = false) ClaimStatus status,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return ResponseEntity.ok(
        claimService.listAllClaims(status, PageRequest.of(page, Math.min(size, MAX_PAGE_SIZE))));
  }
}
