package dev.arjunkadam.stocksense.stock;

import dev.arjunkadam.stocksense.common.PageResponse;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read side of the ledger: plain SQL, because running balances and reconciliation are window and set queries. */
@Service
@Transactional(readOnly = true)
public class LedgerService {

  public record LedgerEntry(Long id, MovementType type, Long productId, String sku, String productName, String unit,
      Long fromWarehouseId, String fromWarehouse, Long toWarehouseId, String toWarehouse, BigDecimal quantity,
      BigDecimal unitCost, String reference, String note, String createdBy, Instant createdAt,
      BigDecimal balanceAfter) {}

  public record Filter(Long productId, Long warehouseId, MovementType type, Instant from, Instant to,
      String reference) {}

  public record Mismatch(Long productId, String sku, Long warehouseId, String warehouse, BigDecimal stockLevel,
      BigDecimal ledgerTotal) {}

  public record Reconciliation(boolean consistent, long stockRows, long movements, List<Mismatch> mismatches) {}

  private static final String SELECT = """
      SELECT m.id, m.type, m.product_id, p.sku, p.name AS product_name, p.unit,
             m.from_warehouse_id, fw.code AS from_code, m.to_warehouse_id, tw.code AS to_code,
             m.quantity, m.unit_cost, m.reference, m.note, u.full_name AS created_by, m.created_at %s
      FROM stock_movements m
      JOIN products p ON p.id = m.product_id
      LEFT JOIN warehouses fw ON fw.id = m.from_warehouse_id
      LEFT JOIN warehouses tw ON tw.id = m.to_warehouse_id
      LEFT JOIN users u ON u.id = m.created_by
      """;

  // Net change to the product's total stock: transfers move stock between warehouses and leave it unchanged.
  private static final String DELTA = """
      CASE WHEN m.to_warehouse_id IS NOT NULL AND m.from_warehouse_id IS NULL THEN m.quantity
           WHEN m.from_warehouse_id IS NOT NULL AND m.to_warehouse_id IS NULL THEN -m.quantity
           ELSE 0 END""";

  private final NamedParameterJdbcTemplate jdbc;

  public LedgerService(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public PageResponse<LedgerEntry> forProduct(Long productId, int page, int size) {
    String sql = "SELECT * FROM (" + SELECT.formatted(", SUM(" + DELTA + ") OVER (ORDER BY m.created_at, m.id) AS balance")
        + " WHERE m.product_id = :productId) t ORDER BY created_at DESC, id DESC LIMIT :size OFFSET :offset";
    MapSqlParameterSource params = new MapSqlParameterSource("productId", productId)
        .addValue("size", size).addValue("offset", (long) page * size);
    List<LedgerEntry> rows = jdbc.query(sql, params, (rs, i) -> map(rs, true));
    Long total = jdbc.queryForObject("SELECT count(*) FROM stock_movements WHERE product_id = :productId", params,
        Long.class);
    return page(rows, page, size, total == null ? 0 : total);
  }

  public PageResponse<LedgerEntry> search(Filter f, int page, int size) {
    List<String> where = new ArrayList<>();
    MapSqlParameterSource params = new MapSqlParameterSource();
    if (f.productId() != null) {
      where.add("m.product_id = :productId");
      params.addValue("productId", f.productId());
    }
    if (f.warehouseId() != null) {
      where.add("(m.from_warehouse_id = :warehouseId OR m.to_warehouse_id = :warehouseId)");
      params.addValue("warehouseId", f.warehouseId());
    }
    if (f.type() != null) {
      where.add("m.type = :type");
      params.addValue("type", f.type().name());
    }
    if (f.from() != null) {
      where.add("m.created_at >= :from");
      params.addValue("from", Timestamp.from(f.from()));
    }
    if (f.to() != null) {
      where.add("m.created_at < :to");
      params.addValue("to", Timestamp.from(f.to()));
    }
    if (f.reference() != null && !f.reference().isBlank()) {
      where.add("m.reference = :reference");
      params.addValue("reference", f.reference().trim());
    }
    String clause = where.isEmpty() ? "" : " WHERE " + String.join(" AND ", where);
    params.addValue("size", size).addValue("offset", (long) page * size);
    List<LedgerEntry> rows = jdbc.query(SELECT.formatted("") + clause
        + " ORDER BY m.created_at DESC, m.id DESC LIMIT :size OFFSET :offset", params, (rs, i) -> map(rs, false));
    Long total = jdbc.queryForObject("SELECT count(*) FROM stock_movements m" + clause, params, Long.class);
    return page(rows, page, size, total == null ? 0 : total);
  }

  public LedgerEntry get(Long id) {
    return jdbc.queryForObject(SELECT.formatted("") + " WHERE m.id = :id", new MapSqlParameterSource("id", id),
        (rs, i) -> map(rs, false));
  }

  /** Recomputes every stock level from the ledger and lists any row where they disagree. */
  public Reconciliation reconcile() {
    List<Mismatch> mismatches = jdbc.query("""
        WITH ledger AS (
          SELECT product_id, to_warehouse_id AS warehouse_id, quantity AS delta
          FROM stock_movements WHERE to_warehouse_id IS NOT NULL
          UNION ALL
          SELECT product_id, from_warehouse_id, -quantity
          FROM stock_movements WHERE from_warehouse_id IS NOT NULL
        ), sums AS (
          SELECT product_id, warehouse_id, SUM(delta) AS qty FROM ledger GROUP BY product_id, warehouse_id
        )
        SELECT x.product_id, p.sku, x.warehouse_id, w.code, x.level_qty, x.ledger_qty FROM (
          SELECT COALESCE(s.product_id, l.product_id) AS product_id, COALESCE(s.warehouse_id, l.warehouse_id)
                 AS warehouse_id, COALESCE(s.quantity, 0) AS level_qty, COALESCE(l.qty, 0) AS ledger_qty
          FROM stock_levels s FULL JOIN sums l
            ON l.product_id = s.product_id AND l.warehouse_id = s.warehouse_id
        ) x
        JOIN products p ON p.id = x.product_id
        JOIN warehouses w ON w.id = x.warehouse_id
        WHERE x.level_qty <> x.ledger_qty
        ORDER BY p.sku, w.code""", new MapSqlParameterSource(), (rs, i) -> new Mismatch(rs.getLong(1),
        rs.getString(2), rs.getLong(3), rs.getString(4), rs.getBigDecimal(5), rs.getBigDecimal(6)));
    Long rows = jdbc.queryForObject("SELECT count(*) FROM stock_levels", new MapSqlParameterSource(), Long.class);
    Long moves = jdbc.queryForObject("SELECT count(*) FROM stock_movements", new MapSqlParameterSource(), Long.class);
    return new Reconciliation(mismatches.isEmpty(), rows == null ? 0 : rows, moves == null ? 0 : moves, mismatches);
  }

  private static PageResponse<LedgerEntry> page(List<LedgerEntry> rows, int page, int size, long total) {
    return new PageResponse<>(rows, page, size, total, (int) ((total + size - 1) / size));
  }

  private static LedgerEntry map(ResultSet rs, boolean withBalance) throws SQLException {
    return new LedgerEntry(
        rs.getLong("id"),
        MovementType.valueOf(rs.getString("type")),
        rs.getLong("product_id"),
        rs.getString("sku"),
        rs.getString("product_name"),
        rs.getString("unit"),
        (Long) rs.getObject("from_warehouse_id"),
        rs.getString("from_code"),
        (Long) rs.getObject("to_warehouse_id"),
        rs.getString("to_code"),
        rs.getBigDecimal("quantity"),
        rs.getBigDecimal("unit_cost"),
        rs.getString("reference"),
        rs.getString("note"),
        rs.getString("created_by"),
        rs.getTimestamp("created_at").toInstant(),
        withBalance ? rs.getBigDecimal("balance") : null);
  }
}
