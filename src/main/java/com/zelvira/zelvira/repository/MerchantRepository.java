package com.zelvira.zelvira.repository;

import com.zelvira.zelvira.entity.Merchant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface MerchantRepository extends JpaRepository<Merchant, Long> {
    Optional<Merchant> findBySlug(String slug);
    Optional<Merchant> findByCode(String code);
    boolean existsBySlug(String slug);
    boolean existsByCode(String code);
    boolean existsByOwnerUserId(Long ownerUserId);
    boolean existsByPicPhone(String picPhone);
    Page<Merchant> findByStatus(Merchant.Status status, Pageable pageable);
}
