package com.enterprise.expense.api;

import com.enterprise.expense.domain.AuditEvent;
import com.enterprise.expense.domain.User;
import com.enterprise.expense.repository.UserRepository;
import com.enterprise.expense.service.AuditService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Administrative endpoints. Restricted to the ADMIN role. */
@RestController
@RequestMapping("/api/v1/admin")
@Tag(name = "Administration", description = "User directory and audit trail (ADMIN only)")
@SecurityRequirement(name = "bearerAuth")
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {

  private final UserRepository userRepository;
  private final AuditService auditService;

  public AdminController(UserRepository userRepository, AuditService auditService) {
    this.userRepository = userRepository;
    this.auditService = auditService;
  }

  /** A user as exposed by the admin directory. */
  public record UserView(
      Long id, String email, String fullName, String role, String department, boolean enabled) {}

  /** An audit entry as exposed by the admin API. */
  public record AuditView(
      Long id, Long claimId, String actorEmail, String action, String detail, Instant occurredAt) {}

  /** Lists all users in the directory. */
  @GetMapping("/users")
  @Operation(summary = "List all users")
  public ResponseEntity<List<UserView>> users() {
    List<UserView> body =
        userRepository.findAll().stream()
            .map(
                (User user) ->
                    new UserView(
                        user.getId(),
                        user.getEmail(),
                        user.getFullName(),
                        user.getRole().name(),
                        user.getDepartment(),
                        user.isEnabled()))
            .toList();
    return ResponseEntity.ok(body);
  }

  /** Returns the audit trail of a claim. */
  @GetMapping("/claims/{claimId}/audit")
  @Operation(summary = "Audit trail of a claim")
  public ResponseEntity<List<AuditView>> audit(@PathVariable Long claimId) {
    List<AuditView> body =
        auditService.trailFor(claimId).stream()
            .map(
                (AuditEvent event) ->
                    new AuditView(
                        event.getId(),
                        event.getClaimId(),
                        event.getActorEmail(),
                        event.getAction(),
                        event.getDetail(),
                        event.getOccurredAt()))
            .toList();
    return ResponseEntity.ok(body);
  }
}
