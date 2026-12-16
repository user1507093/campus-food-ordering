package com.campus.order.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.campus.order.entity.Dish;

public interface DishRepository extends JpaRepository<Dish, Long> {

    List<Dish> findAllByOrderByIdAsc();

    Optional<Dish> findFirstByName(String name);

    long countByCategoryAndDeletedFalse(String category);

    long countByDeletedFalse();

    /** 原子扣库存并累加销量，库存不足时返回 0（并发安全） */
    @Modifying
    @Query("update Dish d set d.stock = coalesce(d.stock, 0) - :count, "
            + "d.sales = coalesce(d.sales, 0) + :count "
            + "where d.id = :id and coalesce(d.stock, 0) >= :count")
    int deductStock(@Param("id") Long id, @Param("count") int count);

    /** 取消订单回补库存并回退销量 */
    @Modifying
    @Query("update Dish d set d.stock = coalesce(d.stock, 0) + :count, "
            + "d.sales = case when coalesce(d.sales, 0) >= :count "
            + "then coalesce(d.sales, 0) - :count else 0 end "
            + "where d.id = :id")
    int restoreStock(@Param("id") Long id, @Param("count") int count);
}
