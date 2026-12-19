package dev.arjunkadam.stocksense.seed;

import static org.assertj.core.api.Assertions.assertThat;

import dev.arjunkadam.stocksense.auth.AuthService;
import dev.arjunkadam.stocksense.stock.LedgerService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Runs on its own empty database, because the seeder only fills a database that has no products. */
@SpringBootTest
@ActiveProfiles("test")
@Testcontainers
class DemoDataSeederIT {

  @Container
  @ServiceConnection
  static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

  @Autowired DemoDataSeeder seeder;
  @Autowired LedgerService ledger;
  @Autowired AuthService auth;
  @Autowired JdbcTemplate jdbc;

  private long count(String sql) {
    Long n = jdbc.queryForObject(sql, Long.class);
    return n == null ? 0 : n;
  }

  @Test
  void seedsAConsistentNinetyDayHistoryExactlyOnce() {
    assertThat(seeder.seed()).isTrue();

    assertThat(count("SELECT count(*) FROM products")).isBetween(75L, 90L);
    assertThat(count("SELECT count(*) FROM warehouses")).isEqualTo(3);
    assertThat(count("SELECT count(*) FROM stock_movements")).isGreaterThan(500);
    assertThat(count("SELECT count(DISTINCT type) FROM stock_movements")).isEqualTo(4);
    assertThat(count("SELECT count(*) FROM stock_movements WHERE created_at < now() - interval '85 days'"))
        .isPositive();
    assertThat(count("SELECT count(*) FROM stock_movements WHERE created_at > now()")).isZero();
    assertThat(count("SELECT count(*) FROM stock_levels WHERE quantity < 0 OR reserved > quantity")).isZero();

    LedgerService.Reconciliation check = ledger.reconcile();
    assertThat(check.consistent()).isTrue();
    assertThat(check.movements()).isGreaterThan(500);

    List<String> poStatuses = jdbc.queryForList("SELECT DISTINCT status FROM purchase_orders", String.class);
    assertThat(poStatuses).contains("RECEIVED", "ORDERED", "DRAFT", "CANCELLED");
    List<String> soStatuses = jdbc.queryForList("SELECT DISTINCT status FROM sales_orders", String.class);
    assertThat(soStatuses).contains("SHIPPED", "RESERVED");
    assertThat(count("""
        SELECT count(*) FROM stock_levels s
        WHERE s.reserved <> COALESCE((SELECT SUM(l.quantity) FROM sales_order_lines l
          JOIN sales_orders o ON o.id = l.sales_order_id
          WHERE o.status = 'RESERVED' AND l.product_id = s.product_id AND o.warehouse_id = s.warehouse_id), 0)"""))
        .as("reserved stock equals what open sales orders hold").isZero();

    assertThat(count("SELECT count(*) FROM notifications WHERE closed_at IS NULL")).isPositive();
    assertThat(auth.login("manager@stocksense.demo", DemoDataSeeder.DEMO_PASSWORD).user().getFullName())
        .isEqualTo("Neha Gupta");

    long movements = count("SELECT count(*) FROM stock_movements");
    assertThat(seeder.seed()).isFalse();
    assertThat(count("SELECT count(*) FROM stock_movements")).isEqualTo(movements);
    assertThat(count("SELECT count(*) FROM users")).isEqualTo(3);
  }
}
