package com.zelvira.zelvira.service;

import com.zelvira.zelvira.entity.*;
import com.zelvira.zelvira.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MerchantService {

    private static final BigDecimal DEFAULT_COMMISSION_RATE = new BigDecimal("5.00");

    private final MerchantRepository merchantRepository;
    private final MerchantMemberRepository memberRepository;
    private final MerchantDocumentRepository documentRepository;
    private final MerchantWalletRepository walletRepository;
    private final MerchantLedgerRepository ledgerRepository;
    private final MerchantWithdrawRequestRepository withdrawRepository;
    private final AuditLogRepository auditLogRepository;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;

    @Transactional
    public Merchant registerMerchant(Long userId, Merchant request, List<MerchantDocument> documents) {
        if (merchantRepository.existsByOwnerUserId(userId)
                || !memberRepository.findByUserIdAndIsActiveTrue(userId).isEmpty()) {
            throw new IllegalStateException("1 orang hanya diperbolehkan memiliki 1 merchant.");
        }
        String cleanPhone = request.getPicPhone() != null ? request.getPicPhone().trim() : null;
        if (cleanPhone != null && !cleanPhone.isBlank()) {
            if (merchantRepository.existsByPicPhone(cleanPhone)) {
                throw new IllegalStateException("Nomor handphone/WhatsApp sudah digunakan oleh merchant lain.");
            }
            request.setPicPhone(cleanPhone);
        }

        String baseSlug = request.getName().toLowerCase().replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
        String slug = merchantRepository.existsBySlug(baseSlug) ? baseSlug + "-" + UUID.randomUUID().toString().substring(0, 6) : baseSlug;
        String code = "MRC-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();

        request.setId(null);
        request.setOwnerUserId(userId);
        request.setSlug(slug);
        request.setCode(code);
        request.setStatus(Merchant.Status.PENDING_REVIEW);

        Merchant saved = merchantRepository.save(request);

        memberRepository.save(MerchantMember.builder()
                .merchantId(saved.getId())
                .userId(userId)
                .role(MerchantMember.Role.OWNER)
                .isActive(true)
                .invitedBy(userId)
                .build());

        walletRepository.save(MerchantWallet.builder()
                .merchantId(saved.getId())
                .build());

        if (documents != null) {
            for (MerchantDocument doc : documents) {
                doc.setId(null);
                doc.setMerchantId(saved.getId());
                doc.setStatus(MerchantDocument.Status.PENDING);
                documentRepository.save(doc);
            }
        }

        log(saved.getId(), userId, "MERCHANT_REGISTERED", "Merchant", String.valueOf(saved.getId()), saved.getName());
        return saved;
    }

    public List<Merchant> getMyMerchants(Long userId) {
        List<Long> merchantIds = memberRepository.findByUserIdAndIsActiveTrue(userId)
                .stream()
                .map(MerchantMember::getMerchantId)
                .toList();
        return merchantRepository.findAllById(merchantIds);
    }

    public Merchant getMerchantAuthorized(Long merchantId, Long userId) {
        requireMember(merchantId, userId);
        return merchantRepository.findById(merchantId)
                .orElseThrow(() -> new IllegalArgumentException("Merchant not found"));
    }

    @Transactional
    public Merchant updateMerchant(Long merchantId, Long userId, Merchant update) {
        MerchantMember member = requireMember(merchantId, userId);
        if (member.getRole() != MerchantMember.Role.OWNER && member.getRole() != MerchantMember.Role.MANAGER) {
            throw new SecurityException("Only OWNER or MANAGER can update merchant");
        }
        Merchant existing = merchantRepository.findById(merchantId)
                .orElseThrow(() -> new IllegalArgumentException("Merchant not found"));

        if (update.getName() != null) existing.setName(update.getName());
        if (update.getDescription() != null) existing.setDescription(update.getDescription());
        if (update.getLogoUrl() != null) existing.setLogoUrl(update.getLogoUrl());
        if (update.getBannerUrl() != null) existing.setBannerUrl(update.getBannerUrl());
        if (update.getAddressLine() != null) existing.setAddressLine(update.getAddressLine());
        if (update.getProvinceId() != null) existing.setProvinceId(update.getProvinceId());
        if (update.getProvinceName() != null) existing.setProvinceName(update.getProvinceName());
        if (update.getCityId() != null) existing.setCityId(update.getCityId());
        if (update.getCityName() != null) existing.setCityName(update.getCityName());
        if (update.getDistrictId() != null) existing.setDistrictId(update.getDistrictId());
        if (update.getDistrictName() != null) existing.setDistrictName(update.getDistrictName());
        if (update.getPostalCode() != null) existing.setPostalCode(update.getPostalCode());
        if (update.getLatitude() != null) existing.setLatitude(update.getLatitude());
        if (update.getLongitude() != null) existing.setLongitude(update.getLongitude());
        if (update.getPicName() != null) existing.setPicName(update.getPicName());
        if (update.getPicPhone() != null) existing.setPicPhone(update.getPicPhone());
        if (update.getOperatingHours() != null) existing.setOperatingHours(update.getOperatingHours());
        if (update.getIsHolidayMode() != null) existing.setIsHolidayMode(update.getIsHolidayMode());
        if (update.getHolidayNote() != null) existing.setHolidayNote(update.getHolidayNote());
        if (update.getReturnPolicy() != null) existing.setReturnPolicy(update.getReturnPolicy());
        if (update.getBankCode() != null) existing.setBankCode(update.getBankCode());
        if (update.getBankName() != null) existing.setBankName(update.getBankName());
        if (update.getAccountNumber() != null) existing.setAccountNumber(update.getAccountNumber());
        if (update.getAccountHolderName() != null) existing.setAccountHolderName(update.getAccountHolderName());

        log(merchantId, userId, "MERCHANT_UPDATED", "Merchant", String.valueOf(merchantId), "Updated store settings");
        return merchantRepository.save(existing);
    }

    @Transactional
    public Merchant resubmitMerchant(Long merchantId, Long userId, Merchant update, List<MerchantDocument> newDocs) {
        MerchantMember member = requireMember(merchantId, userId);
        if (member.getRole() != MerchantMember.Role.OWNER && member.getRole() != MerchantMember.Role.MANAGER) {
            throw new SecurityException("Hanya OWNER atau MANAGER yang dapat mengajukan ulang merchant.");
        }
        Merchant existing = merchantRepository.findById(merchantId)
                .orElseThrow(() -> new IllegalArgumentException("Merchant not found"));
        if (existing.getStatus() != Merchant.Status.REJECTED) {
            throw new IllegalStateException("Hanya pengajuan merchant yang ditolak (REJECTED) yang dapat diajukan ulang.");
        }

        if (update.getPicPhone() != null && !update.getPicPhone().isBlank()) {
            String cleanPhone = update.getPicPhone().trim();
            if (!cleanPhone.equals(existing.getPicPhone()) && merchantRepository.existsByPicPhone(cleanPhone)) {
                throw new IllegalStateException("Nomor handphone/WhatsApp sudah digunakan oleh merchant lain.");
            }
            existing.setPicPhone(cleanPhone);
        }

        if (update.getName() != null && !update.getName().isBlank()) existing.setName(update.getName().trim());
        if (update.getDescription() != null) existing.setDescription(update.getDescription());
        if (update.getPicName() != null) existing.setPicName(update.getPicName());
        if (update.getAddressLine() != null) existing.setAddressLine(update.getAddressLine());
        if (update.getProvinceId() != null) existing.setProvinceId(update.getProvinceId());
        if (update.getProvinceName() != null) existing.setProvinceName(update.getProvinceName());
        if (update.getCityId() != null) existing.setCityId(update.getCityId());
        if (update.getCityName() != null) existing.setCityName(update.getCityName());
        if (update.getDistrictId() != null) existing.setDistrictId(update.getDistrictId());
        if (update.getDistrictName() != null) existing.setDistrictName(update.getDistrictName());
        if (update.getPostalCode() != null) existing.setPostalCode(update.getPostalCode());
        if (update.getBankName() != null) existing.setBankName(update.getBankName());
        if (update.getAccountNumber() != null) existing.setAccountNumber(update.getAccountNumber());
        if (update.getAccountHolderName() != null) existing.setAccountHolderName(update.getAccountHolderName());

        if (newDocs != null && !newDocs.isEmpty()) {
            List<MerchantDocument> oldDocs = documentRepository.findByMerchantId(merchantId);
            for (MerchantDocument doc : newDocs) {
                oldDocs.stream()
                        .filter(o -> o.getDocType() == doc.getDocType())
                        .forEach(documentRepository::delete);
                doc.setId(null);
                doc.setMerchantId(merchantId);
                doc.setStatus(MerchantDocument.Status.PENDING);
                documentRepository.save(doc);
            }
        }

        existing.setStatus(Merchant.Status.PENDING_REVIEW);
        existing.setRejectionReason(null);
        Merchant saved = merchantRepository.save(existing);
        log(merchantId, userId, "MERCHANT_RESUBMITTED", "Merchant", String.valueOf(merchantId), saved.getName());
        return saved;
    }

    public List<java.util.Map<String, Object>> getMembersDetailed(Long merchantId, Long userId) {
        requireMember(merchantId, userId);
        return memberRepository.findByMerchantIdAndIsActiveTrue(merchantId).stream().map(m -> {
            java.util.Map<String, Object> row = new java.util.HashMap<>();
            row.put("id", m.getId());
            row.put("merchantId", m.getMerchantId());
            row.put("userId", m.getUserId());
            row.put("role", m.getRole());
            row.put("menuKeys", m.getMenuKeys());
            row.put("isActive", m.getIsActive());
            userRepository.findById(m.getUserId()).ifPresent(u -> {
                row.put("fullName", u.getFullName() != null ? u.getFullName() : u.getEmail());
                row.put("email", u.getEmail());
            });
            return row;
        }).toList();
    }

    @Transactional
    public MerchantMember addMember(Long merchantId, Long actorUserId, Long targetUserId, MerchantMember.Role role, String menuKeys) {
        MerchantMember actor = requireMember(merchantId, actorUserId);
        if (actor.getRole() != MerchantMember.Role.OWNER && actor.getRole() != MerchantMember.Role.MANAGER) {
            throw new SecurityException("Only OWNER or MANAGER can add members");
        }
        if (role == MerchantMember.Role.OWNER) {
            throw new IllegalArgumentException("Cannot assign OWNER role directly");
        }
        if (memberRepository.existsByMerchantIdAndUserIdAndIsActiveTrue(merchantId, targetUserId)) {
            throw new IllegalStateException("User is already a member of this merchant");
        }
        MerchantMember saved = memberRepository.save(MerchantMember.builder()
                .merchantId(merchantId)
                .userId(targetUserId)
                .role(role)
                .menuKeys(menuKeys)
                .isActive(true)
                .invitedBy(actorUserId)
                .build());
        log(merchantId, actorUserId, "MEMBER_ADDED", "MerchantMember", String.valueOf(targetUserId), role.name());
        return saved;
    }

    @Transactional
    public void removeMember(Long merchantId, Long actorUserId, Long targetUserId) {
        MerchantMember actor = requireMember(merchantId, actorUserId);
        if (actor.getRole() != MerchantMember.Role.OWNER && actor.getRole() != MerchantMember.Role.MANAGER) {
            throw new SecurityException("Only OWNER or MANAGER can remove members");
        }
        MerchantMember target = memberRepository.findByMerchantIdAndUserIdAndIsActiveTrue(merchantId, targetUserId)
                .orElseThrow(() -> new IllegalArgumentException("Member not found"));
        if (target.getRole() == MerchantMember.Role.OWNER) {
            throw new IllegalStateException("Cannot remove OWNER");
        }
        target.setIsActive(false);
        memberRepository.save(target);
        log(merchantId, actorUserId, "MEMBER_REMOVED", "MerchantMember", String.valueOf(targetUserId), null);
    }

    public MerchantWallet getWallet(Long merchantId, Long userId) {
        requireMember(merchantId, userId);
        return walletRepository.findByMerchantId(merchantId)
                .orElseThrow(() -> new IllegalArgumentException("Wallet not found"));
    }

    public Page<MerchantLedger> getLedgers(Long merchantId, Long userId, Pageable pageable) {
        requireMember(merchantId, userId);
        return ledgerRepository.findByMerchantIdOrderByCreatedAtDesc(merchantId, pageable);
    }

    public Page<MerchantWithdrawRequest> getWithdrawRequests(Long merchantId, Long userId, Pageable pageable) {
        requireMember(merchantId, userId);
        return withdrawRepository.findByMerchantIdOrderByCreatedAtDesc(merchantId, pageable);
    }

    @Transactional
    public MerchantWithdrawRequest requestWithdraw(Long merchantId, Long userId, BigDecimal amount, String idempotencyKey) {
        MerchantMember member = requireMember(merchantId, userId);
        if (member.getRole() != MerchantMember.Role.OWNER && member.getRole() != MerchantMember.Role.STAFF_FINANCE) {
            throw new SecurityException("Only OWNER or STAFF_FINANCE can request withdraw");
        }
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Amount must be greater than 0");
        }
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            var existing = withdrawRepository.findByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) return existing.get();
        }

        Merchant merchant = merchantRepository.findById(merchantId)
                .orElseThrow(() -> new IllegalArgumentException("Merchant not found"));
        if (merchant.getAccountNumber() == null || merchant.getBankName() == null) {
            throw new IllegalStateException("Merchant bank account is not configured");
        }

        MerchantWallet wallet = walletRepository.findByMerchantIdForUpdate(merchantId)
                .orElseThrow(() -> new IllegalArgumentException("Wallet not found"));
        if (wallet.getAvailableBalance().compareTo(amount) < 0) {
            throw new IllegalStateException("Insufficient available balance");
        }

        BigDecimal before = wallet.getAvailableBalance();
        BigDecimal after = before.subtract(amount);
        wallet.setAvailableBalance(after);
        walletRepository.save(wallet);

        MerchantWithdrawRequest req = withdrawRepository.save(MerchantWithdrawRequest.builder()
                .merchantId(merchantId)
                .requestedBy(userId)
                .amount(amount)
                .bankCode(merchant.getBankCode())
                .bankName(merchant.getBankName())
                .accountNumber(merchant.getAccountNumber())
                .accountHolderName(merchant.getAccountHolderName())
                .status(MerchantWithdrawRequest.Status.PENDING)
                .idempotencyKey(idempotencyKey)
                .build());

        ledgerRepository.save(MerchantLedger.builder()
                .merchantId(merchantId)
                .type(MerchantLedger.Type.DEBIT_WITHDRAW)
                .amount(amount)
                .balanceBefore(before)
                .balanceAfter(after)
                .referenceId("WD-" + req.getId())
                .description("Withdraw request #" + req.getId())
                .build());

        log(merchantId, userId, "WITHDRAW_REQUESTED", "MerchantWithdrawRequest", String.valueOf(req.getId()), amount.toPlainString());
        return req;
    }

    @Transactional
    public void settleOrderToAvailable(Long merchantId, BigDecimal orderGrossAmount, String orderNumber) {
        Merchant merchant = merchantRepository.findById(merchantId)
                .orElseThrow(() -> new IllegalArgumentException("Merchant not found"));
        MerchantWallet wallet = walletRepository.findByMerchantIdForUpdate(merchantId)
                .orElseThrow(() -> new IllegalArgumentException("Wallet not found"));

        BigDecimal rate = merchant.getCommissionRate() != null ? merchant.getCommissionRate() : DEFAULT_COMMISSION_RATE;
        BigDecimal fee = orderGrossAmount.multiply(rate).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
        BigDecimal net = orderGrossAmount.subtract(fee);

        BigDecimal before = wallet.getAvailableBalance();
        BigDecimal after = before.add(net);
        wallet.setAvailableBalance(after);
        wallet.setTotalEarned(wallet.getTotalEarned().add(net));
        walletRepository.save(wallet);

        ledgerRepository.save(MerchantLedger.builder()
                .merchantId(merchantId)
                .type(MerchantLedger.Type.SETTLE_ORDER_AVAILABLE)
                .amount(net)
                .balanceBefore(before)
                .balanceAfter(after)
                .referenceId(orderNumber)
                .description("Settlement order " + orderNumber + " (fee " + rate + "%)")
                .build());
    }

    public Page<AuditLog> getAuditLogs(Long merchantId, Long userId, Pageable pageable) {
        requireMember(merchantId, userId);
        return auditLogRepository.findByMerchantIdOrderByCreatedAtDesc(merchantId, pageable);
    }

    // --- Admin Actions ---
    public Page<Merchant> adminListMerchants(Merchant.Status status, Pageable pageable) {
        return status != null ? merchantRepository.findByStatus(status, pageable) : merchantRepository.findAll(pageable);
    }

    @Transactional
    public Merchant adminApproveMerchant(Long merchantId) {
        Merchant m = merchantRepository.findById(merchantId)
                .orElseThrow(() -> new IllegalArgumentException("Merchant not found"));
        m.setStatus(Merchant.Status.ACTIVE);
        m.setRejectionReason(null);
        Merchant saved = merchantRepository.save(m);

        // Grant ROLE_MERCHANT to owner account so they can access Zelvira Seller Center
        if (m.getOwnerUserId() != null && m.getOwnerUserId() > 0) {
            userRepository.findById(m.getOwnerUserId()).ifPresent(owner -> {
                Role merchantRole = roleRepository.findByName("ROLE_MERCHANT")
                        .orElseGet(() -> roleRepository.save(Role.builder().name("ROLE_MERCHANT").build()));
                if (owner.getRoles().stream().noneMatch(r -> "ROLE_MERCHANT".equals(r.getName()))) {
                    owner.getRoles().add(merchantRole);
                    userRepository.save(owner);
                }
            });
        }

        return saved;
    }

    @Transactional
    public Merchant adminRejectMerchant(Long merchantId, String reason) {
        Merchant m = merchantRepository.findById(merchantId)
                .orElseThrow(() -> new IllegalArgumentException("Merchant not found"));
        m.setStatus(Merchant.Status.REJECTED);
        m.setRejectionReason(reason);
        return merchantRepository.save(m);
    }

    @Transactional
    public Merchant adminSuspendMerchant(Long merchantId, String reason) {
        Merchant m = merchantRepository.findById(merchantId)
                .orElseThrow(() -> new IllegalArgumentException("Merchant not found"));
        m.setStatus(Merchant.Status.SUSPENDED);
        m.setRejectionReason(reason);
        return merchantRepository.save(m);
    }

    @Transactional
    public Merchant adminActivateMerchant(Long merchantId) {
        Merchant m = merchantRepository.findById(merchantId)
                .orElseThrow(() -> new IllegalArgumentException("Merchant not found"));
        m.setStatus(Merchant.Status.ACTIVE);
        m.setRejectionReason(null);
        return merchantRepository.save(m);
    }

    public java.util.Map<String, Object> adminGetMerchantDetail(Long merchantId) {
        Merchant m = merchantRepository.findById(merchantId)
                .orElseThrow(() -> new IllegalArgumentException("Merchant not found"));
        List<MerchantDocument> docs = documentRepository.findByMerchantId(merchantId);
        MerchantWallet wallet = walletRepository.findByMerchantId(merchantId).orElse(null);
        java.util.Map<String, Object> result = new java.util.HashMap<>();
        result.put("merchant", m);
        result.put("documents", docs);
        result.put("wallet", wallet);
        return result;
    }

    public Page<MerchantWithdrawRequest> adminListWithdraws(MerchantWithdrawRequest.Status status, Pageable pageable) {
        return status != null ? withdrawRepository.findByStatusOrderByCreatedAtDesc(status, pageable) : withdrawRepository.findAll(pageable);
    }

    @Transactional
    public MerchantWithdrawRequest adminApproveWithdraw(Long withdrawId, Long adminUserId, String transferProofUrl) {
        MerchantWithdrawRequest req = withdrawRepository.findById(withdrawId)
                .orElseThrow(() -> new IllegalArgumentException("Withdraw request not found"));
        if (req.getStatus() != MerchantWithdrawRequest.Status.PENDING && req.getStatus() != MerchantWithdrawRequest.Status.APPROVED) {
            throw new IllegalStateException("Withdraw request is not PENDING/APPROVED");
        }
        MerchantWallet wallet = walletRepository.findByMerchantIdForUpdate(req.getMerchantId())
                .orElseThrow(() -> new IllegalArgumentException("Wallet not found"));
        wallet.setTotalWithdrawn(wallet.getTotalWithdrawn().add(req.getAmount()));
        walletRepository.save(wallet);

        req.setStatus(MerchantWithdrawRequest.Status.COMPLETED);
        req.setTransferProofUrl(transferProofUrl);
        req.setProcessedBy(adminUserId);
        req.setProcessedAt(LocalDateTime.now());
        return withdrawRepository.save(req);
    }

    @Transactional
    public MerchantWithdrawRequest adminRejectWithdraw(Long withdrawId, Long adminUserId, String reason) {
        MerchantWithdrawRequest req = withdrawRepository.findById(withdrawId)
                .orElseThrow(() -> new IllegalArgumentException("Withdraw request not found"));
        if (req.getStatus() != MerchantWithdrawRequest.Status.PENDING) {
            throw new IllegalStateException("Withdraw request is not PENDING");
        }
        MerchantWallet wallet = walletRepository.findByMerchantIdForUpdate(req.getMerchantId())
                .orElseThrow(() -> new IllegalArgumentException("Wallet not found"));
        BigDecimal before = wallet.getAvailableBalance();
        BigDecimal after = before.add(req.getAmount());
        wallet.setAvailableBalance(after);
        walletRepository.save(wallet);

        ledgerRepository.save(MerchantLedger.builder()
                .merchantId(req.getMerchantId())
                .type(MerchantLedger.Type.CREDIT_WITHDRAW_REVERSAL)
                .amount(req.getAmount())
                .balanceBefore(before)
                .balanceAfter(after)
                .referenceId("WD-" + req.getId())
                .description("Withdraw rejected: " + reason)
                .build());

        req.setStatus(MerchantWithdrawRequest.Status.REJECTED);
        req.setRejectionReason(reason);
        req.setProcessedBy(adminUserId);
        req.setProcessedAt(LocalDateTime.now());
        return withdrawRepository.save(req);
    }

    private MerchantMember requireMember(Long merchantId, Long userId) {
        return memberRepository.findByMerchantIdAndUserIdAndIsActiveTrue(merchantId, userId)
                .orElseThrow(() -> new SecurityException("Access denied to merchant " + merchantId));
    }

    private void log(Long merchantId, Long actorUserId, String action, String entityType, String entityId, String details) {
        auditLogRepository.save(AuditLog.builder()
                .merchantId(merchantId)
                .actorUserId(actorUserId)
                .action(action)
                .entityType(entityType)
                .entityId(entityId)
                .details(details)
                .build());
    }
}
