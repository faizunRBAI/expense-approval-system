package com.enterprise.expense.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Authenticates requests carrying a {@code Authorization: Bearer <jwt>} header. */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

  private static final String HEADER = "Authorization";
  private static final String PREFIX = "Bearer ";

  private final JwtService jwtService;

  public JwtAuthenticationFilter(JwtService jwtService) {
    this.jwtService = jwtService;
  }

  @Override
  protected void doFilterInternal(
      @NonNull HttpServletRequest request,
      @NonNull HttpServletResponse response,
      @NonNull FilterChain filterChain)
      throws ServletException, IOException {

    String header = request.getHeader(HEADER);
    if (header != null
        && header.startsWith(PREFIX)
        && SecurityContextHolder.getContext().getAuthentication() == null) {

      String token = header.substring(PREFIX.length()).trim();
      jwtService
          .parse(token)
          .ifPresent(
              claims -> {
                String role = claims.get("role", String.class);
                Number uid = claims.get("uid", Number.class);
                if (role != null && uid != null) {
                  AppUserPrincipal principal =
                      new AppUserPrincipal(uid.longValue(), claims.getSubject(), role);
                  UsernamePasswordAuthenticationToken authentication =
                      new UsernamePasswordAuthenticationToken(
                          principal, null, principal.getAuthorities());
                  authentication.setDetails(
                      new WebAuthenticationDetailsSource().buildDetails(request));
                  SecurityContextHolder.getContext().setAuthentication(authentication);
                }
              });
    }

    filterChain.doFilter(request, response);
  }
}
