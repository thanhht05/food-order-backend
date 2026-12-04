package com.thanh.foodorder.feature.banner.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.thanh.foodorder.feature.banner.enums.BannerTargetType;
import com.thanh.foodorder.feature.voucher.enums.VoucherStatus;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class BannerResponseDTO {

    private Long id;
    private String title;
    private String subtitle;
    private String imageUrl;
    private BannerTargetType targetType;
    private String targetValue;
    private VoucherSummary voucher;
    private ProductSummary product;
    private CategorySummary category;
    private boolean active;
    private int displayOrder;
    private Instant startAt;
    private Instant endAt;
    private Instant createdAt;
    private Instant updatedAt;

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    public static class VoucherSummary {
        private Long id;
        private String code;
        private int percentDiscount;
        private BigDecimal maxDiscount;
        private VoucherStatus status;
        private LocalDate expiration;
        private int usageLimit;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ProductSummary {
        private Long id;
        private String name;
        private BigDecimal price;
        private int quantity;
        private String imageUrl;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CategorySummary {
        private Long id;
        private String name;
    }
}
