package com.thanh.foodorder.feature.banner.dto;

import java.time.Instant;

import com.thanh.foodorder.feature.banner.enums.BannerTargetType;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class BannerRequestDTO {

    @NotBlank(message = "Banner title cannot be empty")
    private String title;

    private String subtitle;

    @NotBlank(message = "Banner image URL cannot be empty")
    private String imageUrl;

    private BannerTargetType targetType = BannerTargetType.NONE;

    private String targetValue;

    private Long voucherId;

    private Long productId;

    private Long categoryId;

    private Boolean active = true;

    private Integer displayOrder = 0;

    private Instant startAt;

    private Instant endAt;
}
