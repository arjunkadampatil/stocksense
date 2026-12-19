package dev.arjunkadam.stocksense.auth;

import dev.arjunkadam.stocksense.common.ApiException;
import dev.arjunkadam.stocksense.config.AppProperties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import java.time.Duration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The access token travels in the response body (send it as {@code Authorization: Bearer}); the
 * refresh token only ever travels in an HttpOnly, SameSite=Strict cookie scoped to /api/auth, so page
 * scripts cannot read it.
 */
@RestController
@RequestMapping("/api/auth")
@Tag(name = "Auth")
public class AuthController {

  static final String REFRESH_COOKIE = "ss_refresh";

  public record LoginRequest(@NotBlank @Email String email, @NotBlank String password) {}

  public record UserDto(Long id, String email, String fullName, Role role) {
    static UserDto of(User u) {
      return new UserDto(u.getId(), u.getEmail(), u.getFullName(), u.getRole());
    }
  }

  public record TokenResponse(String accessToken, String tokenType, long expiresIn, UserDto user) {}

  private final AuthService auth;
  private final TokenService tokens;
  private final UserRepository users;
  private final AppProperties.Jwt jwt;

  public AuthController(AuthService auth, TokenService tokens, UserRepository users, AppProperties props) {
    this.auth = auth;
    this.tokens = tokens;
    this.users = users;
    this.jwt = props.jwt();
  }

  @PostMapping("/login")
  @Operation(summary = "Sign in; sets the refresh cookie and returns an access token")
  public ResponseEntity<TokenResponse> login(@Valid @RequestBody LoginRequest req) {
    return respond(auth.login(req.email(), req.password()));
  }

  @PostMapping("/refresh")
  @Operation(summary = "Rotate the refresh cookie and get a new access token",
      description = "204 when no refresh cookie was sent: there is no session to restore, which is not an error.")
  public ResponseEntity<TokenResponse> refresh(@CookieValue(name = REFRESH_COOKIE, required = false) String token) {
    if (token == null || token.isBlank()) {
      return ResponseEntity.noContent().header(HttpHeaders.CACHE_CONTROL, "no-store").build();
    }
    return respond(auth.refresh(token));
  }

  @PostMapping("/logout")
  @Operation(summary = "Revoke the refresh token family and clear the cookie")
  public ResponseEntity<Void> logout(@CookieValue(name = REFRESH_COOKIE, required = false) String token) {
    if (token != null && !token.isBlank()) {
      auth.logout(token);
    }
    return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO).toString()).build();
  }

  @GetMapping("/me")
  @Transactional(readOnly = true)
  @Operation(summary = "The signed-in user")
  public UserDto me() {
    CurrentUser current = CurrentUser.get().orElseThrow();
    return users.findById(current.id()).map(UserDto::of).orElseThrow(() -> ApiException.notFound("User", current.id()));
  }

  private ResponseEntity<TokenResponse> respond(AuthService.Tokens t) {
    return ResponseEntity.ok()
        .header(HttpHeaders.SET_COOKIE, cookie(t.refreshToken(), jwt.refreshTtl()).toString())
        .header(HttpHeaders.CACHE_CONTROL, "no-store")
        .body(new TokenResponse(t.accessToken(), "Bearer", tokens.accessTtlSeconds(), UserDto.of(t.user())));
  }

  private ResponseCookie cookie(String value, Duration maxAge) {
    return ResponseCookie.from(REFRESH_COOKIE, value)
        .httpOnly(true)
        .secure(jwt.secureCookie())
        .sameSite("Strict")
        .path("/api/auth")
        .maxAge(maxAge)
        .build();
  }
}
