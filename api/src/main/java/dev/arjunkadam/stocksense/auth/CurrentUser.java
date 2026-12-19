package dev.arjunkadam.stocksense.auth;

import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/** The signed-in user as carried in the access token: id in {@code sub}, plus email and role claims. */
public record CurrentUser(Long id, String email, Role role) {

  public static Optional<CurrentUser> get() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth != null && auth.getPrincipal() instanceof Jwt jwt) {
      return Optional.of(new CurrentUser(
          Long.valueOf(jwt.getSubject()), jwt.getClaimAsString("email"), Role.valueOf(jwt.getClaimAsString("role"))));
    }
    return Optional.empty();
  }

  public static Long idOrNull() {
    return get().map(CurrentUser::id).orElse(null);
  }
}
