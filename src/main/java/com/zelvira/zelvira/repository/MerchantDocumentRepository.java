package com.zelvira.zelvira.repository;

import com.zelvira.zelvira.entity.MerchantDocument;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MerchantDocumentRepository extends JpaRepository<MerchantDocument, Long> {
    List<MerchantDocument> findByMerchantId(Long merchantId);
}
