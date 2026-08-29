package com.enterprise.expense.security;

import com.enterprise.expense.domain.User;
import java.util.Collection;
import java.util.List;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/** Spring Security principal backed by an application {@link User}. */
public class AppUserPrincipal implements UserDetails {

  private static final long serialVersionUID = 1L;

  private final Long userId;
  private final String email;
  private final String passwordHash;
  private final String role;
  private final boolean enabled;

  public AppUserPrincipal(User user) {
    this.userId = user.getId();
    this.email = user.getEmail();
    this.passwordHash = user.getPasswordHash();
    this.role = user.getRole().name();
    this.enabled = user.isEnabled();
  }

  public AppUserPrincipal(Long userId, String email, String role) {
    this.userId = userId;
    this.email = email;
    this.passwordHash = "";
    this.role = role;
    this.enabled = true;
  }

  public Long getUserId() {
    return userId;
  }

  public String getRole() {
    return role;
  }

  @Override
  public Collection<? extends GrantedAuthority> getAuthorities() {
    return List.of(new SimpleGrantedAuthority("ROLE_" + role));
  }

  @Override
  public String getPassword() {
    return passwordHash;
  }

  @Override
  public String getUsername() {
    return email;
  }

  @Override
  public boolean isAccountNonExpired() {
    return true;
  }

  @Override
  public boolean isAccountNonLocked() {
    return true;
  }

  @Override
  public boolean isCredentialsNonExpired() {
    return true;
  }

  @Override
  public boolean isEnabled() {
    return enabled;
  }
}
