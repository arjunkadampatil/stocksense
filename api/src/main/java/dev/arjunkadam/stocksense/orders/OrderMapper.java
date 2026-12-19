package dev.arjunkadam.stocksense.orders;

import dev.arjunkadam.stocksense.orders.OrderDtos.LineDto;
import dev.arjunkadam.stocksense.orders.OrderDtos.PurchaseOrderDto;
import dev.arjunkadam.stocksense.orders.OrderDtos.SalesOrderDto;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface OrderMapper {

  @Mapping(target = "supplierId", source = "supplier.id")
  @Mapping(target = "supplierName", source = "supplier.name")
  @Mapping(target = "warehouseId", source = "warehouse.id")
  @Mapping(target = "warehouseCode", source = "warehouse.code")
  @Mapping(target = "total", expression = "java(order.total())")
  PurchaseOrderDto toDto(PurchaseOrder order);

  @Mapping(target = "productId", source = "product.id")
  @Mapping(target = "sku", source = "product.sku")
  @Mapping(target = "productName", source = "product.name")
  @Mapping(target = "unit", source = "product.unit")
  @Mapping(target = "unitPrice", source = "unitCost")
  @Mapping(target = "lineTotal", expression = "java(line.getQuantity().multiply(line.getUnitCost()))")
  LineDto toDto(PurchaseOrderLine line);

  @Mapping(target = "warehouseId", source = "warehouse.id")
  @Mapping(target = "warehouseCode", source = "warehouse.code")
  @Mapping(target = "total", expression = "java(order.total())")
  SalesOrderDto toDto(SalesOrder order);

  @Mapping(target = "productId", source = "product.id")
  @Mapping(target = "sku", source = "product.sku")
  @Mapping(target = "productName", source = "product.name")
  @Mapping(target = "unit", source = "product.unit")
  @Mapping(target = "lineTotal", expression = "java(line.getQuantity().multiply(line.getUnitPrice()))")
  LineDto toDto(SalesOrderLine line);
}
