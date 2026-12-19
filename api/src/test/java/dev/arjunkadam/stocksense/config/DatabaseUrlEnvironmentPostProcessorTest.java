package dev.arjunkadam.stocksense.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class DatabaseUrlEnvironmentPostProcessorTest {

  @Test
  void convertsANeonStyleUrl() {
    Map<String, Object> p = DatabaseUrlEnvironmentPostProcessor.toDataSourceProperties(
        "postgresql://stock_owner:p%40ss%3Aword@ep-cool-name-123.ap-southeast-1.aws.neon.tech/stocksense"
            + "?sslmode=require&channel_binding=require");
    assertThat(p).containsEntry("spring.datasource.url",
        "jdbc:postgresql://ep-cool-name-123.ap-southeast-1.aws.neon.tech/stocksense?sslmode=require"
            + "&channelBinding=require");
    assertThat(p).containsEntry("spring.datasource.username", "stock_owner");
    assertThat(p).containsEntry("spring.datasource.password", "p@ss:word");
  }

  @Test
  void keepsPortsAndAcceptsPostgresSchemeAndJdbcUrls() {
    assertThat(DatabaseUrlEnvironmentPostProcessor.toDataSourceProperties("postgres://u@localhost:5433/db"))
        .containsEntry("spring.datasource.url", "jdbc:postgresql://localhost:5433/db")
        .containsEntry("spring.datasource.username", "u")
        .doesNotContainKey("spring.datasource.password");
    assertThat(DatabaseUrlEnvironmentPostProcessor.toDataSourceProperties("jdbc:postgresql://h/db"))
        .containsOnly(Map.entry("spring.datasource.url", "jdbc:postgresql://h/db"));
    assertThat(DatabaseUrlEnvironmentPostProcessor.toDataSourceProperties("postgresql://h/db"))
        .doesNotContainKey("spring.datasource.username");
    assertThatThrownBy(() -> DatabaseUrlEnvironmentPostProcessor.toDataSourceProperties("mysql://h/db"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void onlyActsWhenDatabaseUrlIsSet() {
    var processor = new DatabaseUrlEnvironmentPostProcessor();
    MockEnvironment empty = new MockEnvironment();
    processor.postProcessEnvironment(empty, null);
    assertThat(empty.getPropertySources().contains(DatabaseUrlEnvironmentPostProcessor.SOURCE_NAME)).isFalse();

    MockEnvironment env = new MockEnvironment().withProperty("DATABASE_URL", " postgresql://a:b@h/db ");
    processor.postProcessEnvironment(env, null);
    assertThat(env.getProperty("spring.datasource.url")).isEqualTo("jdbc:postgresql://h/db");
    assertThat(env.getProperty("spring.datasource.password")).isEqualTo("b");
  }
}
