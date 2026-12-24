package com.zelvira.zelvira.repository;

import com.zelvira.zelvira.entity.MerchantWithdrawRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface MerchantWithdrawRequestRepository extends JpaRepository<MerchantWithdrawRequest, Long> {
    Page<MerchantWithdrawRequest> findByMerchantIdOrderByCreatedAtDesc(Long merchantId, Pageable pageable);
    Page<MerchantWithdrawRequest> findByStatusOrderByCreatedAtDesc(MerchantWithdrawRequest.Status status, Pageable pageable);
    Optional<MerchantWithdrawRequest> findByIdempotencyKey(String idempotencyKey);
}
