package dev.arjunkadam.stocksense.catalog;

import dev.arjunkadam.stocksense.audit.AuditService;
import dev.arjunkadam.stocksense.catalog.CatalogDtos.CategoryDto;
import dev.arjunkadam.stocksense.catalog.CatalogDtos.CategoryRequest;
import dev.arjunkadam.stocksense.catalog.CatalogDtos.SupplierDto;
import dev.arjunkadam.stocksense.catalog.CatalogDtos.SupplierRequest;
import dev.arjunkadam.stocksense.catalog.CatalogDtos.WarehouseDto;
import dev.arjunkadam.stocksense.catalog.CatalogDtos.WarehouseRequest;
import dev.arjunkadam.stocksense.common.ApiException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Categories, suppliers and warehouses: small lists every screen needs, served from the in-memory cache. */
@RestController
@RequestMapping("/api")
@Tag(name = "Reference data")
public class ReferenceDataController {

  private final CategoryRepository categories;
  private final SupplierRepository suppliers;
  private final WarehouseRepository warehouses;
  private final CatalogMapper mapper;
  private final AuditService audit;

  public ReferenceDataController(CategoryRepository categories, SupplierRepository suppliers,
      WarehouseRepository warehouses, CatalogMapper mapper, AuditService audit) {
    this.categories = categories;
    this.suppliers = suppliers;
    this.warehouses = warehouses;
    this.mapper = mapper;
    this.audit = audit;
  }

  @GetMapping("/categories")
  @Cacheable("categories")
  @Transactional(readOnly = true)
  @Operation(summary = "All categories")
  public List<CategoryDto> categories() {
    return categories.findAll(Sort.by("name")).stream().map(mapper::toDto).toList();
  }

  @PostMapping("/categories")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  @CacheEvict(cacheNames = "categories", allEntries = true)
  @Transactional
  @Operation(summary = "Create a category (ADMIN, MANAGER)")
  public CategoryDto createCategory(@Valid @RequestBody CategoryRequest request) {
    Category c = new Category();
    mapper.update(c, request);
    categories.saveAndFlush(c);
    audit.record("CATEGORY_CREATED", "Category", c.getId(), c.getName());
    return mapper.toDto(c);
  }

  @PutMapping("/categories/{id}")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  @CacheEvict(cacheNames = {"categories", "dashboard"}, allEntries = true)
  @Transactional
  @Operation(summary = "Rename or describe a category (ADMIN, MANAGER)")
  public CategoryDto updateCategory(@PathVariable Long id, @Valid @RequestBody CategoryRequest request) {
    Category c = categories.findById(id).orElseThrow(() -> ApiException.notFound("Category", id));
    mapper.update(c, request);
    categories.saveAndFlush(c);
    audit.record("CATEGORY_UPDATED", "Category", id, c.getName());
    return mapper.toDto(c);
  }

  @GetMapping("/suppliers")
  @Cacheable("suppliers")
  @Transactional(readOnly = true)
  @Operation(summary = "All suppliers")
  public List<SupplierDto> suppliers() {
    return suppliers.findAll(Sort.by("name")).stream().map(mapper::toDto).toList();
  }

  @PostMapping("/suppliers")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  @CacheEvict(cacheNames = "suppliers", allEntries = true)
  @Transactional
  @Operation(summary = "Create a supplier (ADMIN, MANAGER)")
  public SupplierDto createSupplier(@Valid @RequestBody SupplierRequest request) {
    Supplier s = new Supplier();
    mapper.update(s, request);
    suppliers.saveAndFlush(s);
    audit.record("SUPPLIER_CREATED", "Supplier", s.getId(), s.getName());
    return mapper.toDto(s);
  }

  @PutMapping("/suppliers/{id}")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  @CacheEvict(cacheNames = "suppliers", allEntries = true)
  @Transactional
  @Operation(summary = "Update a supplier (ADMIN, MANAGER)")
  public SupplierDto updateSupplier(@PathVariable Long id, @Valid @RequestBody SupplierRequest request) {
    Supplier s = suppliers.findById(id).orElseThrow(() -> ApiException.notFound("Supplier", id));
    mapper.update(s, request);
    suppliers.saveAndFlush(s);
    audit.record("SUPPLIER_UPDATED", "Supplier", id, s.getName());
    return mapper.toDto(s);
  }

  @GetMapping("/warehouses")
  @Cacheable("warehouses")
  @Transactional(readOnly = true)
  @Operation(summary = "All warehouses")
  public List<WarehouseDto> warehouses() {
    return warehouses.findAll(Sort.by("code")).stream().map(mapper::toDto).toList();
  }

  @PostMapping("/warehouses")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasRole('ADMIN')")
  @CacheEvict(cacheNames = "warehouses", allEntries = true)
  @Transactional
  @Operation(summary = "Create a warehouse (ADMIN)")
  public WarehouseDto createWarehouse(@Valid @RequestBody WarehouseRequest request) {
    Warehouse w = new Warehouse();
    mapper.update(w, request);
    warehouses.saveAndFlush(w);
    audit.record("WAREHOUSE_CREATED", "Warehouse", w.getId(), w.getCode());
    return mapper.toDto(w);
  }
}
