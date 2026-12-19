package dev.arjunkadam.stocksense.stock;

import dev.arjunkadam.stocksense.audit.AuditService;
import dev.arjunkadam.stocksense.auth.CurrentUser;
import dev.arjunkadam.stocksense.catalog.Product;
import dev.arjunkadam.stocksense.catalog.ProductRepository;
import dev.arjunkadam.stocksense.catalog.Warehouse;
import dev.arjunkadam.stocksense.catalog.WarehouseRepository;
import dev.arjunkadam.stocksense.common.ApiException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The only writer of stock. Every change appends ledger rows and updates the matching stock_levels
 * rows in one transaction, after locking those rows in (product, warehouse) order. Two movements
 * that touch the same stock therefore run one after the other, and movements that touch different
 * stock never wait on each other or deadlock.
 */
@Service
public class StockService {

  /** A movement to record. {@code fromWarehouseId} is where stock leaves, {@code toWarehouseId} where it arrives. */
  public record Command(MovementType type, Long productId, Long fromWarehouseId, Long toWarehouseId,
      BigDecimal quantity, BigDecimal unitCost, String reference, String note) {}

  /** A reservation against one product in one warehouse. */
  public record Hold(Long productId, Long warehouseId, BigDecimal quantity) {}

  private final StockLevelRepository levels;
  private final StockMovementRepository movements;
  private final ProductRepository products;
  private final WarehouseRepository warehouses;
  private final AuditService audit;
  private final Clock clock;

  public StockService(StockLevelRepository levels, StockMovementRepository movements, ProductRepository products,
      WarehouseRepository warehouses, AuditService audit, Clock clock) {
    this.levels = levels;
    this.movements = movements;
    this.products = products;
    this.warehouses = warehouses;
    this.audit = audit;
    this.clock = clock;
  }

  @Transactional
  @CacheEvict(cacheNames = "dashboard", allEntries = true)
  public StockMovement record(Command command) {
    return recordAll(List.of(command), false).getFirst();
  }

  /**
   * Records several movements atomically: all succeed or none do. With {@code consumeReserved},
   * outgoing quantities come out of stock reserved earlier (shipping a sales order).
   */
  @Transactional
  @CacheEvict(cacheNames = "dashboard", allEntries = true)
  public List<StockMovement> recordAll(List<Command> commands, boolean consumeReserved) {
    if (commands.isEmpty()) {
      return List.of();
    }
    commands.forEach(StockService::validateShape);
    Map<Long, Product> productsById = loadProducts(commands.stream().map(Command::productId).toList());
    TreeSet<StockKey> keys = new TreeSet<>();
    for (Command c : commands) {
      if (c.fromWarehouseId() != null) {
        keys.add(new StockKey(c.productId(), c.fromWarehouseId()));
      }
      if (c.toWarehouseId() != null) {
        keys.add(new StockKey(c.productId(), c.toWarehouseId()));
      }
    }
    checkWarehouses(keys);
    Map<StockKey, StockLevel> locked = lockAll(keys);

    Instant now = Instant.now(clock);
    Long userId = CurrentUser.idOrNull();
    List<StockMovement> recorded = new ArrayList<>(commands.size());
    for (Command c : commands) {
      Product product = productsById.get(c.productId());
      if (c.fromWarehouseId() != null) {
        StockLevel from = locked.get(new StockKey(c.productId(), c.fromWarehouseId()));
        BigDecimal usable = consumeReserved ? from.getReserved().min(from.getQuantity()) : from.available();
        if (usable.compareTo(c.quantity()) < 0) {
          throw insufficient(product, c.fromWarehouseId(), c.quantity(), usable);
        }
        from.remove(c.quantity(), consumeReserved, now);
      }
      if (c.toWarehouseId() != null) {
        locked.get(new StockKey(c.productId(), c.toWarehouseId())).add(c.quantity(), now);
      }
      BigDecimal unitCost = c.unitCost() != null ? c.unitCost() : product.getUnitCost();
      StockMovement m = movements.save(new StockMovement(c.type(), c.productId(), c.fromWarehouseId(),
          c.toWarehouseId(), c.quantity(), unitCost, c.reference(), c.note(), userId, now));
      if (c.type() == MovementType.ADJUSTMENT) {
        audit.record("STOCK_ADJUSTED", "Product", product.getId(), product.getSku() + " "
            + (c.toWarehouseId() != null ? "+" : "-") + c.quantity().stripTrailingZeros().toPlainString()
            + (c.note() == null ? "" : ": " + c.note()));
      }
      recorded.add(m);
    }
    return recorded;
  }

  /** Sets stock aside for a sales order; fails if any line is not available. */
  @Transactional
  @CacheEvict(cacheNames = "dashboard", allEntries = true)
  public void reserveAll(List<Hold> holds) {
    Map<Long, Product> productsById = loadProducts(holds.stream().map(Hold::productId).toList());
    Map<StockKey, StockLevel> locked = lockAll(keysOf(holds));
    Instant now = Instant.now(clock);
    for (Hold h : holds) {
      StockLevel level = locked.get(new StockKey(h.productId(), h.warehouseId()));
      if (level.available().compareTo(h.quantity()) < 0) {
        throw insufficient(productsById.get(h.productId()), h.warehouseId(), h.quantity(), level.available());
      }
      level.reserve(h.quantity(), now);
    }
  }

  @Transactional
  @CacheEvict(cacheNames = "dashboard", allEntries = true)
  public void releaseAll(List<Hold> holds) {
    Map<StockKey, StockLevel> locked = lockAll(keysOf(holds));
    Instant now = Instant.now(clock);
    for (Hold h : holds) {
      locked.get(new StockKey(h.productId(), h.warehouseId())).release(h.quantity(), now);
    }
  }

  private static TreeSet<StockKey> keysOf(List<Hold> holds) {
    TreeSet<StockKey> keys = new TreeSet<>();
    holds.forEach(h -> keys.add(new StockKey(h.productId(), h.warehouseId())));
    return keys;
  }

  private Map<StockKey, StockLevel> lockAll(TreeSet<StockKey> keys) {
    Map<StockKey, StockLevel> locked = new TreeMap<>();
    for (StockKey key : keys) {
      levels.ensureExists(key.productId(), key.warehouseId());
      locked.put(key, levels.lock(key).orElseThrow());
    }
    return locked;
  }

  private Map<Long, Product> loadProducts(List<Long> ids) {
    Map<Long, Product> byId = new TreeMap<>();
    products.findAllById(ids).forEach(p -> byId.put(p.getId(), p));
    for (Long id : ids) {
      Product p = byId.get(id);
      if (p == null) {
        throw ApiException.notFound("Product", id);
      }
      if (!p.isActive()) {
        throw ApiException.conflict("product_inactive", "Product " + p.getSku() + " is archived.");
      }
    }
    return byId;
  }

  private void checkWarehouses(TreeSet<StockKey> keys) {
    keys.stream().map(StockKey::warehouseId).distinct().forEach(id -> {
      if (!warehouses.existsById(id)) {
        throw ApiException.notFound("Warehouse", id);
      }
    });
  }

  private ApiException insufficient(Product product, Long warehouseId, BigDecimal requested, BigDecimal available) {
    String code = warehouses.findById(warehouseId).map(Warehouse::getCode).orElse(String.valueOf(warehouseId));
    return ApiException.conflict("insufficient_stock",
            "Only " + available.stripTrailingZeros().toPlainString() + " " + product.getUnit() + " of "
                + product.getSku() + " available in " + code + ", but " + requested.stripTrailingZeros().toPlainString()
                + " requested.")
        .with("sku", product.getSku())
        .with("warehouse", code)
        .with("requested", requested)
        .with("available", available);
  }

  static void validateShape(Command c) {
    if (c.quantity() == null || c.quantity().signum() <= 0) {
      throw ApiException.badRequest("invalid_quantity", "Quantity must be greater than zero.");
    }
    if (c.quantity().scale() > 3) {
      throw ApiException.badRequest("invalid_quantity", "Quantity can have at most 3 decimal places.");
    }
    boolean from = c.fromWarehouseId() != null;
    boolean to = c.toWarehouseId() != null;
    boolean ok = switch (c.type()) {
      case IN -> !from && to;
      case OUT -> from && !to;
      case TRANSFER -> from && to && !c.fromWarehouseId().equals(c.toWarehouseId());
      case ADJUSTMENT -> from != to;
    };
    if (!ok) {
      throw ApiException.badRequest("invalid_movement", switch (c.type()) {
        case IN -> "A stock IN needs a destination warehouse only.";
        case OUT -> "A stock OUT needs a source warehouse only.";
        case TRANSFER -> "A transfer needs two different warehouses.";
        case ADJUSTMENT -> "An adjustment needs exactly one warehouse: source to decrease, destination to increase.";
      });
    }
  }
}
