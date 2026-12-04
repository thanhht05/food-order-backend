package com.thanh.foodorder.feature.popup.dto;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class PopupRequestDTO {

    @NotBlank(message = "Popup title cannot be empty")
    private String title;

    private String description;

    private String imageUrl;

    private String ctaText;

    private String ctaUrl;

    private Boolean active = true;

    private Integer priority = 0;

    private Instant startAt;

    private Instant endAt;

    private List<Long> voucherIds = new ArrayList<>();

    private List<Long> productIds = new ArrayList<>();
}
