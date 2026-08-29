package com.enterprise.expense.api;

import com.enterprise.expense.api.dto.DashboardDtos.DashboardSummary;
import com.enterprise.expense.security.AppUserPrincipal;
import com.enterprise.expense.service.DashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Dashboard summary endpoints. */
@RestController
@RequestMapping("/api/v1/dashboard")
@Tag(name = "Dashboard", description = "Role-scoped expense summaries")
@SecurityRequirement(name = "bearerAuth")
public class DashboardController {

  private final DashboardService dashboardService;

  public DashboardController(DashboardService dashboardService) {
    this.dashboardService = dashboardService;
  }

  /** Returns the dashboard summary for the caller. */
  @GetMapping("/summary")
  @Operation(summary = "Expense summary scoped to my role")
  public ResponseEntity<DashboardSummary> summary(
      @AuthenticationPrincipal AppUserPrincipal principal) {
    return ResponseEntity.ok(
        dashboardService.summaryFor(principal.getUsername(), principal.getRole()));
  }
}
