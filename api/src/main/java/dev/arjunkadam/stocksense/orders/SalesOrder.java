package dev.arjunkadam.stocksense.orders;

import dev.arjunkadam.stocksense.catalog.Warehouse;
import dev.arjunkadam.stocksense.common.ApiException;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "sales_orders")
public class SalesOrder {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, unique = true, updatable = false)
  private String number;

  @Column(name = "customer_name", nullable = false)
  private String customerName;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "warehouse_id")
  private Warehouse warehouse;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private SalesOrderStatus status = SalesOrderStatus.DRAFT;

  private String notes;

  @Column(name = "created_by", updatable = false)
  private Long createdBy;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "reserved_at")
  private Instant reservedAt;

  @Column(name = "shipped_at")
  private Instant shippedAt;

  @Column(name = "cancelled_at")
  private Instant cancelledAt;

  @Version
  private long version;

  @OneToMany(mappedBy = "salesOrder", cascade = CascadeType.ALL, orphanRemoval = true)
  @OrderBy("id")
  private List<SalesOrderLine> lines = new ArrayList<>();

  protected SalesOrder() {}

  public SalesOrder(String number, Long createdBy, Instant createdAt) {
    this.number = number;
    this.createdBy = createdBy;
    this.createdAt = createdAt;
  }

  public void requireDraft() {
    if (status != SalesOrderStatus.DRAFT) {
      throw invalid("edit");
    }
  }

  public void markReserved(Instant at) {
    if (status != SalesOrderStatus.DRAFT) {
      throw invalid("reserve stock for");
    }
    if (lines.isEmpty()) {
      throw ApiException.conflict("empty_order", "Add at least one line before reserving stock.");
    }
    status = SalesOrderStatus.RESERVED;
    reservedAt = at;
  }

  public void markShipped(Instant at) {
    if (status != SalesOrderStatus.RESERVED) {
      throw invalid("ship");
    }
    status = SalesOrderStatus.SHIPPED;
    shippedAt = at;
  }

  /** Returns true if the order held reserved stock that must now be released. */
  public boolean markCancelled(Instant at) {
    if (status != SalesOrderStatus.DRAFT && status != SalesOrderStatus.RESERVED) {
      throw invalid("cancel");
    }
    boolean held = status == SalesOrderStatus.RESERVED;
    status = SalesOrderStatus.CANCELLED;
    cancelledAt = at;
    return held;
  }

  private ApiException invalid(String action) {
    return ApiException.conflict("invalid_status", "Cannot " + action + " sales order " + number + " while it is "
        + status + ".").with("currentStatus", status);
  }

  public BigDecimal total() {
    return lines.stream().map(l -> l.getQuantity().multiply(l.getUnitPrice())).reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  public Long getId() {
    return id;
  }

  public String getNumber() {
    return number;
  }

  public String getCustomerName() {
    return customerName;
  }

  public void setCustomerName(String customerName) {
    this.customerName = customerName;
  }

  public Warehouse getWarehouse() {
    return warehouse;
  }

  public void setWarehouse(Warehouse warehouse) {
    this.warehouse = warehouse;
  }

  public SalesOrderStatus getStatus() {
    return status;
  }

  public String getNotes() {
    return notes;
  }

  public void setNotes(String notes) {
    this.notes = notes;
  }

  public Long getCreatedBy() {
    return createdBy;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getReservedAt() {
    return reservedAt;
  }

  public Instant getShippedAt() {
    return shippedAt;
  }

  public Instant getCancelledAt() {
    return cancelledAt;
  }

  public long getVersion() {
    return version;
  }

  public List<SalesOrderLine> getLines() {
    return lines;
  }
}
