package com.zelvira.zelvira.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "return_requests")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReturnRequest {

    public enum Status {
        REQUESTED,
        APPROVED,
        REJECTED,
        DISPUTED,
        SHIPPED_BACK,
        RECEIVED,
        REFUNDED,
        EXCHANGED
    }

    public enum ResolutionType {
        REFUND,
        EXCHANGE
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "order_number", nullable = false, length = 50)
    private String orderNumber;

    @Column(name = "merchant_id")
    private Long merchantId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(nullable = false, length = 150)
    private String reason;

    @Column(length = 1000)
    private String description;

    @Column(name = "evidence_video_url", nullable = false, length = 500)
    private String evidenceVideoUrl;

    @Column(name = "evidence_photo_url", length = 500)
    private String evidencePhotoUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "resolution_type", nullable = false, length = 20)
    @Builder.Default
    private ResolutionType resolutionType = ResolutionType.REFUND;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private Status status = Status.REQUESTED;

    @Column(name = "return_courier", length = 50)
    private String returnCourier;

    @Column(name = "return_tracking_number", length = 100)
    private String returnTrackingNumber;

    @Column(name = "refund_amount", precision = 19, scale = 2)
    private BigDecimal refundAmount;

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    @Column(name = "resolved_by")
    private Long resolvedBy;

    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
