package com.enterprise.expense.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/** API-level tests of the claim endpoints. */
@Tag("api")
class ClaimApiTest extends AbstractApiTest {

  @Test
  @DisplayName("POST /api/v1/auth/login returns a bearer token")
  void loginReturnsToken() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    String.format(
                        "{\"email\":\"%s\",\"password\":\"%s\"}",
                        EMPLOYEE_EMAIL, EMPLOYEE_CREDENTIAL)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.token").isNotEmpty())
        .andExpect(jsonPath("$.tokenType").value("Bearer"))
        .andExpect(jsonPath("$.role").value("EMPLOYEE"));
  }

  @Test
  @DisplayName("a full claim lifecycle is exposed over the API")
  void claimLifecycle() throws Exception {
    String employee = bearer(EMPLOYEE_EMAIL, EMPLOYEE_CREDENTIAL);

    MvcResult created =
        mockMvc
            .perform(
                post("/api/v1/claims")
                    .header(HttpHeaders.AUTHORIZATION, employee)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(claimPayload("Client visit", "240.00")))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("DRAFT"))
            .andExpect(jsonPath("$.reference").isNotEmpty())
            .andExpect(jsonPath("$.totalAmount").value(240.00))
            .andReturn();

    JsonNode claim = objectMapper.readTree(created.getResponse().getContentAsString());
    long claimId = claim.path("id").asLong();

    mockMvc
        .perform(
            put("/api/v1/claims/" + claimId)
                .header(HttpHeaders.AUTHORIZATION, employee)
                .contentType(MediaType.APPLICATION_JSON)
                .content(claimPayload("Client visit (revised)", "260.00")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalAmount").value(260.00));

    mockMvc
        .perform(
            post("/api/v1/claims/" + claimId + "/submit")
                .header(HttpHeaders.AUTHORIZATION, employee))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("SUBMITTED"))
        .andExpect(jsonPath("$.approvals.length()").value(1));

    mockMvc
        .perform(get("/api/v1/claims/" + claimId).header(HttpHeaders.AUTHORIZATION, employee))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("SUBMITTED"));
  }

  @Test
  @DisplayName("editing a submitted claim returns 409 Conflict")
  void editingSubmittedClaimConflicts() throws Exception {
    String employee = bearer(EMPLOYEE_EMAIL, EMPLOYEE_CREDENTIAL);

    MvcResult created =
        mockMvc
            .perform(
                post("/api/v1/claims")
                    .header(HttpHeaders.AUTHORIZATION, employee)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(claimPayload("Locked claim", "80.00")))
            .andReturn();
    long claimId =
        objectMapper.readTree(created.getResponse().getContentAsString()).path("id").asLong();

    mockMvc.perform(
        post("/api/v1/claims/" + claimId + "/submit").header(HttpHeaders.AUTHORIZATION, employee));

    mockMvc
        .perform(
            put("/api/v1/claims/" + claimId)
                .header(HttpHeaders.AUTHORIZATION, employee)
                .contentType(MediaType.APPLICATION_JSON)
                .content(claimPayload("Locked claim", "90.00")))
        .andExpect(status().isConflict());
  }

  @Test
  @DisplayName("a claim can be cancelled by its owner")
  void cancelClaim() throws Exception {
    String employee = bearer(EMPLOYEE_EMAIL, EMPLOYEE_CREDENTIAL);

    MvcResult created =
        mockMvc
            .perform(
                post("/api/v1/claims")
                    .header(HttpHeaders.AUTHORIZATION, employee)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(claimPayload("Cancelled trip", "150.00")))
            .andReturn();
    long claimId =
        objectMapper.readTree(created.getResponse().getContentAsString()).path("id").asLong();

    mockMvc
        .perform(
            post("/api/v1/claims/" + claimId + "/cancel")
                .header(HttpHeaders.AUTHORIZATION, employee))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("CANCELLED"));
  }

  @Test
  @DisplayName("the dashboard summary is scoped to the caller")
  void dashboardSummary() throws Exception {
    mockMvc
        .perform(
            get("/api/v1/dashboard/summary")
                .header(HttpHeaders.AUTHORIZATION, bearer(EMPLOYEE_EMAIL, EMPLOYEE_CREDENTIAL)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.scope").value("PERSONAL"))
        .andExpect(jsonPath("$.claimsByStatus").isMap());

    mockMvc
        .perform(
            get("/api/v1/dashboard/summary")
                .header(HttpHeaders.AUTHORIZATION, bearer(FINANCE_EMAIL, FINANCE_CREDENTIAL)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.scope").value("ORGANISATION"));
  }

  @Test
  @DisplayName("actuator health is public and reports UP")
  void healthEndpointIsPublic() throws Exception {
    mockMvc
        .perform(get("/actuator/health"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("UP"));
  }

  @Test
  @DisplayName("the dashboard home page renders HTML")
  void homePageRendersHtml() throws Exception {
    mockMvc
        .perform(get("/"))
        .andExpect(status().isOk())
        .andExpect(
            result ->
                org.assertj.core.api.Assertions.assertThat(
                        result.getResponse().getContentAsString())
                    .contains("Expense Approval System"));
  }
}
