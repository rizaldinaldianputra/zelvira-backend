package com.zelvira.zelvira.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CartItemResponse {
    private Long id;
    private Long merchantId;
    private String merchantName;
    private String merchantSlug;
    private String merchantCity;
    private Long productId;
    private String productName;
    private Long productVariantId;
    private String size;
    private String color;
    private String groupName;
    private BigDecimal price;
    private BigDecimal discountPrice;
    private Integer quantity;
    private Integer stock;
    private String imageUrl;
}
