package dev.arjunkadam.stocksense.dashboard;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Overview numbers for the dashboard. Cached briefly; every stock or order change evicts the cache. */
@Service
public class DashboardService {

  /** Days are counted in the shop's local time, so "today" ends at midnight in India, not UTC. */
  static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

  public record Stats(
      BigDecimal stockValue,
      long activeProducts,
      long lowStockProducts,
      long openAlerts,
      long purchaseOrdersOpen,
      BigDecimal purchaseOrdersOpenValue,
      long salesOrdersToShip,
      BigDecimal salesOrdersToShipValue,
      List<DayMovement> movements,
      List<TopMover> topMovers,
      List<CategoryValue> stockByCategory,
      Instant generatedAt) {}

  public record DayMovement(LocalDate date, BigDecimal inValue, BigDecimal outValue, long inCount, long outCount) {}

  public record TopMover(Long productId, String sku, String name, String unit, BigDecimal quantityOut,
      BigDecimal valueOut) {}

  public record CategoryValue(String category, BigDecimal value) {}

  private final NamedParameterJdbcTemplate jdbc;
  private final Clock clock;

  public DashboardService(NamedParameterJdbcTemplate jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  @Cacheable("dashboard")
  @Transactional(readOnly = true)
  public Stats stats() {
    LocalDate today = LocalDate.now(clock.withZone(ZONE));
    MapSqlParameterSource p = new MapSqlParameterSource("zone", ZONE.getId())
        .addValue("first", today.minusDays(29))
        .addValue("today", today);

    BigDecimal stockValue = jdbc.queryForObject("""
        SELECT COALESCE(SUM(s.quantity * p.unit_cost), 0) FROM stock_levels s
        JOIN products p ON p.id = s.product_id WHERE p.active""", p, BigDecimal.class);
    Long activeProducts = jdbc.queryForObject("SELECT count(*) FROM products WHERE active", p, Long.class);
    Long low = jdbc.queryForObject("""
        SELECT count(*) FROM (
          SELECT p.id FROM products p LEFT JOIN stock_levels s ON s.product_id = p.id
          WHERE p.active AND p.reorder_level > 0 GROUP BY p.id
          HAVING COALESCE(SUM(s.quantity - s.reserved), 0) <= p.reorder_level) x""", p, Long.class);
    Long alerts = jdbc.queryForObject("SELECT count(*) FROM notifications WHERE closed_at IS NULL", p, Long.class);

    Object[] po = jdbc.queryForObject("""
        SELECT count(DISTINCT o.id), COALESCE(SUM(l.quantity * l.unit_cost), 0)
        FROM purchase_orders o LEFT JOIN purchase_order_lines l ON l.purchase_order_id = o.id
        WHERE o.status = 'ORDERED'""", p, (rs, i) -> new Object[] {rs.getLong(1), rs.getBigDecimal(2)});
    Object[] so = jdbc.queryForObject("""
        SELECT count(DISTINCT o.id), COALESCE(SUM(l.quantity * l.unit_price), 0)
        FROM sales_orders o LEFT JOIN sales_order_lines l ON l.sales_order_id = o.id
        WHERE o.status = 'RESERVED'""", p, (rs, i) -> new Object[] {rs.getLong(1), rs.getBigDecimal(2)});

    List<DayMovement> movements = jdbc.query("""
        SELECT d.day,
               COALESCE(SUM(m.quantity * m.unit_cost) FILTER (WHERE m.type = 'IN'), 0) AS in_value,
               COALESCE(SUM(m.quantity * m.unit_cost) FILTER (WHERE m.type = 'OUT'), 0) AS out_value,
               count(m.id) FILTER (WHERE m.type = 'IN') AS in_count,
               count(m.id) FILTER (WHERE m.type = 'OUT') AS out_count
        FROM generate_series(CAST(:first AS date), CAST(:today AS date), interval '1 day') AS d(day)
        LEFT JOIN stock_movements m ON (m.created_at AT TIME ZONE :zone)::date = d.day::date
        GROUP BY d.day ORDER BY d.day""", p, (rs, i) -> new DayMovement(rs.getDate(1).toLocalDate(),
        rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getLong(4), rs.getLong(5)));

    List<TopMover> topMovers = jdbc.query("""
        SELECT p.id, p.sku, p.name, p.unit, SUM(m.quantity) AS qty, SUM(m.quantity * m.unit_cost) AS value
        FROM stock_movements m JOIN products p ON p.id = m.product_id
        WHERE m.type = 'OUT' AND m.created_at >= (CAST(:first AS date) AT TIME ZONE :zone)
        GROUP BY p.id ORDER BY value DESC, p.sku LIMIT 5""", p, (rs, i) -> new TopMover(rs.getLong(1),
        rs.getString(2), rs.getString(3), rs.getString(4), rs.getBigDecimal(5), rs.getBigDecimal(6)));

    List<CategoryValue> byCategory = jdbc.query("""
        SELECT COALESCE(c.name, 'Uncategorised') AS category, SUM(s.quantity * p.unit_cost) AS value
        FROM stock_levels s JOIN products p ON p.id = s.product_id LEFT JOIN categories c ON c.id = p.category_id
        WHERE p.active GROUP BY 1 HAVING SUM(s.quantity * p.unit_cost) > 0 ORDER BY value DESC""", p,
        (rs, i) -> new CategoryValue(rs.getString(1), rs.getBigDecimal(2)));

    return new Stats(stockValue, activeProducts == null ? 0 : activeProducts, low == null ? 0 : low,
        alerts == null ? 0 : alerts, (Long) po[0], (BigDecimal) po[1], (Long) so[0], (BigDecimal) so[1], movements,
        topMovers, byCategory, Instant.now(clock));
  }
}
