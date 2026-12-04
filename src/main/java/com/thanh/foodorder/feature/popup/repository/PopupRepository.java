package com.thanh.foodorder.feature.popup.repository;

import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.thanh.foodorder.feature.popup.domain.Popup;

@Repository
public interface PopupRepository extends JpaRepository<Popup, Long> {

    @Query("""
            SELECT p FROM Popup p
            WHERE p.active = true
              AND (p.startAt IS NULL OR p.startAt <= :now)
              AND (p.endAt IS NULL OR p.endAt >= :now)
            ORDER BY p.priority ASC, p.createdAt DESC
            """)
    List<Popup> findActivePopups(@Param("now") Instant now);

    Page<Popup> findByTitleContainingIgnoreCase(String title, Pageable pageable);
}
