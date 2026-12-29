package com.zelvira.zelvira.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zelvira.zelvira.dto.ApiResponse;
import com.zelvira.zelvira.dto.ProductResponse;
import com.zelvira.zelvira.entity.*;
import com.zelvira.zelvira.repository.MerchantRepository;
import com.zelvira.zelvira.repository.ProductRepository;
import com.zelvira.zelvira.repository.RoleRepository;
import com.zelvira.zelvira.repository.UserRepository;
import com.zelvira.zelvira.security.CustomUserDetails;
import com.zelvira.zelvira.service.FileStorageService;
import com.zelvira.zelvira.service.MerchantService;
import com.zelvira.zelvira.service.ProductService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/merchants")
@RequiredArgsConstructor
public class MerchantController {

    private final MerchantService merchantService;
    private final MerchantRepository merchantRepository;
    private final ProductRepository productRepository;
    private final ProductService productService;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final FileStorageService storageService;
    private final ObjectMapper objectMapper;

    @GetMapping("/slug/{slug}")
    public ResponseEntity<ApiResponse<Merchant>> getPublicBySlug(@PathVariable String slug) {
        Merchant merchant = merchantRepository.findBySlug(slug)
                .filter(m -> m.getStatus() == Merchant.Status.ACTIVE)
                .orElseThrow(() -> new IllegalArgumentException("Merchant not found"));
        return ResponseEntity.ok(ApiResponse.success(merchant));
    }

    @GetMapping("/{id}/products")
    public ResponseEntity<ApiResponse<Page<ProductResponse>>> getMerchantProducts(
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size) {
        boolean isActive = merchantRepository.findById(id)
                .map(m -> m.getStatus() == Merchant.Status.ACTIVE)
                .orElse(false);
        if (!isActive) {
            return ResponseEntity.ok(ApiResponse.success(Page.empty(PageRequest.of(page, size))));
        }
        Page<ProductResponse> result = (com.zelvira.zelvira.service.MerchantContextService.OFFICIAL_MERCHANT_ID.equals(id)
                ? productRepository.findByMerchantIdOrMerchantIdIsNull(id, PageRequest.of(page, size))
                : productRepository.findByMerchantId(id, PageRequest.of(page, size)))
                .map(productService::mapToResponse);
        return ResponseEntity.ok(ApiResponse.success(result));
    }

    @PostMapping(value = "/register", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<Merchant>> register(
            @AuthenticationPrincipal CustomUserDetails user,
            @RequestPart("merchant") String merchantJson,
            @RequestPart(value = "email", required = false) String email,
            @RequestPart(value = "password", required = false) String password,
            @RequestPart(value = "ktp", required = false) MultipartFile ktp,
            @RequestPart(value = "npwp", required = false) MultipartFile npwp,
            @RequestPart(value = "nib", required = false) MultipartFile nib) throws Exception {
        Merchant merchant = objectMapper.readValue(merchantJson, Merchant.class);
        String cleanPhone = merchant.getPicPhone() != null ? merchant.getPicPhone().trim() : null;
        if (cleanPhone != null && !cleanPhone.isBlank()) {
            merchant.setPicPhone(cleanPhone);
            if (merchantRepository.existsByPicPhone(cleanPhone)) {
                throw new IllegalStateException("Nomor handphone/WhatsApp sudah digunakan oleh merchant lain.");
            }
        }

        Long ownerId;
        if (user != null) {
            ownerId = user.getId();
            if (merchantRepository.existsByOwnerUserId(ownerId)
                    || !merchantService.getMyMerchants(ownerId).isEmpty()) {
                throw new IllegalStateException("1 orang hanya diperbolehkan memiliki 1 merchant.");
            }
        } else {
            if (email == null || email.isBlank() || password == null || password.isBlank()) {
                throw new IllegalArgumentException("Email dan password wajib diisi.");
            }
            if (!isStrongPassword(password)) {
                throw new IllegalArgumentException(
                        "Password minimal 8 karakter dan wajib mengandung huruf besar serta huruf kecil (tidak boleh angka saja).");
            }
            String cleanEmail = email.trim().toLowerCase();
            if (userRepository.findByEmail(cleanEmail).isPresent()) {
                throw new IllegalStateException("Email sudah digunakan. Gunakan email lain atau silakan login.");
            }
            if (cleanPhone != null && !cleanPhone.isBlank()
                    && userRepository.findByPhoneNumber(cleanPhone).isPresent()) {
                throw new IllegalStateException("Nomor handphone/WhatsApp sudah digunakan. Gunakan nomor lain.");
            }
            Role userRole = roleRepository.findByName("ROLE_USER")
                    .orElseGet(() -> roleRepository.save(Role.builder().name("ROLE_USER").build()));
            User newUser = User.builder()
                    .email(cleanEmail)
                    .password(passwordEncoder.encode(password))
                    .fullName(merchant.getPicName() != null ? merchant.getPicName() : merchant.getName())
                    .phoneNumber(cleanPhone)
                    .isActive(true)
                    .roles(Set.of(userRole))
                    .build();
            ownerId = userRepository.save(newUser).getId();
        }

        List<MerchantDocument> docs = new ArrayList<>();
        if (ktp != null && !ktp.isEmpty()) {
            docs.add(MerchantDocument.builder().docType(MerchantDocument.DocType.KTP_OWNER).fileUrl(storageService.store(ktp)).build());
        }
        if (npwp != null && !npwp.isEmpty()) {
            docs.add(MerchantDocument.builder().docType(MerchantDocument.DocType.NPWP).fileUrl(storageService.store(npwp)).build());
        }
        if (nib != null && !nib.isEmpty()) {
            docs.add(MerchantDocument.builder().docType(MerchantDocument.DocType.SIUP_NIB).fileUrl(storageService.store(nib)).build());
        }
        Merchant saved = merchantService.registerMerchant(ownerId, merchant, docs);
        return ResponseEntity.ok(ApiResponse.success(saved));
    }

    @GetMapping("/my")
    public ResponseEntity<ApiResponse<List<Merchant>>> getMyMerchants(@AuthenticationPrincipal CustomUserDetails user) {
        return ResponseEntity.ok(ApiResponse.success(merchantService.getMyMerchants(user.getId())));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<Merchant>> getMerchant(
            @PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails user) {
        return ResponseEntity.ok(ApiResponse.success(merchantService.getMerchantAuthorized(id, user.getId())));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<Merchant>> updateMerchant(
            @PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails user,
            @RequestBody Merchant update) {
        return ResponseEntity.ok(ApiResponse.success(merchantService.updateMerchant(id, user.getId(), update)));
    }

    @PostMapping(value = "/{id}/resubmit", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<Merchant>> resubmitMerchant(
            @PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails user,
            @RequestPart("merchant") String merchantJson,
            @RequestPart(value = "ktp", required = false) MultipartFile ktp,
            @RequestPart(value = "npwp", required = false) MultipartFile npwp,
            @RequestPart(value = "nib", required = false) MultipartFile nib) throws Exception {
        Merchant update = objectMapper.readValue(merchantJson, Merchant.class);
        List<MerchantDocument> docs = new ArrayList<>();
        if (ktp != null && !ktp.isEmpty()) {
            docs.add(MerchantDocument.builder().docType(MerchantDocument.DocType.KTP_OWNER).fileUrl(storageService.store(ktp)).build());
        }
        if (npwp != null && !npwp.isEmpty()) {
            docs.add(MerchantDocument.builder().docType(MerchantDocument.DocType.NPWP).fileUrl(storageService.store(npwp)).build());
        }
        if (nib != null && !nib.isEmpty()) {
            docs.add(MerchantDocument.builder().docType(MerchantDocument.DocType.SIUP_NIB).fileUrl(storageService.store(nib)).build());
        }
        Merchant saved = merchantService.resubmitMerchant(id, user.getId(), update, docs);
        return ResponseEntity.ok(ApiResponse.success(saved));
    }

    @GetMapping("/{id}/members")
    public ResponseEntity<ApiResponse<List<java.util.Map<String, Object>>>> getMembers(
            @PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails user) {
        return ResponseEntity.ok(ApiResponse.success(merchantService.getMembersDetailed(id, user.getId())));
    }

    @PostMapping("/{id}/members")
    public ResponseEntity<ApiResponse<MerchantMember>> addMember(
            @PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails user,
            @RequestBody AddMemberRequest request) {
        Long targetUserId = request.getUserId();
        if (targetUserId == null) {
            if (request.getEmail() == null || request.getEmail().isBlank()) {
                throw new IllegalArgumentException("Email staff wajib diisi.");
            }
            if (request.getPassword() == null || request.getPassword().length() < 6) {
                throw new IllegalArgumentException("Password staff baru minimal 6 karakter.");
            }
            String cleanEmail = request.getEmail().trim().toLowerCase();
            if (userRepository.findByEmail(cleanEmail).isPresent()) {
                throw new IllegalStateException("Email sudah terdaftar. Gunakan email baru khusus untuk staff toko ini.");
            }
            Role merchantRole = roleRepository.findByName("ROLE_MERCHANT")
                    .orElseGet(() -> roleRepository.save(Role.builder().name("ROLE_MERCHANT").build()));
            User created = userRepository.save(User.builder()
                    .email(cleanEmail)
                    .password(passwordEncoder.encode(request.getPassword()))
                    .fullName(request.getFullName() != null && !request.getFullName().isBlank()
                            ? request.getFullName().trim() : cleanEmail)
                    .isActive(true)
                    .roles(Set.of(merchantRole))
                    .build());
            targetUserId = created.getId();
        } else {
            throw new IllegalArgumentException("Penambahan staff hanya mendukung pembuatan akun staff baru untuk merchant ini.");
        }
        return ResponseEntity.ok(ApiResponse.success(
                merchantService.addMember(id, user.getId(), targetUserId, request.getRole(), request.getMenuKeys())));
    }

    @DeleteMapping("/{id}/members/{targetUserId}")
    public ResponseEntity<ApiResponse<Void>> removeMember(
            @PathVariable Long id,
            @PathVariable Long targetUserId,
            @AuthenticationPrincipal User user) {
        merchantService.removeMember(id, user.getId(), targetUserId);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @GetMapping("/{id}/wallet")
    public ResponseEntity<ApiResponse<MerchantWallet>> getWallet(
            @PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails user) {
        return ResponseEntity.ok(ApiResponse.success(merchantService.getWallet(id, user.getId())));
    }

    @GetMapping("/{id}/ledgers")
    public ResponseEntity<ApiResponse<Page<MerchantLedger>>> getLedgers(
            @PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success(
                merchantService.getLedgers(id, user.getId(), PageRequest.of(page, size))));
    }

    @GetMapping("/{id}/withdraws")
    public ResponseEntity<ApiResponse<Page<MerchantWithdrawRequest>>> getWithdraws(
            @PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success(
                merchantService.getWithdrawRequests(id, user.getId(), PageRequest.of(page, size))));
    }

    @PostMapping("/{id}/withdraw")
    public ResponseEntity<ApiResponse<MerchantWithdrawRequest>> requestWithdraw(
            @PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails user,
            @RequestBody WithdrawRequestBody body) {
        return ResponseEntity.ok(ApiResponse.success(
                merchantService.requestWithdraw(id, user.getId(), body.getAmount(), body.getIdempotencyKey())));
    }

    @GetMapping("/{id}/audit-logs")
    public ResponseEntity<ApiResponse<Page<AuditLog>>> getAuditLogs(
            @PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success(
                merchantService.getAuditLogs(id, user.getId(), PageRequest.of(page, size))));
    }

    // --- Admin Endpoints ---
    @GetMapping("/admin/list")
    public ResponseEntity<ApiResponse<Page<Merchant>>> adminList(
            @RequestParam(required = false) Merchant.Status status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success(
                merchantService.adminListMerchants(status, PageRequest.of(page, size))));
    }

    @PostMapping("/admin/{id}/approve")
    public ResponseEntity<ApiResponse<Merchant>> adminApprove(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(merchantService.adminApproveMerchant(id)));
    }

    @PostMapping("/admin/{id}/reject")
    public ResponseEntity<ApiResponse<Merchant>> adminReject(
            @PathVariable Long id,
            @RequestBody ReasonRequest body) {
        return ResponseEntity.ok(ApiResponse.success(merchantService.adminRejectMerchant(id, body.getReason())));
    }

    @GetMapping("/admin/{id}")
    public ResponseEntity<ApiResponse<java.util.Map<String, Object>>> adminGetDetail(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(merchantService.adminGetMerchantDetail(id)));
    }

    @PostMapping("/admin/{id}/suspend")
    public ResponseEntity<ApiResponse<Merchant>> adminSuspend(
            @PathVariable Long id,
            @RequestBody ReasonRequest body) {
        return ResponseEntity.ok(ApiResponse.success(merchantService.adminSuspendMerchant(id, body.getReason())));
    }

    @PostMapping("/admin/{id}/activate")
    public ResponseEntity<ApiResponse<Merchant>> adminActivate(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(merchantService.adminActivateMerchant(id)));
    }

    @GetMapping("/admin/withdraws")
    public ResponseEntity<ApiResponse<Page<MerchantWithdrawRequest>>> adminListWithdraws(
            @RequestParam(required = false) MerchantWithdrawRequest.Status status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success(
                merchantService.adminListWithdraws(status, PageRequest.of(page, size))));
    }

    @PostMapping("/admin/withdraws/{withdrawId}/approve")
    public ResponseEntity<ApiResponse<MerchantWithdrawRequest>> adminApproveWithdraw(
            @PathVariable Long withdrawId,
            @AuthenticationPrincipal CustomUserDetails admin,
            @RequestBody ApproveWithdrawBody body) {
        return ResponseEntity.ok(ApiResponse.success(
                merchantService.adminApproveWithdraw(withdrawId, admin.getId(), body.getTransferProofUrl())));
    }

    @PostMapping("/admin/withdraws/{withdrawId}/reject")
    public ResponseEntity<ApiResponse<MerchantWithdrawRequest>> adminRejectWithdraw(
            @PathVariable Long withdrawId,
            @AuthenticationPrincipal CustomUserDetails admin,
            @RequestBody ReasonRequest body) {
        return ResponseEntity.ok(ApiResponse.success(
                merchantService.adminRejectWithdraw(withdrawId, admin.getId(), body.getReason())));
    }

    @Data
    public static class RegisterMerchantRequest {
        private Merchant merchant;
        private List<MerchantDocument> documents;
    }

    @Data
    public static class AddMemberRequest {
        private Long userId;
        private String fullName;
        private String email;
        private String password;
        private MerchantMember.Role role;
        private String menuKeys;
    }

    @Data
    public static class WithdrawRequestBody {
        private BigDecimal amount;
        private String idempotencyKey;
    }

    @Data
    public static class ApproveWithdrawBody {
        private String transferProofUrl;
    }

    @Data
    public static class ReasonRequest {
        private String reason;
    }

    private boolean isStrongPassword(String password) {
        if (password == null || password.length() < 8) {
            return false;
        }
        boolean hasUpper = password.chars().anyMatch(Character::isUpperCase);
        boolean hasLower = password.chars().anyMatch(Character::isLowerCase);
        boolean onlyDigits = password.chars().allMatch(Character::isDigit);
        return hasUpper && hasLower && !onlyDigits;
    }
}
