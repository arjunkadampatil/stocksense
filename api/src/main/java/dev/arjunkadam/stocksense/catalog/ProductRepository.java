package dev.arjunkadam.stocksense.catalog;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface ProductRepository extends JpaRepository<Product, Long>, JpaSpecificationExecutor<Product> {

  @Override
  @EntityGraph(attributePaths = {"category", "supplier"})
  Page<Product> findAll(Specification<Product> spec, Pageable pageable);

  @EntityGraph(attributePaths = {"category", "supplier"})
  List<Product> findAllByOrderBySkuAsc();

  @EntityGraph(attributePaths = {"category", "supplier"})
  Optional<Product> findWithRefsById(Long id);

  Optional<Product> findBySkuIgnoreCase(String sku);

  boolean existsBySkuIgnoreCase(String sku);
}
