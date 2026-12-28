package com.zelvira.zelvira.service;

import com.zelvira.zelvira.entity.MerchantMember;
import com.zelvira.zelvira.repository.MerchantMemberRepository;
import com.zelvira.zelvira.security.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Central helper for multi-tenant Merchant isolation.
 * Merchant ID 1L is always reserved for "Zelvira Official" (zelvira-admin).
 */
@Service
@RequiredArgsConstructor
public class MerchantContextService {

    public static final Long OFFICIAL_MERCHANT_ID = 1L;

    private final MerchantMemberRepository memberRepository;

    public CustomUserDetails getCurrentPrincipal() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof CustomUserDetails details) {
            return details;
        }
        return null;
    }

    public boolean isAdmin() {
        CustomUserDetails principal = getCurrentPrincipal();
        if (principal == null) return false;
        return principal.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    public boolean isAuthenticated() {
        return getCurrentPrincipal() != null;
    }

    public List<Long> getCurrentMerchantIds() {
        CustomUserDetails principal = getCurrentPrincipal();
        if (principal == null) return List.of();
        return memberRepository.findByUserIdAndIsActiveTrue(principal.getId())
                .stream()
                .map(MerchantMember::getMerchantId)
                .toList();
    }

    /**
     * Resolves the merchantId for write operations (create Product, StockTransaction, etc.).
     * - Super Admin defaults to Zelvira Official (id = 1).
     * - Merchant users can only write to a merchant they actively belong to.
     */
    public Long resolveWriteMerchantId(Long requestedMerchantId) {
        if (isAdmin()) {
            return requestedMerchantId != null ? requestedMerchantId : OFFICIAL_MERCHANT_ID;
        }
        List<Long> allowed = getCurrentMerchantIds();
        if (allowed.isEmpty()) {
            throw new SecurityException("Akun Anda tidak terhubung dengan merchant aktif.");
        }
        if (requestedMerchantId != null) {
            if (!allowed.contains(requestedMerchantId)) {
                throw new SecurityException("Akses ditolak: Anda bukan anggota merchant " + requestedMerchantId);
            }
            return requestedMerchantId;
        }
        return allowed.get(0);
    }

    /**
     * Returns the merchantId filter for admin/seller listing queries.
     * - Super Admin returns null (or requestedMerchantId if filtering explicitly).
     * - Merchant returns their active merchantId (throws if requesting another merchant's data).
     */
    public Long resolveFilterMerchantId(Long requestedMerchantId) {
        if (isAdmin()) {
            return requestedMerchantId;
        }
        List<Long> allowed = getCurrentMerchantIds();
        if (allowed.isEmpty()) {
            return -1L; // guarantees empty result instead of leaking other merchants' data
        }
        if (requestedMerchantId != null) {
            if (!allowed.contains(requestedMerchantId)) {
                throw new SecurityException("Akses ditolak: Anda tidak memiliki akses ke merchant " + requestedMerchantId);
            }
            return requestedMerchantId;
        }
        return allowed.get(0);
    }

    /**
     * Validates ownership of a specific record belonging to entityMerchantId.
     */
    public void assertOwnership(Long entityMerchantId) {
        if (isAdmin()) return;
        Long effectiveId = entityMerchantId != null ? entityMerchantId : OFFICIAL_MERCHANT_ID;
        List<Long> allowed = getCurrentMerchantIds();
        if (!allowed.contains(effectiveId)) {
            throw new SecurityException("Akses ditolak: data ini bukan milik merchant Anda.");
        }
    }
}
