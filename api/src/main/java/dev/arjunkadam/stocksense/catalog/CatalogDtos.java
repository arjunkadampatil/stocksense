package dev.arjunkadam.stocksense.catalog;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class CatalogDtos {

  private CatalogDtos() {}

  public record CategoryDto(Long id, String name, String description) {}

  public record CategoryRequest(@NotBlank @Size(max = 80) String name, @Size(max = 255) String description) {}

  public record SupplierDto(Long id, String name, String contactName, String email, String phone, String city,
      String gstin) {}

  public record SupplierRequest(
      @NotBlank @Size(max = 120) String name,
      @Size(max = 120) String contactName,
      @Email @Size(max = 254) String email,
      @Pattern(regexp = "^[0-9+\\- ]{0,20}$", message = "must be digits, spaces, + or -") String phone,
      @Size(max = 80) String city,
      @Pattern(regexp = "^$|^[0-9A-Z]{15}$", message = "must be 15 capital letters or digits") String gstin) {}

  public record WarehouseDto(Long id, String code, String name, String city) {}

  public record WarehouseRequest(
      @NotBlank @Pattern(regexp = "^[A-Z0-9-]{2,16}$", message = "2-16 capital letters, digits or -") String code,
      @NotBlank @Size(max = 120) String name,
      @Size(max = 80) String city) {}

  public record StockByWarehouse(Long warehouseId, String warehouseCode, String warehouseName, BigDecimal quantity,
      BigDecimal reserved, BigDecimal available) {}

  public record ProductDto(
      Long id,
      String sku,
      String name,
      String description,
      Long categoryId,
      String categoryName,
      Long supplierId,
      String supplierName,
      Unit unit,
      BigDecimal unitCost,
      BigDecimal sellingPrice,
      BigDecimal reorderLevel,
      boolean active,
      long version,
      BigDecimal onHand,
      BigDecimal reserved,
      BigDecimal available,
      boolean lowStock,
      BigDecimal stockValue,
      Instant createdAt,
      Instant updatedAt) {}

  public record ProductDetailDto(ProductDto product, List<StockByWarehouse> stock) {}

  public record ProductRequest(
      @NotBlank @Pattern(regexp = "^[A-Za-z0-9][A-Za-z0-9._-]{1,39}$", message = "2-40 letters, digits, . _ or -")
          String sku,
      @NotBlank @Size(max = 160) String name,
      @Size(max = 1000) String description,
      Long categoryId,
      Long supplierId,
      @NotNull Unit unit,
      @NotNull @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal unitCost,
      @NotNull @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal sellingPrice,
      @NotNull @DecimalMin("0") @Digits(integer = 11, fraction = 3) BigDecimal reorderLevel,
      Long version) {}
}
