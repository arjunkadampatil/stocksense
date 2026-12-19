package dev.arjunkadam.stocksense.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

  @Bean
  OpenAPI openApi() {
    return new OpenAPI()
        .info(new Info()
            .title("StockSense API")
            .version("1.0.0")
            .description("""
                Inventory and order management for small manufacturers. Sign in with POST /api/auth/login \
                (demo: admin@stocksense.demo / Demo@1234), then press Authorize and paste the accessToken. \
                Errors are RFC 7807 problem+json with a machine-readable `code`.""")
            .license(new License().name("MIT").url("https://opensource.org/licenses/MIT")))
        .components(new Components().addSecuritySchemes("bearer",
            new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
        .addSecurityItem(new SecurityRequirement().addList("bearer"));
  }
}
