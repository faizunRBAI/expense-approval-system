package com.enterprise.expense.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.enterprise.expense.domain.ClaimStatus;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/** Contract tests asserting the published OpenAPI document matches the implemented API. */
@Tag("contract")
class OpenApiContractTest extends AbstractApiTest {

  private JsonNode openApi() throws Exception {
    MvcResult result = mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn();
    return objectMapper.readTree(result.getResponse().getContentAsString());
  }

  @Test
  @DisplayName("the OpenAPI document is served and well-formed")
  void documentIsPublished() throws Exception {
    JsonNode doc = openApi();

    assertThat(doc.path("openapi").asText()).startsWith("3.");
    assertThat(doc.path("info").path("title").asText())
        .isEqualTo("Enterprise Expense Approval System API");
    assertThat(doc.path("info").path("version").asText()).isEqualTo("1.0.0");
  }

  @Test
  @DisplayName("every documented endpoint of the contract is present")
  void requiredPathsArePublished() throws Exception {
    JsonNode paths = openApi().path("paths");

    List<String> required =
        List.of(
            "/api/v1/auth/login",
            "/api/v1/claims",
            "/api/v1/claims/{id}",
            "/api/v1/claims/{id}/submit",
            "/api/v1/claims/{id}/cancel",
            "/api/v1/claims/all",
            "/api/v1/approvals/pending",
            "/api/v1/approvals/{claimId}/decision",
            "/api/v1/approvals/{claimId}/reimburse",
            "/api/v1/dashboard/summary",
            "/api/v1/admin/users");

    for (String path : required) {
      assertThat(paths.has(path)).as("OpenAPI must document %s", path).isTrue();
    }
  }

  @Test
  @DisplayName("the bearer security scheme is declared")
  void securitySchemeDeclared() throws Exception {
    JsonNode scheme = openApi().path("components").path("securitySchemes").path("bearerAuth");

    assertThat(scheme.path("type").asText()).isEqualTo("http");
    assertThat(scheme.path("scheme").asText()).isEqualTo("bearer");
    assertThat(scheme.path("bearerFormat").asText()).isEqualTo("JWT");
  }

  @Test
  @DisplayName("the login operation declares its request and response schema")
  void loginOperationSchema() throws Exception {
    JsonNode login = openApi().path("paths").path("/api/v1/auth/login").path("post");

    assertThat(login.path("requestBody").path("content").has("application/json")).isTrue();
    assertThat(login.path("responses").has("200")).isTrue();
  }

  @Test
  @DisplayName("the claim schema exposes the documented fields")
  void claimSchemaFields() throws Exception {
    JsonNode schemas = openApi().path("components").path("schemas");

    assertThat(schemas.has("ClaimResponse")).isTrue();
    JsonNode properties = schemas.path("ClaimResponse").path("properties");
    List<String> fields =
        List.of(
            "id", "reference", "title", "status", "totalAmount", "currency", "items", "approvals");
    for (String field : fields) {
      assertThat(properties.has(field)).as("ClaimResponse must expose %s", field).isTrue();
    }
  }

  @Test
  @DisplayName("the claim status enum in the contract matches the domain")
  void statusEnumMatchesDomain() throws Exception {
    JsonNode properties =
        openApi().path("components").path("schemas").path("ClaimResponse").path("properties");
    JsonNode statusEnum = properties.path("status").path("enum");

    assertThat(statusEnum.isArray()).isTrue();

    List<String> published = new ArrayList<>();
    statusEnum.forEach(node -> published.add(node.asText()));

    List<String> domain = new ArrayList<>();
    for (ClaimStatus status : ClaimStatus.values()) {
      domain.add(status.name());
    }

    assertThat(published).containsExactlyInAnyOrderElementsOf(domain);
  }
}
