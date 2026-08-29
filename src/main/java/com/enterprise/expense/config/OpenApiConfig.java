package com.enterprise.expense.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** OpenAPI/Swagger documentation configuration. */
@Configuration
public class OpenApiConfig {

  /** Describes the API and its bearer-token security scheme. */
  @Bean
  public OpenAPI expenseApprovalOpenApi() {
    return new OpenAPI()
        .info(
            new Info()
                .title("Enterprise Expense Approval System API")
                .version("1.0.0")
                .description(
                    "REST API for submitting, tracking and approving employee expense claims "
                        + "through a multi-stage approval workflow.")
                .contact(new Contact().name("Platform Engineering"))
                .license(new License().name("Proprietary")))
        .components(
            new Components()
                .addSecuritySchemes(
                    "bearerAuth",
                    new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")
                        .description("JWT obtained from POST /api/v1/auth/login")));
  }
}
