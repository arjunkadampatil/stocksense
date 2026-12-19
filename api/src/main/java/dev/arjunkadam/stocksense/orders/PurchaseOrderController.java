package dev.arjunkadam.stocksense.orders;

import dev.arjunkadam.stocksense.common.PageResponse;
import dev.arjunkadam.stocksense.orders.OrderDtos.PurchaseOrderDto;
import dev.arjunkadam.stocksense.orders.OrderDtos.PurchaseOrderRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/purchase-orders")
@Tag(name = "Purchase orders")
public class PurchaseOrderController {

  private final PurchaseOrderService service;

  public PurchaseOrderController(PurchaseOrderService service) {
    this.service = service;
  }

  @GetMapping
  @Operation(summary = "List purchase orders, newest first")
  public PageResponse<PurchaseOrderDto> list(
      @RequestParam(required = false) PurchaseOrderStatus status,
      @RequestParam(required = false) Long supplierId,
      @RequestParam(required = false) String q,
      @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
    return service.list(status, supplierId, q, pageable);
  }

  @GetMapping("/{id}")
  public PurchaseOrderDto get(@PathVariable Long id) {
    return service.get(id);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  @Operation(summary = "Create a draft purchase order (ADMIN, MANAGER)")
  public PurchaseOrderDto create(@Valid @RequestBody PurchaseOrderRequest request) {
    return service.create(request);
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  @Operation(summary = "Edit a draft (ADMIN, MANAGER); send the version you read")
  public PurchaseOrderDto update(@PathVariable Long id, @Valid @RequestBody PurchaseOrderRequest request) {
    return service.update(id, request);
  }

  @PostMapping("/{id}/order")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  @Operation(summary = "Place the order with the supplier: DRAFT → ORDERED (ADMIN, MANAGER)")
  public PurchaseOrderDto place(@PathVariable Long id) {
    return service.place(id);
  }

  @PostMapping("/{id}/receive")
  @Operation(summary = "Receive the goods: ORDERED → RECEIVED, one IN movement per line (any role)")
  public PurchaseOrderDto receive(@PathVariable Long id) {
    return service.receive(id);
  }

  @PostMapping("/{id}/cancel")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  @Operation(summary = "Cancel a draft or placed order (ADMIN, MANAGER)")
  public PurchaseOrderDto cancel(@PathVariable Long id) {
    return service.cancel(id);
  }
}
