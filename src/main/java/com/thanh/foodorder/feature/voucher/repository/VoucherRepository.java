package com.thanh.foodorder.feature.voucher.repository;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import com.thanh.foodorder.feature.voucher.domain.Voucher;


@Repository
public interface VoucherRepository extends JpaRepository<Voucher, Long>, JpaSpecificationExecutor<Voucher> {
    boolean existsByCode(String code);

    Page<Voucher> findByCodeContainingIgnoreCase(String code, Pageable pageable);

    Optional<Voucher> findByCode(String code);

    /**
     * Atomically decrements voucher usage limit only when remaining uses are positive.
     */
    @Modifying
    @Query("""
            UPDATE Voucher v
            SET v.usageLimit = v.usageLimit - 1
            WHERE v.id = :voucherId
              AND v.usageLimit > 0
            """)
    int decrementUsageLimit(@Param("voucherId") Long voucherId);

}