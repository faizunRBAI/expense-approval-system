package com.enterprise.expense.repository;

import com.enterprise.expense.domain.AuditEvent;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** Data access for {@link AuditEvent}. */
public interface AuditEventRepository extends JpaRepository<AuditEvent, Long> {

  List<AuditEvent> findByClaimIdOrderByOccurredAtAsc(Long claimId);
}
