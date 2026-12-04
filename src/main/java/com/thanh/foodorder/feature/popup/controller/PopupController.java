package com.thanh.foodorder.feature.popup.controller;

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
import com.thanh.foodorder.feature.popup.dto.PopupRequestDTO;
import com.thanh.foodorder.feature.popup.dto.PopupResponseDTO;
import com.thanh.foodorder.feature.popup.service.PopupService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/popups")
@RequiredArgsConstructor
public class PopupController {

    private final PopupService popupService;

    @GetMapping("/active")
    @ApiMessage("Fetch active popup")
    public ResponseEntity<PopupResponseDTO> getActivePopup() {
        return ResponseEntity.ok(popupService.getActivePopup());
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping
    @ApiMessage("Fetch all popups")
    public ResponseEntity<ResultPaginationDTO> getAllPopups(
            @RequestParam(name = "page", defaultValue = "1") Integer page,
            @RequestParam(name = "size", defaultValue = "10") Integer size,
            @RequestParam(name = "title", required = false) String title) {
        return ResponseEntity.ok(popupService.getAllPopups(page, size, title));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/{id}")
    @ApiMessage("Fetch popup by id")
    public ResponseEntity<PopupResponseDTO> getPopupById(@PathVariable("id") Long id) {
        return ResponseEntity.ok(popupService.getPopupById(id));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping
    @ApiMessage("Create a popup")
    public ResponseEntity<PopupResponseDTO> createPopup(@Valid @RequestBody PopupRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(popupService.createPopup(dto));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping("/{id}")
    @ApiMessage("Update a popup")
    public ResponseEntity<PopupResponseDTO> updatePopup(
            @PathVariable("id") Long id,
            @Valid @RequestBody PopupRequestDTO dto) {
        return ResponseEntity.ok(popupService.updatePopup(id, dto));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping("/{id}/status")
    @ApiMessage("Update popup status")
    public ResponseEntity<PopupResponseDTO> updatePopupStatus(
            @PathVariable("id") Long id,
            @RequestParam(name = "active", required = false) Boolean active) {
        return ResponseEntity.ok(popupService.updatePopupStatus(id, active));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/{id}")
    @ApiMessage("Delete a popup")
    public ResponseEntity<Void> deletePopup(@PathVariable("id") Long id) {
        popupService.deletePopup(id);
        return ResponseEntity.ok(null);
    }
}
