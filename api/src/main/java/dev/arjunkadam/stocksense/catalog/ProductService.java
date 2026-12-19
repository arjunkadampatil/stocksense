package dev.arjunkadam.stocksense.catalog;

import dev.arjunkadam.stocksense.audit.AuditService;
import dev.arjunkadam.stocksense.catalog.CatalogDtos.ProductDetailDto;
import dev.arjunkadam.stocksense.catalog.CatalogDtos.ProductDto;
import dev.arjunkadam.stocksense.catalog.CatalogDtos.ProductRequest;
import dev.arjunkadam.stocksense.catalog.CatalogDtos.StockByWarehouse;
import dev.arjunkadam.stocksense.common.ApiException;
import dev.arjunkadam.stocksense.common.PageResponse;
import dev.arjunkadam.stocksense.stock.StockLevel;
import dev.arjunkadam.stocksense.stock.StockLevelRepository;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProductService {

  public record Filter(String q, Long categoryId, Long supplierId, Boolean lowStock, Boolean active) {}

  static final Set<String> SORTABLE =
      Set.of("name", "sku", "unitCost", "sellingPrice", "reorderLevel", "createdAt", "updatedAt");

  private final ProductRepository products;
  private final CategoryRepository categories;
  private final SupplierRepository suppliers;
  private final StockLevelRepository levels;
  private final WarehouseRepository warehouses;
  private final CatalogMapper mapper;
  private final AuditService audit;

  public ProductService(ProductRepository products, CategoryRepository categories, SupplierRepository suppliers,
      StockLevelRepository levels, WarehouseRepository warehouses, CatalogMapper mapper, AuditService audit) {
    this.products = products;
    this.categories = categories;
    this.suppliers = suppliers;
    this.levels = levels;
    this.warehouses = warehouses;
    this.mapper = mapper;
    this.audit = audit;
  }

  @Transactional(readOnly = true)
  public PageResponse<ProductDto> list(Filter filter, Pageable pageable) {
    for (Sort.Order order : pageable.getSort()) {
      if (!SORTABLE.contains(order.getProperty())) {
        throw ApiException.badRequest("invalid_sort", "Cannot sort by '" + order.getProperty() + "'. Use one of "
            + SORTABLE.stream().sorted().collect(Collectors.joining(", ")) + ".");
      }
    }
    Page<Product> page = products.findAll(spec(filter), pageable);
    Map<Long, BigDecimal[]> totals = totals(page.getContent());
    return PageResponse.of(page, p -> toDto(p, totals));
  }

  @Transactional(readOnly = true)
  public List<ProductDto> all() {
    List<Product> all = products.findAllByOrderBySkuAsc();
    Map<Long, BigDecimal[]> totals = totals(all);
    return all.stream().map(p -> toDto(p, totals)).toList();
  }

  @Transactional(readOnly = true)
  public ProductDetailDto get(Long id) {
    Product product = products.findWithRefsById(id).orElseThrow(() -> ApiException.notFound("Product", id));
    Map<Long, Warehouse> byId = warehouses.findAll().stream()
        .collect(Collectors.toMap(Warehouse::getId, Function.identity()));
    List<StockByWarehouse> stock = levels.findByKeyProductId(id).stream()
        .sorted(Comparator.comparing(l -> byId.get(l.getKey().warehouseId()).getCode()))
        .map(l -> {
          Warehouse w = byId.get(l.getKey().warehouseId());
          return new StockByWarehouse(w.getId(), w.getCode(), w.getName(), l.getQuantity(), l.getReserved(),
              l.available());
        })
        .toList();
    BigDecimal onHand = stock.stream().map(StockByWarehouse::quantity).reduce(BigDecimal.ZERO, BigDecimal::add);
    BigDecimal reserved = stock.stream().map(StockByWarehouse::reserved).reduce(BigDecimal.ZERO, BigDecimal::add);
    return new ProductDetailDto(mapper.toDto(product, onHand, reserved), stock);
  }

  @Transactional
  @CacheEvict(cacheNames = "dashboard", allEntries = true)
  public ProductDto create(ProductRequest request) {
    if (products.existsBySkuIgnoreCase(request.sku())) {
      throw ApiException.conflict("duplicate_sku", "A product with SKU " + request.sku() + " already exists.");
    }
    Product product = new Product();
    apply(product, request);
    products.save(product);
    audit.record("PRODUCT_CREATED", "Product", product.getId(), product.getSku() + " " + product.getName());
    return mapper.toDto(product, BigDecimal.ZERO, BigDecimal.ZERO);
  }

  @Transactional
  @CacheEvict(cacheNames = "dashboard", allEntries = true)
  public ProductDto update(Long id, ProductRequest request) {
    Product product = products.findWithRefsById(id).orElseThrow(() -> ApiException.notFound("Product", id));
    if (request.version() == null || request.version() != product.getVersion()) {
      throw ApiException.conflict("concurrent_update",
              "This product was changed by someone else. Reload it and try again.")
          .with("currentVersion", product.getVersion());
    }
    if (!product.getSku().equalsIgnoreCase(request.sku()) && products.existsBySkuIgnoreCase(request.sku())) {
      throw ApiException.conflict("duplicate_sku", "A product with SKU " + request.sku() + " already exists.");
    }
    apply(product, request);
    products.saveAndFlush(product);
    audit.record("PRODUCT_UPDATED", "Product", id, product.getSku());
    return toDto(product, totals(List.of(product)));
  }

  @Transactional
  @CacheEvict(cacheNames = "dashboard", allEntries = true)
  public void setActive(Long id, boolean active) {
    Product product = products.findById(id).orElseThrow(() -> ApiException.notFound("Product", id));
    product.setActive(active);
    audit.record(active ? "PRODUCT_RESTORED" : "PRODUCT_ARCHIVED", "Product", id, product.getSku());
  }

  void apply(Product product, ProductRequest request) {
    mapper.update(product, request);
    product.setSku(request.sku().trim().toUpperCase());
    product.setCategory(request.categoryId() == null ? null : categories.findById(request.categoryId())
        .orElseThrow(() -> ApiException.badRequest("unknown_category", "Category " + request.categoryId()
            + " does not exist.")));
    product.setSupplier(request.supplierId() == null ? null : suppliers.findById(request.supplierId())
        .orElseThrow(() -> ApiException.badRequest("unknown_supplier", "Supplier " + request.supplierId()
            + " does not exist.")));
  }

  ProductDto toDto(Product p, Map<Long, BigDecimal[]> totals) {
    BigDecimal[] t = totals.getOrDefault(p.getId(), new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO});
    return mapper.toDto(p, t[0], t[1]);
  }

  Map<Long, BigDecimal[]> totals(List<Product> list) {
    if (list.isEmpty()) {
      return Map.of();
    }
    return levels.totalsFor(list.stream().map(Product::getId).toList()).stream()
        .collect(Collectors.toMap(StockLevelRepository.Totals::getProductId,
            t -> new BigDecimal[] {t.getQuantity(), t.getReserved()}));
  }

  static Specification<Product> spec(Filter f) {
    Specification<Product> spec = (root, q, cb) -> cb.equal(root.get("active"), f.active() == null || f.active());
    if (f.q() != null && !f.q().isBlank()) {
      String like = "%" + f.q().trim().toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
          + "%";
      spec = spec.and((root, q, cb) -> cb.or(
          cb.like(cb.lower(root.get("name")), like, '\\'),
          cb.like(cb.lower(root.get("sku")), like, '\\')));
    }
    if (f.categoryId() != null) {
      spec = spec.and((root, q, cb) -> cb.equal(root.get("category").get("id"), f.categoryId()));
    }
    if (f.supplierId() != null) {
      spec = spec.and((root, q, cb) -> cb.equal(root.get("supplier").get("id"), f.supplierId()));
    }
    if (f.lowStock() != null) {
      spec = spec.and((root, q, cb) -> {
        Subquery<BigDecimal> available = q.subquery(BigDecimal.class);
        Root<StockLevel> s = available.from(StockLevel.class);
        Expression<BigDecimal> sum = cb.sum(cb.diff(s.get("quantity"), s.<BigDecimal>get("reserved")));
        available.select(cb.coalesce(sum, BigDecimal.ZERO))
            .where(cb.equal(s.get("key").get("productId"), root.get("id")));
        var low = cb.and(cb.gt(root.get("reorderLevel"), BigDecimal.ZERO),
            cb.le(available, root.get("reorderLevel")));
        return f.lowStock() ? low : cb.not(low);
      });
    }
    return spec;
  }
}
