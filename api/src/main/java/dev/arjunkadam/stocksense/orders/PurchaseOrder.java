package dev.arjunkadam.stocksense.orders;

import dev.arjunkadam.stocksense.catalog.Supplier;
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
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "purchase_orders")
public class PurchaseOrder {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, unique = true, updatable = false)
  private String number;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "supplier_id")
  private Supplier supplier;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "warehouse_id")
  private Warehouse warehouse;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private PurchaseOrderStatus status = PurchaseOrderStatus.DRAFT;

  @Column(name = "expected_date")
  private LocalDate expectedDate;

  private String notes;

  @Column(name = "created_by", updatable = false)
  private Long createdBy;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "ordered_at")
  private Instant orderedAt;

  @Column(name = "received_at")
  private Instant receivedAt;

  @Column(name = "cancelled_at")
  private Instant cancelledAt;

  @Version
  private long version;

  @OneToMany(mappedBy = "purchaseOrder", cascade = CascadeType.ALL, orphanRemoval = true)
  @OrderBy("id")
  private List<PurchaseOrderLine> lines = new ArrayList<>();

  protected PurchaseOrder() {}

  public PurchaseOrder(String number, Long createdBy, Instant createdAt) {
    this.number = number;
    this.createdBy = createdBy;
    this.createdAt = createdAt;
  }

  public void requireDraft() {
    if (status != PurchaseOrderStatus.DRAFT) {
      throw invalid("edit");
    }
  }

  public void markOrdered(Instant at) {
    if (status != PurchaseOrderStatus.DRAFT) {
      throw invalid("place");
    }
    if (lines.isEmpty()) {
      throw ApiException.conflict("empty_order", "Add at least one line before placing the order.");
    }
    status = PurchaseOrderStatus.ORDERED;
    orderedAt = at;
  }

  public void markReceived(Instant at) {
    if (status != PurchaseOrderStatus.ORDERED) {
      throw invalid("receive");
    }
    status = PurchaseOrderStatus.RECEIVED;
    receivedAt = at;
  }

  public void markCancelled(Instant at) {
    if (status != PurchaseOrderStatus.DRAFT && status != PurchaseOrderStatus.ORDERED) {
      throw invalid("cancel");
    }
    status = PurchaseOrderStatus.CANCELLED;
    cancelledAt = at;
  }

  private ApiException invalid(String action) {
    return ApiException.conflict("invalid_status", "Cannot " + action + " purchase order " + number + " while it is "
        + status + ".").with("currentStatus", status);
  }

  public BigDecimal total() {
    return lines.stream().map(l -> l.getQuantity().multiply(l.getUnitCost())).reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  public Long getId() {
    return id;
  }

  public String getNumber() {
    return number;
  }

  public Supplier getSupplier() {
    return supplier;
  }

  public void setSupplier(Supplier supplier) {
    this.supplier = supplier;
  }

  public Warehouse getWarehouse() {
    return warehouse;
  }

  public void setWarehouse(Warehouse warehouse) {
    this.warehouse = warehouse;
  }

  public PurchaseOrderStatus getStatus() {
    return status;
  }

  public LocalDate getExpectedDate() {
    return expectedDate;
  }

  public void setExpectedDate(LocalDate expectedDate) {
    this.expectedDate = expectedDate;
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

  public Instant getOrderedAt() {
    return orderedAt;
  }

  public Instant getReceivedAt() {
    return receivedAt;
  }

  public Instant getCancelledAt() {
    return cancelledAt;
  }

  public long getVersion() {
    return version;
  }

  public List<PurchaseOrderLine> getLines() {
    return lines;
  }
}
