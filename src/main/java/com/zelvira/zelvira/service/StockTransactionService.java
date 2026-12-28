package com.zelvira.zelvira.service;

import com.zelvira.zelvira.dto.StockSummaryResponse;
import com.zelvira.zelvira.dto.StockTransactionRequest;
import com.zelvira.zelvira.dto.StockTransactionResponse;
import com.zelvira.zelvira.entity.ProductVariant;
import com.zelvira.zelvira.entity.StockTransaction;
import com.zelvira.zelvira.exception.ResourceNotFoundException;
import com.zelvira.zelvira.repository.ProductVariantRepository;
import com.zelvira.zelvira.repository.StockTransactionRepository;
import com.zelvira.zelvira.security.CustomUserDetails;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class StockTransactionService {

    private final StockTransactionRepository transactionRepository;
    private final ProductVariantRepository variantRepository;
    private final MerchantContextService merchantContextService;

    public StockTransactionService(StockTransactionRepository transactionRepository,
            ProductVariantRepository variantRepository,
            MerchantContextService merchantContextService) {
        this.transactionRepository = transactionRepository;
        this.variantRepository = variantRepository;
        this.merchantContextService = merchantContextService;
    }

    private String getCurrentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof CustomUserDetails) {
            return ((CustomUserDetails) authentication.getPrincipal()).getUsername();
        }
        return "system";
    }

    @Transactional
    public StockTransactionResponse addStock(StockTransactionRequest request) {
        ProductVariant variant = variantRepository.findById(request.getVariantId())
                .orElseThrow(
                        () -> new ResourceNotFoundException("Variant not found with id: " + request.getVariantId()));

        Long merchantId = variant.getProduct() != null ? variant.getProduct().getMerchantId() : MerchantContextService.OFFICIAL_MERCHANT_ID;
        merchantContextService.assertOwnership(merchantId);

        int oldStock = variant.getStock() != null ? variant.getStock() : 0;
        int qty = request.getQuantity();
        variant.setStock(oldStock + qty);
        variantRepository.save(variant);

        StockTransaction transaction = StockTransaction.builder()
                .merchantId(merchantId != null ? merchantId : MerchantContextService.OFFICIAL_MERCHANT_ID)
                .variant(variant)
                .quantity(qty)
                .type("ADDITION")
                .notes(request.getNotes())
                .createdBy(getCurrentUser())
                .build();

        StockTransaction saved = transactionRepository.save(transaction);
        return mapToResponse(saved);
    }

    @Transactional
    public StockTransactionResponse adjustStock(StockTransactionRequest request) {
        ProductVariant variant = variantRepository.findById(request.getVariantId())
                .orElseThrow(
                        () -> new ResourceNotFoundException("Variant not found with id: " + request.getVariantId()));

        Long merchantId = variant.getProduct() != null ? variant.getProduct().getMerchantId() : MerchantContextService.OFFICIAL_MERCHANT_ID;
        merchantContextService.assertOwnership(merchantId);

        int oldStock = variant.getStock() != null ? variant.getStock() : 0;
        int newTotal = request.getQuantity();
        int diff = newTotal - oldStock;

        variant.setStock(newTotal);
        variantRepository.save(variant);

        StockTransaction transaction = StockTransaction.builder()
                .merchantId(merchantId != null ? merchantId : MerchantContextService.OFFICIAL_MERCHANT_ID)
                .variant(variant)
                .quantity(diff)
                .type("ADJUSTMENT")
                .notes(request.getNotes())
                .createdBy(getCurrentUser())
                .build();

        StockTransaction saved = transactionRepository.save(transaction);
        return mapToResponse(saved);
    }

    public Page<StockTransactionResponse> getHistoryByVariant(Long variantId, Pageable pageable) {
        ProductVariant variant = variantRepository.findById(variantId)
                .orElseThrow(() -> new ResourceNotFoundException("Variant not found"));
        merchantContextService.assertOwnership(variant.getProduct() != null ? variant.getProduct().getMerchantId() : MerchantContextService.OFFICIAL_MERCHANT_ID);
        return transactionRepository.findByVariantIdOrderByCreatedAtDesc(variantId, pageable)
                .map(this::mapToResponse);
    }

    public Page<StockTransactionResponse> getHistoryByProduct(Long productId, Pageable pageable) {
        return transactionRepository.findByVariantProductIdOrderByCreatedAtDesc(productId, pageable)
                .map(this::mapToResponse);
    }

    public Page<StockTransactionResponse> searchHistory(String query, Pageable pageable) {
        if (merchantContextService.isAuthenticated() && !merchantContextService.isAdmin()) {
            List<Long> merchantIds = merchantContextService.getCurrentMerchantIds();
            if (merchantIds.isEmpty()) {
                return Page.empty(pageable);
            }
            Long merchantId = merchantIds.get(0);
            if (query == null || query.isEmpty()) {
                return transactionRepository.findByMerchantIdOrderByCreatedAtDesc(merchantId, pageable)
                        .map(this::mapToResponse);
            }
            return transactionRepository.searchByMerchant(merchantId, query, pageable)
                    .map(this::mapToResponse);
        }
        if (query == null || query.isEmpty()) {
            return transactionRepository.findAll(pageable).map(this::mapToResponse);
        }
        return transactionRepository
                .findByVariantSkuContainingIgnoreCaseOrVariantProductNameContainingIgnoreCase(query, query, pageable)
                .map(this::mapToResponse);
    }

    public StockSummaryResponse getStockSummary(Long variantId) {
        ProductVariant variant = variantRepository.findById(variantId)
                .orElseThrow(() -> new ResourceNotFoundException("Variant not found"));
        merchantContextService.assertOwnership(variant.getProduct() != null ? variant.getProduct().getMerchantId() : MerchantContextService.OFFICIAL_MERCHANT_ID);

        Long totalIn = transactionRepository.getTotalInByVariantId(variantId);
        Long totalOut = transactionRepository.getTotalOutByVariantId(variantId);

        return StockSummaryResponse.builder()
                .variantId(variantId)
                .sku(variant.getSku())
                .productName(variant.getProduct().getName())
                .currentStock(variant.getStock())
                .totalIn(totalIn != null ? totalIn : 0L)
                .totalOut(totalOut != null ? totalOut : 0L)
                .build();
    }

    public List<StockSummaryResponse> getSummariesForVariants(List<Long> variantIds) {
        return variantIds.stream().map(this::getStockSummary).collect(Collectors.toList());
    }

    private StockTransactionResponse mapToResponse(StockTransaction transaction) {
        return StockTransactionResponse.builder()
                .id(transaction.getId())
                .variantId(transaction.getVariant().getId())
                .sku(transaction.getVariant().getSku())
                .productId(transaction.getVariant().getProduct().getId())
                .productName(transaction.getVariant().getProduct().getName())
                .quantity(transaction.getQuantity())
                .type(transaction.getType())
                .notes(transaction.getNotes())
                .createdBy(transaction.getCreatedBy())
                .createdAt(transaction.getCreatedAt())
                .build();
    }
}
