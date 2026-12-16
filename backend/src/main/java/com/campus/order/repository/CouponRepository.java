package com.campus.order.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.campus.order.entity.Coupon;

public interface CouponRepository extends JpaRepository<Coupon, Long> {

    List<Coupon> findAllByEnabledTrueOrderByThresholdAsc();

    Optional<Coupon> findByCodeAndEnabledTrue(String code);
}
