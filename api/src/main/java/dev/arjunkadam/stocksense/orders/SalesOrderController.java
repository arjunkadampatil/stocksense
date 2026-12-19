package dev.arjunkadam.stocksense.orders;

import dev.arjunkadam.stocksense.common.PageResponse;
import dev.arjunkadam.stocksense.orders.OrderDtos.SalesOrderDto;
import dev.arjunkadam.stocksense.orders.OrderDtos.SalesOrderRequest;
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
@RequestMapping("/api/sales-orders")
@Tag(name = "Sales orders")
public class SalesOrderController {

  private final SalesOrderService service;

  public SalesOrderController(SalesOrderService service) {
    this.service = service;
  }

  @GetMapping
  @Operation(summary = "List sales orders, newest first")
  public PageResponse<SalesOrderDto> list(
      @RequestParam(required = false) SalesOrderStatus status,
      @RequestParam(required = false) String q,
      @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
    return service.list(status, q, pageable);
  }

  @GetMapping("/{id}")
  public SalesOrderDto get(@PathVariable Long id) {
    return service.get(id);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  @Operation(summary = "Create a draft sales order (ADMIN, MANAGER); line prices default to selling price")
  public SalesOrderDto create(@Valid @RequestBody SalesOrderRequest request) {
    return service.create(request);
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  @Operation(summary = "Edit a draft (ADMIN, MANAGER); send the version you read")
  public SalesOrderDto update(@PathVariable Long id, @Valid @RequestBody SalesOrderRequest request) {
    return service.update(id, request);
  }

  @PostMapping("/{id}/reserve")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  @Operation(summary = "Reserve stock: DRAFT → RESERVED, fails if any line is short (ADMIN, MANAGER)")
  public SalesOrderDto reserve(@PathVariable Long id) {
    return service.reserve(id);
  }

  @PostMapping("/{id}/ship")
  @Operation(summary = "Ship: RESERVED → SHIPPED, one OUT movement per line (any role)")
  public SalesOrderDto ship(@PathVariable Long id) {
    return service.ship(id);
  }

  @PostMapping("/{id}/cancel")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  @Operation(summary = "Cancel; a reserved order releases its stock (ADMIN, MANAGER)")
  public SalesOrderDto cancel(@PathVariable Long id) {
    return service.cancel(id);
  }
}
