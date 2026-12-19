package dev.arjunkadam.stocksense.auth;

import dev.arjunkadam.stocksense.audit.AuditService;
import dev.arjunkadam.stocksense.common.ApiException;
import dev.arjunkadam.stocksense.config.AppProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Login and refresh-token rotation. Each login starts a token family; every refresh revokes the
 * presented token and issues its successor in the same family. Presenting a token that was already
 * rotated means it leaked (or was replayed), so the whole family is revoked and the user must sign
 * in again.
 */
@Service
public class AuthService {

  private static final Logger log = LoggerFactory.getLogger(AuthService.class);

  public record Tokens(User user, String accessToken, String refreshToken) {}

  private final UserRepository users;
  private final RefreshTokenRepository refreshTokens;
  private final PasswordEncoder passwordEncoder;
  private final TokenService tokenService;
  private final AuditService audit;
  private final Duration refreshTtl;
  private final Clock clock;
  private final String dummyHash;

  public AuthService(UserRepository users, RefreshTokenRepository refreshTokens, PasswordEncoder passwordEncoder,
      TokenService tokenService, AuditService audit, AppProperties props, Clock clock) {
    this.users = users;
    this.refreshTokens = refreshTokens;
    this.passwordEncoder = passwordEncoder;
    this.tokenService = tokenService;
    this.audit = audit;
    this.refreshTtl = props.jwt().refreshTtl();
    this.clock = clock;
    this.dummyHash = passwordEncoder.encode("timing-equaliser");
  }

  @Transactional(noRollbackFor = ApiException.class)
  public Tokens login(String email, String password) {
    User user = users.findByEmailIgnoreCase(email.trim()).orElse(null);
    // Hash even for unknown emails so response time does not reveal which accounts exist.
    boolean matches = passwordEncoder.matches(password, user == null ? dummyHash : user.getPasswordHash());
    if (user == null || !matches || !user.isEnabled()) {
      throw new ApiException(HttpStatus.UNAUTHORIZED, "invalid_credentials", "Email or password is incorrect.");
    }
    audit.record(user.getId(), user.getEmail(), "LOGIN", "User", user.getId(), null);
    return issue(user, UUID.randomUUID());
  }

  @Transactional(noRollbackFor = ApiException.class)
  public Tokens refresh(String rawToken) {
    Instant now = Instant.now(clock);
    RefreshToken token = refreshTokens.findForUpdate(TokenService.hash(rawToken)).orElseThrow(AuthService::invalid);
    if (token.isRevoked()) {
      int revoked = refreshTokens.revokeFamily(token.getFamilyId(), now);
      User user = token.getUser();
      log.warn("Refresh token reuse for user {}; revoked {} live token(s) in its family", user.getId(), revoked);
      audit.record(user.getId(), user.getEmail(), "TOKEN_REUSE_DETECTED", "User", user.getId(),
          "family " + token.getFamilyId());
      throw invalid();
    }
    if (token.isExpired(now) || !token.getUser().isEnabled()) {
      throw invalid();
    }
    token.revoke(now);
    return issue(token.getUser(), token.getFamilyId());
  }

  @Transactional
  public void logout(String rawToken) {
    refreshTokens.findForUpdate(TokenService.hash(rawToken))
        .ifPresent(t -> refreshTokens.revokeFamily(t.getFamilyId(), Instant.now(clock)));
  }

  @Scheduled(cron = "0 30 3 * * *")
  @Transactional
  public void purgeExpired() {
    int n = refreshTokens.deleteExpiredBefore(Instant.now(clock).minus(Duration.ofDays(1)));
    if (n > 0) {
      log.info("Purged {} expired refresh tokens", n);
    }
  }

  private Tokens issue(User user, UUID family) {
    String raw = TokenService.newRefreshToken();
    refreshTokens.save(new RefreshToken(user, TokenService.hash(raw), family, Instant.now(clock).plus(refreshTtl)));
    return new Tokens(user, tokenService.accessToken(user), raw);
  }

  private static ApiException invalid() {
    return new ApiException(HttpStatus.UNAUTHORIZED, "invalid_refresh_token",
        "Your session has expired. Sign in again.");
  }
}
