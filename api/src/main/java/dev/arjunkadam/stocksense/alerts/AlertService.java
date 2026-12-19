package dev.arjunkadam.stocksense.alerts;

import dev.arjunkadam.stocksense.auth.CurrentUser;
import dev.arjunkadam.stocksense.common.ApiException;
import dev.arjunkadam.stocksense.common.PageResponse;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Low-stock alerts. A scheduled scan opens one alert per product whose available stock is at or
 * below its reorder level (a partial unique index makes repeat scans harmless), closes alerts whose
 * product has recovered, and emails managers about new alerts through {@link EmailSender}.
 */
@Service
public class AlertService {

  private static final Logger log = LoggerFactory.getLogger(AlertService.class);

  public record Alert(Long id, String type, Long productId, String sku, String productName, String message,
      Instant createdAt, Instant closedAt, String closedBy, String closeReason) {}

  public record ScanResult(int opened, int closed) {}

  record LowStock(Long productId, String sku, String name, String unit, BigDecimal available,
      BigDecimal reorderLevel) {}

  private static final String LOW_STOCK = """
      SELECT p.id, p.sku, p.name, p.unit, p.reorder_level, COALESCE(SUM(s.quantity - s.reserved), 0) AS available
      FROM products p LEFT JOIN stock_levels s ON s.product_id = p.id
      WHERE p.active AND p.reorder_level > 0
      GROUP BY p.id
      HAVING COALESCE(SUM(s.quantity - s.reserved), 0) <= p.reorder_level
      ORDER BY p.sku""";

  private final NamedParameterJdbcTemplate jdbc;
  private final EmailSender email;
  private final Clock clock;

  public AlertService(NamedParameterJdbcTemplate jdbc, EmailSender email, Clock clock) {
    this.jdbc = jdbc;
    this.email = email;
    this.clock = clock;
  }

  @Scheduled(cron = "${app.alerts.low-stock-cron}")
  public void scheduledScan() {
    ScanResult r = scan();
    log.info("Low-stock scan: {} alert(s) opened, {} closed", r.opened(), r.closed());
  }

  @Transactional
  public ScanResult scan() {
    Timestamp now = Timestamp.from(Instant.now(clock));
    List<LowStock> low = jdbc.query(LOW_STOCK, (rs, i) -> new LowStock(rs.getLong("id"), rs.getString("sku"),
        rs.getString("name"), rs.getString("unit"), rs.getBigDecimal("available"),
        rs.getBigDecimal("reorder_level")));

    int closed = jdbc.update("""
        UPDATE notifications n SET closed_at = :now, close_reason = 'RESTOCKED'
        WHERE n.type = 'LOW_STOCK' AND n.closed_at IS NULL
          AND NOT EXISTS (SELECT 1 FROM (""" + LOW_STOCK + ") l WHERE l.id = n.product_id)",
        new MapSqlParameterSource("now", now));

    List<LowStock> opened = new ArrayList<>();
    for (LowStock l : low) {
      String message = "%s (%s) is low: %s %s available, reorder level %s".formatted(l.name(), l.sku(),
          plain(l.available()), l.unit(), plain(l.reorderLevel()));
      List<Long> ids = jdbc.queryForList("""
          INSERT INTO notifications (type, product_id, message, created_at) VALUES ('LOW_STOCK', :productId, :message, :now)
          ON CONFLICT (product_id, type) WHERE closed_at IS NULL DO NOTHING
          RETURNING id""", new MapSqlParameterSource("productId", l.productId()).addValue("message",
          message.length() > 255 ? message.substring(0, 255) : message).addValue("now", now), Long.class);
      if (!ids.isEmpty()) {
        opened.add(l);
      }
    }
    if (!opened.isEmpty()) {
      notifyManagers(opened);
    }
    return new ScanResult(opened.size(), closed);
  }

  private void notifyManagers(List<LowStock> opened) {
    List<String> to = jdbc.queryForList(
        "SELECT email FROM users WHERE enabled AND role IN ('ADMIN', 'MANAGER') ORDER BY email",
        new MapSqlParameterSource(), String.class);
    StringBuilder body = new StringBuilder("These products are at or below their reorder level:\n\n");
    opened.forEach(l -> body.append("- ").append(l.sku()).append(' ').append(l.name()).append(": ")
        .append(plain(l.available())).append(' ').append(l.unit()).append(" available (reorder at ")
        .append(plain(l.reorderLevel())).append(")\n"));
    email.send(to, "StockSense: " + opened.size() + " product(s) need reordering", body.toString());
  }

  @Transactional(readOnly = true)
  public PageResponse<Alert> list(boolean openOnly, int page, int size) {
    String where = openOnly ? " WHERE n.closed_at IS NULL" : "";
    MapSqlParameterSource params = new MapSqlParameterSource("size", size).addValue("offset", (long) page * size);
    List<Alert> rows = jdbc.query("""
        SELECT n.id, n.type, n.product_id, p.sku, p.name, n.message, n.created_at, n.closed_at, u.full_name,
               n.close_reason
        FROM notifications n
        LEFT JOIN products p ON p.id = n.product_id
        LEFT JOIN users u ON u.id = n.closed_by""" + where + " ORDER BY n.created_at DESC, n.id DESC LIMIT :size OFFSET :offset",
        params, (rs, i) -> new Alert(rs.getLong(1), rs.getString(2), (Long) rs.getObject(3), rs.getString(4),
            rs.getString(5), rs.getString(6), rs.getTimestamp(7).toInstant(),
            rs.getTimestamp(8) == null ? null : rs.getTimestamp(8).toInstant(), rs.getString(9), rs.getString(10)));
    Long total = jdbc.queryForObject("SELECT count(*) FROM notifications n" + where, params, Long.class);
    long t = total == null ? 0 : total;
    return new PageResponse<>(rows, page, size, t, (int) ((t + size - 1) / size));
  }

  @Transactional(readOnly = true)
  public long openCount() {
    Long n = jdbc.queryForObject("SELECT count(*) FROM notifications WHERE closed_at IS NULL",
        new MapSqlParameterSource(), Long.class);
    return n == null ? 0 : n;
  }

  @Transactional
  public void acknowledge(Long id) {
    int n = jdbc.update("""
        UPDATE notifications SET closed_at = :now, closed_by = :user, close_reason = 'ACKNOWLEDGED'
        WHERE id = :id AND closed_at IS NULL""", new MapSqlParameterSource("id", id)
        .addValue("now", Timestamp.from(Instant.now(clock))).addValue("user", CurrentUser.idOrNull()));
    if (n == 0) {
      Long exists = jdbc.queryForObject("SELECT count(*) FROM notifications WHERE id = :id",
          new MapSqlParameterSource("id", id), Long.class);
      if (exists == null || exists == 0) {
        throw ApiException.notFound("Alert", id);
      }
    }
  }

  private static String plain(BigDecimal n) {
    return n.stripTrailingZeros().toPlainString();
  }
}
