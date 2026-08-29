package com.enterprise.expense.service;

import com.enterprise.expense.domain.ApprovalStep;
import com.enterprise.expense.domain.Role;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Decides which approval stages a claim must pass through.
 *
 * <p>Every claim requires manager approval. Claims at or above the finance threshold additionally
 * require finance approval before reimbursement.
 */
@Component
public class ApprovalRoutingPolicy {

  private final BigDecimal financeThreshold;

  public ApprovalRoutingPolicy(
      @Value("${app.approval.finance-threshold:500.00}") BigDecimal financeThreshold) {
    this.financeThreshold = financeThreshold;
  }

  /** Builds the ordered approval chain for a claim of the given total. */
  public List<ApprovalStep> buildChain(BigDecimal totalAmount) {
    List<ApprovalStep> steps = new ArrayList<>();
    steps.add(new ApprovalStep(1, Role.MANAGER));
    if (requiresFinance(totalAmount)) {
      steps.add(new ApprovalStep(2, Role.FINANCE));
    }
    return steps;
  }

  /** True when the amount reaches the finance review threshold. */
  public boolean requiresFinance(BigDecimal totalAmount) {
    return totalAmount != null && totalAmount.compareTo(financeThreshold) >= 0;
  }

  public BigDecimal getFinanceThreshold() {
    return financeThreshold;
  }
}
