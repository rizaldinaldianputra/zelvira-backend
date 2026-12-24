package com.zelvira.zelvira.repository;

import com.zelvira.zelvira.entity.ReturnRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ReturnRequestRepository extends JpaRepository<ReturnRequest, Long> {
    Page<ReturnRequest> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable pageable);
    Page<ReturnRequest> findByMerchantIdOrderByCreatedAtDesc(Long merchantId, Pageable pageable);
    Page<ReturnRequest> findByStatusOrderByCreatedAtDesc(ReturnRequest.Status status, Pageable pageable);
    Optional<ReturnRequest> findByOrderId(Long orderId);
    boolean existsByOrderIdAndStatusNot(Long orderId, ReturnRequest.Status status);
}
