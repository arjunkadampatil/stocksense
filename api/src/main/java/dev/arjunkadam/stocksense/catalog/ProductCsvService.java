package dev.arjunkadam.stocksense.catalog;

import dev.arjunkadam.stocksense.audit.AuditService;
import dev.arjunkadam.stocksense.catalog.CatalogDtos.ProductDto;
import dev.arjunkadam.stocksense.common.ApiException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.Writer;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVPrinter;
import org.apache.commons.csv.CSVRecord;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Product CSV in and out. Import is all-or-nothing: every row is validated first, and if any row is
 * wrong nothing is written and the response lists each problem by line number. Rows are matched on
 * SKU, so re-importing an export updates products instead of duplicating them.
 */
@Service
public class ProductCsvService {

  static final String[] EXPORT_HEADERS = {"sku", "name", "category", "supplier", "unit", "unit_cost",
      "selling_price", "reorder_level", "on_hand", "reserved", "available", "low_stock", "description"};
  static final List<String> REQUIRED = List.of("sku", "name", "unit", "unit_cost", "selling_price", "reorder_level");
  static final int MAX_ROWS = 5000;

  public record ImportError(long line, String message) {}

  public record ImportResult(int created, int updated) {}

  private final ProductService productService;
  private final ProductRepository products;
  private final CategoryRepository categories;
  private final SupplierRepository suppliers;
  private final AuditService audit;

  public ProductCsvService(ProductService productService, ProductRepository products, CategoryRepository categories,
      SupplierRepository suppliers, AuditService audit) {
    this.productService = productService;
    this.products = products;
    this.categories = categories;
    this.suppliers = suppliers;
    this.audit = audit;
  }

  /** Writes the CSV and flushes it; the caller owns (and closes) {@code out}. */
  @Transactional(readOnly = true)
  public void export(Writer out) throws IOException {
    CSVPrinter printer = CSVFormat.DEFAULT.builder().setHeader(EXPORT_HEADERS).get().print(out);
    for (ProductDto p : productService.all()) {
      if (!p.active()) {
        continue;
      }
      printer.printRecord(p.sku(), cell(p.name()), cell(p.categoryName()), cell(p.supplierName()), p.unit(),
          plain(p.unitCost()), plain(p.sellingPrice()), plain(p.reorderLevel()), plain(p.onHand()),
          plain(p.reserved()), plain(p.available()), p.lowStock(), cell(p.description()));
    }
    printer.flush();
  }

  /** Spreadsheet apps run cells starting with = + - @ as formulas; a leading quote keeps them as text. */
  static String cell(String s) {
    return s != null && !s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0 ? "'" + s : s;
  }

  private static String plain(BigDecimal n) {
    return n.stripTrailingZeros().toPlainString();
  }

  private record Row(long line, String sku, String name, String description, String category, String supplier,
      Unit unit, BigDecimal unitCost, BigDecimal sellingPrice, BigDecimal reorderLevel) {}

  @Transactional
  @CacheEvict(cacheNames = {"dashboard", "categories", "suppliers"}, allEntries = true)
  public ImportResult importCsv(InputStream in) throws IOException {
    List<ImportError> errors = new ArrayList<>();
    List<Row> rows = new ArrayList<>();
    Set<String> columns = new HashSet<>();
    try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8);
        CSVParser parser = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true)
            .setIgnoreEmptyLines(true).setTrim(true).get().parse(reader)) {
      Map<String, Integer> header = new HashMap<>();
      parser.getHeaderMap().forEach((k, v) -> header.put(k.replace("\uFEFF", "").trim().toLowerCase(Locale.ROOT), v));
      columns.addAll(header.keySet());
      List<String> missing = REQUIRED.stream().filter(h -> !header.containsKey(h)).toList();
      if (!missing.isEmpty()) {
        throw ApiException.badRequest("invalid_csv", "The CSV is missing required columns: "
            + String.join(", ", missing) + ".");
      }
      Set<String> seen = new HashSet<>();
      for (CSVRecord rec : parser) {
        long line = parser.getCurrentLineNumber();
        if (rows.size() + errors.size() >= MAX_ROWS) {
          throw ApiException.badRequest("invalid_csv", "A CSV import can have at most " + MAX_ROWS + " rows.");
        }
        Row row = parse(rec, header, line, errors);
        if (row != null && !seen.add(row.sku())) {
          errors.add(new ImportError(line, "SKU " + row.sku() + " appears more than once in the file."));
        } else if (row != null) {
          rows.add(row);
        }
      }
    } catch (IllegalArgumentException | java.io.UncheckedIOException e) {
      throw ApiException.badRequest("invalid_csv", "The file is not valid CSV: " + e.getMessage());
    }
    if (!errors.isEmpty()) {
      throw ApiException.badRequest("csv_rows_invalid", errors.size() + " row(s) have problems; nothing was imported.")
          .with("errors", errors);
    }
    if (rows.isEmpty()) {
      throw ApiException.badRequest("invalid_csv", "The CSV has no product rows.");
    }

    Map<String, Category> categoryCache = new HashMap<>();
    Map<String, Supplier> supplierCache = new HashMap<>();
    int created = 0;
    int updated = 0;
    for (Row r : rows) {
      Product p = products.findBySkuIgnoreCase(r.sku()).orElse(null);
      if (p == null) {
        p = new Product();
        p.setSku(r.sku());
        created++;
      } else {
        updated++;
      }
      p.setName(r.name());
      // Optional columns that are absent leave the existing value alone.
      if (columns.contains("description")) {
        p.setDescription(r.description());
      }
      p.setUnit(r.unit());
      p.setUnitCost(r.unitCost());
      p.setSellingPrice(r.sellingPrice());
      p.setReorderLevel(r.reorderLevel());
      p.setActive(true);
      if (columns.contains("category")) {
        p.setCategory(r.category() == null ? null : categoryCache.computeIfAbsent(r.category().toLowerCase(Locale.ROOT),
          k -> categories.findByNameIgnoreCase(r.category()).orElseGet(() -> {
            Category c = new Category();
            c.setName(r.category());
            return categories.save(c);
          })));
      }
      if (columns.contains("supplier")) {
        p.setSupplier(r.supplier() == null ? null : supplierCache.computeIfAbsent(r.supplier().toLowerCase(Locale.ROOT),
          k -> suppliers.findByNameIgnoreCase(r.supplier()).orElseGet(() -> {
            Supplier s = new Supplier();
            s.setName(r.supplier());
            return suppliers.save(s);
          })));
      }
      products.save(p);
    }
    audit.record("PRODUCTS_IMPORTED", "Product", null, created + " created, " + updated + " updated");
    return new ImportResult(created, updated);
  }

  private static Row parse(CSVRecord rec, Map<String, Integer> header, long line, List<ImportError> errors) {
    int before = errors.size();
    String sku = get(rec, header, "sku");
    if (sku == null || !sku.matches("^[A-Za-z0-9][A-Za-z0-9._-]{1,39}$")) {
      errors.add(new ImportError(line, "sku must be 2-40 letters, digits, '.', '_' or '-'."));
    }
    String name = get(rec, header, "name");
    if (name == null || name.length() > 160) {
      errors.add(new ImportError(line, "name is required (at most 160 characters)."));
    }
    Unit unit = null;
    String unitText = get(rec, header, "unit");
    try {
      unit = Unit.valueOf(String.valueOf(unitText).toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      errors.add(new ImportError(line, "unit '" + unitText + "' is not one of " + List.of(Unit.values()) + "."));
    }
    BigDecimal unitCost = money(rec, header, "unit_cost", line, errors);
    BigDecimal sellingPrice = money(rec, header, "selling_price", line, errors);
    BigDecimal reorder = number(rec, header, "reorder_level", 3, line, errors);
    String description = get(rec, header, "description");
    if (description != null && description.length() > 1000) {
      errors.add(new ImportError(line, "description is longer than 1000 characters."));
    }
    if (errors.size() > before) {
      return null;
    }
    return new Row(line, sku.toUpperCase(Locale.ROOT), name, description, limit(get(rec, header, "category"), 80),
        limit(get(rec, header, "supplier"), 120), unit, unitCost, sellingPrice, reorder);
  }

  private static BigDecimal money(CSVRecord rec, Map<String, Integer> header, String col, long line,
      List<ImportError> errors) {
    return number(rec, header, col, 2, line, errors);
  }

  private static BigDecimal number(CSVRecord rec, Map<String, Integer> header, String col, int scale, long line,
      List<ImportError> errors) {
    String text = get(rec, header, col);
    try {
      BigDecimal n = new BigDecimal(String.valueOf(text).replace(",", ""));
      if (n.signum() < 0 || n.stripTrailingZeros().scale() > scale || n.precision() - n.scale() > 10) {
        throw new NumberFormatException();
      }
      return n;
    } catch (NumberFormatException e) {
      errors.add(new ImportError(line, col + " '" + text + "' must be a non-negative number with at most " + scale
          + " decimals."));
      return null;
    }
  }

  private static String get(CSVRecord rec, Map<String, Integer> header, String col) {
    Integer i = header.get(col);
    if (i == null || i >= rec.size()) {
      return null;
    }
    String v = rec.get(i).trim();
    return v.isEmpty() ? null : v;
  }

  private static String limit(String s, int max) {
    return s == null || s.length() <= max ? s : s.substring(0, max);
  }
}
