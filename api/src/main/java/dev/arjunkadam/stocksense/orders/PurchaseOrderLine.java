package dev.arjunkadam.stocksense.orders;

import dev.arjunkadam.stocksense.catalog.Product;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;

@Entity
@Table(name = "purchase_order_lines")
public class PurchaseOrderLine {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "purchase_order_id")
  private PurchaseOrder purchaseOrder;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "product_id")
  private Product product;

  @Column(nullable = false)
  private BigDecimal quantity;

  @Column(name = "unit_cost", nullable = false)
  private BigDecimal unitCost;

  protected PurchaseOrderLine() {}

  public PurchaseOrderLine(PurchaseOrder purchaseOrder, Product product, BigDecimal quantity, BigDecimal unitCost) {
    this.purchaseOrder = purchaseOrder;
    this.product = product;
    this.quantity = quantity;
    this.unitCost = unitCost;
  }

  public Long getId() {
    return id;
  }

  public Product getProduct() {
    return product;
  }

  public BigDecimal getQuantity() {
    return quantity;
  }

  public BigDecimal getUnitCost() {
    return unitCost;
  }
}
