package com.enterprise.expense.config;

import com.enterprise.expense.domain.Role;
import com.enterprise.expense.domain.User;
import com.enterprise.expense.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

/**
 * Seeds one account per role so the deployment is demonstrable immediately.
 *
 * <p>Passwords come from environment variables and fall back to documented demo values. Disable
 * entirely with {@code SEED_DEMO_USERS=false}.
 */
@Configuration
@ConditionalOnProperty(name = "app.seed.enabled", havingValue = "true", matchIfMissing = true)
public class DemoDataSeeder {

  private static final Logger LOG = LoggerFactory.getLogger(DemoDataSeeder.class);

  /** Creates the demo directory when the users table is empty. */
  @Bean
  public ApplicationRunner seedDemoUsers(
      UserRepository userRepository, PasswordEncoder passwordEncoder) {
    return args -> seed(userRepository, passwordEncoder);
  }

  @Transactional
  void seed(UserRepository userRepository, PasswordEncoder passwordEncoder) {
    if (userRepository.count() > 0) {
      LOG.info("User directory already populated — skipping demo seed");
      return;
    }

    User admin =
        userRepository.save(
            new User(
                "admin@enterprise.test",
                passwordEncoder.encode(env("SEED_ADMIN_PASSWORD", "Admin12345")),
                "Ada Administrator",
                Role.ADMIN,
                "Platform",
                null));

    User finance =
        userRepository.save(
            new User(
                "finance@enterprise.test",
                passwordEncoder.encode(env("SEED_FINANCE_PASSWORD", "Finance12345")),
                "Frank Finance",
                Role.FINANCE,
                "Finance",
                admin));

    User manager =
        userRepository.save(
            new User(
                "manager@enterprise.test",
                passwordEncoder.encode(env("SEED_MANAGER_PASSWORD", "Manager12345")),
                "Maria Manager",
                Role.MANAGER,
                "Engineering",
                admin));

    userRepository.save(
        new User(
            "employee@enterprise.test",
            passwordEncoder.encode(env("SEED_EMPLOYEE_PASSWORD", "Employee12345")),
            "Evan Employee",
            Role.EMPLOYEE,
            "Engineering",
            manager));

    userRepository.save(
        new User(
            "employee2@enterprise.test",
            passwordEncoder.encode(env("SEED_EMPLOYEE_PASSWORD", "Employee12345")),
            "Eva Engineer",
            Role.EMPLOYEE,
            "Engineering",
            manager));

    LOG.info(
        "Seeded demo directory: admin={}, finance={}, manager={}",
        admin.getEmail(),
        finance.getEmail(),
        manager.getEmail());
  }

  private String env(String name, String fallback) {
    String value = System.getenv(name);
    return value == null || value.isBlank() ? fallback : value;
  }
}
