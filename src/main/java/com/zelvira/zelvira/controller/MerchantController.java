package com.zelvira.zelvira.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zelvira.zelvira.dto.ApiResponse;
import com.zelvira.zelvira.entity.*;
import com.zelvira.zelvira.repository.MerchantRepository;
import com.zelvira.zelvira.repository.ProductRepository;
import com.zelvira.zelvira.repository.RoleRepository;
import com.zelvira.zelvira.repository.UserRepository;
import com.zelvira.zelvira.security.CustomUserDetails;
import com.zelvira.zelvira.service.FileStorageService;
import com.zelvira.zelvira.service.MerchantService;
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
    public ResponseEntity<ApiResponse<Page<Product>>> getMerchantProducts(
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success(
                productRepository.findByMerchantId(id, PageRequest.of(page, size))));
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
        Long ownerId;
        if (user != null) {
            ownerId = user.getId();
        } else {
            if (email == null || email.isBlank() || password == null || password.length() < 6) {
                throw new IllegalArgumentException("Email dan password (minimal 6 karakter) wajib diisi.");
            }
            String cleanEmail = email.trim().toLowerCase();
            if (userRepository.findByEmail(cleanEmail).isPresent()) {
                throw new IllegalStateException("Email sudah terdaftar. Silakan login atau gunakan email lain.");
            }
            Role userRole = roleRepository.findByName("ROLE_USER")
                    .orElseGet(() -> roleRepository.save(Role.builder().name("ROLE_USER").build()));
            User newUser = User.builder()
                    .email(cleanEmail)
                    .password(passwordEncoder.encode(password))
                    .fullName(merchant.getPicName() != null ? merchant.getPicName() : merchant.getName())
                    .phoneNumber(merchant.getPicPhone())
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
                throw new IllegalArgumentException("Email atau User ID wajib diisi.");
            }
            String cleanEmail = request.getEmail().trim().toLowerCase();
            var existingOpt = userRepository.findByEmail(cleanEmail);
            if (existingOpt.isPresent()) {
                User existing = existingOpt.get();
                Role merchantRole = roleRepository.findByName("ROLE_MERCHANT")
                        .orElseGet(() -> roleRepository.save(Role.builder().name("ROLE_MERCHANT").build()));
                if (existing.getRoles().stream().noneMatch(r -> "ROLE_MERCHANT".equals(r.getName()))) {
                    existing.getRoles().add(merchantRole);
                    userRepository.save(existing);
                }
                targetUserId = existing.getId();
            } else {
                if (request.getPassword() == null || request.getPassword().length() < 6) {
                    throw new IllegalArgumentException("Password staff baru minimal 6 karakter.");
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
            }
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
}
