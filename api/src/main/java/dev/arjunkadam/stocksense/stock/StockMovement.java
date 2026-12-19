package dev.arjunkadam.stocksense.stock;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import org.hibernate.annotations.Immutable;

/** One ledger row. Hibernate never updates it and a database trigger rejects UPDATE, DELETE and TRUNCATE. */
@Entity
@Immutable
@Table(name = "stock_movements")
public class StockMovement {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private MovementType type;

  @Column(name = "product_id", nullable = false)
  private Long productId;

  @Column(name = "from_warehouse_id")
  private Long fromWarehouseId;

  @Column(name = "to_warehouse_id")
  private Long toWarehouseId;

  @Column(nullable = false)
  private BigDecimal quantity;

  @Column(name = "unit_cost")
  private BigDecimal unitCost;

  private String reference;

  private String note;

  @Column(name = "created_by")
  private Long createdBy;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  protected StockMovement() {}

  StockMovement(MovementType type, Long productId, Long fromWarehouseId, Long toWarehouseId, BigDecimal quantity,
      BigDecimal unitCost, String reference, String note, Long createdBy, Instant createdAt) {
    this.type = type;
    this.productId = productId;
    this.fromWarehouseId = fromWarehouseId;
    this.toWarehouseId = toWarehouseId;
    this.quantity = quantity;
    this.unitCost = unitCost;
    this.reference = reference;
    this.note = note;
    this.createdBy = createdBy;
    this.createdAt = createdAt;
  }

  public Long getId() {
    return id;
  }

  public MovementType getType() {
    return type;
  }

  public Long getProductId() {
    return productId;
  }

  public Long getFromWarehouseId() {
    return fromWarehouseId;
  }

  public Long getToWarehouseId() {
    return toWarehouseId;
  }

  public BigDecimal getQuantity() {
    return quantity;
  }

  public BigDecimal getUnitCost() {
    return unitCost;
  }

  public String getReference() {
    return reference;
  }

  public String getNote() {
    return note;
  }

  public Long getCreatedBy() {
    return createdBy;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
