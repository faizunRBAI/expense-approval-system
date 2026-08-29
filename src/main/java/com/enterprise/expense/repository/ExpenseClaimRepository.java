package com.enterprise.expense.repository;

import com.enterprise.expense.domain.ClaimStatus;
import com.enterprise.expense.domain.ExpenseClaim;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Data access for {@link ExpenseClaim}. All queries are parameterised. */
public interface ExpenseClaimRepository extends JpaRepository<ExpenseClaim, Long> {

  Optional<ExpenseClaim> findByReference(String reference);

  Page<ExpenseClaim> findByEmployeeIdOrderByCreatedAtDesc(Long employeeId, Pageable pageable);

  Page<ExpenseClaim> findByEmployeeIdAndStatusOrderByCreatedAtDesc(
      Long employeeId, ClaimStatus status, Pageable pageable);

  Page<ExpenseClaim> findByStatusInOrderByCreatedAtDesc(
      Collection<ClaimStatus> statuses, Pageable pageable);

  @Query(
      "SELECT c FROM ExpenseClaim c WHERE c.status = :status "
          + "AND c.employee.manager.id = :managerId ORDER BY c.submittedAt ASC")
  List<ExpenseClaim> findPendingForManager(
      @Param("managerId") Long managerId, @Param("status") ClaimStatus status);

  long countByStatus(ClaimStatus status);

  long countByEmployeeIdAndStatus(Long employeeId, ClaimStatus status);

  @Query("SELECT COALESCE(SUM(c.totalAmount), 0) FROM ExpenseClaim c WHERE c.status IN :statuses")
  BigDecimal sumTotalByStatuses(@Param("statuses") Collection<ClaimStatus> statuses);

  @Query(
      "SELECT COALESCE(SUM(c.totalAmount), 0) FROM ExpenseClaim c "
          + "WHERE c.employee.id = :employeeId AND c.status IN :statuses")
  BigDecimal sumTotalByEmployeeAndStatuses(
      @Param("employeeId") Long employeeId, @Param("statuses") Collection<ClaimStatus> statuses);

  @Query(
      "SELECT i.category, COALESCE(SUM(i.amount), 0) FROM ExpenseClaim c "
          + "JOIN c.items i WHERE c.status IN :statuses GROUP BY i.category")
  List<Object[]> sumByCategory(@Param("statuses") Collection<ClaimStatus> statuses);

  @Query("SELECT c.status, COUNT(c) FROM ExpenseClaim c GROUP BY c.status")
  List<Object[]> countGroupedByStatus();
}
