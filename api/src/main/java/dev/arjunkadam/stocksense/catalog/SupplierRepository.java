package dev.arjunkadam.stocksense.catalog;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SupplierRepository extends JpaRepository<Supplier, Long> {

  Optional<Supplier> findByNameIgnoreCase(String name);
}
