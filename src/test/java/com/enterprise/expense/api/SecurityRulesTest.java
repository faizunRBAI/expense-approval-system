package com.enterprise.expense.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/** Security tests: authentication, authorization, headers and injection resistance. */
@Tag("security")
class SecurityRulesTest extends AbstractApiTest {

  @Test
  @DisplayName("protected endpoints reject anonymous callers with 401")
  void anonymousIsUnauthorized() throws Exception {
    mockMvc.perform(get("/api/v1/claims")).andExpect(status().isUnauthorized());
    mockMvc.perform(get("/api/v1/dashboard/summary")).andExpect(status().isUnauthorized());
    mockMvc.perform(get("/api/v1/admin/users")).andExpect(status().isUnauthorized());
  }

  @Test
  @DisplayName("a forged bearer token is rejected")
  void forgedTokenRejected() throws Exception {
    mockMvc
        .perform(
            get("/api/v1/claims")
                .header(HttpHeaders.AUTHORIZATION, "Bearer eyJhbGciOiJIUzI1NiJ9.forged.signature"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  @DisplayName("wrong credentials never issue a token")
  void wrongCredentialRejected() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    String.format(
                        "{\"email\":\"%s\",\"password\":\"%s\"}",
                        EMPLOYEE_EMAIL, "definitely-not-the-right-value-9931")))
        .andExpect(status().isUnauthorized());
  }

  @Test
  @DisplayName("an employee may not reach admin endpoints")
  void employeeCannotReachAdminApi() throws Exception {
    mockMvc
        .perform(
            get("/api/v1/admin/users")
                .header(HttpHeaders.AUTHORIZATION, bearer(EMPLOYEE_EMAIL, EMPLOYEE_CREDENTIAL)))
        .andExpect(status().isForbidden());
  }

  @Test
  @DisplayName("an employee may not list organisation-wide claims")
  void employeeCannotListAllClaims() throws Exception {
    mockMvc
        .perform(
            get("/api/v1/claims/all")
                .header(HttpHeaders.AUTHORIZATION, bearer(EMPLOYEE_EMAIL, EMPLOYEE_CREDENTIAL)))
        .andExpect(status().isForbidden());
  }

  @Test
  @DisplayName("an admin may reach admin endpoints")
  void adminCanReachAdminApi() throws Exception {
    mockMvc
        .perform(
            get("/api/v1/admin/users")
                .header(HttpHeaders.AUTHORIZATION, bearer(ADMIN_EMAIL, ADMIN_CREDENTIAL)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].email").isNotEmpty());
  }

  @Test
  @DisplayName("an employee may not approve claims")
  void employeeCannotApprove() throws Exception {
    mockMvc
        .perform(
            get("/api/v1/approvals/pending")
                .header(HttpHeaders.AUTHORIZATION, bearer(EMPLOYEE_EMAIL, EMPLOYEE_CREDENTIAL)))
        .andExpect(status().isForbidden());
  }

  @Test
  @DisplayName("a user may not approve their own claim")
  void selfApprovalRejected() throws Exception {
    String manager = bearer(MANAGER_EMAIL, MANAGER_CREDENTIAL);

    MvcResult created =
        mockMvc
            .perform(
                post("/api/v1/claims")
                    .header(HttpHeaders.AUTHORIZATION, manager)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(claimPayload("Manager own claim", "100.00")))
            .andReturn();
    long claimId =
        objectMapper.readTree(created.getResponse().getContentAsString()).path("id").asLong();

    mockMvc.perform(
        post("/api/v1/claims/" + claimId + "/submit").header(HttpHeaders.AUTHORIZATION, manager));

    mockMvc
        .perform(
            post("/api/v1/approvals/" + claimId + "/decision")
                .header(HttpHeaders.AUTHORIZATION, manager)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"approve\":true,\"comment\":\"self\"}"))
        .andExpect(status().isForbidden());
  }

  @Test
  @DisplayName("one employee may not read another employee's claim")
  void crossTenantReadRejected() throws Exception {
    String owner = bearer(EMPLOYEE_EMAIL, EMPLOYEE_CREDENTIAL);

    MvcResult created =
        mockMvc
            .perform(
                post("/api/v1/claims")
                    .header(HttpHeaders.AUTHORIZATION, owner)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(claimPayload("Private claim", "75.00")))
            .andReturn();
    long claimId =
        objectMapper.readTree(created.getResponse().getContentAsString()).path("id").asLong();

    String otherEmployee = bearer(SECOND_EMPLOYEE_EMAIL, EMPLOYEE_CREDENTIAL);

    mockMvc
        .perform(get("/api/v1/claims/" + claimId).header(HttpHeaders.AUTHORIZATION, otherEmployee))
        .andExpect(status().isForbidden());
  }

  @Test
  @DisplayName("SQL injection attempts in input are treated as data, not SQL")
  void sqlInjectionIsNeutralised() throws Exception {
    String employee = bearer(EMPLOYEE_EMAIL, EMPLOYEE_CREDENTIAL);
    String malicious = "Trip'; DROP TABLE expense_claims; --";

    String payload =
        String.format(
            "{\"title\":\"%s\",\"justification\":\"x\",\"currency\":\"USD\","
                + "\"items\":[{\"category\":\"TRAVEL\",\"description\":\"Flight\","
                + "\"amount\":10.00,\"spentOn\":\"%s\"}]}",
            malicious.replace("\"", ""), java.time.LocalDate.now().minusDays(1));

    MvcResult created =
        mockMvc
            .perform(
                post("/api/v1/claims")
                    .header(HttpHeaders.AUTHORIZATION, employee)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(payload))
            .andExpect(status().isCreated())
            .andReturn();

    JsonNode body = objectMapper.readTree(created.getResponse().getContentAsString());
    org.assertj.core.api.Assertions.assertThat(body.path("title").asText()).contains("DROP TABLE");

    // The table still exists and still serves requests.
    mockMvc
        .perform(get("/api/v1/claims").header(HttpHeaders.AUTHORIZATION, employee))
        .andExpect(status().isOk());
  }

  @Test
  @DisplayName("invalid input is rejected by bean validation with field detail")
  void invalidInputRejected() throws Exception {
    String employee = bearer(EMPLOYEE_EMAIL, EMPLOYEE_CREDENTIAL);

    mockMvc
        .perform(
            post("/api/v1/claims")
                .header(HttpHeaders.AUTHORIZATION, employee)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"\",\"currency\":\"US\",\"items\":[]}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors").isMap());
  }

  @Test
  @DisplayName("a negative amount is rejected")
  void negativeAmountRejected() throws Exception {
    String employee = bearer(EMPLOYEE_EMAIL, EMPLOYEE_CREDENTIAL);

    mockMvc
        .perform(
            post("/api/v1/claims")
                .header(HttpHeaders.AUTHORIZATION, employee)
                .contentType(MediaType.APPLICATION_JSON)
                .content(claimPayload("Negative", "-50.00")))
        .andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("secure HTTP headers are present on responses")
  void secureHeadersPresent() throws Exception {
    mockMvc
        .perform(get("/actuator/health"))
        .andExpect(header().string("X-Content-Type-Options", "nosniff"))
        .andExpect(header().string("X-Frame-Options", "DENY"))
        .andExpect(header().exists("Content-Security-Policy"))
        .andExpect(header().exists("Referrer-Policy"));
  }

  @Test
  @DisplayName("error responses do not leak stack traces")
  void errorsDoNotLeakInternals() throws Exception {
    mockMvc
        .perform(
            get("/api/v1/claims/999999")
                .header(HttpHeaders.AUTHORIZATION, bearer(EMPLOYEE_EMAIL, EMPLOYEE_CREDENTIAL)))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.trace").doesNotExist())
        .andExpect(jsonPath("$.exception").doesNotExist());
  }
}
