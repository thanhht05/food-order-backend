package com.thanh.foodorder.feature.product.repository;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import com.thanh.foodorder.feature.category.domain.Category;
import com.thanh.foodorder.feature.product.domain.Product;
import com.thanh.foodorder.feature.product.enums.ProductStatus;

@Repository
public interface ProductRepository extends JpaRepository<Product, Long>, JpaSpecificationExecutor<Product> {

     @EntityGraph(attributePaths = { "category", "lstImg" })
     Page<Product> findAll(Specification<Product> specification, Pageable pageable);

     boolean existsByNameAndCategory(String name, Category category);

     // List<Product> findByCategory(Category cate);

     Page<Product> findByNameContainingIgnoreCaseAndCategory_NameIn(String name, List<String> categoryNames,
               Pageable pageable);

     Page<Product> findByNameContainingIgnoreCase(String name, Pageable pageable);

     Page<Product> findByCategory_NameIn(List<String> categoryNames, Pageable pageable);

     long countByCategory_Id(Long id);

     List<Product> findByNameContainingIgnoreCase(String name);

     @Query("""
                   SELECT p
                   FROM Product p
                   LEFT JOIN FETCH p.category
                   WHERE (p.status = :activeStatus OR p.status IS NULL)
                     AND p.quantity > 0
                     AND (:keyword IS NULL
                          OR LOWER(p.name) LIKE LOWER(CONCAT('%', :keyword, '%'))
                          OR LOWER(p.description) LIKE LOWER(CONCAT('%', :keyword, '%')))
                     AND (:category IS NULL
                          OR LOWER(p.category.name) = LOWER(:category))
                     AND (:minPrice IS NULL OR p.price >= :minPrice)
                     AND (:maxPrice IS NULL OR p.price <= :maxPrice)
               """)
     List<Product> searchActiveProductsForAi(
               @Param("keyword") String keyword,
               @Param("category") String category,
               @Param("minPrice") BigDecimal minPrice,
               @Param("maxPrice") BigDecimal maxPrice,
               @Param("activeStatus") ProductStatus activeStatus,
               Pageable pageable);

     @Query("""
                   SELECT p
                   FROM Product p
                   LEFT JOIN FETCH p.category
                   WHERE (p.status = :activeStatus OR p.status IS NULL)
                     AND p.quantity > 0
                     AND (:category IS NULL
                          OR LOWER(p.category.name) = LOWER(:category))
                   ORDER BY p.sold DESC, p.price ASC
               """)
     List<Product> findTopBestSellersForAi(
               @Param("category") String category,
               @Param("activeStatus") ProductStatus activeStatus,
               Pageable pageable);

     @Query("""
                   SELECT DISTINCT p
                   FROM Product p
                   LEFT JOIN FETCH p.lstImg
                   WHERE p.id IN :ids
               """)
     List<Product> findAllWithImagesByIdIn(@Param("ids") List<Long> ids);

     /**
      * Atomically decreases stock and increments sold count only when enough inventory exists.
      */
     @Modifying
     @Query("""
                   UPDATE Product p
                   SET p.quantity = p.quantity - :qty,
                       p.sold = p.sold + :qty
                   WHERE p.id = :productId
                     AND p.quantity >= :qty
               """)
     int decreaseStock(@Param("productId") Long productId, @Param("qty") int qty);

}
