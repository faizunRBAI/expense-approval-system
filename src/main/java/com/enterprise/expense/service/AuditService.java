package com.enterprise.expense.service;

import com.enterprise.expense.domain.AuditEvent;
import com.enterprise.expense.repository.AuditEventRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Records an immutable trail of state-changing actions. */
@Service
public class AuditService {

  private final AuditEventRepository auditEventRepository;

  public AuditService(AuditEventRepository auditEventRepository) {
    this.auditEventRepository = auditEventRepository;
  }

  /** Appends an audit entry. */
  @Transactional
  public void record(Long claimId, String actorEmail, String action, String detail) {
    auditEventRepository.save(new AuditEvent(claimId, actorEmail, action, detail));
  }

  /** Returns the audit trail of a claim in chronological order. */
  @Transactional(readOnly = true)
  public List<AuditEvent> trailFor(Long claimId) {
    return auditEventRepository.findByClaimIdOrderByOccurredAtAsc(claimId);
  }
}
