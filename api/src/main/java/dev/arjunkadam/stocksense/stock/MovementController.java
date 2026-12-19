package dev.arjunkadam.stocksense.stock;

import dev.arjunkadam.stocksense.common.PageResponse;
import dev.arjunkadam.stocksense.stock.LedgerService.LedgerEntry;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@Tag(name = "Stock movements")
public class MovementController {

  public record MovementRequest(
      @NotNull MovementType type,
      @NotNull Long productId,
      Long fromWarehouseId,
      Long toWarehouseId,
      @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 11, fraction = 3) BigDecimal quantity,
      @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal unitCost,
      @Size(max = 40) String reference,
      @Size(max = 255) String note) {}

  private final StockService stock;
  private final LedgerService ledger;

  public MovementController(StockService stock, LedgerService ledger) {
    this.stock = stock;
    this.ledger = ledger;
  }

  @GetMapping("/movements")
  @Operation(summary = "Search the ledger, newest first")
  public PageResponse<LedgerEntry> list(
      @RequestParam(required = false) Long productId,
      @RequestParam(required = false) Long warehouseId,
      @RequestParam(required = false) MovementType type,
      @RequestParam(required = false) Instant from,
      @RequestParam(required = false) Instant to,
      @RequestParam(required = false) String reference,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return ledger.search(new LedgerService.Filter(productId, warehouseId, type, from, to, reference),
        Math.max(page, 0), Math.clamp(size, 1, 100));
  }

  @PostMapping("/movements")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("#request.type() != T(dev.arjunkadam.stocksense.stock.MovementType).ADJUSTMENT"
      + " or hasAnyRole('ADMIN','MANAGER')")
  @Operation(summary = "Record a movement",
      description = "IN needs toWarehouseId; OUT needs fromWarehouseId; TRANSFER needs both; ADJUSTMENT needs one "
          + "(fromWarehouseId to decrease, toWarehouseId to increase) and the ADMIN or MANAGER role. Stock can never "
          + "go below what is reserved for sales orders.")
  public LedgerEntry record(@Valid @RequestBody MovementRequest request) {
    StockMovement m = stock.record(new StockService.Command(request.type(), request.productId(),
        request.fromWarehouseId(), request.toWarehouseId(), request.quantity(), request.unitCost(),
        request.reference(), request.note()));
    return ledger.get(m.getId());
  }

  @GetMapping("/stock/reconciliation")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  @Operation(summary = "Recompute every stock level from the ledger and report disagreements (ADMIN, MANAGER)")
  public LedgerService.Reconciliation reconcile() {
    return ledger.reconcile();
  }
}
