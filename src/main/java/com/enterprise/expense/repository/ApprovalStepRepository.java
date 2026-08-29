package com.enterprise.expense.repository;

import com.enterprise.expense.domain.ApprovalStep;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** Data access for {@link ApprovalStep}. */
public interface ApprovalStepRepository extends JpaRepository<ApprovalStep, Long> {

  List<ApprovalStep> findByClaimIdOrderByStageOrderAsc(Long claimId);
}
