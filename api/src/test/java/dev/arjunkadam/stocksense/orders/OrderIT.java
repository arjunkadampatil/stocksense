package dev.arjunkadam.stocksense.orders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import dev.arjunkadam.stocksense.auth.Role;
import dev.arjunkadam.stocksense.catalog.Product;
import dev.arjunkadam.stocksense.catalog.Supplier;
import dev.arjunkadam.stocksense.catalog.SupplierRepository;
import dev.arjunkadam.stocksense.catalog.Warehouse;
import dev.arjunkadam.stocksense.stock.MovementType;
import dev.arjunkadam.stocksense.stock.StockService;
import dev.arjunkadam.stocksense.support.IntegrationTest;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class OrderIT extends IntegrationTest {

  @Autowired SupplierRepository suppliers;
  @Autowired StockService stock;

  private Supplier supplier() {
    Supplier s = new Supplier();
    s.setName(unique("Supplier"));
    return suppliers.save(s);
  }

  private BigDecimal onHand(Product p) throws Exception {
    return body(mvc.perform(get("/api/products/" + p.getId(), Role.STAFF))).get("product").get("onHand")
        .decimalValue();
  }

  private BigDecimal available(Product p) throws Exception {
    return body(mvc.perform(get("/api/products/" + p.getId(), Role.STAFF))).get("product").get("available")
        .decimalValue();
  }

  @Test
  void purchaseOrderGoesFromDraftToReceivedAndBooksStockIn() throws Exception {
    Product a = product("0");
    Product b = product("0");
    Warehouse w = warehouse();
    Supplier s = supplier();
    Map<String, Object> req = Map.of("supplierId", s.getId(), "warehouseId", w.getId(), "expectedDate", "2030-01-15",
        "lines", List.of(Map.of("productId", a.getId(), "quantity", 5, "unitPrice", "90.50"),
            Map.of("productId", b.getId(), "quantity", 2)));
    JsonNode po = body(mvc.perform(post("/api/purchase-orders", Role.MANAGER, req)).andExpect(status().isCreated()));
    long id = po.get("id").asLong();
    assertThat(po.get("number").asText()).startsWith("PO-");
    assertThat(po.get("total").decimalValue()).isEqualByComparingTo("652.50");

    // Edit the draft: replace both lines with one (same product again, which must not trip the unique key).
    Map<String, Object> edit = Map.of("supplierId", s.getId(), "warehouseId", w.getId(), "version", 0,
        "lines", List.of(Map.of("productId", a.getId(), "quantity", 6)));
    mvc.perform(put("/api/purchase-orders/" + id, Role.MANAGER, edit))
        .andExpect(status().isOk()).andExpect(jsonPath("$.lines.length()").value(1));
    mvc.perform(put("/api/purchase-orders/" + id, Role.MANAGER, edit))
        .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("concurrent_update"));

    mvc.perform(post("/api/purchase-orders/" + id + "/receive", Role.STAFF, null))
        .andExpect(status().isConflict()).andExpect(jsonPath("$.currentStatus").value("DRAFT"));
    mvc.perform(post("/api/purchase-orders/" + id + "/order", Role.STAFF, null)).andExpect(status().isForbidden());
    mvc.perform(post("/api/purchase-orders/" + id + "/order", Role.MANAGER, null))
        .andExpect(jsonPath("$.status").value("ORDERED"));
    mvc.perform(put("/api/purchase-orders/" + id, Role.MANAGER, edit)).andExpect(status().isConflict());
    mvc.perform(post("/api/purchase-orders/" + id + "/receive", Role.STAFF, null))
        .andExpect(jsonPath("$.status").value("RECEIVED"));
    assertThat(onHand(a)).isEqualByComparingTo("6");
    mvc.perform(get("/api/movements?reference=" + po.get("number").asText(), Role.STAFF))
        .andExpect(jsonPath("$.totalElements").value(1))
        .andExpect(jsonPath("$.content[0].unitCost").value(100.0));
    mvc.perform(post("/api/purchase-orders/" + id + "/cancel", Role.MANAGER, null)).andExpect(status().isConflict());

    mvc.perform(get("/api/purchase-orders?status=RECEIVED&supplierId=" + s.getId() + "&q=po-", Role.STAFF))
        .andExpect(jsonPath("$.totalElements").value(1));
    mvc.perform(get("/api/purchase-orders/" + id, Role.STAFF)).andExpect(jsonPath("$.supplierName").value(s.getName()));
  }

  @Test
  void purchaseOrderValidation() throws Exception {
    Product a = product("0");
    Warehouse w = warehouse();
    Supplier s = supplier();
    mvc.perform(post("/api/purchase-orders", Role.MANAGER, Map.of("supplierId", s.getId(), "warehouseId", w.getId(),
        "lines", List.of()))).andExpect(status().isBadRequest());
    mvc.perform(post("/api/purchase-orders", Role.MANAGER, Map.of("supplierId", s.getId(), "warehouseId", w.getId(),
        "lines", List.of(Map.of("productId", a.getId(), "quantity", 1), Map.of("productId", a.getId(), "quantity", 2)))))
        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("duplicate_line"));
    mvc.perform(post("/api/purchase-orders", Role.MANAGER, Map.of("supplierId", 999_999, "warehouseId", w.getId(),
        "lines", List.of(Map.of("productId", a.getId(), "quantity", 1)))))
        .andExpect(jsonPath("$.code").value("unknown_supplier"));
    mvc.perform(post("/api/purchase-orders", Role.MANAGER, Map.of("supplierId", s.getId(), "warehouseId", 999_999,
        "lines", List.of(Map.of("productId", a.getId(), "quantity", 1)))))
        .andExpect(jsonPath("$.code").value("unknown_warehouse"));
    mvc.perform(post("/api/purchase-orders", Role.MANAGER, Map.of("supplierId", s.getId(), "warehouseId", w.getId(),
        "lines", List.of(Map.of("productId", 999_999, "quantity", 1)))))
        .andExpect(jsonPath("$.code").value("unknown_product"));
    long id = body(mvc.perform(post("/api/purchase-orders", Role.MANAGER, Map.of("supplierId", s.getId(),
        "warehouseId", w.getId(), "lines", List.of(Map.of("productId", a.getId(), "quantity", 1)))))).get("id").asLong();
    mvc.perform(post("/api/purchase-orders/" + id + "/cancel", Role.MANAGER, null))
        .andExpect(jsonPath("$.status").value("CANCELLED"));
    mvc.perform(post("/api/purchase-orders/" + id + "/order", Role.MANAGER, null)).andExpect(status().isConflict());
    mvc.perform(get("/api/purchase-orders/999999", Role.STAFF)).andExpect(status().isNotFound());
    mvc.perform(post("/api/purchase-orders/999999/order", Role.MANAGER, null)).andExpect(status().isNotFound());
    mvc.perform(get("/api/purchase-orders?sort=nope", Role.STAFF)).andExpect(status().isBadRequest());
  }

  @Test
  void salesOrderReservesStockShipsItAndCancellingReleasesIt() throws Exception {
    Product p = product("0");
    Warehouse w = warehouse();
    stock.record(new StockService.Command(MovementType.IN, p.getId(), null, w.getId(), BigDecimal.TEN, null, "T", null));

    Map<String, Object> req = Map.of("customerName", "Verma Gate & Grill", "warehouseId", w.getId(),
        "lines", List.of(Map.of("productId", p.getId(), "quantity", 6)));
    JsonNode so = body(mvc.perform(post("/api/sales-orders", Role.MANAGER, req)).andExpect(status().isCreated()));
    long id = so.get("id").asLong();
    assertThat(so.get("lines").get(0).get("unitPrice").decimalValue()).isEqualByComparingTo("125");

    mvc.perform(post("/api/sales-orders/" + id + "/ship", Role.STAFF, null)).andExpect(status().isConflict());
    mvc.perform(post("/api/sales-orders/" + id + "/reserve", Role.STAFF, null)).andExpect(status().isForbidden());
    mvc.perform(post("/api/sales-orders/" + id + "/reserve", Role.MANAGER, null))
        .andExpect(jsonPath("$.status").value("RESERVED"));
    assertThat(available(p)).isEqualByComparingTo("4");
    assertThat(onHand(p)).isEqualByComparingTo("10");

    // Reserved stock is off limits to ordinary OUT movements.
    mvc.perform(post("/api/movements", Role.STAFF, Map.of("type", "OUT", "productId", p.getId(),
        "fromWarehouseId", w.getId(), "quantity", 5))).andExpect(status().isConflict());

    mvc.perform(post("/api/sales-orders/" + id + "/ship", Role.STAFF, null))
        .andExpect(jsonPath("$.status").value("SHIPPED"));
    assertThat(onHand(p)).isEqualByComparingTo("4");
    assertThat(available(p)).isEqualByComparingTo("4");

    long second = body(mvc.perform(post("/api/sales-orders", Role.MANAGER, Map.of("customerName", "Om Sai",
        "warehouseId", w.getId(), "lines", List.of(Map.of("productId", p.getId(), "quantity", 3)))))).get("id").asLong();
    mvc.perform(post("/api/sales-orders/" + second + "/reserve", Role.MANAGER, null));
    assertThat(available(p)).isEqualByComparingTo("1");
    mvc.perform(post("/api/sales-orders/" + second + "/cancel", Role.MANAGER, null))
        .andExpect(jsonPath("$.status").value("CANCELLED"));
    assertThat(available(p)).isEqualByComparingTo("4");

    mvc.perform(get("/api/sales-orders?status=SHIPPED&q=verma", Role.STAFF))
        .andExpect(jsonPath("$.content[0].customerName").value("Verma Gate & Grill"));
    mvc.perform(get("/api/sales-orders/" + id, Role.STAFF)).andExpect(jsonPath("$.total").value(750.0));
  }

  @Test
  void reservingMoreThanIsAvailableFailsWithoutReservingAnything() throws Exception {
    Product plenty = product("0");
    Product scarce = product("0");
    Warehouse w = warehouse();
    stock.record(new StockService.Command(MovementType.IN, plenty.getId(), null, w.getId(), BigDecimal.TEN, null, "T",
        null));
    stock.record(new StockService.Command(MovementType.IN, scarce.getId(), null, w.getId(), BigDecimal.ONE, null, "T",
        null));
    long id = body(mvc.perform(post("/api/sales-orders", Role.MANAGER, Map.of("customerName", "Big order",
        "warehouseId", w.getId(), "lines", List.of(Map.of("productId", plenty.getId(), "quantity", 5),
            Map.of("productId", scarce.getId(), "quantity", 2)))))).get("id").asLong();

    mvc.perform(post("/api/sales-orders/" + id + "/reserve", Role.MANAGER, null))
        .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("insufficient_stock"));
    assertThat(available(plenty)).isEqualByComparingTo("10");
    mvc.perform(get("/api/sales-orders/" + id, Role.STAFF)).andExpect(jsonPath("$.status").value("DRAFT"));

    Map<String, Object> smaller = Map.of("customerName", "Big order", "warehouseId", w.getId(), "version", 0,
        "notes", "cut to what we have", "lines", List.of(Map.of("productId", scarce.getId(), "quantity", 1)));
    mvc.perform(put("/api/sales-orders/" + id, Role.MANAGER, smaller)).andExpect(status().isOk());
    mvc.perform(put("/api/sales-orders/" + id, Role.MANAGER, smaller)).andExpect(status().isConflict());
    mvc.perform(post("/api/sales-orders/" + id + "/reserve", Role.MANAGER, null)).andExpect(status().isOk());
    mvc.perform(put("/api/sales-orders/" + id, Role.MANAGER, smaller)).andExpect(status().isConflict());
    mvc.perform(post("/api/sales-orders/" + id + "/ship", Role.STAFF, null)).andExpect(status().isOk());
    mvc.perform(post("/api/sales-orders/" + id + "/cancel", Role.MANAGER, null)).andExpect(status().isConflict());
    mvc.perform(get("/api/sales-orders/999999", Role.STAFF)).andExpect(status().isNotFound());
    mvc.perform(post("/api/sales-orders/999999/ship", Role.STAFF, null)).andExpect(status().isNotFound());
  }

  @Test
  void anEmptyDraftCannotBePlacedOrReserved() throws Exception {
    PurchaseOrder po = new PurchaseOrder("PO-X", null, java.time.Instant.now());
    org.assertj.core.api.Assertions.assertThatThrownBy(() -> po.markOrdered(java.time.Instant.now()))
        .hasMessageContaining("at least one line");
    SalesOrder so = new SalesOrder("SO-X", null, java.time.Instant.now());
    org.assertj.core.api.Assertions.assertThatThrownBy(() -> so.markReserved(java.time.Instant.now()))
        .hasMessageContaining("at least one line");
    org.assertj.core.api.Assertions.assertThatThrownBy(() -> so.markShipped(java.time.Instant.now()))
        .hasMessageContaining("DRAFT");
  }
}
