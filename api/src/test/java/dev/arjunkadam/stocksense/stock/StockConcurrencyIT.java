package dev.arjunkadam.stocksense.stock;

import static org.assertj.core.api.Assertions.assertThat;

import dev.arjunkadam.stocksense.catalog.Product;
import dev.arjunkadam.stocksense.catalog.Warehouse;
import dev.arjunkadam.stocksense.common.ApiException;
import dev.arjunkadam.stocksense.orders.OrderDtos.LineRequest;
import dev.arjunkadam.stocksense.orders.OrderDtos.PurchaseOrderRequest;
import dev.arjunkadam.stocksense.orders.PurchaseOrderService;
import dev.arjunkadam.stocksense.catalog.SupplierRepository;
import dev.arjunkadam.stocksense.catalog.Supplier;
import dev.arjunkadam.stocksense.support.IntegrationTest;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Proves the locking: many threads hit the same stock at the same instant (a latch releases them
 * together) and the books must still balance, stock must never go negative and nothing may deadlock.
 */
class StockConcurrencyIT extends IntegrationTest {

  @Autowired StockService stock;
  @Autowired StockLevelRepository levels;
  @Autowired LedgerService ledger;
  @Autowired PurchaseOrderService purchaseOrders;
  @Autowired SupplierRepository suppliers;

  private final ExecutorService pool = Executors.newFixedThreadPool(16);

  @AfterEach
  void shutdown() {
    pool.shutdownNow();
  }

  private <T> List<Future<T>> race(int n, IntFunction<Callable<T>> task) {
    CountDownLatch start = new CountDownLatch(1);
    List<Future<T>> futures = new ArrayList<>();
    for (int i = 0; i < n; i++) {
      Callable<T> c = task.apply(i);
      futures.add(pool.submit(() -> {
        start.await();
        return c.call();
      }));
    }
    start.countDown();
    return futures;
  }

  private BigDecimal onHand(Product p, Warehouse w) {
    return levels.findById(new StockKey(p.getId(), w.getId())).map(StockLevel::getQuantity).orElse(BigDecimal.ZERO);
  }

  @Test
  void fortyConcurrentOutsAgainstTenUnitsShipExactlyTen() throws Exception {
    Product p = product("0");
    Warehouse w = warehouse();
    stock.record(new StockService.Command(MovementType.IN, p.getId(), null, w.getId(), BigDecimal.TEN, null, "T", null));

    List<Future<String>> results = race(40, i -> () -> {
      try {
        stock.record(new StockService.Command(MovementType.OUT, p.getId(), w.getId(), null, BigDecimal.ONE, null,
            "RACE", null));
        return "ok";
      } catch (ApiException e) {
        return e.getCode();
      }
    });

    int ok = 0;
    int refused = 0;
    for (Future<String> f : results) {
      String r = f.get(60, TimeUnit.SECONDS);
      if (r.equals("ok")) {
        ok++;
      } else {
        assertThat(r).isEqualTo("insufficient_stock");
        refused++;
      }
    }
    assertThat(ok).isEqualTo(10);
    assertThat(refused).isEqualTo(30);
    assertThat(onHand(p, w)).isEqualByComparingTo("0");
    assertThat(ledger.reconcile().mismatches()).noneMatch(m -> m.productId().equals(p.getId()));
  }

  @Test
  void opposingTransfersNeitherDeadlockNorLoseStock() throws Exception {
    Product a = product("0");
    Product b = product("0");
    Warehouse w1 = warehouse();
    Warehouse w2 = warehouse();
    for (Product p : List.of(a, b)) {
      for (Warehouse w : List.of(w1, w2)) {
        stock.record(new StockService.Command(MovementType.IN, p.getId(), null, w.getId(), new BigDecimal("50"), null,
            "T", null));
      }
    }

    // Half the threads move w1 -> w2, half w2 -> w1, each touching both products in one transaction:
    // without ordered locking this is the textbook deadlock.
    List<Future<Boolean>> results = race(32, i -> () -> {
      boolean forward = i % 2 == 0;
      Warehouse from = forward ? w1 : w2;
      Warehouse to = forward ? w2 : w1;
      List<Product> order = forward ? List.of(a, b) : List.of(b, a);
      stock.recordAll(order.stream().map(p -> new StockService.Command(MovementType.TRANSFER, p.getId(), from.getId(),
          to.getId(), BigDecimal.ONE, null, "SWAP", null)).toList(), false);
      return true;
    });
    for (Future<Boolean> f : results) {
      assertThat(f.get(60, TimeUnit.SECONDS)).isTrue();
    }

    for (Product p : List.of(a, b)) {
      assertThat(onHand(p, w1).add(onHand(p, w2))).isEqualByComparingTo("100");
    }
    assertThat(ledger.reconcile().mismatches())
        .noneMatch(m -> m.productId().equals(a.getId()) || m.productId().equals(b.getId()));
  }

  @Test
  void reservationsAndOutsRaceWithoutOverselling() throws Exception {
    Product p = product("0");
    Warehouse w = warehouse();
    stock.record(new StockService.Command(MovementType.IN, p.getId(), null, w.getId(), new BigDecimal("20"), null, "T",
        null));

    List<Future<Boolean>> results = race(30, i -> () -> {
      try {
        if (i % 2 == 0) {
          stock.reserveAll(List.of(new StockService.Hold(p.getId(), w.getId(), BigDecimal.ONE)));
        } else {
          stock.record(new StockService.Command(MovementType.OUT, p.getId(), w.getId(), null, BigDecimal.ONE, null,
              "RACE", null));
        }
        return true;
      } catch (ApiException e) {
        return false;
      }
    });
    long succeeded = 0;
    for (Future<Boolean> f : results) {
      succeeded += f.get(60, TimeUnit.SECONDS) ? 1 : 0;
    }

    StockLevel level = levels.findById(new StockKey(p.getId(), w.getId())).orElseThrow();
    assertThat(succeeded).isEqualTo(20);
    assertThat(level.available()).isEqualByComparingTo("0");
    assertThat(level.getReserved()).isLessThanOrEqualTo(level.getQuantity());
  }

  @Test
  void receivingTheSamePurchaseOrderTwiceAtOnceBooksItOnce() throws Exception {
    Product p = product("0");
    Warehouse w = warehouse();
    Supplier s = new Supplier();
    s.setName(unique("Supplier"));
    suppliers.save(s);
    Long id = purchaseOrders.create(new PurchaseOrderRequest(s.getId(), w.getId(), null, null,
        List.of(new LineRequest(p.getId(), new BigDecimal("7"), null)), null)).id();
    purchaseOrders.place(id);

    List<Future<String>> results = race(8, i -> () -> {
      try {
        purchaseOrders.receive(id);
        return "ok";
      } catch (ApiException e) {
        return e.getCode();
      }
    });
    List<String> outcomes = new ArrayList<>();
    for (Future<String> f : results) {
      outcomes.add(f.get(60, TimeUnit.SECONDS));
    }

    assertThat(outcomes).containsOnlyOnce("ok");
    assertThat(outcomes.stream().filter(o -> !o.equals("ok"))).allMatch("invalid_status"::equals);
    assertThat(onHand(p, w)).isEqualByComparingTo("7");
  }
}
