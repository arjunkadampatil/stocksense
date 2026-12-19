package dev.arjunkadam.stocksense.stock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import dev.arjunkadam.stocksense.auth.Role;
import dev.arjunkadam.stocksense.catalog.Product;
import dev.arjunkadam.stocksense.catalog.Warehouse;
import dev.arjunkadam.stocksense.support.IntegrationTest;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class MovementIT extends IntegrationTest {

  @Autowired JdbcTemplate jdbc;

  private Map<String, Object> movement(String type, Product p, Warehouse from, Warehouse to, Object qty) {
    Map<String, Object> m = new HashMap<>();
    m.put("type", type);
    m.put("productId", p.getId());
    m.put("fromWarehouseId", from == null ? null : from.getId());
    m.put("toWarehouseId", to == null ? null : to.getId());
    m.put("quantity", qty);
    m.put("note", "test");
    return m;
  }

  @Test
  void everyMovementTypeUpdatesStockAndTheLedgerKeepsARunningTotal() throws Exception {
    Product p = product("0");
    Warehouse a = warehouse();
    Warehouse b = warehouse();

    mvc.perform(post("/api/movements", Role.STAFF, movement("IN", p, null, a, "10.5")))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.toWarehouse").value(a.getCode()))
        .andExpect(jsonPath("$.createdBy").value("Test staff"));
    mvc.perform(post("/api/movements", Role.STAFF, movement("TRANSFER", p, a, b, 4))).andExpect(status().isCreated());
    mvc.perform(post("/api/movements", Role.STAFF, movement("OUT", p, b, null, "1.5"))).andExpect(status().isCreated());
    mvc.perform(post("/api/movements", Role.MANAGER, movement("ADJUSTMENT", p, a, null, 1)))
        .andExpect(status().isCreated());

    JsonNode detail = body(mvc.perform(get("/api/products/" + p.getId(), Role.STAFF)));
    assertThat(detail.get("product").get("onHand").decimalValue()).isEqualByComparingTo("8");

    JsonNode ledger = body(mvc.perform(get("/api/products/" + p.getId() + "/ledger?size=10", Role.STAFF)));
    assertThat(ledger.get("totalElements").asInt()).isEqualTo(4);
    // Newest first: ADJUSTMENT -1 -> 8, OUT -1.5 -> 9, TRANSFER 0 -> 10.5, IN +10.5 -> 10.5
    assertThat(ledger.get("content").get(0).get("balanceAfter").decimalValue()).isEqualByComparingTo("8");
    assertThat(ledger.get("content").get(1).get("balanceAfter").decimalValue()).isEqualByComparingTo("9");
    assertThat(ledger.get("content").get(2).get("balanceAfter").decimalValue()).isEqualByComparingTo("10.5");

    JsonNode search = body(mvc.perform(get("/api/movements?type=TRANSFER&productId=" + p.getId() + "&warehouseId="
        + b.getId() + "&reference=&from=2020-01-01T00:00:00Z&to=2999-01-01T00:00:00Z", Role.STAFF)));
    assertThat(search.get("totalElements").asInt()).isEqualTo(1);
    mvc.perform(get("/api/products/999999/ledger", Role.STAFF)).andExpect(status().isNotFound());
  }

  @Test
  void movementsAreValidatedAgainstTheirShapeAndStock() throws Exception {
    Product p = product("0");
    Warehouse a = warehouse();
    Warehouse b = warehouse();
    mvc.perform(post("/api/movements", Role.STAFF, movement("IN", p, a, null, 1)))
        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("invalid_movement"));
    mvc.perform(post("/api/movements", Role.STAFF, movement("OUT", p, null, a, 1)))
        .andExpect(status().isBadRequest());
    mvc.perform(post("/api/movements", Role.STAFF, movement("TRANSFER", p, a, a, 1)))
        .andExpect(status().isBadRequest());
    mvc.perform(post("/api/movements", Role.MANAGER, movement("ADJUSTMENT", p, a, b, 1)))
        .andExpect(status().isBadRequest());
    mvc.perform(post("/api/movements", Role.STAFF, movement("IN", p, null, a, "0.0001")))
        .andExpect(status().isBadRequest());
    mvc.perform(post("/api/movements", Role.STAFF, movement("OUT", p, a, null, 1)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("insufficient_stock"))
        .andExpect(jsonPath("$.warehouse").value(a.getCode()))
        .andExpect(jsonPath("$.available").value(0));
    Map<String, Object> unknownWarehouse = movement("IN", p, null, a, 1);
    unknownWarehouse.put("toWarehouseId", 999_999);
    mvc.perform(post("/api/movements", Role.STAFF, unknownWarehouse)).andExpect(status().isNotFound());
    Map<String, Object> unknownProduct = movement("IN", p, null, a, 1);
    unknownProduct.put("productId", 999_999);
    mvc.perform(post("/api/movements", Role.STAFF, unknownProduct)).andExpect(status().isNotFound());
    mvc.perform(post("/api/movements", Role.STAFF, Map.of("type", "TELEPORT", "productId", 1, "quantity", 1)))
        .andExpect(status().isBadRequest());
  }

  @Test
  void onlyManagersAndAdminsMayAdjustStock() throws Exception {
    Product p = product("0");
    Warehouse a = warehouse();
    mvc.perform(post("/api/movements", Role.STAFF, movement("ADJUSTMENT", p, null, a, 1)))
        .andExpect(status().isForbidden());
    mvc.perform(post("/api/movements", Role.ADMIN, movement("ADJUSTMENT", p, null, a, 1)))
        .andExpect(status().isCreated());
    mvc.perform(get("/api/audit?action=STOCK_ADJUSTED", Role.ADMIN))
        .andExpect(jsonPath("$.content[0].details").value(org.hamcrest.Matchers.startsWith(p.getSku() + " +1")));
  }

  @Test
  void theLedgerIsAppendOnlyInTheDatabaseItself() throws Exception {
    Product p = product("0");
    Warehouse a = warehouse();
    long id = body(mvc.perform(post("/api/movements", Role.STAFF, movement("IN", p, null, a, 3))))
        .get("id").asLong();
    assertThatThrownBy(() -> jdbc.update("UPDATE stock_movements SET quantity = 300 WHERE id = ?", id))
        .hasMessageContaining("append-only ledger");
    assertThatThrownBy(() -> jdbc.update("DELETE FROM stock_movements WHERE id = ?", id))
        .hasMessageContaining("append-only ledger");
    assertThatThrownBy(() -> jdbc.execute("TRUNCATE stock_movements CASCADE"))
        .hasMessageContaining("append-only ledger");
  }

  @Test
  void reconciliationAgreesWithTheLedgerAndIsForManagers() throws Exception {
    mvc.perform(get("/api/stock/reconciliation", Role.MANAGER))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.consistent").value(true))
        .andExpect(jsonPath("$.mismatches.length()").value(0));
    mvc.perform(get("/api/stock/reconciliation", Role.STAFF)).andExpect(status().isForbidden());
  }
}
