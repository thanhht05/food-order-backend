package com.thanh.foodorder.feature.cart.repository;

import java.util.List;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import com.thanh.foodorder.feature.cart.domain.Cart;
import com.thanh.foodorder.feature.cart.domain.CartDetail;

@Repository
public interface CartDetailRepository extends JpaRepository<CartDetail, Long> {
    @Query("SELECT cd FROM CartDetail cd JOIN FETCH cd.product WHERE cd.id IN :ids")
    List<CartDetail> findByIdIn(@Param("ids") List<Long> ids);

    /**
     * Locks selected cart details in ascending ID order to serialize concurrent checkout requests.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT cd FROM CartDetail cd JOIN FETCH cd.product WHERE cd.id IN :ids ORDER BY cd.id ASC")
    List<CartDetail> findByIdInForUpdate(@Param("ids") List<Long> ids);

    CartDetail findByCartAndProductId(Cart cart, long productId);

    void deleteByCartUserIdAndProductIdIn(Long userId, List<Long> productIds);

    @Query("SELECT cd FROM CartDetail cd JOIN FETCH cd.product WHERE cd.cart = :cart")
    List<CartDetail> findByCart(@Param("cart") Cart cart);

    @Query("SELECT DISTINCT cd FROM CartDetail cd " +
            "JOIN FETCH cd.product p " +
            "LEFT JOIN FETCH p.category " +
            "LEFT JOIN FETCH p.lstImg " +
            "WHERE cd.cart = :cart")
    List<CartDetail> findByCartWithDetails(@Param("cart") Cart cart);
}
