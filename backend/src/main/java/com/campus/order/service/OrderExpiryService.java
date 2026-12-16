package com.campus.order.service;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.campus.order.entity.OrderEntity;
import com.campus.order.entity.OrderItem;
import com.campus.order.repository.DishRepository;
import com.campus.order.repository.OrderRepository;

/**
 * 待支付订单超时取消：定时扫描 + 商家端手动触发（便于课堂演示）
 */
@Service
public class OrderExpiryService {

    private final OrderRepository orderRepository;
    private final DishRepository dishRepository;
    private final long timeoutMinutes;

    public OrderExpiryService(OrderRepository orderRepository,
                              DishRepository dishRepository,
                              @Value("${order.pay-timeout-minutes:15}") long timeoutMinutes) {
        this.orderRepository = orderRepository;
        this.dishRepository = dishRepository;
        this.timeoutMinutes = timeoutMinutes;
    }

    @Scheduled(fixedDelay = 30000)
    @Transactional
    public void scheduledExpire() {
        doExpire();
    }

    /** 立即执行一次超时取消，返回取消数量 */
    @Transactional
    public int expireNow() {
        return doExpire();
    }

    private int doExpire() {
        LocalDateTime deadline = LocalDateTime.now().minusMinutes(timeoutMinutes);
        List<OrderEntity> expired = orderRepository.findByStatusAndCreatedAtBefore("PENDING_PAYMENT", deadline);
        for (OrderEntity order : expired) {
            for (OrderItem item : order.getItems()) {
                dishRepository.restoreStock(item.getDishId(), item.getCount());
            }
            order.setStatus("CANCELLED");
            orderRepository.save(order);
        }
        return expired.size();
    }
}
