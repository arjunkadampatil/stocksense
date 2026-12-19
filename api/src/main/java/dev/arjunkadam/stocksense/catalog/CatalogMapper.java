package dev.arjunkadam.stocksense.catalog;

import dev.arjunkadam.stocksense.catalog.CatalogDtos.CategoryDto;
import dev.arjunkadam.stocksense.catalog.CatalogDtos.CategoryRequest;
import dev.arjunkadam.stocksense.catalog.CatalogDtos.ProductDto;
import dev.arjunkadam.stocksense.catalog.CatalogDtos.ProductRequest;
import dev.arjunkadam.stocksense.catalog.CatalogDtos.SupplierDto;
import dev.arjunkadam.stocksense.catalog.CatalogDtos.SupplierRequest;
import dev.arjunkadam.stocksense.catalog.CatalogDtos.WarehouseDto;
import dev.arjunkadam.stocksense.catalog.CatalogDtos.WarehouseRequest;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface CatalogMapper {

  CategoryDto toDto(Category category);

  @Mapping(target = "id", ignore = true)
  void update(@MappingTarget Category category, CategoryRequest request);

  SupplierDto toDto(Supplier supplier);

  @Mapping(target = "id", ignore = true)
  void update(@MappingTarget Supplier supplier, SupplierRequest request);

  WarehouseDto toDto(Warehouse warehouse);

  @Mapping(target = "id", ignore = true)
  void update(@MappingTarget Warehouse warehouse, WarehouseRequest request);

  @Mapping(target = "categoryId", source = "product.category.id")
  @Mapping(target = "categoryName", source = "product.category.name")
  @Mapping(target = "supplierId", source = "product.supplier.id")
  @Mapping(target = "supplierName", source = "product.supplier.name")
  @Mapping(target = "onHand", source = "onHand")
  @Mapping(target = "reserved", source = "reserved")
  @Mapping(target = "available", expression = "java(onHand.subtract(reserved))")
  @Mapping(target = "lowStock", expression = "java(isLow(product, onHand.subtract(reserved)))")
  @Mapping(target = "stockValue", expression = "java(value(product, onHand))")
  ProductDto toDto(Product product, BigDecimal onHand, BigDecimal reserved);

  @Mapping(target = "id", ignore = true)
  @Mapping(target = "category", ignore = true)
  @Mapping(target = "supplier", ignore = true)
  @Mapping(target = "active", ignore = true)
  @Mapping(target = "version", ignore = true)
  @Mapping(target = "createdAt", ignore = true)
  @Mapping(target = "updatedAt", ignore = true)
  void update(@MappingTarget Product product, ProductRequest request);

  /** Low when what can still be sold or used is at or below the reorder level. */
  default boolean isLow(Product product, BigDecimal available) {
    return product.isActive() && product.getReorderLevel().signum() > 0
        && available.compareTo(product.getReorderLevel()) <= 0;
  }

  default BigDecimal value(Product product, BigDecimal onHand) {
    return onHand.multiply(product.getUnitCost()).setScale(2, RoundingMode.HALF_UP);
  }
}
