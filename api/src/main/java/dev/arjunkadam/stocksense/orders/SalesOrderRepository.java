package dev.arjunkadam.stocksense.orders;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface SalesOrderRepository extends JpaRepository<SalesOrder, Long>, JpaSpecificationExecutor<SalesOrder> {

  @Query(value = "SELECT nextval('sales_order_number_seq')", nativeQuery = true)
  long nextNumber();

  /** Status changes lock the order row, so two people receiving or shipping the same order cannot both succeed. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select o from SalesOrder o where o.id = :id")
  Optional<SalesOrder> lockById(Long id);

  long countByStatus(SalesOrderStatus status);
}
