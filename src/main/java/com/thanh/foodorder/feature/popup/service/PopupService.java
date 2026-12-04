package com.thanh.foodorder.feature.popup.service;

import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.modelmapper.ModelMapper;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.thanh.foodorder.core.response.ResultPaginationDTO;
import com.thanh.foodorder.core.util.exception.CommonException;
import com.thanh.foodorder.core.util.exception.ErrorCode;
import com.thanh.foodorder.feature.popup.domain.Popup;
import com.thanh.foodorder.feature.popup.dto.PopupRequestDTO;
import com.thanh.foodorder.feature.popup.dto.PopupResponseDTO;
import com.thanh.foodorder.feature.popup.repository.PopupRepository;
import com.thanh.foodorder.feature.product.domain.Product;
import com.thanh.foodorder.feature.product.domain.ProductImage;
import com.thanh.foodorder.feature.product.enums.ProductStatus;
import com.thanh.foodorder.feature.product.repository.ProductRepository;
import com.thanh.foodorder.feature.voucher.domain.Voucher;
import com.thanh.foodorder.feature.voucher.enums.VoucherStatus;
import com.thanh.foodorder.feature.voucher.repository.VoucherRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class PopupService {

    private final PopupRepository popupRepository;
    private final VoucherRepository voucherRepository;
    private final ProductRepository productRepository;
    private final ModelMapper modelMapper;

    @Transactional(readOnly = true)
    public PopupResponseDTO getActivePopup() {
        List<Popup> activePopups = popupRepository.findActivePopups(Instant.now());
        if (activePopups.isEmpty()) {
            return null;
        }
        return toResponseDTO(activePopups.get(0), true);
    }

    @Transactional(readOnly = true)
    public ResultPaginationDTO getAllPopups(int page, int size, String title) {
        Pageable pageable = PageRequest.of(
                Math.max(page - 1, 0),
                size,
                Sort.by(Sort.Order.asc("priority"), Sort.Order.desc("createdAt")));

        Page<Popup> popupPage = (title == null || title.isBlank())
                ? popupRepository.findAll(pageable)
                : popupRepository.findByTitleContainingIgnoreCase(title.trim(), pageable);

        ResultPaginationDTO rs = new ResultPaginationDTO();
        ResultPaginationDTO.Meta meta = new ResultPaginationDTO.Meta();
        meta.setPage(pageable.getPageNumber() + 1);
        meta.setPageSize(pageable.getPageSize());
        meta.setPages(popupPage.getTotalPages());
        meta.setTotalElements(popupPage.getTotalElements());
        rs.setMeta(meta);
        rs.setResults(popupPage.getContent().stream()
                .map(popup -> toResponseDTO(popup, false))
                .collect(Collectors.toList()));
        return rs;
    }

    @Transactional(readOnly = true)
    public PopupResponseDTO getPopupById(Long id) {
        return toResponseDTO(findPopupOrThrow(id), false);
    }

    @Transactional
    public PopupResponseDTO createPopup(PopupRequestDTO dto) {
        validateSchedule(dto.getStartAt(), dto.getEndAt());
        Popup popup = modelMapper.map(dto, Popup.class);
        if (dto.getActive() != null) {
            popup.setActive(dto.getActive());
        }
        if (dto.getPriority() != null) {
            popup.setPriority(dto.getPriority());
        }
        popup.setVouchers(resolveVouchers(dto.getVoucherIds()));
        popup.setProducts(resolveProducts(dto.getProductIds()));
        return toResponseDTO(popupRepository.save(popup), false);
    }

    @Transactional
    public PopupResponseDTO updatePopup(Long id, PopupRequestDTO dto) {
        validateSchedule(dto.getStartAt(), dto.getEndAt());
        Popup popup = findPopupOrThrow(id);
        modelMapper.map(dto, popup);
        // Explicitly set nullable fields so admin can clear optional values
        popup.setDescription(dto.getDescription());
        popup.setImageUrl(dto.getImageUrl());
        popup.setCtaText(dto.getCtaText());
        popup.setCtaUrl(dto.getCtaUrl());
        popup.setStartAt(dto.getStartAt());
        popup.setEndAt(dto.getEndAt());
        if (dto.getActive() != null) {
            popup.setActive(dto.getActive());
        }
        if (dto.getPriority() != null) {
            popup.setPriority(dto.getPriority());
        }
        popup.setVouchers(resolveVouchers(dto.getVoucherIds()));
        popup.setProducts(resolveProducts(dto.getProductIds()));
        return toResponseDTO(popupRepository.save(popup), false);
    }

    @Transactional
    public PopupResponseDTO updatePopupStatus(Long id, Boolean active) {
        Popup popup = findPopupOrThrow(id);
        popup.setActive(active != null ? active : !popup.isActive());
        return toResponseDTO(popupRepository.save(popup), false);
    }

    @Transactional
    public void deletePopup(Long id) {
        Popup popup = findPopupOrThrow(id);
        popupRepository.delete(popup);
    }

    private Popup findPopupOrThrow(Long id) {
        return popupRepository.findById(id)
                .orElseThrow(() -> new CommonException(ErrorCode.POPUP_NOT_FOUND, "Popup with id " + id + " not found"));
    }

    private void validateSchedule(Instant startAt, Instant endAt) {
        if (startAt != null && endAt != null && endAt.isBefore(startAt)) {
            throw new CommonException(ErrorCode.INVALID_SCHEDULE_RANGE);
        }
    }

    private Set<Voucher> resolveVouchers(List<Long> voucherIds) {
        if (voucherIds == null || voucherIds.isEmpty()) {
            return new LinkedHashSet<>();
        }
        return new LinkedHashSet<>(voucherRepository.findAllById(voucherIds));
    }

    private Set<Product> resolveProducts(List<Long> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return new LinkedHashSet<>();
        }
        return new LinkedHashSet<>(productRepository.findAllById(productIds));
    }

    private boolean isVoucherValidForStorefront(Voucher voucher) {
        boolean notExpired = voucher.getExpiration() == null || !voucher.getExpiration().isBefore(LocalDate.now());
        return VoucherStatus.ACTIVE.equals(voucher.getStatus()) && voucher.getUsageLimit() > 0 && notExpired;
    }

    private boolean isProductValidForStorefront(Product product) {
        return ProductStatus.ACTIVE.equals(product.getStatus()) && product.getQuantity() > 0;
    }

    private PopupResponseDTO toResponseDTO(Popup popup, boolean filterForStorefront) {
        PopupResponseDTO dto = modelMapper.map(popup, PopupResponseDTO.class);

        List<PopupResponseDTO.VoucherSummary> voucherSummaries = popup.getVouchers().stream()
                .filter(v -> !filterForStorefront || isVoucherValidForStorefront(v))
                .map(v -> modelMapper.map(v, PopupResponseDTO.VoucherSummary.class))
                .collect(Collectors.toList());
        dto.setVouchers(voucherSummaries);

        List<PopupResponseDTO.ProductSummary> productSummaries = popup.getProducts().stream()
                .filter(p -> !filterForStorefront || isProductValidForStorefront(p))
                .map(p -> {
                    PopupResponseDTO.ProductSummary summary = modelMapper.map(p, PopupResponseDTO.ProductSummary.class);
                    summary.setImageUrl(resolvePrimaryImage(p));
                    return summary;
                })
                .collect(Collectors.toList());
        dto.setProducts(productSummaries);

        return dto;
    }

    private String resolvePrimaryImage(Product product) {
        if (product.getLstImg() == null || product.getLstImg().isEmpty()) {
            return null;
        }
        return product.getLstImg().stream()
                .filter(img -> Boolean.TRUE.equals(img.getIs_primary()))
                .map(ProductImage::getImgName)
                .findFirst()
                .orElse(product.getLstImg().get(0).getImgName());
    }
}
