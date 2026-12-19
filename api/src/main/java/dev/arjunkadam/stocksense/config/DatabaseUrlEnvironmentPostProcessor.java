package dev.arjunkadam.stocksense.config;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * Accepts the {@code postgresql://user:password@host/db?sslmode=require} URL that Neon (and most
 * hosts) hand out in DATABASE_URL and turns it into the JDBC URL, username and password Spring
 * expects.
 */
public class DatabaseUrlEnvironmentPostProcessor implements EnvironmentPostProcessor {

  static final String SOURCE_NAME = "databaseUrl";

  @Override
  public void postProcessEnvironment(ConfigurableEnvironment env, SpringApplication application) {
    String url = env.getProperty("DATABASE_URL");
    if (url == null || url.isBlank()) {
      return;
    }
    env.getPropertySources().addFirst(new MapPropertySource(SOURCE_NAME, toDataSourceProperties(url.trim())));
  }

  static Map<String, Object> toDataSourceProperties(String url) {
    Map<String, Object> props = new HashMap<>();
    if (url.startsWith("jdbc:")) {
      props.put("spring.datasource.url", url);
      return props;
    }
    if (!url.startsWith("postgres://") && !url.startsWith("postgresql://")) {
      throw new IllegalArgumentException("DATABASE_URL must start with postgresql://, postgres:// or jdbc:");
    }
    URI uri = URI.create(url);
    StringBuilder jdbc = new StringBuilder("jdbc:postgresql://").append(uri.getHost());
    if (uri.getPort() != -1) {
      jdbc.append(':').append(uri.getPort());
    }
    jdbc.append(uri.getRawPath());
    if (uri.getRawQuery() != null) {
      jdbc.append('?').append(uri.getRawQuery().replace("channel_binding=", "channelBinding="));
    }
    props.put("spring.datasource.url", jdbc.toString());
    String userInfo = uri.getRawUserInfo();
    if (userInfo != null) {
      int colon = userInfo.indexOf(':');
      props.put("spring.datasource.username", decode(colon < 0 ? userInfo : userInfo.substring(0, colon)));
      if (colon >= 0) {
        props.put("spring.datasource.password", decode(userInfo.substring(colon + 1)));
      }
    }
    return props;
  }

  private static String decode(String s) {
    return URLDecoder.decode(s, StandardCharsets.UTF_8);
  }
}
