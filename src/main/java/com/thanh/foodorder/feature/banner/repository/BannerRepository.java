package com.thanh.foodorder.feature.banner.repository;

import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.thanh.foodorder.feature.banner.domain.Banner;

@Repository
public interface BannerRepository extends JpaRepository<Banner, Long> {

    @Query("""
            SELECT b FROM Banner b
            LEFT JOIN FETCH b.voucher
            LEFT JOIN FETCH b.product
            LEFT JOIN FETCH b.category
            WHERE b.active = true
              AND (b.startAt IS NULL OR b.startAt <= :now)
              AND (b.endAt IS NULL OR b.endAt >= :now)
            ORDER BY b.displayOrder ASC, b.createdAt DESC
            """)
    List<Banner> findActiveBanners(@Param("now") Instant now);

    Page<Banner> findByTitleContainingIgnoreCase(String title, Pageable pageable);
}
