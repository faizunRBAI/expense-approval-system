package com.enterprise.expense.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.jsonwebtoken.Claims;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for JWT issuing and validation.
 *
 * <p>Signing keys are generated per run rather than pinned as literals — nothing here is a real
 * credential and none of it is reused outside this test class.
 */
@Tag("unit")
class JwtServiceTest {

  private static final String ISSUER = "expense-approval-system";

  /** Generates a random HS256-length signing key for a single test. */
  private static String signingKey() {
    return (UUID.randomUUID() + "-" + UUID.randomUUID()).replace("-", "");
  }

  private final String key = signingKey();
  private final JwtService jwtService = new JwtService(key, 3600, ISSUER);

  @Test
  @DisplayName("a freshly issued token parses back to its claims")
  void roundTrip() {
    String token = jwtService.issueToken("employee@enterprise.test", "EMPLOYEE", 42L);

    Optional<Claims> claims = jwtService.parse(token);

    assertThat(claims).isPresent();
    assertThat(claims.get().getSubject()).isEqualTo("employee@enterprise.test");
    assertThat(claims.get().get("role", String.class)).isEqualTo("EMPLOYEE");
    assertThat(claims.get().get("uid", Number.class).longValue()).isEqualTo(42L);
  }

  @Test
  @DisplayName("a token signed with another key is rejected")
  void foreignSignatureRejected() {
    JwtService attacker = new JwtService(signingKey(), 3600, ISSUER);
    String forged = attacker.issueToken("admin@enterprise.test", "ADMIN", 1L);

    assertThat(jwtService.parse(forged)).isEmpty();
  }

  @Test
  @DisplayName("a token from another issuer is rejected")
  void foreignIssuerRejected() {
    JwtService otherIssuer = new JwtService(key, 3600, "some-other-system");
    String token = otherIssuer.issueToken("admin@enterprise.test", "ADMIN", 1L);

    assertThat(jwtService.parse(token)).isEmpty();
  }

  @Test
  @DisplayName("an expired token is rejected")
  void expiredTokenRejected() {
    JwtService shortLived = new JwtService(key, -60, ISSUER);
    String token = shortLived.issueToken("employee@enterprise.test", "EMPLOYEE", 7L);

    assertThat(jwtService.parse(token)).isEmpty();
  }

  @Test
  @DisplayName("garbage input is rejected without throwing")
  void malformedTokenRejected() {
    assertThat(jwtService.parse("not-a-jwt")).isEmpty();
    assertThat(jwtService.parse("")).isEmpty();
  }

  @Test
  @DisplayName("a signing key shorter than the HS256 minimum is refused")
  void weakKeyRefused() {
    assertThatThrownBy(() -> new JwtService("tooshort", 3600, ISSUER))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("at least 32 characters");
  }
}
