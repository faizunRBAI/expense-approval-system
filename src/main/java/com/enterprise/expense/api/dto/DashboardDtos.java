package com.enterprise.expense.api.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** Dashboard aggregation payloads. */
public final class DashboardDtos {

  private DashboardDtos() {}

  /** Aggregated totals per expense category. */
  public record CategoryTotal(String category, BigDecimal total) {}

  /** Summary shown on the dashboard, scoped to the caller's role. */
  public record DashboardSummary(
      String scope,
      long totalClaims,
      Map<String, Long> claimsByStatus,
      BigDecimal totalApprovedAmount,
      BigDecimal totalPendingAmount,
      long awaitingMyAction,
      List<CategoryTotal> spendByCategory,
      List<ClaimDtos.ClaimSummaryResponse> recentClaims) {}
}
