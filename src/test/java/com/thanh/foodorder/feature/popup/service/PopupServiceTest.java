package com.thanh.foodorder.feature.popup.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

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
import com.thanh.foodorder.feature.popup.domain.Popup;
import com.thanh.foodorder.feature.popup.dto.PopupRequestDTO;
import com.thanh.foodorder.feature.popup.dto.PopupResponseDTO;
import com.thanh.foodorder.feature.popup.repository.PopupRepository;
import com.thanh.foodorder.feature.product.domain.Product;
import com.thanh.foodorder.feature.product.enums.ProductStatus;
import com.thanh.foodorder.feature.product.repository.ProductRepository;
import com.thanh.foodorder.feature.voucher.domain.Voucher;
import com.thanh.foodorder.feature.voucher.enums.VoucherStatus;
import com.thanh.foodorder.feature.voucher.repository.VoucherRepository;

@ExtendWith(MockitoExtension.class)
class PopupServiceTest {

    @Mock
    private PopupRepository popupRepository;
    @Mock
    private VoucherRepository voucherRepository;
    @Mock
    private ProductRepository productRepository;

    private PopupService popupService;

    @BeforeEach
    void setUp() {
        ModelMapper modelMapper = new ModelMapper();
        modelMapper.getConfiguration()
                .setMatchingStrategy(MatchingStrategies.STRICT)
                .setSkipNullEnabled(true);
        popupService = new PopupService(popupRepository, voucherRepository, productRepository, modelMapper);
    }

    @Test
    @DisplayName("getActivePopup returns highest-priority popup and filters expired vouchers & out-of-stock products")
    void getActivePopup_ReturnsTopPopupAndFiltersInvalidItems() {
        Voucher validVoucher = new Voucher();
        validVoucher.setId(1L);
        validVoucher.setCode("HOT30");
        validVoucher.setPercentDiscount(30);
        validVoucher.setMaxDiscount(BigDecimal.valueOf(40000));
        validVoucher.setStatus(VoucherStatus.ACTIVE);
        validVoucher.setUsageLimit(5);
        validVoucher.setExpiration(LocalDate.now().plusDays(2));

        Voucher exhaustedVoucher = new Voucher();
        exhaustedVoucher.setId(2L);
        exhaustedVoucher.setCode("EMPTY10");
        exhaustedVoucher.setStatus(VoucherStatus.ACTIVE);
        exhaustedVoucher.setUsageLimit(0);
        exhaustedVoucher.setExpiration(LocalDate.now().plusDays(2));

        Product inStock = Product.builder()
                .id(10L)
                .name("Pho Bo")
                .price(BigDecimal.valueOf(55000))
                .quantity(15)
                .status(ProductStatus.ACTIVE)
                .build();

        Product outOfStock = Product.builder()
                .id(11L)
                .name("Sold Out Dish")
                .price(BigDecimal.valueOf(45000))
                .quantity(0)
                .status(ProductStatus.ACTIVE)
                .build();

        Popup topPopup = new Popup();
        topPopup.setId(100L);
        topPopup.setTitle("Today Deals");
        topPopup.setPriority(0);
        topPopup.setActive(true);
        topPopup.setVouchers(new LinkedHashSet<>(Set.of(validVoucher, exhaustedVoucher)));
        topPopup.setProducts(new LinkedHashSet<>(Set.of(inStock, outOfStock)));

        Popup lowerPopup = new Popup();
        lowerPopup.setId(101L);
        lowerPopup.setTitle("Secondary Deals");
        lowerPopup.setPriority(5);
        lowerPopup.setActive(true);

        when(popupRepository.findActivePopups(any(Instant.class)))
                .thenReturn(List.of(topPopup, lowerPopup));

        PopupResponseDTO result = popupService.getActivePopup();

        assertNotNull(result);
        assertEquals(100L, result.getId());
        assertEquals(1, result.getVouchers().size());
        assertEquals("HOT30", result.getVouchers().get(0).getCode());
        assertEquals(1, result.getProducts().size());
        assertEquals("Pho Bo", result.getProducts().get(0).getName());
    }

    @Test
    @DisplayName("getActivePopup returns null when no active popups exist")
    void getActivePopup_Empty_ReturnsNull() {
        when(popupRepository.findActivePopups(any(Instant.class))).thenReturn(List.of());
        assertNull(popupService.getActivePopup());
    }

    @Test
    @DisplayName("createPopup throws INVALID_SCHEDULE_RANGE when endAt is before startAt")
    void createPopup_InvalidSchedule_ThrowsException() {
        PopupRequestDTO dto = new PopupRequestDTO();
        dto.setTitle("Weekend Deal");
        dto.setStartAt(Instant.parse("2026-12-10T00:00:00Z"));
        dto.setEndAt(Instant.parse("2026-12-09T00:00:00Z"));

        CommonException ex = assertThrows(CommonException.class, () -> popupService.createPopup(dto));
        assertEquals(ErrorCode.INVALID_SCHEDULE_RANGE, ex.getErrorCode());
    }
}
