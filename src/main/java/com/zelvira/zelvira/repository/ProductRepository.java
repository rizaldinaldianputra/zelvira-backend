package com.zelvira.zelvira.repository;

import com.zelvira.zelvira.entity.Product;
import org.springframework.data.jpa.repository.JpaRepository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, Long> {
    Optional<Product> findBySlug(String slug);

    Page<Product> findByMerchantId(Long merchantId, Pageable pageable);

    Page<Product> findByMerchantIdOrMerchantIdIsNull(Long merchantId, Pageable pageable);

    Page<Product> findByMerchantIdAndCategoryId(Long merchantId, Long categoryId, Pageable pageable);

    Page<Product> findByMerchantIdAndCategoryIdAndNameContainingIgnoreCase(Long merchantId, Long categoryId, String name, Pageable pageable);

    @org.springframework.data.jpa.repository.Query("SELECT p FROM Product p WHERE p.merchantId = :merchantId AND (LOWER(p.name) LIKE LOWER(CONCAT('%', :search, '%')) OR LOWER(p.description) LIKE LOWER(CONCAT('%', :search, '%')) OR (p.sku IS NOT NULL AND LOWER(p.sku) LIKE LOWER(CONCAT('%', :search, '%'))))")
    Page<Product> searchProductsByMerchant(Long merchantId, String search, Pageable pageable);

    Optional<Product> findBySku(String sku);

    boolean existsBySlug(String slug);

    List<Product> findByIdIn(List<Long> ids);

    @org.springframework.data.jpa.repository.Query("SELECT p FROM Product p WHERE LOWER(p.name) LIKE LOWER(CONCAT('%', :search, '%')) OR LOWER(p.description) LIKE LOWER(CONCAT('%', :search, '%')) OR (p.sku IS NOT NULL AND LOWER(p.sku) LIKE LOWER(CONCAT('%', :search, '%')))")
    Page<Product> searchProducts(String search, Pageable pageable);

    Page<Product> findByNameContainingIgnoreCase(String name, Pageable pageable);

    Page<Product> findByCategoryId(Long categoryId, Pageable pageable);

    Page<Product> findByCategoryIdAndNameContainingIgnoreCase(Long categoryId, String name, Pageable pageable);
}
