package dev.arjunkadam.stocksense.audit;

import dev.arjunkadam.stocksense.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/audit")
@Tag(name = "Audit log")
@PreAuthorize("hasRole('ADMIN')")
public class AuditController {

  public record AuditEntryDto(Long id, Long actorId, String actorEmail, String action, String entityType,
      Long entityId, String details, Instant createdAt) {}

  private final AuditRepository repository;

  public AuditController(AuditRepository repository) {
    this.repository = repository;
  }

  @GetMapping
  @Transactional(readOnly = true)
  @Operation(summary = "Audit log, newest first (ADMIN)")
  public PageResponse<AuditEntryDto> list(
      @RequestParam(required = false) String action,
      @RequestParam(required = false) String entityType,
      @PageableDefault(size = 25, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
    Specification<AuditEntry> spec = (root, q, cb) -> cb.conjunction();
    if (action != null && !action.isBlank()) {
      spec = spec.and((root, q, cb) -> cb.equal(root.get("action"), action));
    }
    if (entityType != null && !entityType.isBlank()) {
      spec = spec.and((root, q, cb) -> cb.equal(root.get("entityType"), entityType));
    }
    return PageResponse.of(repository.findAll(spec, pageable), e -> new AuditEntryDto(
        e.getId(), e.getActorId(), e.getActorEmail(), e.getAction(), e.getEntityType(), e.getEntityId(),
        e.getDetails(), e.getCreatedAt()));
  }
}
