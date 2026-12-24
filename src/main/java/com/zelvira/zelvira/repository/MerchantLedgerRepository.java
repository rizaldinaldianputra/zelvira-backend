package com.zelvira.zelvira.repository;

import com.zelvira.zelvira.entity.MerchantLedger;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MerchantLedgerRepository extends JpaRepository<MerchantLedger, Long> {
    Page<MerchantLedger> findByMerchantIdOrderByCreatedAtDesc(Long merchantId, Pageable pageable);
}
