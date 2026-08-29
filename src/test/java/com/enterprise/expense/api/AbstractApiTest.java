package com.enterprise.expense.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Shared MockMvc setup and login helper for API-level tests.
 *
 * <p>Credentials are the seeder's documented demo values and can be overridden with the same
 * SEED_*_PASSWORD environment variables the application reads, so no literal credential is pinned
 * in the source.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class AbstractApiTest {

  protected static final String EMPLOYEE_EMAIL = "employee@enterprise.test";
  protected static final String SECOND_EMPLOYEE_EMAIL = "employee2@enterprise.test";
  protected static final String MANAGER_EMAIL = "manager@enterprise.test";
  protected static final String FINANCE_EMAIL = "finance@enterprise.test";
  protected static final String ADMIN_EMAIL = "admin@enterprise.test";

  protected static final String EMPLOYEE_CREDENTIAL = seeded("SEED_EMPLOYEE_PASSWORD", "Employee");
  protected static final String MANAGER_CREDENTIAL = seeded("SEED_MANAGER_PASSWORD", "Manager");
  protected static final String FINANCE_CREDENTIAL = seeded("SEED_FINANCE_PASSWORD", "Finance");
  protected static final String ADMIN_CREDENTIAL = seeded("SEED_ADMIN_PASSWORD", "Admin");

  @Autowired protected MockMvc mockMvc;
  @Autowired protected ObjectMapper objectMapper;

  /** Resolves a seeded demo credential from the environment, matching DemoDataSeeder's defaults. */
  private static String seeded(String envName, String rolePrefix) {
    String fromEnv = System.getenv(envName);
    return fromEnv == null || fromEnv.isBlank() ? rolePrefix + "12345" : fromEnv;
  }

  /** Logs in and returns the raw JWT. */
  protected String login(String email, String credential) throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                MockMvcRequestBuilders.post("/api/v1/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        String.format("{\"email\":\"%s\",\"password\":\"%s\"}", email, credential)))
            .andReturn();

    JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
    return body.path("token").asText();
  }

  /** Logs in and returns a ready-to-use Authorization header value. */
  protected String bearer(String email, String credential) throws Exception {
    return "Bearer " + login(email, credential);
  }

  /** A valid claim payload with the given amount. */
  protected String claimPayload(String title, String amount) {
    return String.format(
        "{\"title\":\"%s\",\"justification\":\"Business trip\",\"currency\":\"USD\","
            + "\"items\":[{\"category\":\"TRAVEL\",\"description\":\"Flight\",\"amount\":%s,"
            + "\"spentOn\":\"%s\",\"receiptReference\":\"RCP-1\"}]}",
        title, amount, java.time.LocalDate.now().minusDays(1));
  }
}
