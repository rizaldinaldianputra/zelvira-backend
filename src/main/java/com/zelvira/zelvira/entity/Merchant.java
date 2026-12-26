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
@Table(name = "merchants")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Merchant {

    public enum Status {
        PENDING_REVIEW,
        ACTIVE,
        REJECTED,
        SUSPENDED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(nullable = false, unique = true, length = 180)
    private String slug;

    @Column(nullable = false, unique = true, length = 50)
    private String code;

    @Column(length = 1000)
    private String description;

    @Column(name = "logo_url", length = 500)
    private String logoUrl;

    @Column(name = "banner_url", length = 500)
    private String bannerUrl;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    @Builder.Default
    private Status status = Status.PENDING_REVIEW;

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    @Column(name = "owner_user_id", nullable = false)
    private Long ownerUserId;

    // Store & Warehouse Address (Shipping Origin)
    @Column(name = "address_line", length = 500)
    private String addressLine;

    @Column(name = "province_id")
    private Long provinceId;

    @Column(name = "province_name", length = 100)
    private String provinceName;

    @Column(name = "city_id")
    private Long cityId;

    @Column(name = "city_name", length = 100)
    private String cityName;

    @Column(name = "district_id")
    private Long districtId;

    @Column(name = "district_name", length = 100)
    private String districtName;

    @Column(name = "postal_code", length = 20)
    private String postalCode;

    private Double latitude;
    private Double longitude;

    @Column(name = "pic_name", length = 120)
    private String picName;

    @Column(name = "pic_phone", length = 30)
    private String picPhone;

    // Operational Settings
    @Column(name = "operating_hours", length = 500)
    private String operatingHours;

    @Column(name = "is_holiday_mode", nullable = false)
    @Builder.Default
    private Boolean isHolidayMode = false;

    @Column(name = "holiday_note", length = 300)
    private String holidayNote;

    @Column(name = "return_policy", length = 1000)
    private String returnPolicy;

    // Bank Account
    @Column(name = "bank_code", length = 30)
    private String bankCode;

    @Column(name = "bank_name", length = 100)
    private String bankName;

    @Column(name = "account_number", length = 50)
    private String accountNumber;

    @Column(name = "account_holder_name", length = 150)
    private String accountHolderName;

    // Marketplace Commission Override (%)
    @Column(name = "commission_rate", precision = 5, scale = 2)
    private BigDecimal commissionRate;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
