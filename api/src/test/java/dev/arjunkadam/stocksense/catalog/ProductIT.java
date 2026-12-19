package dev.arjunkadam.stocksense.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import dev.arjunkadam.stocksense.auth.Role;
import dev.arjunkadam.stocksense.catalog.CatalogDtos.ProductRequest;
import dev.arjunkadam.stocksense.stock.MovementType;
import dev.arjunkadam.stocksense.stock.StockService;
import dev.arjunkadam.stocksense.support.IntegrationTest;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

class ProductIT extends IntegrationTest {

  @Autowired StockService stock;
  @Autowired CategoryRepository categories;

  private ProductRequest request(String sku, Long version) {
    return new ProductRequest(sku, "Angle 40x40x5" + (version == null ? "" : " v" + version), "6 m length", null, null, Unit.LENGTH, new BigDecimal("1150.00"),
        new BigDecimal("1290.00"), new BigDecimal("20"), version);
  }

  @Test
  void managersCreateAndUpdateWithOptimisticVersions() throws Exception {
    String sku = unique("ang").toLowerCase();
    JsonNode created = body(mvc.perform(post("/api/products", Role.MANAGER, request(sku, null)))
        .andExpect(status().isCreated()));
    long id = created.get("id").asLong();
    assertThat(created.get("sku").asText()).isEqualTo(sku.toUpperCase());
    assertThat(created.get("lowStock").asBoolean()).isTrue();

    JsonNode updated = body(mvc.perform(put("/api/products/" + id, Role.MANAGER, request(sku, 0L)))
        .andExpect(status().isOk()));
    assertThat(updated.get("version").asLong()).isEqualTo(1);

    // A second editor still holding version 0 must not silently overwrite the first edit.
    mvc.perform(put("/api/products/" + id, Role.ADMIN, request(sku, 0L)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("concurrent_update"))
        .andExpect(jsonPath("$.currentVersion").value(1));

    mvc.perform(post("/api/products", Role.MANAGER, request(sku, null)))
        .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("duplicate_sku"));
    mvc.perform(post("/api/products", Role.STAFF, request(unique("x"), null))).andExpect(status().isForbidden());
  }

  @Test
  void createRejectsInvalidFieldsAndUnknownReferences() throws Exception {
    ProductRequest bad = new ProductRequest("!", "", null, null, null, null, new BigDecimal("-1"), null, null, null);
    JsonNode problem = body(mvc.perform(post("/api/products", Role.ADMIN, bad)).andExpect(status().isBadRequest()));
    assertThat(problem.get("errors").size()).isGreaterThanOrEqualTo(5);

    ProductRequest unknownCategory = new ProductRequest(unique("c"), "x", null, 999_999L, null, Unit.PCS,
        BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ZERO, null);
    mvc.perform(post("/api/products", Role.ADMIN, unknownCategory))
        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("unknown_category"));
    ProductRequest unknownSupplier = new ProductRequest(unique("s"), "x", null, null, 999_999L, Unit.PCS,
        BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ZERO, null);
    mvc.perform(post("/api/products", Role.ADMIN, unknownSupplier))
        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("unknown_supplier"));
    mvc.perform(get("/api/products/999999", Role.STAFF)).andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("not_found"));
  }

  @Test
  void listFiltersByTextCategoryAndLowStockAndSorts() throws Exception {
    Category cat = new Category();
    cat.setName(unique("Cat"));
    categories.save(cat);
    var w = warehouse();
    Product healthy = product("5");
    Product low = product("50");
    for (Product p : new Product[] {healthy, low}) {
      p.setCategory(cat);
      products.save(p);
      stock.record(new StockService.Command(MovementType.IN, p.getId(), null, w.getId(), BigDecimal.TEN, null, "T",
          null));
    }

    JsonNode lowOnly = body(mvc.perform(get("/api/products?lowStock=true&size=100&categoryId=" + cat.getId(),
        Role.STAFF)).andExpect(status().isOk()));
    assertThat(lowOnly.get("totalElements").asInt()).isEqualTo(1);
    assertThat(lowOnly.get("content").get(0).get("sku").asText()).isEqualTo(low.getSku());

    JsonNode healthyOnly = body(mvc.perform(get("/api/products?lowStock=false&categoryId=" + cat.getId(), Role.STAFF)));
    assertThat(healthyOnly.get("content").get(0).get("sku").asText()).isEqualTo(healthy.getSku());

    JsonNode byText = body(mvc.perform(get("/api/products?q=" + low.getSku().toLowerCase(), Role.STAFF)));
    assertThat(byText.get("totalElements").asInt()).isEqualTo(1);
    assertThat(byText.get("content").get(0).get("onHand").decimalValue()).isEqualByComparingTo("10");

    JsonNode sorted = body(mvc.perform(get("/api/products?sort=sku,desc&size=2&categoryId=" + cat.getId(),
        Role.STAFF)));
    assertThat(sorted.get("content").get(0).get("sku").asText())
        .isGreaterThan(sorted.get("content").get(1).get("sku").asText());

    mvc.perform(get("/api/products?sort=password", Role.STAFF))
        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("invalid_sort"));
    mvc.perform(get("/api/products?supplierId=999999", Role.STAFF))
        .andExpect(jsonPath("$.totalElements").value(0));
    mvc.perform(get("/api/products?q=50%25_off", Role.STAFF)).andExpect(status().isOk());
  }

  @Test
  void productDetailShowsStockPerWarehouseAndArchivingIsAdminOnly() throws Exception {
    Product p = product("1");
    var a = warehouse();
    var b = warehouse();
    stock.record(new StockService.Command(MovementType.IN, p.getId(), null, a.getId(), new BigDecimal("4"), null, "T",
        null));
    stock.record(new StockService.Command(MovementType.TRANSFER, p.getId(), a.getId(), b.getId(), BigDecimal.ONE, null,
        "T", null));

    JsonNode detail = body(mvc.perform(get("/api/products/" + p.getId(), Role.STAFF)).andExpect(status().isOk()));
    assertThat(detail.get("stock").size()).isEqualTo(2);
    assertThat(detail.get("product").get("onHand").decimalValue()).isEqualByComparingTo("4");
    assertThat(detail.get("product").get("stockValue").decimalValue()).isEqualByComparingTo("400");

    mvc.perform(MockMvcRequestBuilders.delete("/api/products/" + p.getId()).header("Authorization",
        bearer(Role.MANAGER))).andExpect(status().isForbidden());
    mvc.perform(MockMvcRequestBuilders.delete("/api/products/" + p.getId()).header("Authorization",
        bearer(Role.ADMIN))).andExpect(status().isNoContent());
    mvc.perform(get("/api/products?active=false&q=" + p.getSku(), Role.STAFF))
        .andExpect(jsonPath("$.totalElements").value(1));
    mvc.perform(post("/api/movements", Role.STAFF, Map.of("type", "IN", "productId", p.getId(), "toWarehouseId",
        a.getId(), "quantity", 1))).andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("product_inactive"));
    mvc.perform(post("/api/products/" + p.getId() + "/restore", Role.ADMIN, null)).andExpect(status().isNoContent());
  }

  @Test
  void csvImportCreatesAndUpdatesBySkuAndExportRoundTrips() throws Exception {
    String sku = unique("CSV");
    String category = unique("Fasteners");
    String csv = "\uFEFFsku,name,category,supplier,unit,unit_cost,selling_price,reorder_level,description\n"
        + sku + ",\"Bolt, M10\"," + category + "," + unique("Supplier") + ",box,520,650,15,Zinc\n"
        + unique("csv2") + ",=HYPERLINK(\"x\"),,,PCS,\"1,200.50\",1500,0,\n";
    JsonNode result = body(mvc.perform(upload(csv, Role.MANAGER)).andExpect(status().isOk()));
    assertThat(result.get("created").asInt()).isEqualTo(2);

    String update = "sku,name,unit,unit_cost,selling_price,reorder_level\n" + sku + ",Bolt M10 renamed,BOX,530,660,10\n";
    assertThat(body(mvc.perform(upload(update, Role.ADMIN))).get("updated").asInt()).isEqualTo(1);
    assertThat(products.findBySkuIgnoreCase(sku).orElseThrow().getName()).isEqualTo("Bolt M10 renamed");
    assertThat(categories.findByNameIgnoreCase(category)).isPresent();

    String exported = mvc.perform(get("/api/products/export.csv", Role.STAFF))
        .andExpect(status().isOk())
        .andExpect(content().contentTypeCompatibleWith("text/csv"))
        .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    assertThat(exported).startsWith("sku,name,category").contains(sku + ",Bolt M10 renamed," + category + ",");
    // Formula-looking names are exported as text so spreadsheets do not execute them.
    assertThat(exported).contains("'=HYPERLINK");
  }

  @Test
  void csvImportIsAllOrNothingAndReportsEveryBadLine() throws Exception {
    String good = unique("ok");
    String csv = "sku,name,unit,unit_cost,selling_price,reorder_level\n"
        + good + ",Fine,PCS,1,2,0\n"
        + "!,,LITRES,-5,abc,1.2345\n"
        + good + ",Duplicate,PCS,1,2,0\n";
    JsonNode problem = body(mvc.perform(upload(csv, Role.MANAGER)).andExpect(status().isBadRequest()));
    assertThat(problem.get("code").asText()).isEqualTo("csv_rows_invalid");
    assertThat(problem.get("errors").size()).isGreaterThanOrEqualTo(6);
    assertThat(products.findBySkuIgnoreCase(good)).isEmpty();

    mvc.perform(upload("sku,name\nA1,x\n", Role.MANAGER)).andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("invalid_csv"));
    mvc.perform(upload("sku,name,unit,unit_cost,selling_price,reorder_level\n", Role.MANAGER))
        .andExpect(status().isBadRequest());
    mvc.perform(upload("", Role.MANAGER)).andExpect(status().isBadRequest());
    mvc.perform(upload("sku,name,unit,unit_cost,selling_price,reorder_level\nA1,x,PCS,1,1,1\n", Role.STAFF))
        .andExpect(status().isForbidden());
  }

  private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder upload(String csv, Role role) {
    return multipart("/api/products/import")
        .file(new MockMultipartFile("file", "p.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8)))
        .header("Authorization", bearer(role));
  }

  @Test
  void referenceDataIsListedAndEditableByRole() throws Exception {
    String name = unique("Category");
    JsonNode c = body(mvc.perform(post("/api/categories", Role.MANAGER, Map.of("name", name)))
        .andExpect(status().isCreated()));
    mvc.perform(put("/api/categories/" + c.get("id").asLong(), Role.MANAGER, Map.of("name", name + " 2",
        "description", "d"))).andExpect(status().isOk()).andExpect(jsonPath("$.description").value("d"));
    mvc.perform(get("/api/categories", Role.STAFF)).andExpect(status().isOk());
    mvc.perform(put("/api/categories/999999", Role.MANAGER, Map.of("name", "x"))).andExpect(status().isNotFound());

    JsonNode s = body(mvc.perform(post("/api/suppliers", Role.MANAGER, Map.of("name", unique("Supplier"),
        "gstin", "09ABCDE1234F1Z5", "email", "a@b.example"))).andExpect(status().isCreated()));
    mvc.perform(put("/api/suppliers/" + s.get("id").asLong(), Role.ADMIN, Map.of("name", unique("Supplier"),
        "phone", "+91 512 000 000"))).andExpect(status().isOk());
    mvc.perform(post("/api/suppliers", Role.MANAGER, Map.of("name", "x", "gstin", "bad")))
        .andExpect(status().isBadRequest());
    mvc.perform(put("/api/suppliers/999999", Role.MANAGER, Map.of("name", "x"))).andExpect(status().isNotFound());
    mvc.perform(get("/api/suppliers", Role.STAFF)).andExpect(status().isOk());

    mvc.perform(post("/api/warehouses", Role.MANAGER, Map.of("code", "NEW", "name", "x")))
        .andExpect(status().isForbidden());
    mvc.perform(post("/api/warehouses", Role.ADMIN, Map.of("code", unique("W").toUpperCase(), "name", "Annex")))
        .andExpect(status().isCreated());
    mvc.perform(get("/api/warehouses", Role.STAFF)).andExpect(status().isOk());
  }
}
