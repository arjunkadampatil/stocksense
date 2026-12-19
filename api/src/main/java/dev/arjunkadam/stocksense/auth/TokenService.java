package dev.arjunkadam.stocksense.auth;

import dev.arjunkadam.stocksense.config.AppProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

@Service
public class TokenService {

  private static final SecureRandom RANDOM = new SecureRandom();

  private final JwtEncoder encoder;
  private final AppProperties.Jwt props;
  private final Clock clock;

  public TokenService(JwtEncoder encoder, AppProperties props, Clock clock) {
    this.encoder = encoder;
    this.props = props.jwt();
    this.clock = clock;
  }

  public String accessToken(User user) {
    Instant now = Instant.now(clock);
    JwtClaimsSet claims = JwtClaimsSet.builder()
        .issuer(props.issuer())
        .subject(user.getId().toString())
        .issuedAt(now)
        .expiresAt(now.plus(props.accessTtl()))
        .claim("email", user.getEmail())
        .claim("name", user.getFullName())
        .claim("role", user.getRole().name())
        .build();
    return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
        .getTokenValue();
  }

  /** A fresh opaque refresh token; only its SHA-256 hash is ever stored. */
  public static String newRefreshToken() {
    byte[] bytes = new byte[32];
    RANDOM.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  public static String hash(String token) {
    try {
      byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  public long accessTtlSeconds() {
    return props.accessTtl().toSeconds();
  }
}
