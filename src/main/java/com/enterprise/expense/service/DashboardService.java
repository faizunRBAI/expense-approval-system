package com.enterprise.expense.service;

import com.enterprise.expense.api.dto.ClaimDtos.ClaimSummaryResponse;
import com.enterprise.expense.api.dto.DashboardDtos.CategoryTotal;
import com.enterprise.expense.api.dto.DashboardDtos.DashboardSummary;
import com.enterprise.expense.domain.ClaimStatus;
import com.enterprise.expense.domain.ExpenseCategory;
import com.enterprise.expense.domain.Role;
import com.enterprise.expense.repository.ExpenseClaimRepository;
import com.enterprise.expense.repository.UserRepository;
import com.enterprise.expense.service.exception.NotFoundException;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Builds the role-scoped dashboard summary. */
@Service
public class DashboardService {

  private static final List<ClaimStatus> APPROVED_STATES =
      List.of(ClaimStatus.FINANCE_APPROVED, ClaimStatus.REIMBURSED);
  private static final List<ClaimStatus> PENDING_STATES =
      List.of(ClaimStatus.SUBMITTED, ClaimStatus.MANAGER_APPROVED);

  private final ExpenseClaimRepository claimRepository;
  private final UserRepository userRepository;
  private final ApprovalWorkflowService workflowService;
  private final ClaimMapper claimMapper;

  public DashboardService(
      ExpenseClaimRepository claimRepository,
      UserRepository userRepository,
      ApprovalWorkflowService workflowService,
      ClaimMapper claimMapper) {
    this.claimRepository = claimRepository;
    this.userRepository = userRepository;
    this.workflowService = workflowService;
    this.claimMapper = claimMapper;
  }

  /** Produces the dashboard summary appropriate for the caller's role. */
  @Transactional(readOnly = true)
  public DashboardSummary summaryFor(String actorEmail, String actorRole) {
    boolean orgWide = Role.FINANCE.name().equals(actorRole) || Role.ADMIN.name().equals(actorRole);
    return orgWide
        ? buildOrgWideSummary(actorEmail, actorRole)
        : buildPersonalSummary(actorEmail, actorRole);
  }

  private DashboardSummary buildOrgWideSummary(String actorEmail, String actorRole) {
    Map<String, Long> byStatus = statusCounts();
    long total = byStatus.values().stream().mapToLong(Long::longValue).sum();
    BigDecimal approved = claimRepository.sumTotalByStatuses(APPROVED_STATES);
    BigDecimal pending = claimRepository.sumTotalByStatuses(PENDING_STATES);

    List<ClaimSummaryResponse> recent =
        claimRepository
            .findByStatusInOrderByCreatedAtDesc(
                List.of(ClaimStatus.values()), PageRequest.of(0, 10))
            .map(claimMapper::toSummary)
            .getContent();

    return new DashboardSummary(
        "ORGANISATION",
        total,
        byStatus,
        approved,
        pending,
        workflowService.pendingCountFor(actorEmail, actorRole),
        spendByCategory(),
        recent);
  }

  private DashboardSummary buildPersonalSummary(String actorEmail, String actorRole) {
    Long employeeId =
        userRepository
            .findByEmailIgnoreCase(actorEmail)
            .orElseThrow(() -> new NotFoundException("No user with email " + actorEmail))
            .getId();

    Map<String, Long> byStatus = new LinkedHashMap<>();
    long total = 0;
    for (ClaimStatus status : ClaimStatus.values()) {
      long count = claimRepository.countByEmployeeIdAndStatus(employeeId, status);
      byStatus.put(status.name(), count);
      total += count;
    }

    BigDecimal approved =
        claimRepository.sumTotalByEmployeeAndStatuses(employeeId, APPROVED_STATES);
    BigDecimal pending = claimRepository.sumTotalByEmployeeAndStatuses(employeeId, PENDING_STATES);

    List<ClaimSummaryResponse> recent =
        claimRepository
            .findByEmployeeIdOrderByCreatedAtDesc(employeeId, PageRequest.of(0, 10))
            .map(claimMapper::toSummary)
            .getContent();

    return new DashboardSummary(
        Role.MANAGER.name().equals(actorRole) ? "TEAM" : "PERSONAL",
        total,
        byStatus,
        approved,
        pending,
        workflowService.pendingCountFor(actorEmail, actorRole),
        List.of(),
        recent);
  }

  private Map<String, Long> statusCounts() {
    Map<String, Long> counts = new LinkedHashMap<>();
    for (ClaimStatus status : ClaimStatus.values()) {
      counts.put(status.name(), 0L);
    }
    for (Object[] row : claimRepository.countGroupedByStatus()) {
      ClaimStatus status = (ClaimStatus) row[0];
      Number count = (Number) row[1];
      counts.put(status.name(), count.longValue());
    }
    return counts;
  }

  private List<CategoryTotal> spendByCategory() {
    return claimRepository.sumByCategory(APPROVED_STATES).stream()
        .map(
            row -> {
              ExpenseCategory category = (ExpenseCategory) row[0];
              BigDecimal amount = (BigDecimal) row[1];
              return new CategoryTotal(category.name(), amount);
            })
        .toList();
  }
}
