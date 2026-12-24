package com.zelvira.zelvira.repository;

import com.zelvira.zelvira.entity.MerchantMember;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MerchantMemberRepository extends JpaRepository<MerchantMember, Long> {
    List<MerchantMember> findByMerchantIdAndIsActiveTrue(Long merchantId);
    List<MerchantMember> findByUserIdAndIsActiveTrue(Long userId);
    Optional<MerchantMember> findByMerchantIdAndUserIdAndIsActiveTrue(Long merchantId, Long userId);
    boolean existsByMerchantIdAndUserIdAndIsActiveTrue(Long merchantId, Long userId);
}
