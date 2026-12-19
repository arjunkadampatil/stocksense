package dev.arjunkadam.stocksense.stock;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Comparator;

/** Identifies one stock_levels row. Locks are always taken in this natural order, so concurrent movements cannot deadlock. */
@Embeddable
public record StockKey(
    @Column(name = "product_id") Long productId,
    @Column(name = "warehouse_id") Long warehouseId) implements Serializable, Comparable<StockKey> {

  private static final Comparator<StockKey> ORDER =
      Comparator.comparing(StockKey::productId).thenComparing(StockKey::warehouseId);

  @Override
  public int compareTo(StockKey other) {
    return ORDER.compare(this, other);
  }
}
