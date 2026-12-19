package dev.arjunkadam.stocksense.stock;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "stock_levels")
public class StockLevel {

  @EmbeddedId
  private StockKey key;

  @Column(nullable = false)
  private BigDecimal quantity = BigDecimal.ZERO;

  @Column(nullable = false)
  private BigDecimal reserved = BigDecimal.ZERO;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt = Instant.now();

  protected StockLevel() {}

  public StockLevel(StockKey key) {
    this.key = key;
  }

  public BigDecimal available() {
    return quantity.subtract(reserved);
  }

  void add(BigDecimal qty, Instant at) {
    quantity = quantity.add(qty);
    updatedAt = at;
  }

  void remove(BigDecimal qty, boolean fromReserved, Instant at) {
    quantity = quantity.subtract(qty);
    if (fromReserved) {
      reserved = reserved.subtract(qty);
    }
    updatedAt = at;
  }

  void reserve(BigDecimal qty, Instant at) {
    reserved = reserved.add(qty);
    updatedAt = at;
  }

  void release(BigDecimal qty, Instant at) {
    reserved = reserved.subtract(qty).max(BigDecimal.ZERO);
    updatedAt = at;
  }

  public StockKey getKey() {
    return key;
  }

  public BigDecimal getQuantity() {
    return quantity;
  }

  public BigDecimal getReserved() {
    return reserved;
  }
}
