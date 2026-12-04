package com.thanh.foodorder.feature.banner.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.thanh.foodorder.core.response.ResultPaginationDTO;
import com.thanh.foodorder.core.util.annotation.ApiMessage;
import com.thanh.foodorder.feature.banner.dto.BannerRequestDTO;
import com.thanh.foodorder.feature.banner.dto.BannerResponseDTO;
import com.thanh.foodorder.feature.banner.service.BannerService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/banners")
@RequiredArgsConstructor
public class BannerController {

    private final BannerService bannerService;

    @GetMapping("/active")
    @ApiMessage("Fetch active banners")
    public ResponseEntity<List<BannerResponseDTO>> getActiveBanners() {
        return ResponseEntity.ok(bannerService.getActiveBanners());
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping
    @ApiMessage("Fetch all banners")
    public ResponseEntity<ResultPaginationDTO> getAllBanners(
            @RequestParam(name = "page", defaultValue = "1") Integer page,
            @RequestParam(name = "size", defaultValue = "10") Integer size,
            @RequestParam(name = "title", required = false) String title) {
        return ResponseEntity.ok(bannerService.getAllBanners(page, size, title));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/{id}")
    @ApiMessage("Fetch banner by id")
    public ResponseEntity<BannerResponseDTO> getBannerById(@PathVariable("id") Long id) {
        return ResponseEntity.ok(bannerService.getBannerById(id));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping
    @ApiMessage("Create a banner")
    public ResponseEntity<BannerResponseDTO> createBanner(@Valid @RequestBody BannerRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(bannerService.createBanner(dto));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping("/{id}")
    @ApiMessage("Update a banner")
    public ResponseEntity<BannerResponseDTO> updateBanner(
            @PathVariable("id") Long id,
            @Valid @RequestBody BannerRequestDTO dto) {
        return ResponseEntity.ok(bannerService.updateBanner(id, dto));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping("/{id}/status")
    @ApiMessage("Update banner status")
    public ResponseEntity<BannerResponseDTO> updateBannerStatus(
            @PathVariable("id") Long id,
            @RequestParam(name = "active", required = false) Boolean active) {
        return ResponseEntity.ok(bannerService.updateBannerStatus(id, active));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/{id}")
    @ApiMessage("Delete a banner")
    public ResponseEntity<Void> deleteBanner(@PathVariable("id") Long id) {
        bannerService.deleteBanner(id);
        return ResponseEntity.ok(null);
    }
}
