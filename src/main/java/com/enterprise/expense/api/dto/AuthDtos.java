package com.enterprise.expense.api.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Authentication request and response payloads. */
public final class AuthDtos {

  private AuthDtos() {}

  /** Credentials submitted at login. */
  public record LoginRequest(
      @NotBlank @Email @Size(max = 180) String email,
      @NotBlank @Size(min = 8, max = 128) String password) {}

  /** Issued token and principal metadata. */
  public record LoginResponse(
      String token,
      String tokenType,
      long expiresInSeconds,
      String email,
      String role,
      String fullName) {}
}
