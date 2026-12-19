package dev.arjunkadam.stocksense.alerts;

import dev.arjunkadam.stocksense.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/alerts")
@Tag(name = "Alerts")
public class AlertController {

  private final AlertService alerts;

  public AlertController(AlertService alerts) {
    this.alerts = alerts;
  }

  @GetMapping
  @Operation(summary = "Alerts, newest first; open=false includes closed ones")
  public PageResponse<AlertService.Alert> list(@RequestParam(defaultValue = "true") boolean open,
      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
    return alerts.list(open, Math.max(page, 0), Math.clamp(size, 1, 100));
  }

  @GetMapping("/count")
  @Operation(summary = "Number of open alerts")
  public Map<String, Long> count() {
    return Map.of("open", alerts.openCount());
  }

  @PostMapping("/{id}/acknowledge")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(summary = "Close an alert as seen")
  public void acknowledge(@PathVariable Long id) {
    alerts.acknowledge(id);
  }

  @PostMapping("/scan")
  @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
  @Operation(summary = "Run the low-stock scan now instead of waiting for the schedule (ADMIN, MANAGER)")
  public AlertService.ScanResult scan() {
    return alerts.scan();
  }
}
