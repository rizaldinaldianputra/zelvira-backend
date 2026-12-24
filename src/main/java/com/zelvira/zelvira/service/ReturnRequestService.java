package com.zelvira.zelvira.service;

import com.zelvira.zelvira.entity.Order;
import com.zelvira.zelvira.entity.ReturnRequest;
import com.zelvira.zelvira.repository.MerchantMemberRepository;
import com.zelvira.zelvira.repository.OrderRepository;
import com.zelvira.zelvira.repository.ReturnRequestRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class ReturnRequestService {

    private final ReturnRequestRepository returnRepository;
    private final OrderRepository orderRepository;
    private final MerchantMemberRepository memberRepository;

    @Transactional
    public ReturnRequest createReturn(Long userId, ReturnRequest req) {
        Order order = orderRepository.findById(req.getOrderId())
                .orElseThrow(() -> new IllegalArgumentException("Order not found"));
        if (!order.getUser().getId().equals(userId)) {
            throw new SecurityException("Access denied to this order");
        }
        if (returnRepository.existsByOrderIdAndStatusNot(order.getId(), ReturnRequest.Status.REJECTED)) {
            throw new IllegalStateException("Return request already exists for this order");
        }
        if (req.getEvidenceVideoUrl() == null || req.getEvidenceVideoUrl().isBlank()) {
            throw new IllegalArgumentException("Unboxing video evidence is required");
        }

        req.setId(null);
        req.setUserId(userId);
        req.setOrderNumber(order.getOrderNumber());
        req.setMerchantId(order.getMerchantId());
        req.setStatus(ReturnRequest.Status.REQUESTED);
        if (req.getRefundAmount() == null && order.getTotalAmount() != null) {
            req.setRefundAmount(BigDecimal.valueOf(order.getTotalAmount()));
        }
        return returnRepository.save(req);
    }

    public Page<ReturnRequest> getMyReturns(Long userId, Pageable pageable) {
        return returnRepository.findByUserIdOrderByCreatedAtDesc(userId, pageable);
    }

    public Page<ReturnRequest> getMerchantReturns(Long merchantId, Long userId, Pageable pageable) {
        memberRepository.findByMerchantIdAndUserIdAndIsActiveTrue(merchantId, userId)
                .orElseThrow(() -> new SecurityException("Access denied to merchant " + merchantId));
        return returnRepository.findByMerchantIdOrderByCreatedAtDesc(merchantId, pageable);
    }

    @Transactional
    public ReturnRequest approveByMerchant(Long returnId, Long userId) {
        ReturnRequest req = returnRepository.findById(returnId)
                .orElseThrow(() -> new IllegalArgumentException("Return request not found"));
        if (req.getMerchantId() != null) {
            memberRepository.findByMerchantIdAndUserIdAndIsActiveTrue(req.getMerchantId(), userId)
                    .orElseThrow(() -> new SecurityException("Access denied"));
        }
        if (req.getStatus() != ReturnRequest.Status.REQUESTED) {
            throw new IllegalStateException("Return request is not REQUESTED");
        }
        req.setStatus(ReturnRequest.Status.APPROVED);
        return returnRepository.save(req);
    }

    @Transactional
    public ReturnRequest rejectByMerchant(Long returnId, Long userId, String reason) {
        ReturnRequest req = returnRepository.findById(returnId)
                .orElseThrow(() -> new IllegalArgumentException("Return request not found"));
        if (req.getMerchantId() != null) {
            memberRepository.findByMerchantIdAndUserIdAndIsActiveTrue(req.getMerchantId(), userId)
                    .orElseThrow(() -> new SecurityException("Access denied"));
        }
        if (req.getStatus() != ReturnRequest.Status.REQUESTED) {
            throw new IllegalStateException("Return request is not REQUESTED");
        }
        req.setStatus(ReturnRequest.Status.REJECTED);
        req.setRejectionReason(reason);
        return returnRepository.save(req);
    }

    @Transactional
    public ReturnRequest disputeByBuyer(Long returnId, Long userId) {
        ReturnRequest req = returnRepository.findById(returnId)
                .orElseThrow(() -> new IllegalArgumentException("Return request not found"));
        if (!req.getUserId().equals(userId)) {
            throw new SecurityException("Access denied");
        }
        if (req.getStatus() != ReturnRequest.Status.REJECTED) {
            throw new IllegalStateException("Only REJECTED return can be disputed");
        }
        req.setStatus(ReturnRequest.Status.DISPUTED);
        return returnRepository.save(req);
    }

    @Transactional
    public ReturnRequest submitReturnShipping(Long returnId, Long userId, String courier, String trackingNumber) {
        ReturnRequest req = returnRepository.findById(returnId)
                .orElseThrow(() -> new IllegalArgumentException("Return request not found"));
        if (!req.getUserId().equals(userId)) {
            throw new SecurityException("Access denied");
        }
        if (req.getStatus() != ReturnRequest.Status.APPROVED) {
            throw new IllegalStateException("Return request must be APPROVED first");
        }
        req.setReturnCourier(courier);
        req.setReturnTrackingNumber(trackingNumber);
        req.setStatus(ReturnRequest.Status.SHIPPED_BACK);
        return returnRepository.save(req);
    }

    @Transactional
    public ReturnRequest confirmReceivedAndResolve(Long returnId, Long actorUserId) {
        ReturnRequest req = returnRepository.findById(returnId)
                .orElseThrow(() -> new IllegalArgumentException("Return request not found"));
        if (req.getMerchantId() != null) {
            memberRepository.findByMerchantIdAndUserIdAndIsActiveTrue(req.getMerchantId(), actorUserId)
                    .orElseThrow(() -> new SecurityException("Access denied"));
        }
        if (req.getStatus() != ReturnRequest.Status.SHIPPED_BACK && req.getStatus() != ReturnRequest.Status.APPROVED) {
            throw new IllegalStateException("Invalid status to resolve");
        }
        req.setStatus(req.getResolutionType() == ReturnRequest.ResolutionType.EXCHANGE
                ? ReturnRequest.Status.EXCHANGED
                : ReturnRequest.Status.REFUNDED);
        req.setResolvedBy(actorUserId);
        req.setResolvedAt(LocalDateTime.now());
        return returnRepository.save(req);
    }

    public Page<ReturnRequest> adminListDisputes(ReturnRequest.Status status, Pageable pageable) {
        return status != null
                ? returnRepository.findByStatusOrderByCreatedAtDesc(status, pageable)
                : returnRepository.findAll(pageable);
    }

    @Transactional
    public ReturnRequest adminResolveDispute(Long returnId, Long adminId, boolean approve, BigDecimal refundAmount,
            String note) {
        ReturnRequest req = returnRepository.findById(returnId)
                .orElseThrow(() -> new IllegalArgumentException("Return request not found"));
        if (approve) {
            req.setStatus(ReturnRequest.Status.APPROVED);
            if (refundAmount != null)
                req.setRefundAmount(refundAmount);
        } else {
            req.setStatus(ReturnRequest.Status.REJECTED);
            req.setRejectionReason(note);
        }
        req.setResolvedBy(adminId);
        req.setResolvedAt(LocalDateTime.now());
        return returnRepository.save(req);
    }
}
