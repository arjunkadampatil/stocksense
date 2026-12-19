package dev.arjunkadam.stocksense.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.arjunkadam.stocksense.audit.AuditService;
import dev.arjunkadam.stocksense.common.ApiException;
import dev.arjunkadam.stocksense.config.AppProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

class AuthServiceTest {

  private final Instant now = Instant.parse("2026-12-01T10:00:00Z");
  private final Clock clock = Clock.fixed(now, ZoneOffset.UTC);
  private UserRepository users;
  private RefreshTokenRepository refreshTokens;
  private PasswordEncoder encoder;
  private TokenService tokenService;
  private AuditService audit;
  private AuthService service;
  private User user;

  @BeforeEach
  void setUp() {
    users = mock(UserRepository.class);
    refreshTokens = mock(RefreshTokenRepository.class);
    encoder = mock(PasswordEncoder.class);
    tokenService = mock(TokenService.class);
    audit = mock(AuditService.class);
    when(encoder.encode(anyString())).thenReturn("dummy-hash");
    when(tokenService.accessToken(any())).thenReturn("access");
    AppProperties props = new AppProperties(new AppProperties.Jwt("x".repeat(32), "stocksense",
        Duration.ofMinutes(15), Duration.ofDays(7), true), new AppProperties.Demo(false));
    service = new AuthService(users, refreshTokens, encoder, tokenService, audit, props, clock);
    user = new User("a@b.example", "A", "hash", Role.STAFF);
    ReflectionTestUtils.setField(user, "id", 7L);
  }

  @Test
  void unknownEmailsStillPayForAPasswordCheck() {
    when(users.findByEmailIgnoreCase("x@y.example")).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.login("x@y.example", "pw")).isInstanceOf(ApiException.class);
    verify(encoder).matches("pw", "dummy-hash");
  }

  @Test
  void successfulLoginStartsATokenFamily() {
    when(users.findByEmailIgnoreCase("a@b.example")).thenReturn(Optional.of(user));
    when(encoder.matches("pw", "hash")).thenReturn(true);
    AuthService.Tokens t = service.login(" a@b.example ", "pw");
    assertThat(t.accessToken()).isEqualTo("access");
    assertThat(t.refreshToken()).hasSizeGreaterThan(40);
    verify(refreshTokens).save(any(RefreshToken.class));
    verify(audit).record(7L, "a@b.example", "LOGIN", "User", 7L, null);
  }

  @Test
  void replayOfARotatedTokenRevokesItsWholeFamily() {
    UUID family = UUID.randomUUID();
    RefreshToken used = new RefreshToken(user, "h", family, now.plusSeconds(60));
    used.revoke(now.minusSeconds(5));
    when(refreshTokens.findForUpdate(anyString())).thenReturn(Optional.of(used));

    assertThatThrownBy(() -> service.refresh("stolen")).isInstanceOf(ApiException.class);
    verify(refreshTokens).revokeFamily(family, now);
    verify(audit).record(eq(7L), eq("a@b.example"), eq("TOKEN_REUSE_DETECTED"), eq("User"), eq(7L), anyString());
    verify(refreshTokens, never()).save(any());
  }

  @Test
  void expiredTokensAndDisabledUsersAreRefused() {
    RefreshToken expired = new RefreshToken(user, "h", UUID.randomUUID(), now);
    when(refreshTokens.findForUpdate(anyString())).thenReturn(Optional.of(expired));
    assertThatThrownBy(() -> service.refresh("t")).isInstanceOf(ApiException.class);

    user.setEnabled(false);
    RefreshToken live = new RefreshToken(user, "h", UUID.randomUUID(), now.plusSeconds(600));
    when(refreshTokens.findForUpdate(anyString())).thenReturn(Optional.of(live));
    assertThatThrownBy(() -> service.refresh("t")).isInstanceOf(ApiException.class);

    when(refreshTokens.findForUpdate(anyString())).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.refresh("t")).isInstanceOf(ApiException.class);
  }

  @Test
  void refreshRevokesThePresentedTokenAndIssuesASuccessorInTheSameFamily() {
    UUID family = UUID.randomUUID();
    RefreshToken live = new RefreshToken(user, "h", family, now.plusSeconds(600));
    when(refreshTokens.findForUpdate(TokenService.hash("t"))).thenReturn(Optional.of(live));
    AuthService.Tokens t = service.refresh("t");
    assertThat(live.isRevoked()).isTrue();
    assertThat(t.refreshToken()).isNotEqualTo("t");
    verify(refreshTokens).save(org.mockito.ArgumentMatchers.argThat(r -> r.getFamilyId().equals(family)
        && r.getExpiresAt().equals(now.plus(Duration.ofDays(7)))));
  }

  @Test
  void purgeDeletesTokensExpiredForADay() {
    service.purgeExpired();
    verify(refreshTokens).deleteExpiredBefore(now.minus(Duration.ofDays(1)));
  }
}
