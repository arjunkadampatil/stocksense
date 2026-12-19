package dev.arjunkadam.stocksense.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app")
public record AppProperties(@Valid @NotNull Jwt jwt, @Valid @NotNull Demo demo) {

  public record Jwt(
      @NotNull @Size(min = 32, message = "JWT_SECRET must be at least 32 characters") String secret,
      @NotNull String issuer,
      @NotNull Duration accessTtl,
      @NotNull Duration refreshTtl,
      boolean secureCookie) {}

  public record Demo(boolean seed) {}
}
