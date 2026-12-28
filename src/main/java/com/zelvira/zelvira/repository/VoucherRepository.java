package com.zelvira.zelvira.repository;

import com.zelvira.zelvira.entity.Voucher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface VoucherRepository extends JpaRepository<Voucher, Long> {
    Optional<Voucher> findByCode(String code);

    List<Voucher> findByIsActiveTrue();

    Page<Voucher> findByMerchantId(Long merchantId, Pageable pageable);

    List<Voucher> findByMerchantId(Long merchantId);
}
