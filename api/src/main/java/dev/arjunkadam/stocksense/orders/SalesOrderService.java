package dev.arjunkadam.stocksense.orders;

import dev.arjunkadam.stocksense.audit.AuditService;
import dev.arjunkadam.stocksense.auth.CurrentUser;
import dev.arjunkadam.stocksense.catalog.Product;
import dev.arjunkadam.stocksense.catalog.ProductRepository;
import dev.arjunkadam.stocksense.catalog.WarehouseRepository;
import dev.arjunkadam.stocksense.common.ApiException;
import dev.arjunkadam.stocksense.common.PageResponse;
import dev.arjunkadam.stocksense.orders.OrderDtos.LineRequest;
import dev.arjunkadam.stocksense.orders.OrderDtos.SalesOrderDto;
import dev.arjunkadam.stocksense.orders.OrderDtos.SalesOrderRequest;
import dev.arjunkadam.stocksense.stock.MovementType;
import dev.arjunkadam.stocksense.stock.StockService;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sales orders move DRAFT → RESERVED → SHIPPED. Reserving sets stock aside so other movements cannot
 * use it; shipping turns the reservation into OUT movements; cancelling a reserved order releases it.
 */
@Service
public class SalesOrderService {

  private final SalesOrderRepository orders;
  private final WarehouseRepository warehouses;
  private final ProductRepository products;
  private final StockService stock;
  private final OrderMapper mapper;
  private final AuditService audit;
  private final Clock clock;

  public SalesOrderService(SalesOrderRepository orders, WarehouseRepository warehouses, ProductRepository products,
      StockService stock, OrderMapper mapper, AuditService audit, Clock clock) {
    this.orders = orders;
    this.warehouses = warehouses;
    this.products = products;
    this.stock = stock;
    this.mapper = mapper;
    this.audit = audit;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public PageResponse<SalesOrderDto> list(SalesOrderStatus status, String q, Pageable pageable) {
    Specification<SalesOrder> spec = (root, query, cb) -> cb.conjunction();
    if (status != null) {
      spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
    }
    if (q != null && !q.isBlank()) {
      String like = "%" + q.trim().toLowerCase() + "%";
      spec = spec.and((root, query, cb) -> cb.or(cb.like(cb.lower(root.get("number")), like),
          cb.like(cb.lower(root.get("customerName")), like)));
    }
    return PageResponse.of(orders.findAll(spec, pageable), mapper::toDto);
  }

  @Transactional(readOnly = true)
  public SalesOrderDto get(Long id) {
    return mapper.toDto(find(id));
  }

  @Transactional
  public SalesOrderDto create(SalesOrderRequest request) {
    SalesOrder order = new SalesOrder("SO-%05d".formatted(orders.nextNumber()), CurrentUser.idOrNull(),
        Instant.now(clock));
    apply(order, request);
    orders.save(order);
    audit.record("SO_CREATED", "SalesOrder", order.getId(), order.getNumber() + " for " + order.getCustomerName());
    return mapper.toDto(order);
  }

  @Transactional
  public SalesOrderDto update(Long id, SalesOrderRequest request) {
    SalesOrder order = find(id);
    order.requireDraft();
    if (request.version() == null || request.version() != order.getVersion()) {
      throw ApiException.conflict("concurrent_update", "This order was changed by someone else. Reload it.")
          .with("currentVersion", order.getVersion());
    }
    order.getLines().clear();
    orders.flush();
    apply(order, request);
    orders.flush();
    audit.record("SO_UPDATED", "SalesOrder", id, order.getNumber());
    return mapper.toDto(order);
  }

  @Transactional
  @CacheEvict(cacheNames = "dashboard", allEntries = true)
  public SalesOrderDto reserve(Long id) {
    SalesOrder order = lock(id);
    order.markReserved(Instant.now(clock));
    stock.reserveAll(holds(order));
    audit.record("SO_RESERVED", "SalesOrder", id, order.getNumber());
    return mapper.toDto(order);
  }

  @Transactional
  @CacheEvict(cacheNames = "dashboard", allEntries = true)
  public SalesOrderDto ship(Long id) {
    SalesOrder order = lock(id);
    order.markShipped(Instant.now(clock));
    stock.recordAll(order.getLines().stream()
        .map(l -> new StockService.Command(MovementType.OUT, l.getProduct().getId(), order.getWarehouse().getId(),
            null, l.getQuantity(), null, order.getNumber(), "Shipped to " + order.getCustomerName()))
        .toList(), true);
    audit.record("SO_SHIPPED", "SalesOrder", id, order.getNumber());
    return mapper.toDto(order);
  }

  @Transactional
  @CacheEvict(cacheNames = "dashboard", allEntries = true)
  public SalesOrderDto cancel(Long id) {
    SalesOrder order = lock(id);
    if (order.markCancelled(Instant.now(clock))) {
      stock.releaseAll(holds(order));
    }
    audit.record("SO_CANCELLED", "SalesOrder", id, order.getNumber());
    return mapper.toDto(order);
  }

  private static List<StockService.Hold> holds(SalesOrder order) {
    return order.getLines().stream()
        .map(l -> new StockService.Hold(l.getProduct().getId(), order.getWarehouse().getId(), l.getQuantity()))
        .toList();
  }

  private void apply(SalesOrder order, SalesOrderRequest request) {
    order.setCustomerName(request.customerName().trim());
    order.setWarehouse(warehouses.findById(request.warehouseId())
        .orElseThrow(() -> ApiException.badRequest("unknown_warehouse", "Warehouse " + request.warehouseId()
            + " does not exist.")));
    order.setNotes(request.notes());
    Map<Long, Product> byId = PurchaseOrderService.resolve(products, request.lines());
    for (LineRequest l : request.lines()) {
      Product p = byId.get(l.productId());
      order.getLines().add(new SalesOrderLine(order, p, l.quantity(),
          l.unitPrice() != null ? l.unitPrice() : p.getSellingPrice()));
    }
  }

  private SalesOrder find(Long id) {
    return orders.findById(id).orElseThrow(() -> ApiException.notFound("Sales order", id));
  }

  private SalesOrder lock(Long id) {
    return orders.lockById(id).orElseThrow(() -> ApiException.notFound("Sales order", id));
  }
}
