package dev.arjunkadam.stocksense.orders;

import dev.arjunkadam.stocksense.audit.AuditService;
import dev.arjunkadam.stocksense.auth.CurrentUser;
import dev.arjunkadam.stocksense.catalog.Product;
import dev.arjunkadam.stocksense.catalog.ProductRepository;
import dev.arjunkadam.stocksense.catalog.SupplierRepository;
import dev.arjunkadam.stocksense.catalog.WarehouseRepository;
import dev.arjunkadam.stocksense.common.ApiException;
import dev.arjunkadam.stocksense.common.PageResponse;
import dev.arjunkadam.stocksense.orders.OrderDtos.LineRequest;
import dev.arjunkadam.stocksense.orders.OrderDtos.PurchaseOrderDto;
import dev.arjunkadam.stocksense.orders.OrderDtos.PurchaseOrderRequest;
import dev.arjunkadam.stocksense.stock.MovementType;
import dev.arjunkadam.stocksense.stock.StockService;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PurchaseOrderService {

  private final PurchaseOrderRepository orders;
  private final SupplierRepository suppliers;
  private final WarehouseRepository warehouses;
  private final ProductRepository products;
  private final StockService stock;
  private final OrderMapper mapper;
  private final AuditService audit;
  private final Clock clock;

  public PurchaseOrderService(PurchaseOrderRepository orders, SupplierRepository suppliers,
      WarehouseRepository warehouses, ProductRepository products, StockService stock, OrderMapper mapper,
      AuditService audit, Clock clock) {
    this.orders = orders;
    this.suppliers = suppliers;
    this.warehouses = warehouses;
    this.products = products;
    this.stock = stock;
    this.mapper = mapper;
    this.audit = audit;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public PageResponse<PurchaseOrderDto> list(PurchaseOrderStatus status, Long supplierId, String q,
      Pageable pageable) {
    Specification<PurchaseOrder> spec = (root, query, cb) -> cb.conjunction();
    if (status != null) {
      spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
    }
    if (supplierId != null) {
      spec = spec.and((root, query, cb) -> cb.equal(root.get("supplier").get("id"), supplierId));
    }
    if (q != null && !q.isBlank()) {
      spec = spec.and((root, query, cb) -> cb.like(cb.lower(root.get("number")), "%" + q.trim().toLowerCase() + "%"));
    }
    return PageResponse.of(orders.findAll(spec, pageable), mapper::toDto);
  }

  @Transactional(readOnly = true)
  public PurchaseOrderDto get(Long id) {
    return mapper.toDto(find(id));
  }

  @Transactional
  public PurchaseOrderDto create(PurchaseOrderRequest request) {
    PurchaseOrder order = new PurchaseOrder("PO-%05d".formatted(orders.nextNumber()), CurrentUser.idOrNull(),
        Instant.now(clock));
    apply(order, request);
    orders.save(order);
    audit.record("PO_CREATED", "PurchaseOrder", order.getId(), order.getNumber());
    return mapper.toDto(order);
  }

  @Transactional
  public PurchaseOrderDto update(Long id, PurchaseOrderRequest request) {
    PurchaseOrder order = find(id);
    order.requireDraft();
    if (request.version() == null || request.version() != order.getVersion()) {
      throw ApiException.conflict("concurrent_update", "This order was changed by someone else. Reload it.")
          .with("currentVersion", order.getVersion());
    }
    order.getLines().clear();
    orders.flush();
    apply(order, request);
    orders.flush();
    audit.record("PO_UPDATED", "PurchaseOrder", id, order.getNumber());
    return mapper.toDto(order);
  }

  @Transactional
  @CacheEvict(cacheNames = "dashboard", allEntries = true)
  public PurchaseOrderDto place(Long id) {
    PurchaseOrder order = lock(id);
    order.markOrdered(Instant.now(clock));
    audit.record("PO_ORDERED", "PurchaseOrder", id, order.getNumber());
    return mapper.toDto(order);
  }

  /** Receiving books every line into the order's warehouse as one IN movement each, in one transaction. */
  @Transactional
  @CacheEvict(cacheNames = "dashboard", allEntries = true)
  public PurchaseOrderDto receive(Long id) {
    PurchaseOrder order = lock(id);
    order.markReceived(Instant.now(clock));
    stock.recordAll(order.getLines().stream()
        .map(l -> new StockService.Command(MovementType.IN, l.getProduct().getId(), null,
            order.getWarehouse().getId(), l.getQuantity(), l.getUnitCost(), order.getNumber(),
            "Received from " + order.getSupplier().getName()))
        .toList(), false);
    audit.record("PO_RECEIVED", "PurchaseOrder", id, order.getNumber() + ", " + order.getLines().size() + " line(s)");
    return mapper.toDto(order);
  }

  @Transactional
  @CacheEvict(cacheNames = "dashboard", allEntries = true)
  public PurchaseOrderDto cancel(Long id) {
    PurchaseOrder order = lock(id);
    order.markCancelled(Instant.now(clock));
    audit.record("PO_CANCELLED", "PurchaseOrder", id, order.getNumber());
    return mapper.toDto(order);
  }

  private void apply(PurchaseOrder order, PurchaseOrderRequest request) {
    order.setSupplier(suppliers.findById(request.supplierId())
        .orElseThrow(() -> ApiException.badRequest("unknown_supplier", "Supplier " + request.supplierId()
            + " does not exist.")));
    order.setWarehouse(warehouses.findById(request.warehouseId())
        .orElseThrow(() -> ApiException.badRequest("unknown_warehouse", "Warehouse " + request.warehouseId()
            + " does not exist.")));
    order.setExpectedDate(request.expectedDate());
    order.setNotes(request.notes());
    Map<Long, Product> byId = resolve(products, request.lines());
    for (LineRequest l : request.lines()) {
      Product p = byId.get(l.productId());
      order.getLines().add(new PurchaseOrderLine(order, p, l.quantity(),
          l.unitPrice() != null ? l.unitPrice() : p.getUnitCost()));
    }
  }

  static Map<Long, Product> resolve(ProductRepository products, List<LineRequest> lines) {
    Set<Long> seen = new HashSet<>();
    for (LineRequest l : lines) {
      if (!seen.add(l.productId())) {
        throw ApiException.badRequest("duplicate_line", "Product " + l.productId()
            + " appears on more than one line; combine them.");
      }
    }
    Map<Long, Product> byId = products.findAllById(seen).stream()
        .collect(Collectors.toMap(Product::getId, Function.identity()));
    for (Long id : seen) {
      Product p = byId.get(id);
      if (p == null || !p.isActive()) {
        throw ApiException.badRequest("unknown_product", "Product " + id + " does not exist or is archived.");
      }
    }
    return byId;
  }

  private PurchaseOrder find(Long id) {
    return orders.findById(id).orElseThrow(() -> ApiException.notFound("Purchase order", id));
  }

  private PurchaseOrder lock(Long id) {
    return orders.lockById(id).orElseThrow(() -> ApiException.notFound("Purchase order", id));
  }
}
