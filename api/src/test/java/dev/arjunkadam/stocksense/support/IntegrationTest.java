package dev.arjunkadam.stocksense.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.arjunkadam.stocksense.auth.Role;
import dev.arjunkadam.stocksense.auth.TokenService;
import dev.arjunkadam.stocksense.auth.User;
import dev.arjunkadam.stocksense.auth.UserRepository;
import dev.arjunkadam.stocksense.catalog.Product;
import dev.arjunkadam.stocksense.catalog.ProductRepository;
import dev.arjunkadam.stocksense.catalog.Unit;
import dev.arjunkadam.stocksense.catalog.Warehouse;
import dev.arjunkadam.stocksense.catalog.WarehouseRepository;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Boots the whole application against one PostgreSQL container shared by every integration test
 * class (the Spring context is cached too). Tests create their own products and warehouses with
 * unique codes instead of relying on a clean database.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class IntegrationTest {

  @ServiceConnection
  static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

  static {
    POSTGRES.start();
  }

  private static final AtomicInteger SEQ = new AtomicInteger();

  @Autowired protected MockMvc mvc;
  @Autowired protected ObjectMapper json;
  @Autowired protected UserRepository users;
  @Autowired protected PasswordEncoder passwordEncoder;
  @Autowired protected TokenService tokens;
  @Autowired protected ProductRepository products;
  @Autowired protected WarehouseRepository warehouses;

  public static final String PASSWORD = "Test@1234";

  protected User user(Role role) {
    String email = role.name().toLowerCase() + "@stocksense.test";
    return users.findByEmailIgnoreCase(email).orElseGet(() ->
        users.save(new User(email, "Test " + role.name().toLowerCase(), passwordEncoder.encode(PASSWORD), role)));
  }

  protected String bearer(Role role) {
    return "Bearer " + tokens.accessToken(user(role));
  }

  protected MockHttpServletRequestBuilder get(String url, Role role) {
    return MockMvcRequestBuilders.get(url).header("Authorization", bearer(role));
  }

  protected MockHttpServletRequestBuilder post(String url, Role role, Object body) throws Exception {
    MockHttpServletRequestBuilder b = MockMvcRequestBuilders.post(url).header("Authorization", bearer(role));
    return body == null ? b : b.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
  }

  protected MockHttpServletRequestBuilder put(String url, Role role, Object body) throws Exception {
    return MockMvcRequestBuilders.put(url).header("Authorization", bearer(role))
        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
  }

  protected JsonNode body(org.springframework.test.web.servlet.ResultActions result) throws Exception {
    return json.readTree(result.andReturn().getResponse().getContentAsString());
  }

  protected static String unique(String prefix) {
    return prefix + "-" + SEQ.incrementAndGet() + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
  }

  protected Product product(String reorderLevel) {
    Product p = new Product();
    p.setSku(unique("T"));
    p.setName("Test product " + p.getSku());
    p.setUnit(Unit.PCS);
    p.setUnitCost(new BigDecimal("100.00"));
    p.setSellingPrice(new BigDecimal("125.00"));
    p.setReorderLevel(new BigDecimal(reorderLevel));
    return products.save(p);
  }

  protected Warehouse warehouse() {
    Warehouse w = new Warehouse();
    w.setCode(unique("W"));
    w.setName("Test warehouse");
    w.setCity("Kanpur");
    return warehouses.save(w);
  }
}
