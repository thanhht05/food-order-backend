package com.thanh.foodorder.feature.banner.service;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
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
import com.thanh.foodorder.feature.banner.domain.Banner;
import com.thanh.foodorder.feature.banner.dto.BannerRequestDTO;
import com.thanh.foodorder.feature.banner.dto.BannerResponseDTO;
import com.thanh.foodorder.feature.banner.enums.BannerTargetType;
import com.thanh.foodorder.feature.banner.repository.BannerRepository;
import com.thanh.foodorder.feature.category.domain.Category;
import com.thanh.foodorder.feature.category.repository.CategoryRepository;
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
public class BannerService {

    private final BannerRepository bannerRepository;
    private final VoucherRepository voucherRepository;
    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final ModelMapper modelMapper;

    @Transactional(readOnly = true)
    public List<BannerResponseDTO> getActiveBanners() {
        List<Banner> banners = bannerRepository.findActiveBanners(Instant.now());
        return banners.stream()
                .filter(this::isTargetAvailableForStorefront)
                .map(this::toResponseDTO)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public ResultPaginationDTO getAllBanners(int page, int size, String title) {
        Pageable pageable = PageRequest.of(
                Math.max(page - 1, 0),
                size,
                Sort.by(Sort.Order.asc("displayOrder"), Sort.Order.desc("createdAt")));

        Page<Banner> bannerPage = (title == null || title.isBlank())
                ? bannerRepository.findAll(pageable)
                : bannerRepository.findByTitleContainingIgnoreCase(title.trim(), pageable);

        ResultPaginationDTO rs = new ResultPaginationDTO();
        ResultPaginationDTO.Meta meta = new ResultPaginationDTO.Meta();
        meta.setPage(pageable.getPageNumber() + 1);
        meta.setPageSize(pageable.getPageSize());
        meta.setPages(bannerPage.getTotalPages());
        meta.setTotalElements(bannerPage.getTotalElements());
        rs.setMeta(meta);
        rs.setResults(bannerPage.getContent().stream().map(this::toResponseDTO).collect(Collectors.toList()));
        return rs;
    }

    @Transactional(readOnly = true)
    public BannerResponseDTO getBannerById(Long id) {
        return toResponseDTO(findBannerOrThrow(id));
    }

    @Transactional
    public BannerResponseDTO createBanner(BannerRequestDTO dto) {
        validateSchedule(dto.getStartAt(), dto.getEndAt());
        Banner banner = modelMapper.map(dto, Banner.class);
        applyTargetAssociation(banner, dto);
        if (dto.getActive() != null) {
            banner.setActive(dto.getActive());
        }
        if (dto.getDisplayOrder() != null) {
            banner.setDisplayOrder(dto.getDisplayOrder());
        }
        return toResponseDTO(bannerRepository.save(banner));
    }

    @Transactional
    public BannerResponseDTO updateBanner(Long id, BannerRequestDTO dto) {
        validateSchedule(dto.getStartAt(), dto.getEndAt());
        Banner banner = findBannerOrThrow(id);
        modelMapper.map(dto, banner);
        // Explicitly set nullable fields so admin can clear optional values
        banner.setSubtitle(dto.getSubtitle());
        banner.setStartAt(dto.getStartAt());
        banner.setEndAt(dto.getEndAt());
        if (dto.getActive() != null) {
            banner.setActive(dto.getActive());
        }
        if (dto.getDisplayOrder() != null) {
            banner.setDisplayOrder(dto.getDisplayOrder());
        }
        applyTargetAssociation(banner, dto);
        return toResponseDTO(bannerRepository.save(banner));
    }

    @Transactional
    public BannerResponseDTO updateBannerStatus(Long id, Boolean active) {
        Banner banner = findBannerOrThrow(id);
        banner.setActive(active != null ? active : !banner.isActive());
        return toResponseDTO(bannerRepository.save(banner));
    }

    @Transactional
    public void deleteBanner(Long id) {
        Banner banner = findBannerOrThrow(id);
        bannerRepository.delete(banner);
    }

    private Banner findBannerOrThrow(Long id) {
        return bannerRepository.findById(id)
                .orElseThrow(() -> new CommonException(ErrorCode.BANNER_NOT_FOUND, "Banner with id " + id + " not found"));
    }

    private void validateSchedule(Instant startAt, Instant endAt) {
        if (startAt != null && endAt != null && endAt.isBefore(startAt)) {
            throw new CommonException(ErrorCode.INVALID_SCHEDULE_RANGE);
        }
    }

    private void applyTargetAssociation(Banner banner, BannerRequestDTO dto) {
        BannerTargetType targetType = dto.getTargetType() != null ? dto.getTargetType() : BannerTargetType.NONE;
        banner.setTargetType(targetType);
        banner.setVoucher(null);
        banner.setProduct(null);
        banner.setCategory(null);
        banner.setTargetValue(null);

        switch (targetType) {
            case VOUCHER -> {
                if (dto.getVoucherId() != null) {
                    Voucher voucher = voucherRepository.findById(dto.getVoucherId())
                            .orElseThrow(() -> new CommonException(ErrorCode.VOUCHER_NOT_FOUND));
                    banner.setVoucher(voucher);
                }
            }
            case PRODUCT -> {
                if (dto.getProductId() != null) {
                    Product product = productRepository.findById(dto.getProductId())
                            .orElseThrow(() -> new CommonException(ErrorCode.PRODUCT_NOT_FOUND));
                    banner.setProduct(product);
                }
            }
            case CATEGORY -> {
                if (dto.getCategoryId() != null) {
                    Category category = categoryRepository.findById(dto.getCategoryId())
                            .orElseThrow(() -> new CommonException(ErrorCode.CATEGORY_NOT_FOUND));
                    banner.setCategory(category);
                }
            }
            case URL -> banner.setTargetValue(dto.getTargetValue());
            case NONE -> {
                // No target association required
            }
        }
    }

    private boolean isTargetAvailableForStorefront(Banner banner) {
        if (banner.getTargetType() == BannerTargetType.VOUCHER && banner.getVoucher() != null) {
            Voucher voucher = banner.getVoucher();
            boolean notExpired = voucher.getExpiration() == null || !voucher.getExpiration().isBefore(LocalDate.now());
            return VoucherStatus.ACTIVE.equals(voucher.getStatus()) && voucher.getUsageLimit() > 0 && notExpired;
        }
        if (banner.getTargetType() == BannerTargetType.PRODUCT && banner.getProduct() != null) {
            Product product = banner.getProduct();
            return ProductStatus.ACTIVE.equals(product.getStatus()) && product.getQuantity() > 0;
        }
        return true;
    }

    private BannerResponseDTO toResponseDTO(Banner banner) {
        BannerResponseDTO dto = modelMapper.map(banner, BannerResponseDTO.class);
        if (banner.getVoucher() != null) {
            dto.setVoucher(modelMapper.map(banner.getVoucher(), BannerResponseDTO.VoucherSummary.class));
        } else {
            dto.setVoucher(null);
        }
        if (banner.getCategory() != null) {
            dto.setCategory(modelMapper.map(banner.getCategory(), BannerResponseDTO.CategorySummary.class));
        } else {
            dto.setCategory(null);
        }
        if (banner.getProduct() != null) {
            BannerResponseDTO.ProductSummary productSummary = modelMapper.map(
                    banner.getProduct(), BannerResponseDTO.ProductSummary.class);
            productSummary.setImageUrl(resolvePrimaryImage(banner.getProduct()));
            dto.setProduct(productSummary);
        } else {
            dto.setProduct(null);
        }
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
