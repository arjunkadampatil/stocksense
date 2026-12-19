package dev.arjunkadam.stocksense.alerts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import dev.arjunkadam.stocksense.auth.Role;
import dev.arjunkadam.stocksense.catalog.Product;
import dev.arjunkadam.stocksense.catalog.Warehouse;
import dev.arjunkadam.stocksense.stock.MovementType;
import dev.arjunkadam.stocksense.stock.StockService;
import dev.arjunkadam.stocksense.support.IntegrationTest;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;

class AlertsAndDashboardIT extends IntegrationTest {

  @Autowired StockService stock;
  @Autowired AlertService alerts;
  @MockitoSpyBean EmailSender email;

  private JsonNode openAlertFor(Product p) throws Exception {
    JsonNode page = body(mvc.perform(get("/api/alerts?size=100", Role.STAFF)));
    for (JsonNode a : page.get("content")) {
      if (a.get("productId").asLong() == p.getId()) {
        return a;
      }
    }
    return null;
  }

  @Test
  void scanOpensOneAlertPerLowProductEmailsManagersAndClosesOnRestock() throws Exception {
    user(Role.MANAGER);
    Product p = product("5");
    Warehouse w = warehouse();
    stock.record(new StockService.Command(MovementType.IN, p.getId(), null, w.getId(), new BigDecimal("3"), null, "T",
        null));

    mvc.perform(post("/api/alerts/scan", Role.STAFF, null)).andExpect(status().isForbidden());
    JsonNode first = body(mvc.perform(post("/api/alerts/scan", Role.MANAGER, null)).andExpect(status().isOk()));
    assertThat(first.get("opened").asInt()).isGreaterThanOrEqualTo(1);
    JsonNode alert = openAlertFor(p);
    assertThat(alert).isNotNull();
    assertThat(alert.get("message").asText()).contains(p.getSku(), "3 PCS available", "reorder level 5");

    @SuppressWarnings("unchecked")
    ArgumentCaptor<List<String>> to = ArgumentCaptor.forClass(List.class);
    verify(email, atLeastOnce()).send(to.capture(), contains("need reordering"), anyString());
    assertThat(to.getValue()).contains("manager@stocksense.test");

    // Scanning again must not duplicate the open alert.
    alerts.scan();
    JsonNode all = body(mvc.perform(get("/api/alerts?open=false&size=100", Role.STAFF)));
    long forProduct = 0;
    for (JsonNode a : all.get("content")) {
      forProduct += a.get("productId").asLong() == p.getId() ? 1 : 0;
    }
    assertThat(forProduct).isEqualTo(1);

    stock.record(new StockService.Command(MovementType.IN, p.getId(), null, w.getId(), BigDecimal.TEN, null, "T",
        null));
    assertThat(alerts.scan().closed()).isGreaterThanOrEqualTo(1);
    assertThat(openAlertFor(p)).isNull();
    mvc.perform(get("/api/alerts?open=false&size=100", Role.STAFF))
        .andExpect(jsonPath("$.content[?(@.productId == " + p.getId() + ")].closeReason").value("RESTOCKED"));
  }

  @Test
  void anyoneCanAcknowledgeAnAlert() throws Exception {
    Product p = product("2");
    alerts.scan();
    JsonNode alert = openAlertFor(p);
    long before = body(mvc.perform(get("/api/alerts/count", Role.STAFF))).get("open").asLong();
    mvc.perform(post("/api/alerts/" + alert.get("id").asLong() + "/acknowledge", Role.STAFF, null))
        .andExpect(status().isNoContent());
    mvc.perform(post("/api/alerts/" + alert.get("id").asLong() + "/acknowledge", Role.STAFF, null))
        .andExpect(status().isNoContent());
    assertThat(body(mvc.perform(get("/api/alerts/count", Role.STAFF))).get("open").asLong()).isEqualTo(before - 1);
    mvc.perform(post("/api/alerts/999999/acknowledge", Role.STAFF, null)).andExpect(status().isNotFound());
  }

  @Test
  void dashboardReportsValueMovementsAndTopMoversAndIsEvictedOnChange() throws Exception {
    Product p = product("0");
    Warehouse w = warehouse();
    JsonNode before = body(mvc.perform(get("/api/dashboard", Role.STAFF)).andExpect(status().isOk()));
    assertThat(before.get("movements").size()).isEqualTo(30);

    stock.record(new StockService.Command(MovementType.IN, p.getId(), null, w.getId(), new BigDecimal("1000"), null,
        "T", null));
    stock.record(new StockService.Command(MovementType.OUT, p.getId(), w.getId(), null, new BigDecimal("900"), null,
        "T", null));

    JsonNode after = body(mvc.perform(get("/api/dashboard", Role.STAFF)));
    assertThat(after.get("stockValue").decimalValue().subtract(before.get("stockValue").decimalValue()))
        .isEqualByComparingTo("10000");
    JsonNode today = after.get("movements").get(29);
    assertThat(today.get("outValue").decimalValue()).isGreaterThanOrEqualTo(new BigDecimal("90000"));
    assertThat(after.get("topMovers").get(0).get("sku").asText()).isEqualTo(p.getSku());
    assertThat(after.get("stockByCategory").isArray()).isTrue();
  }
}
