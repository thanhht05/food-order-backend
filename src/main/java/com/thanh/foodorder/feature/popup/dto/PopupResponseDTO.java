package com.thanh.foodorder.feature.popup.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import com.thanh.foodorder.feature.voucher.enums.VoucherStatus;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class PopupResponseDTO {

    private Long id;
    private String title;
    private String description;
    private String imageUrl;
    private String ctaText;
    private String ctaUrl;
    private boolean active;
    private int priority;
    private Instant startAt;
    private Instant endAt;
    private List<VoucherSummary> vouchers = new ArrayList<>();
    private List<ProductSummary> products = new ArrayList<>();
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
}
