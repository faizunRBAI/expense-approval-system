package com.enterprise.expense.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Issues and validates HS256 JSON Web Tokens.
 *
 * <p>Declared final: the constructor validates its input and throws on a weak signing key, and a
 * final class cannot be subclassed to observe a partially constructed instance.
 */
@Service
public final class JwtService {

  private static final int MIN_KEY_LENGTH_BYTES = 32;

  private final SecretKey signingKey;
  private final long expirySeconds;
  private final String issuer;

  public JwtService(
      @Value("${app.jwt.secret}") String secret,
      @Value("${app.jwt.expiry-seconds:3600}") long expirySeconds,
      @Value("${app.jwt.issuer:expense-approval-system}") String issuer) {
    byte[] keyBytes = secret.getBytes(StandardCharsets.UTF_8);
    if (keyBytes.length < MIN_KEY_LENGTH_BYTES) {
      throw new IllegalStateException(
          "app.jwt.secret must be at least 32 characters for HS256 signing");
    }
    this.signingKey = Keys.hmacShaKeyFor(keyBytes);
    this.expirySeconds = expirySeconds;
    this.issuer = issuer;
  }

  /** Issues a signed token for the given subject and role. */
  public String issueToken(String subject, String role, Long userId) {
    Instant now = Instant.now();
    return Jwts.builder()
        .subject(subject)
        .issuer(issuer)
        .claim("role", role)
        .claim("uid", userId)
        .issuedAt(Date.from(now))
        .expiration(Date.from(now.plusSeconds(expirySeconds)))
        .signWith(signingKey)
        .compact();
  }

  /** Parses and validates a token, returning its claims when valid. */
  public Optional<Claims> parse(String token) {
    try {
      Claims claims =
          Jwts.parser()
              .verifyWith(signingKey)
              .requireIssuer(issuer)
              .build()
              .parseSignedClaims(token)
              .getPayload();
      return Optional.of(claims);
    } catch (JwtException | IllegalArgumentException ex) {
      return Optional.empty();
    }
  }

  public long getExpirySeconds() {
    return expirySeconds;
  }
}
