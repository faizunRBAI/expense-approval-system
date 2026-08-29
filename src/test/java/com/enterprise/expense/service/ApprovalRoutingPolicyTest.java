package com.enterprise.expense.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.enterprise.expense.domain.ApprovalStep;
import com.enterprise.expense.domain.Role;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Unit tests for threshold-based approval routing. */
@Tag("unit")
class ApprovalRoutingPolicyTest {

  private final ApprovalRoutingPolicy policy = new ApprovalRoutingPolicy(new BigDecimal("500.00"));

  @Test
  @DisplayName("small claims need manager approval only")
  void belowThreshold() {
    List<ApprovalStep> chain = policy.buildChain(new BigDecimal("499.99"));
    assertThat(chain).hasSize(1);
    assertThat(chain.get(0).getRequiredRole()).isEqualTo(Role.MANAGER);
    assertThat(chain.get(0).getStageOrder()).isEqualTo(1);
  }

  @Test
  @DisplayName("claims at the threshold also need finance approval")
  void atThreshold() {
    List<ApprovalStep> chain = policy.buildChain(new BigDecimal("500.00"));
    assertThat(chain).hasSize(2);
    assertThat(chain.get(0).getRequiredRole()).isEqualTo(Role.MANAGER);
    assertThat(chain.get(1).getRequiredRole()).isEqualTo(Role.FINANCE);
    assertThat(chain.get(1).getStageOrder()).isEqualTo(2);
  }

  @Test
  @DisplayName("large claims need the full chain")
  void aboveThreshold() {
    assertThat(policy.requiresFinance(new BigDecimal("10000.00"))).isTrue();
    assertThat(policy.buildChain(new BigDecimal("10000.00"))).hasSize(2);
  }

  @Test
  @DisplayName("a null total never routes to finance")
  void nullTotal() {
    assertThat(policy.requiresFinance(null)).isFalse();
  }
}
