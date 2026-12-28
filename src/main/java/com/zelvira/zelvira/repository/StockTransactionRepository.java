package com.zelvira.zelvira.repository;

import com.zelvira.zelvira.entity.StockTransaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockTransactionRepository extends JpaRepository<StockTransaction, Long> {
    Page<StockTransaction> findByVariantIdOrderByCreatedAtDesc(Long variantId, Pageable pageable);

    Page<StockTransaction> findByVariantProductIdOrderByCreatedAtDesc(Long productId, Pageable pageable);

    @org.springframework.data.jpa.repository.Query("SELECT SUM(CASE WHEN st.quantity > 0 THEN st.quantity ELSE 0 END) FROM StockTransaction st WHERE st.variant.id = :variantId")
    Long getTotalInByVariantId(Long variantId);

    @org.springframework.data.jpa.repository.Query("SELECT SUM(CASE WHEN st.quantity < 0 THEN ABS(st.quantity) ELSE 0 END) FROM StockTransaction st WHERE st.variant.id = :variantId")
    Long getTotalOutByVariantId(Long variantId);

    Page<StockTransaction> findByVariantSkuContainingIgnoreCaseOrVariantProductNameContainingIgnoreCase(String sku,
            String productName, Pageable pageable);

    Page<StockTransaction> findByMerchantIdOrderByCreatedAtDesc(Long merchantId, Pageable pageable);

    @org.springframework.data.jpa.repository.Query("SELECT st FROM StockTransaction st WHERE st.merchantId = :merchantId AND (LOWER(st.variant.sku) LIKE LOWER(CONCAT('%', :query, '%')) OR LOWER(st.variant.product.name) LIKE LOWER(CONCAT('%', :query, '%'))) ORDER BY st.createdAt DESC")
    Page<StockTransaction> searchByMerchant(Long merchantId, String query, Pageable pageable);

    boolean existsByVariantId(Long variantId);

    void deleteByVariantId(Long variantId);
}
