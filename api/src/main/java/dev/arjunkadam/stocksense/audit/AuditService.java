package dev.arjunkadam.stocksense.audit;

import dev.arjunkadam.stocksense.auth.CurrentUser;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Writes audit rows in the caller's transaction, so an audited change and its record commit together. */
@Service
public class AuditService {

  private final AuditRepository repository;
  private final Clock clock;

  public AuditService(AuditRepository repository, Clock clock) {
    this.repository = repository;
    this.clock = clock;
  }

  @Transactional
  public void record(String action, String entityType, Long entityId, String details) {
    CurrentUser user = CurrentUser.get().orElse(null);
    record(user == null ? null : user.id(), user == null ? null : user.email(), action, entityType, entityId, details);
  }

  @Transactional
  public void record(Long actorId, String actorEmail, String action, String entityType, Long entityId,
      String details) {
    record(actorId, actorEmail, action, entityType, entityId, details, Instant.now(clock));
  }

  @Transactional
  public void record(Long actorId, String actorEmail, String action, String entityType, Long entityId,
      String details, Instant at) {
    String trimmed = details != null && details.length() > 500 ? details.substring(0, 497) + "..." : details;
    repository.save(new AuditEntry(actorId, actorEmail, action, entityType, entityId, trimmed, at));
  }
}
