package dev.arjunkadam.stocksense.stock;

import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface StockLevelRepository extends JpaRepository<StockLevel, StockKey> {

  /** Creates the row if it is missing; a no-op when a concurrent transaction created it first. */
  @Modifying
  @Query(value = """
      INSERT INTO stock_levels (product_id, warehouse_id) VALUES (:productId, :warehouseId)
      ON CONFLICT DO NOTHING""", nativeQuery = true)
  void ensureExists(Long productId, Long warehouseId);

  /** SELECT ... FOR UPDATE: blocks other writers of this product and warehouse until the transaction ends. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select s from StockLevel s where s.key = :key")
  Optional<StockLevel> lock(StockKey key);

  List<StockLevel> findByKeyProductId(Long productId);

  interface Totals {
    Long getProductId();

    BigDecimal getQuantity();

    BigDecimal getReserved();
  }

  @Query("""
      select s.key.productId as productId, sum(s.quantity) as quantity, sum(s.reserved) as reserved
      from StockLevel s where s.key.productId in :productIds group by s.key.productId""")
  List<Totals> totalsFor(Collection<Long> productIds);
}
