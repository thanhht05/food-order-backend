package com.thanh.foodorder.feature.banner.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.modelmapper.ModelMapper;
import org.modelmapper.convention.MatchingStrategies;

import com.thanh.foodorder.core.util.exception.CommonException;
import com.thanh.foodorder.core.util.exception.ErrorCode;
import com.thanh.foodorder.feature.banner.domain.Banner;
import com.thanh.foodorder.feature.banner.dto.BannerRequestDTO;
import com.thanh.foodorder.feature.banner.dto.BannerResponseDTO;
import com.thanh.foodorder.feature.banner.enums.BannerTargetType;
import com.thanh.foodorder.feature.banner.repository.BannerRepository;
import com.thanh.foodorder.feature.category.repository.CategoryRepository;
import com.thanh.foodorder.feature.product.repository.ProductRepository;
import com.thanh.foodorder.feature.voucher.domain.Voucher;
import com.thanh.foodorder.feature.voucher.enums.VoucherStatus;
import com.thanh.foodorder.feature.voucher.repository.VoucherRepository;

@ExtendWith(MockitoExtension.class)
class BannerServiceTest {

    @Mock
    private BannerRepository bannerRepository;
    @Mock
    private VoucherRepository voucherRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private CategoryRepository categoryRepository;

    private BannerService bannerService;

    @BeforeEach
    void setUp() {
        ModelMapper modelMapper = new ModelMapper();
        modelMapper.getConfiguration()
                .setMatchingStrategy(MatchingStrategies.STRICT)
                .setSkipNullEnabled(true);
        bannerService = new BannerService(
                bannerRepository, voucherRepository, productRepository, categoryRepository, modelMapper);
    }

    @Test
    @DisplayName("createBanner throws INVALID_SCHEDULE_RANGE when endAt is before startAt")
    void createBanner_InvalidSchedule_ThrowsException() {
        BannerRequestDTO dto = new BannerRequestDTO();
        dto.setTitle("Flash Sale");
        dto.setImageUrl("https://cdn.example.com/banner.jpg");
        dto.setStartAt(Instant.parse("2026-12-10T00:00:00Z"));
        dto.setEndAt(Instant.parse("2026-12-05T00:00:00Z"));

        CommonException ex = assertThrows(CommonException.class, () -> bannerService.createBanner(dto));
        assertEquals(ErrorCode.INVALID_SCHEDULE_RANGE, ex.getErrorCode());
    }

    @Test
    @DisplayName("getActiveBanners filters out banners linked to expired vouchers")
    void getActiveBanners_FiltersExpiredVoucherBanner() {
        Voucher validVoucher = new Voucher();
        validVoucher.setId(1L);
        validVoucher.setCode("SAVE20");
        validVoucher.setPercentDiscount(20);
        validVoucher.setMaxDiscount(BigDecimal.valueOf(50000));
        validVoucher.setStatus(VoucherStatus.ACTIVE);
        validVoucher.setUsageLimit(10);
        validVoucher.setExpiration(LocalDate.now().plusDays(5));

        Voucher expiredVoucher = new Voucher();
        expiredVoucher.setId(2L);
        expiredVoucher.setCode("OLD10");
        expiredVoucher.setStatus(VoucherStatus.ACTIVE);
        expiredVoucher.setUsageLimit(5);
        expiredVoucher.setExpiration(LocalDate.now().minusDays(1));

        Banner activeBanner = new Banner();
        activeBanner.setId(10L);
        activeBanner.setTitle("Valid Promo");
        activeBanner.setImageUrl("https://cdn.example.com/1.jpg");
        activeBanner.setTargetType(BannerTargetType.VOUCHER);
        activeBanner.setVoucher(validVoucher);
        activeBanner.setActive(true);

        Banner expiredBanner = new Banner();
        expiredBanner.setId(11L);
        expiredBanner.setTitle("Expired Promo");
        expiredBanner.setImageUrl("https://cdn.example.com/2.jpg");
        expiredBanner.setTargetType(BannerTargetType.VOUCHER);
        expiredBanner.setVoucher(expiredVoucher);
        expiredBanner.setActive(true);

        when(bannerRepository.findActiveBanners(any(Instant.class)))
                .thenReturn(List.of(activeBanner, expiredBanner));

        List<BannerResponseDTO> result = bannerService.getActiveBanners();

        assertEquals(1, result.size());
        assertEquals("Valid Promo", result.get(0).getTitle());
        assertEquals("SAVE20", result.get(0).getVoucher().getCode());
    }

    @Test
    @DisplayName("updateBannerStatus toggles active status when active param is null")
    void updateBannerStatus_TogglesActive() {
        Banner banner = new Banner();
        banner.setId(1L);
        banner.setTitle("Lunch Deal");
        banner.setImageUrl("https://cdn.example.com/lunch.jpg");
        banner.setTargetType(BannerTargetType.NONE);
        banner.setActive(true);

        when(bannerRepository.findById(1L)).thenReturn(Optional.of(banner));
        when(bannerRepository.save(any(Banner.class))).thenAnswer(inv -> inv.getArgument(0));

        BannerResponseDTO updated = bannerService.updateBannerStatus(1L, null);
        assertFalse(updated.isActive());
    }
}
