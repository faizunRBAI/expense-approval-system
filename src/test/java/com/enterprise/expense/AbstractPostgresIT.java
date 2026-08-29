package com.enterprise.expense;

import org.junit.jupiter.api.Tag;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Testcontainers;

// These tests exercise the workflow against the same database engine production
// runs, so they require a Docker daemon. CI runners provide one.
//
// Environments without Docker (a developer laptop, a build sandbox with no
// socket) SKIP these tests instead of failing them: an unavailable daemon is not
// a defect in this project, and reporting it as one buries real regressions.
//
// Concrete subclasses carry @EnabledIf(DOCKER_CHECK) so JUnit evaluates the
// condition BEFORE Spring boots. Without the container there is no datasource,
// so the context would otherwise fail for reasons unrelated to the code.

/** Base class starting a real PostgreSQL container for integration tests. */
@Tag("integration")
@Testcontainers
@ActiveProfiles("it")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
public abstract class AbstractPostgresIT {

  /** Reference used by subclasses in {@code @EnabledIf}. */
  public static final String DOCKER_CHECK =
      "com.enterprise.expense.AbstractPostgresIT#dockerAvailable";

  private static final PostgreSQLContainer<?> POSTGRES =
      new PostgreSQLContainer<>("postgres:16-alpine")
          .withDatabaseName("expensedb")
          .withUsername("expense")
          .withPassword("integrationOnlyCredential123");

  static {
    if (dockerAvailable()) {
      POSTGRES.start();
    }
  }

  /** True when a usable Docker daemon is reachable. */
  public static boolean dockerAvailable() {
    try {
      return DockerClientFactory.instance().isDockerAvailable();
    } catch (RuntimeException | LinkageError ex) {
      return false;
    }
  }

  @DynamicPropertySource
  static void datasourceProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("spring.flyway.enabled", () -> "true");
    registry.add("app.jwt.secret", () -> "integrationTestSigningKeyOfSufficientLength1234567890");
  }
}
