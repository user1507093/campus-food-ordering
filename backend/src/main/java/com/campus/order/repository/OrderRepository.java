package com.campus.order.repository;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.campus.order.entity.OrderEntity;

public interface OrderRepository extends JpaRepository<OrderEntity, Long> {

    List<OrderEntity> findAllByOrderByIdDesc();

    Page<OrderEntity> findAllByOrderByIdDesc(Pageable pageable);

    Page<OrderEntity> findByStatusOrderByIdDesc(String status, Pageable pageable);

    Page<OrderEntity> findByStatusInOrderByIdDesc(List<String> statuses, Pageable pageable);

    Page<OrderEntity> findAllByUserIdOrderByIdDesc(Long userId, Pageable pageable);

    /** 指定日期范围内的订单（订单列表按日期筛选） */
    Page<OrderEntity> findAllByUserIdAndCreatedAtBetweenOrderByIdDesc(Long userId,
                                                                     LocalDateTime start,
                                                                     LocalDateTime end,
                                                                     Pageable pageable);

    /* ---------- 顾客可见订单（排除本人删除的记录） ---------- */

    @Query("select o from OrderEntity o where o.userId = :userId "
            + "and (o.userDeleted is null or o.userDeleted = false) order by o.id desc")
    Page<OrderEntity> findVisibleByUserId(@Param("userId") Long userId, Pageable pageable);

    @Query("select o from OrderEntity o where o.userId = :userId "
            + "and (o.userDeleted is null or o.userDeleted = false) "
            + "and o.status in :statuses order by o.id desc")
    Page<OrderEntity> findVisibleByUserIdAndStatusIn(@Param("userId") Long userId,
                                                     @Param("statuses") List<String> statuses,
                                                     Pageable pageable);

    @Query("select o from OrderEntity o where o.userId = :userId "
            + "and (o.userDeleted is null or o.userDeleted = false) "
            + "and o.status = :status order by o.id desc")
    Page<OrderEntity> findVisibleByUserIdAndStatus(@Param("userId") Long userId,
                                                   @Param("status") String status,
                                                   Pageable pageable);

    @Query("select o from OrderEntity o where o.userId = :userId "
            + "and (o.userDeleted is null or o.userDeleted = false) "
            + "and o.createdAt >= :start and o.createdAt < :end order by o.id desc")
    Page<OrderEntity> findVisibleByUserIdAndCreatedAt(@Param("userId") Long userId,
                                                      @Param("start") LocalDateTime start,
                                                      @Param("end") LocalDateTime end,
                                                      Pageable pageable);

    Page<OrderEntity> findByUserIdAndStatusOrderByIdDesc(Long userId, String status, Pageable pageable);

    Page<OrderEntity> findByUserIdAndStatusInOrderByIdDesc(Long userId, List<String> statuses, Pageable pageable);

    Page<OrderEntity> findByRefundStatusOrderByIdDesc(String refundStatus, Pageable pageable);

    long countByRefundStatus(String refundStatus);

    List<OrderEntity> findTop5ByOrderByIdDesc();

    /** 取餐码是否已被进行中的订单占用 */
    boolean existsByPickupCodeAndStatusIn(String pickupCode, List<String> statuses);

    /** 该用户是否已有未取消的订单用过此优惠券 */
    boolean existsByUserIdAndCouponCodeAndStatusNot(Long userId, String couponCode, String status);

    /** 该用户已用过的优惠券码（取消的订单不占用） */
    @Query("select distinct o.couponCode from OrderEntity o "
            + "where o.userId = :userId and o.couponCode is not null and o.status <> 'CANCELLED'")
    List<String> findUsedCouponCodes(@Param("userId") Long userId);

    long countByCreatedAtAfter(LocalDateTime start);

    long countByStatusIn(List<String> statuses);

    List<OrderEntity> findByStatusAndCreatedAtBefore(String status, LocalDateTime time);

    List<OrderEntity> findByCreatedAtAfter(LocalDateTime start);

    /** 今日营业额（已支付且未取消的订单） */
    @Query("select coalesce(sum(o.totalPrice), 0) from OrderEntity o where o.createdAt >= :start and o.status <> 'CANCELLED' and (o.payStatus is null or o.payStatus = 'PAID')")
    long sumRevenueSince(@Param("start") LocalDateTime start);
}
