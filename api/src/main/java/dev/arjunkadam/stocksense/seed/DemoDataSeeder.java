package dev.arjunkadam.stocksense.seed;

import dev.arjunkadam.stocksense.alerts.AlertService;
import dev.arjunkadam.stocksense.auth.Role;
import dev.arjunkadam.stocksense.config.AppProperties;
import dev.arjunkadam.stocksense.seed.DemoCatalog.Item;
import dev.arjunkadam.stocksense.stock.LedgerService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Fills an empty database with demo users and 90 days of plausible activity for a fictional shop:
 * opening balances, purchase orders placed when stock runs low and received a few days later, sales
 * orders reserved and shipped, material issued to the shop floor, weekly transfers to a site store
 * and the odd stock-count correction.
 *
 * <p>The history is simulated in memory under the same rules the API enforces (nothing ships that is
 * not available), written with batched inserts so a cold start on a small instance stays fast, and
 * then checked: if any stock level disagrees with its ledger the transaction rolls back.
 */
@Component
public class DemoDataSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

  public static final String DEMO_PASSWORD = "Demo@1234";

  public record DemoUser(String email, String fullName, Role role) {}

  public static final List<DemoUser> USERS = List.of(
      new DemoUser("admin@stocksense.demo", "Ritu Verma", Role.ADMIN),
      new DemoUser("manager@stocksense.demo", "Neha Gupta", Role.MANAGER),
      new DemoUser("staff@stocksense.demo", "Ravi Yadav", Role.STAFF));

  static final int DAYS = 90;
  static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

  private final AppProperties props;
  private final JdbcTemplate jdbc;
  private final PasswordEncoder encoder;
  private final TransactionTemplate tx;
  private final LedgerService ledger;
  private final AlertService alerts;
  private final Clock clock;

  public DemoDataSeeder(AppProperties props, JdbcTemplate jdbc, PasswordEncoder encoder, TransactionTemplate tx,
      LedgerService ledger, AlertService alerts, Clock clock) {
    this.props = props;
    this.jdbc = jdbc;
    this.encoder = encoder;
    this.tx = tx;
    this.ledger = ledger;
    this.alerts = alerts;
    this.clock = clock;
  }

  @Override
  public void run(ApplicationArguments args) {
    if (props.demo().seed()) {
      seed();
    }
  }

  /** Returns true if it seeded the catalogue and history (false when the database already had products). */
  public boolean seed() {
    long started = System.nanoTime();
    Boolean seeded = tx.execute(status -> {
      Map<Role, Long> users = seedUsers();
      if (count("products") > 0) {
        return false;
      }
      Stats s = new Simulation(users, Instant.now(clock)).run();
      LedgerService.Reconciliation check = ledger.reconcile();
      if (!check.consistent()) {
        throw new IllegalStateException("Seeded stock does not match the ledger: " + check.mismatches());
      }
      log.info("Seeded demo data: {} products, {} movements, {} purchase orders, {} sales orders", s.products,
          s.movements, s.purchaseOrders, s.salesOrders);
      return true;
    });
    if (Boolean.TRUE.equals(seeded)) {
      alerts.scan();
      log.info("Demo seed finished in {} ms", (System.nanoTime() - started) / 1_000_000);
    }
    return Boolean.TRUE.equals(seeded);
  }

  private Map<Role, Long> seedUsers() {
    Map<Role, Long> ids = new HashMap<>();
    boolean empty = count("users") == 0;
    for (DemoUser u : USERS) {
      if (empty) {
        jdbc.update("INSERT INTO users (email, full_name, password_hash, role) VALUES (?, ?, ?, ?)", u.email(),
            u.fullName(), encoder.encode(DEMO_PASSWORD), u.role().name());
      }
      List<Long> found = jdbc.queryForList("SELECT id FROM users WHERE email = ?", Long.class, u.email());
      ids.put(u.role(), found.isEmpty() ? null : found.getFirst());
    }
    return ids;
  }

  private long count(String table) {
    Long n = jdbc.queryForObject("SELECT count(*) FROM " + table, Long.class);
    return n == null ? 0 : n;
  }

  record Stats(int products, int movements, int purchaseOrders, int salesOrders) {}

  /** One run of the 90-day story. Quantities are whole units, so the simulation works in longs. */
  private final class Simulation {

    private final Random rnd = new Random(42);
    private final Map<Role, Long> users;
    private final Instant now;
    private final LocalDate today;

    private final List<Item> items = DemoCatalog.items();
    private final List<Long> productIds = new ArrayList<>();
    private final Map<String, Long> warehouseIds = new LinkedHashMap<>();
    private final List<Long> supplierIds = new ArrayList<>();
    private final Map<String, long[]> stock = new HashMap<>();
    private final Map<Integer, Long> onOrder = new HashMap<>();

    private final List<Object[]> movements = new ArrayList<>();
    private final List<Object[]> audit = new ArrayList<>();
    private final List<Po> pos = new ArrayList<>();
    private final List<So> sos = new ArrayList<>();
    private int jobNo = 100;
    private int transferNo = 1;

    private final class Po {
      int number;
      int supplier;
      String warehouse;
      String status = "DRAFT";
      Instant createdAt;
      Instant orderedAt;
      Instant receivedAt;
      Instant cancelledAt;
      int dueDay;
      LocalDate expected;
      final List<long[]> lines = new ArrayList<>();
      final List<BigDecimal> costs = new ArrayList<>();
    }

    private final class So {
      final int number = sos.size() + 1;
      String customer;
      String warehouse;
      String status = "DRAFT";
      Instant createdAt;
      Instant reservedAt;
      Instant shippedAt;
      Instant cancelledAt;
      final List<long[]> lines = new ArrayList<>();
      final List<BigDecimal> prices = new ArrayList<>();
    }

    Simulation(Map<Role, Long> users, Instant now) {
      this.users = users;
      this.now = now;
      this.today = LocalDate.ofInstant(now, ZONE);
    }

    Stats run() {
      insertCatalogue();
      LocalDate first = today.minusDays(DAYS);
      for (int day = 0; day <= DAYS; day++) {
        LocalDate date = first.plusDays(day);
        if (day == 0) {
          opening(date);
          continue;
        }
        if (date.getDayOfWeek() == DayOfWeek.SUNDAY) {
          continue;
        }
        receiveDue(day, date);
        if (date.getDayOfWeek() == DayOfWeek.MONDAY) {
          transfers(date);
        }
        sales(day, date);
        workshop(date);
        if (day % 12 == 6) {
          adjustment(date);
        }
        if (date.getDayOfWeek() == DayOfWeek.MONDAY || date.getDayOfWeek() == DayOfWeek.THURSDAY) {
          reorder(day, date);
        }
        if (day == 45) {
          cancelledPo(date);
        }
      }
      draftPo(today.minusDays(1));
      write();
      return new Stats(items.size(), movements.size(), pos.size(), sos.size());
    }

    // ---- story -------------------------------------------------------------------------------

    private void opening(LocalDate date) {
      Instant t = at(date, 10, 0);
      for (int i = 0; i < items.size(); i++) {
        Item it = items.get(i);
        long qty = it.reorder().longValue() * (2 + rnd.nextInt(3)) + rnd.nextInt(5);
        in(i, it.home(), qty, it.cost(), "OPENING", "Opening balance from the old stock register", t,
            users.get(Role.MANAGER));
      }
    }

    private void receiveDue(int day, LocalDate date) {
      for (Po po : pos) {
        if ("ORDERED".equals(po.status) && po.dueDay == day) {
          Instant t = at(date, 9, 30 + rnd.nextInt(60));
          if (!t.isBefore(now)) {
            continue;
          }
          for (int l = 0; l < po.lines.size(); l++) {
            int item = (int) po.lines.get(l)[0];
            long qty = po.lines.get(l)[1];
            in(item, po.warehouse, qty, po.costs.get(l), poNumber(po),
                "Received from " + DemoCatalog.SUPPLIERS.get(po.supplier).name(), t, users.get(Role.STAFF));
            onOrder.merge(item, -qty, Long::sum);
          }
          po.status = "RECEIVED";
          po.receivedAt = t;
          audit(users.get(Role.STAFF), "PO_RECEIVED", "PurchaseOrder", poNumber(po), t);
        }
      }
    }

    private void transfers(LocalDate date) {
      Instant t = at(date, 10, 45);
      if (!t.isBefore(now)) {
        return;
      }
      String ref = "TRF-%04d".formatted(transferNo++);
      for (String from : List.of("YARD", "MAIN")) {
        List<Integer> candidates = stockedIn(from);
        int n = from.equals("YARD") ? 3 : 2;
        for (int k = 0; k < n && !candidates.isEmpty(); k++) {
          int item = candidates.remove(rnd.nextInt(candidates.size()));
          long qty = Math.max(1, Math.round(items.get(item).reorder().doubleValue() * (0.15 + rnd.nextDouble() * 0.1)));
          if (available(item, from) - items.get(item).reorder().longValue() / 2 >= qty) {
            move("TRANSFER", item, from, "LKO", qty, items.get(item).cost(), ref, "Weekly top-up for the Lucknow site",
                t.plusSeconds(60L * k), users.get(Role.STAFF));
          }
        }
      }
    }

    private void sales(int day, LocalDate date) {
      int orders = date.getDayOfWeek() == DayOfWeek.SATURDAY ? rnd.nextInt(2) : 1 + rnd.nextInt(3);
      for (int o = 0; o < orders; o++) {
        Instant created = at(date, 11 + rnd.nextInt(5), rnd.nextInt(60));
        if (!created.isBefore(now)) {
          continue;
        }
        double w = rnd.nextDouble();
        String warehouse = w < 0.7 ? "YARD" : w < 0.9 ? "MAIN" : "LKO";
        List<Integer> candidates = stockedIn(warehouse);
        So so = new So();
        so.customer = DemoCatalog.CUSTOMERS.get(rnd.nextInt(DemoCatalog.CUSTOMERS.size()));
        so.warehouse = warehouse;
        so.createdAt = created;
        int lines = 1 + rnd.nextInt(4);
        for (int l = 0; l < lines && !candidates.isEmpty(); l++) {
          int item = candidates.remove(rnd.nextInt(candidates.size()));
          long qty = Math.max(1, Math.round(items.get(item).reorder().doubleValue() * (0.1 + rnd.nextDouble() * 0.25)));
          if (available(item, warehouse) >= qty) {
            so.lines.add(new long[] {item, qty});
            so.prices.add(items.get(item).price().multiply(BigDecimal.valueOf(0.97 + rnd.nextDouble() * 0.06))
                .setScale(0, RoundingMode.HALF_UP).setScale(2));
          }
        }
        if (so.lines.isEmpty()) {
          continue;
        }
        sos.add(so);
        if (day >= DAYS - 1 && rnd.nextDouble() < 0.4) {
          continue;
        }
        Instant reserved = created.plusSeconds(60L * (10 + rnd.nextInt(30)));
        if (!reserved.isBefore(now)) {
          continue;
        }
        so.status = "RESERVED";
        so.reservedAt = reserved;
        so.lines.forEach(l -> stockOf((int) l[0], warehouse)[1] += l[1]);
        if (rnd.nextInt(30) == 0) {
          so.status = "CANCELLED";
          so.cancelledAt = reserved.plusSeconds(3600);
          so.lines.forEach(l -> stockOf((int) l[0], warehouse)[1] -= l[1]);
          audit(users.get(Role.MANAGER), "SO_CANCELLED", "SalesOrder", soNumber(so), so.cancelledAt);
          continue;
        }
        Instant shipped = reserved.plusSeconds(60L * (90 + rnd.nextInt(180)));
        if (day >= DAYS - 2 || !shipped.isBefore(now)) {
          continue;
        }
        so.status = "SHIPPED";
        so.shippedAt = shipped;
        for (long[] l : so.lines) {
          int item = (int) l[0];
          stockOf(item, warehouse)[1] -= l[1];
          move("OUT", item, warehouse, null, l[1], items.get(item).cost(), soNumber(so), "Shipped to " + so.customer,
              shipped, users.get(Role.STAFF));
        }
        audit(users.get(Role.STAFF), "SO_SHIPPED", "SalesOrder", soNumber(so), shipped);
      }
    }

    private void workshop(LocalDate date) {
      Instant t = at(date, 12 + rnd.nextInt(5), rnd.nextInt(60));
      if (!t.isBefore(now)) {
        return;
      }
      String ref = "JOB-%04d".formatted(jobNo++);
      List<Integer> consumables = stockedIn("MAIN");
      List<Integer> steel = stockedIn("YARD");
      int n = 3 + rnd.nextInt(3);
      for (int k = 0; k < n; k++) {
        List<Integer> pool = k < 2 && !steel.isEmpty() ? steel : consumables;
        if (pool.isEmpty()) {
          break;
        }
        int item = pool.remove(rnd.nextInt(pool.size()));
        String wh = items.get(item).home();
        long qty = Math.max(1, Math.round(items.get(item).reorder().doubleValue() * (0.05 + rnd.nextDouble() * 0.15)));
        if (available(item, wh) >= qty) {
          move("OUT", item, wh, null, qty, items.get(item).cost(), ref, "Issued to the fabrication floor",
              t.plusSeconds(30L * k), users.get(Role.STAFF));
        }
      }
    }

    private void adjustment(LocalDate date) {
      Instant t = at(date, 17, 45);
      if (!t.isBefore(now)) {
        return;
      }
      int item = rnd.nextInt(items.size());
      String wh = items.get(item).home();
      long qty = 1 + rnd.nextInt(3);
      boolean down = rnd.nextDouble() < 0.7 && available(item, wh) >= qty;
      String ref = "COUNT-" + date;
      String note = down ? (rnd.nextBoolean() ? "Damaged in handling" : "Cycle count: fewer than recorded")
          : "Cycle count: more than recorded";
      move("ADJUSTMENT", item, down ? wh : null, down ? null : wh, qty, items.get(item).cost(), ref, note, t,
          users.get(Role.MANAGER));
      audit(users.get(Role.MANAGER), "STOCK_ADJUSTED", "Product", items.get(item).sku() + (down ? " -" : " +") + qty
          + ": " + note, t);
    }

    private void reorder(int day, LocalDate date) {
      Instant t = at(date, 17, 30);
      if (!t.isBefore(now)) {
        return;
      }
      Map<Integer, Po> bySupplier = new LinkedHashMap<>();
      for (int i = 0; i < items.size(); i++) {
        Item it = items.get(i);
        long position = totalAvailable(i) + onOrder.getOrDefault(i, 0L);
        long reorder = it.reorder().longValue();
        // In the last two weeks some reorders are "missed", so the demo opens with real low-stock alerts.
        if (position > reorder * 1.2 || (day >= DAYS - 14 && rnd.nextDouble() < 0.6)) {
          continue;
        }
        Po po = bySupplier.computeIfAbsent(it.supplier(), s -> {
          Po p = new Po();
          p.supplier = s;
          p.warehouse = it.home();
          return p;
        });
        long qty = Math.max(reorder, reorder * 3 - position);
        po.lines.add(new long[] {i, qty});
        po.costs.add(it.cost().multiply(BigDecimal.valueOf(0.96 + rnd.nextDouble() * 0.08))
            .setScale(0, RoundingMode.HALF_UP).setScale(2));
      }
      for (Po po : bySupplier.values()) {
        addPo(po);
        po.createdAt = t;
        po.orderedAt = t.plusSeconds(1800);
        po.status = "ORDERED";
        po.dueDay = day + 2 + rnd.nextInt(3);
        po.expected = date.plusDays(po.dueDay - day);
        po.lines.forEach(l -> onOrder.merge((int) l[0], l[1], Long::sum));
        audit(users.get(Role.MANAGER), "PO_ORDERED", "PurchaseOrder", poNumber(po), po.orderedAt);
      }
    }

    private void cancelledPo(LocalDate date) {
      Po po = new Po();
      po.supplier = 4;
      po.warehouse = "MAIN";
      po.createdAt = at(date, 15, 10);
      po.status = "CANCELLED";
      po.cancelledAt = at(date, 16, 40);
      int item = indexOf("SAF-HLM");
      po.lines.add(new long[] {item, 4});
      po.costs.add(items.get(item).cost());
      addPo(po);
      audit(users.get(Role.MANAGER), "PO_CANCELLED", "PurchaseOrder", poNumber(po) + ": supplier out of stock",
          po.cancelledAt);
    }

    private void draftPo(LocalDate date) {
      Po po = new Po();
      po.supplier = 0;
      po.warehouse = "YARD";
      po.createdAt = at(date, 9, 5).isBefore(now) ? at(date, 9, 5) : now.minusSeconds(3600);
      po.expected = today.plusDays(5);
      for (String sku : List.of("MS-SH-2", "MS-ANG-40x40x5", "MS-FLT-40x6")) {
        int item = indexOf(sku);
        po.lines.add(new long[] {item, items.get(item).reorder().longValue() * 2});
        po.costs.add(items.get(item).cost());
      }
      addPo(po);
    }

    private void addPo(Po po) {
      pos.add(po);
      po.number = pos.size();
    }

    // ---- stock model -------------------------------------------------------------------------

    private long[] stockOf(int item, String warehouse) {
      return stock.computeIfAbsent(item + ":" + warehouse, k -> new long[2]);
    }

    private long available(int item, String warehouse) {
      long[] s = stockOf(item, warehouse);
      return s[0] - s[1];
    }

    private long totalAvailable(int item) {
      long sum = 0;
      for (String wh : DemoCatalog.WAREHOUSES.stream().map(DemoCatalog.WarehouseSpec::code).toList()) {
        sum += available(item, wh);
      }
      return sum;
    }

    private List<Integer> stockedIn(String warehouse) {
      List<Integer> list = new ArrayList<>();
      for (int i = 0; i < items.size(); i++) {
        if (available(i, warehouse) > 0) {
          list.add(i);
        }
      }
      return list;
    }

    private void in(int item, String warehouse, long qty, BigDecimal cost, String ref, String note, Instant t,
        Long user) {
      move("IN", item, null, warehouse, qty, cost, ref, note, t, user);
    }

    private void move(String type, int item, String from, String to, long qty, BigDecimal cost, String ref,
        String note, Instant t, Long user) {
      if (from != null) {
        long[] s = stockOf(item, from);
        s[0] -= qty;
        if (s[0] < s[1] || s[0] < 0) {
          throw new IllegalStateException("Simulation overdrew " + items.get(item).sku() + " in " + from);
        }
      }
      if (to != null) {
        stockOf(item, to)[0] += qty;
      }
      movements.add(new Object[] {type, productIds.get(item), from == null ? null : warehouseIds.get(from),
          to == null ? null : warehouseIds.get(to), BigDecimal.valueOf(qty), cost, ref, note, user, ts(t)});
    }

    private void audit(Long user, String action, String entity, String details, Instant t) {
      String email = DemoDataSeeder.USERS.stream()
          .filter(u -> users.get(u.role()) != null && users.get(u.role()).equals(user))
          .map(DemoUser::email).findFirst().orElse(null);
      audit.add(new Object[] {user, email, action, entity, details, ts(t)});
    }

    // ---- persistence -------------------------------------------------------------------------

    private void insertCatalogue() {
      Timestamp created = ts(at(today.minusDays(DAYS + 1), 9, 0));
      Map<String, Long> categoryIds = new HashMap<>();
      for (String c : DemoCatalog.CATEGORIES) {
        categoryIds.put(c, jdbc.queryForObject("INSERT INTO categories (name) VALUES (?) RETURNING id", Long.class, c));
      }
      for (DemoCatalog.SupplierSpec s : DemoCatalog.SUPPLIERS) {
        supplierIds.add(jdbc.queryForObject(
            "INSERT INTO suppliers (name, contact_name, email, city) VALUES (?, ?, ?, ?) RETURNING id", Long.class,
            s.name(), s.contact(), s.email(), s.city()));
      }
      for (DemoCatalog.WarehouseSpec w : DemoCatalog.WAREHOUSES) {
        warehouseIds.put(w.code(), jdbc.queryForObject(
            "INSERT INTO warehouses (code, name, city) VALUES (?, ?, ?) RETURNING id", Long.class, w.code(), w.name(),
            w.city()));
      }
      productIds.addAll(ids("products_id_seq", items.size()));
      List<Object[]> rows = new ArrayList<>();
      for (int i = 0; i < items.size(); i++) {
        Item it = items.get(i);
        rows.add(new Object[] {productIds.get(i), it.sku(), it.name(), it.description(), categoryIds.get(it.category()),
            supplierIds.get(it.supplier()), it.unit().name(), it.cost(), it.price(), it.reorder(), created, created});
      }
      jdbc.batchUpdate("""
          INSERT INTO products (id, sku, name, description, category_id, supplier_id, unit, unit_cost, selling_price,
                                reorder_level, created_at, updated_at)
          VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", rows);
    }

    private void write() {
      jdbc.batchUpdate("""
          INSERT INTO stock_movements (type, product_id, from_warehouse_id, to_warehouse_id, quantity, unit_cost,
                                       reference, note, created_by, created_at)
          VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", movements);

      List<Object[]> levels = new ArrayList<>();
      Timestamp t = ts(now);
      stock.forEach((key, s) -> {
        String[] parts = key.split(":");
        if (s[0] != 0 || s[1] != 0) {
          levels.add(new Object[] {productIds.get(Integer.parseInt(parts[0])), warehouseIds.get(parts[1]),
              BigDecimal.valueOf(s[0]), BigDecimal.valueOf(s[1]), t});
        }
      });
      jdbc.batchUpdate("""
          INSERT INTO stock_levels (product_id, warehouse_id, quantity, reserved, updated_at) VALUES (?, ?, ?, ?, ?)""",
          levels);

      List<Long> poIds = ids("purchase_orders_id_seq", pos.size());
      List<Object[]> poRows = new ArrayList<>();
      List<Object[]> poLines = new ArrayList<>();
      for (int i = 0; i < pos.size(); i++) {
        Po po = pos.get(i);
        poRows.add(new Object[] {poIds.get(i), poNumber(po), supplierIds.get(po.supplier),
            warehouseIds.get(po.warehouse), po.status, po.expected == null ? null : Date.valueOf(po.expected),
            users.get(Role.MANAGER), ts(po.createdAt), ts(po.orderedAt), ts(po.receivedAt), ts(po.cancelledAt)});
        for (int l = 0; l < po.lines.size(); l++) {
          poLines.add(new Object[] {poIds.get(i), productIds.get((int) po.lines.get(l)[0]),
              BigDecimal.valueOf(po.lines.get(l)[1]), po.costs.get(l)});
        }
      }
      jdbc.batchUpdate("""
          INSERT INTO purchase_orders (id, number, supplier_id, warehouse_id, status, expected_date, created_by,
                                       created_at, ordered_at, received_at, cancelled_at)
          VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", poRows);
      jdbc.batchUpdate("INSERT INTO purchase_order_lines (purchase_order_id, product_id, quantity, unit_cost) "
          + "VALUES (?, ?, ?, ?)", poLines);

      List<Long> soIds = ids("sales_orders_id_seq", sos.size());
      List<Object[]> soRows = new ArrayList<>();
      List<Object[]> soLines = new ArrayList<>();
      for (int i = 0; i < sos.size(); i++) {
        So so = sos.get(i);
        soRows.add(new Object[] {soIds.get(i), soNumber(so), so.customer, warehouseIds.get(so.warehouse), so.status,
            users.get(Role.MANAGER), ts(so.createdAt), ts(so.reservedAt), ts(so.shippedAt), ts(so.cancelledAt)});
        for (int l = 0; l < so.lines.size(); l++) {
          soLines.add(new Object[] {soIds.get(i), productIds.get((int) so.lines.get(l)[0]),
              BigDecimal.valueOf(so.lines.get(l)[1]), so.prices.get(l)});
        }
      }
      jdbc.batchUpdate("""
          INSERT INTO sales_orders (id, number, customer_name, warehouse_id, status, created_by, created_at,
                                    reserved_at, shipped_at, cancelled_at)
          VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", soRows);
      jdbc.batchUpdate("INSERT INTO sales_order_lines (sales_order_id, product_id, quantity, unit_price) "
          + "VALUES (?, ?, ?, ?)", soLines);

      audit.add(new Object[] {null, null, "DEMO_DATA_SEEDED", "System", movements.size() + " movements, "
          + pos.size() + " purchase orders, " + sos.size() + " sales orders", ts(now)});
      jdbc.batchUpdate("INSERT INTO audit_log (actor_id, actor_email, action, entity_type, details, created_at) "
          + "VALUES (?, ?, ?, ?, ?, ?)", audit);

      jdbc.queryForObject("SELECT setval('purchase_order_number_seq', ?)", Long.class, (long) pos.size());
      jdbc.queryForObject("SELECT setval('sales_order_number_seq', ?)", Long.class, (long) sos.size());
    }

    private List<Long> ids(String sequence, int n) {
      return n == 0 ? List.of() : jdbc.queryForList("SELECT nextval('" + sequence + "') FROM generate_series(1, ?)",
          Long.class, n);
    }

    private int indexOf(String sku) {
      for (int i = 0; i < items.size(); i++) {
        if (items.get(i).sku().equals(sku)) {
          return i;
        }
      }
      throw new IllegalArgumentException(sku);
    }

    private String poNumber(Po po) {
      return "PO-%05d".formatted(po.number);
    }

    private String soNumber(So so) {
      return "SO-%05d".formatted(so.number);
    }

    private Instant at(LocalDate date, int hour, int minute) {
      return date.atTime(LocalTime.of(hour + minute / 60, minute % 60)).atZone(ZONE).toInstant();
    }

    private Timestamp ts(Instant t) {
      return t == null ? null : Timestamp.from(t);
    }
  }
}
