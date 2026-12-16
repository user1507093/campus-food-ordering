package com.campus.order.service;

import java.time.LocalDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.campus.order.entity.Account;
import com.campus.order.entity.AccountTransaction;
import com.campus.order.entity.OrderEntity;
import com.campus.order.entity.OrderItem;
import com.campus.order.repository.AccountRepository;
import com.campus.order.repository.AccountTransactionRepository;
import com.campus.order.repository.DishRepository;
import com.campus.order.repository.OrderRepository;
import com.campus.order.web.ApiException;

/**
 * 订单取消与退款：回补库存、原路退回账户、扣回积分
 */
@Service
public class OrderRefundService {

    private final OrderRepository orderRepository;
    private final DishRepository dishRepository;
    private final AccountRepository accountRepository;
    private final AccountTransactionRepository transactionRepository;

    public OrderRefundService(OrderRepository orderRepository,
                              DishRepository dishRepository,
                              AccountRepository accountRepository,
                              AccountTransactionRepository transactionRepository) {
        this.orderRepository = orderRepository;
        this.dishRepository = dishRepository;
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
    }

    /**
     * 取消订单并退款。已支付订单按支付方式退回余额/校园卡，同时扣回积分。
     *
     * @param reply 商家同意退款时的回复，直接取消可传 null
     * @return 实际退回金额
     */
    @Transactional
    public int cancelAndRefund(OrderEntity order, String reply) {
        if ("CANCELLED".equals(order.getStatus())) {
            throw new ApiException(400, "订单已取消，无需重复操作");
        }

        for (OrderItem item : order.getItems()) {
            dishRepository.restoreStock(item.getDishId(), item.getCount());
        }

        int refunded = 0;
        if ("PAID".equals(order.getPayStatus())) {
            Account account = order.getUserId() == null ? null
                    : accountRepository.findByUserId(order.getUserId()).orElse(null);
            if (account != null) {
                int amount = order.getTotalPrice() == null ? 0 : order.getTotalPrice();
                if ("CAMPUS_CARD".equals(order.getPayMethod())) {
                    account.setCampusCard(
                            (account.getCampusCard() == null ? 0 : account.getCampusCard()) + amount);
                } else {
                    account.setBalance((account.getBalance() == null ? 0 : account.getBalance()) + amount);
                }
                account.setPoints(Math.max(0,
                        (account.getPoints() == null ? 0 : account.getPoints()) - amount));
                accountRepository.save(account);
                refunded = amount;

                AccountTransaction tx = new AccountTransaction();
                tx.setUserId(order.getUserId());
                tx.setType("REFUND");
                tx.setChannel("CAMPUS_CARD".equals(order.getPayMethod()) ? "CAMPUS_CARD" : "BALANCE");
                tx.setAmount(amount);
                tx.setBalanceAfter("CAMPUS_CARD".equals(order.getPayMethod())
                        ? account.getCampusCard() : account.getBalance());
                tx.setNote("订单 " + order.getOrderNo() + " 退款");
                transactionRepository.save(tx);
            }
            order.setPayStatus("REFUNDED");
        }

        order.setStatus("CANCELLED");
        if ("REQUESTED".equals(order.getRefundStatus())) {
            order.setRefundStatus("APPROVED");
            order.setRefundReply(reply == null || reply.isBlank() ? "商家已同意退款" : reply);
            order.setRefundAt(LocalDateTime.now());
        }
        orderRepository.save(order);
        return refunded;
    }
}
