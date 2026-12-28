package com.zelvira.zelvira.controller;

import com.zelvira.zelvira.dto.ApiResponse;
import com.zelvira.zelvira.entity.ReturnRequest;
import com.zelvira.zelvira.security.CustomUserDetails;
import com.zelvira.zelvira.service.ReturnRequestService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;

@RestController
@RequestMapping("/api/returns")
@RequiredArgsConstructor
public class ReturnRequestController {

    private final ReturnRequestService returnService;

    @PostMapping
    public ResponseEntity<ApiResponse<ReturnRequest>> create(
            @AuthenticationPrincipal CustomUserDetails user,
            @RequestBody ReturnRequest request) {
        return ResponseEntity.ok(ApiResponse.success(returnService.createReturn(user.getId(), request)));
    }

    @GetMapping("/my")
    public ResponseEntity<ApiResponse<Page<ReturnRequest>>> myReturns(
            @AuthenticationPrincipal CustomUserDetails user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success(
                returnService.getMyReturns(user.getId(), PageRequest.of(page, size))));
    }

    @GetMapping("/merchant/{merchantId}")
    public ResponseEntity<ApiResponse<Page<ReturnRequest>>> merchantReturns(
            @PathVariable Long merchantId,
            @AuthenticationPrincipal CustomUserDetails user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success(
                returnService.getMerchantReturns(merchantId, user.getId(), PageRequest.of(page, size))));
    }

    @PostMapping("/{id}/approve")
    public ResponseEntity<ApiResponse<ReturnRequest>> approve(
            @PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails user) {
        return ResponseEntity.ok(ApiResponse.success(returnService.approveByMerchant(id, user.getId())));
    }

    @PostMapping("/{id}/reject")
    public ResponseEntity<ApiResponse<ReturnRequest>> reject(
            @PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails user,
            @RequestBody ReasonBody body) {
        return ResponseEntity.ok(ApiResponse.success(returnService.rejectByMerchant(id, user.getId(), body.getReason())));
    }

    @PostMapping("/{id}/dispute")
    public ResponseEntity<ApiResponse<ReturnRequest>> dispute(
            @PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails user) {
        return ResponseEntity.ok(ApiResponse.success(returnService.disputeByBuyer(id, user.getId())));
    }

    @PostMapping("/{id}/ship-back")
    public ResponseEntity<ApiResponse<ReturnRequest>> shipBack(
            @PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails user,
            @RequestBody ShipBackBody body) {
        return ResponseEntity.ok(ApiResponse.success(
                returnService.submitReturnShipping(id, user.getId(), body.getCourier(), body.getTrackingNumber())));
    }

    @PostMapping("/{id}/resolve")
    public ResponseEntity<ApiResponse<ReturnRequest>> resolve(
            @PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails user) {
        return ResponseEntity.ok(ApiResponse.success(returnService.confirmReceivedAndResolve(id, user.getId())));
    }

    @GetMapping("/admin/list")
    public ResponseEntity<ApiResponse<Page<ReturnRequest>>> adminList(
            @RequestParam(required = false) ReturnRequest.Status status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success(
                returnService.adminListDisputes(status, PageRequest.of(page, size))));
    }

    @PostMapping("/admin/{id}/resolve-dispute")
    public ResponseEntity<ApiResponse<ReturnRequest>> adminResolveDispute(
            @PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails admin,
            @RequestBody AdminDisputeBody body) {
        return ResponseEntity.ok(ApiResponse.success(
                returnService.adminResolveDispute(id, admin.getId(), body.isApprove(), body.getRefundAmount(), body.getNote())));
    }

    @Data
    public static class ReasonBody {
        private String reason;
    }

    @Data
    public static class ShipBackBody {
        private String courier;
        private String trackingNumber;
    }

    @Data
    public static class AdminDisputeBody {
        private boolean approve;
        private BigDecimal refundAmount;
        private String note;
    }
}
