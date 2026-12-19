package dev.arjunkadam.stocksense.orders;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class OrderDtos {

  private OrderDtos() {}

  public record LineRequest(
      @NotNull Long productId,
      @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 11, fraction = 3) BigDecimal quantity,
      @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal unitPrice) {}

  public record LineDto(Long id, Long productId, String sku, String productName, String unit, BigDecimal quantity,
      BigDecimal unitPrice, BigDecimal lineTotal) {}

  public record PurchaseOrderRequest(
      @NotNull Long supplierId,
      @NotNull Long warehouseId,
      LocalDate expectedDate,
      @Size(max = 500) String notes,
      @NotEmpty @Size(max = 50) List<@Valid LineRequest> lines,
      Long version) {}

  public record PurchaseOrderDto(Long id, String number, PurchaseOrderStatus status, Long supplierId,
      String supplierName, Long warehouseId, String warehouseCode, LocalDate expectedDate, String notes,
      BigDecimal total, Instant createdAt, Instant orderedAt, Instant receivedAt, Instant cancelledAt, long version,
      List<LineDto> lines) {}

  public record SalesOrderRequest(
      @NotBlank @Size(max = 120) String customerName,
      @NotNull Long warehouseId,
      @Size(max = 500) String notes,
      @NotEmpty @Size(max = 50) List<@Valid LineRequest> lines,
      Long version) {}

  public record SalesOrderDto(Long id, String number, SalesOrderStatus status, String customerName, Long warehouseId,
      String warehouseCode, String notes, BigDecimal total, Instant createdAt, Instant reservedAt, Instant shippedAt,
      Instant cancelledAt, long version, List<LineDto> lines) {}
}
