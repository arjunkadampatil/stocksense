package dev.arjunkadam.stocksense.catalog;

import dev.arjunkadam.stocksense.catalog.CatalogDtos.ProductDetailDto;
import dev.arjunkadam.stocksense.catalog.CatalogDtos.ProductDto;
import dev.arjunkadam.stocksense.catalog.CatalogDtos.ProductRequest;
import dev.arjunkadam.stocksense.common.ApiException;
import dev.arjunkadam.stocksense.common.PageResponse;
import dev.arjunkadam.stocksense.stock.LedgerService;
import dev.arjunkadam.stocksense.stock.LedgerService.LedgerEntry;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/products")
@Tag(name = "Products")
public class ProductController {

  private final ProductService service;
  private final ProductCsvService csv;
  private final LedgerService ledger;

  public ProductController(ProductService service, ProductCsvService csv, LedgerService ledger) {
    this.service = service;
    this.csv = csv;
    this.ledger = ledger;
  }

  @GetMapping
  @Operation(summary = "Search, filter, sort and page products",
      description = "Sort with e.g. sort=name,asc. Sortable: name, sku, unitCost, sellingPrice, reorderLevel, "
          + "createdAt, updatedAt.")
  public PageResponse<ProductDto> list(
      @Parameter(description = "Matches SKU or name") @RequestParam(required = false) String q,
      @RequestParam(required = false) Long categoryId,
      @RequestParam(required = false) Long supplierId,
      @Parameter(description = "true: only low stock; false: only healthy stock") @RequestParam(required = false)
          Boolean lowStock,
      @Parameter(description = "false lists archived products") @RequestParam(required = false) Boolean active,
      @PageableDefault(size = 20, sort = "name") Pageable pageable) {
    return service.list(new ProductService.Filter(q, categoryId, supplierId, lowStock, active), pageable);
  }

  @GetMapping("/{id}")
  @Operation(summary = "A product with its stock in each warehouse")
  public ProductDetailDto get(@PathVariable Long id) {
    return service.get(id);
  }

  @GetMapping("/{id}/ledger")
  @Operation(summary = "The product's movement ledger, newest first, with the running total after each movement")
  public PageResponse<LedgerEntry> ledger(@PathVariable Long id,
      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
    service.get(id);
    return ledger.forProduct(id, Math.max(page, 0), Math.clamp(size, 1, 100));
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  @Operation(summary = "Create a product (ADMIN, MANAGER)")
  public ProductDto create(@Valid @RequestBody ProductRequest request) {
    return service.create(request);
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  @Operation(summary = "Update a product (ADMIN, MANAGER)",
      description = "Send the version you read; a stale version is rejected with 409 so edits are never lost.")
  public ProductDto update(@PathVariable Long id, @Valid @RequestBody ProductRequest request) {
    return service.update(id, request);
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @PreAuthorize("hasRole('ADMIN')")
  @Operation(summary = "Archive a product (ADMIN); its ledger is kept")
  public void archive(@PathVariable Long id) {
    service.setActive(id, false);
  }

  @PostMapping("/{id}/restore")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @PreAuthorize("hasRole('ADMIN')")
  @Operation(summary = "Restore an archived product (ADMIN)")
  public void restore(@PathVariable Long id) {
    service.setActive(id, true);
  }

  @GetMapping(value = "/export.csv", produces = "text/csv")
  @Operation(summary = "All active products with current stock as CSV")
  public void export(HttpServletResponse response) throws IOException {
    response.setContentType("text/csv; charset=utf-8");
    response.setHeader("Content-Disposition",
        "attachment; filename=\"stocksense-products-" + LocalDate.now() + ".csv\"");
    Writer writer = new OutputStreamWriter(response.getOutputStream(), StandardCharsets.UTF_8);
    csv.export(writer);
    writer.flush();
  }

  @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  @Operation(summary = "Create or update products from CSV (ADMIN, MANAGER)",
      description = "Columns: sku, name, unit, unit_cost, selling_price, reorder_level, and optionally category, "
          + "supplier, description. Rows match existing products by SKU. All-or-nothing.")
  public ProductCsvService.ImportResult importCsv(@RequestPart("file") MultipartFile file) throws IOException {
    if (file.isEmpty()) {
      throw ApiException.badRequest("invalid_csv", "The uploaded file is empty.");
    }
    return csv.importCsv(file.getInputStream());
  }
}
