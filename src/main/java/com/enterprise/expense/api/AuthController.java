package com.enterprise.expense.api;

import com.enterprise.expense.api.dto.AuthDtos.LoginRequest;
import com.enterprise.expense.api.dto.AuthDtos.LoginResponse;
import com.enterprise.expense.domain.User;
import com.enterprise.expense.repository.UserRepository;
import com.enterprise.expense.security.JwtService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Authentication endpoints. */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication", description = "Obtain a JWT for subsequent API calls")
public class AuthController {

  private final AuthenticationManager authenticationManager;
  private final UserRepository userRepository;
  private final JwtService jwtService;

  public AuthController(
      AuthenticationManager authenticationManager,
      UserRepository userRepository,
      JwtService jwtService) {
    this.authenticationManager = authenticationManager;
    this.userRepository = userRepository;
    this.jwtService = jwtService;
  }

  /** Authenticates a user and returns a signed JWT. */
  @PostMapping("/login")
  @Operation(summary = "Authenticate and receive a JWT bearer token")
  public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
    authenticationManager.authenticate(
        new UsernamePasswordAuthenticationToken(request.email(), request.password()));

    User user =
        userRepository
            .findByEmailIgnoreCase(request.email())
            .orElseThrow(() -> new BadCredentialsException("Invalid credentials"));

    String token = jwtService.issueToken(user.getEmail(), user.getRole().name(), user.getId());

    return ResponseEntity.ok(
        new LoginResponse(
            token,
            "Bearer",
            jwtService.getExpirySeconds(),
            user.getEmail(),
            user.getRole().name(),
            user.getFullName()));
  }
}
