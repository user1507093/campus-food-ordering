package com.campus.order.web;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.campus.order.entity.Account;
import com.campus.order.entity.AccountTransaction;
import com.campus.order.entity.Coupon;
import com.campus.order.entity.User;
import com.campus.order.repository.AccountRepository;
import com.campus.order.repository.AccountTransactionRepository;
import com.campus.order.repository.CouponRepository;
import com.campus.order.repository.OrderRepository;
import com.campus.order.service.AuthService;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 当前用户账户、账户流水与优惠券接口
 */
@RestController
@RequestMapping("/api")
public class AccountController {

    private final CouponRepository couponRepository;
    private final OrderRepository orderRepository;
    private final AccountRepository accountRepository;
    private final AccountTransactionRepository transactionRepository;
    private final AuthService authService;

    public AccountController(CouponRepository couponRepository,
                             OrderRepository orderRepository,
                             AccountRepository accountRepository,
                             AccountTransactionRepository transactionRepository,
                             AuthService authService) {
        this.couponRepository = couponRepository;
        this.orderRepository = orderRepository;
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.authService = authService;
    }

    /** GET /api/account 当前用户余额与积分 */
    @GetMapping("/account")
    public Map<String, Object> account(HttpServletRequest request) {
        User user = authService.requireUser(request);
        return authService.accountView(user.getId());
    }

    /** GET /api/account/transactions 最近 20 条账户流水 */
    @GetMapping("/account/transactions")
    public Map<String, Object> transactions(HttpServletRequest request) {
        User user = authService.requireUser(request);
        List<AccountTransaction> items = transactionRepository.findTop20ByUserIdOrderByIdDesc(user.getId());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("items", items);
        body.put("account", authService.accountView(user.getId()));
        return body;
    }

    /** POST /api/account/recharge 模拟充值（余额或校园卡，单次 1~500 元） */
    @PostMapping("/account/recharge")
    @Transactional
    public ResponseEntity<?> recharge(HttpServletRequest request,
                                      @RequestBody(required = false) Map<String, Object> body) {
        User user = authService.requireUser(request);
        int amount;
        try {
            amount = Integer.parseInt(String.valueOf(body == null ? null : body.get("amount")));
        } catch (NumberFormatException e) {
            return ResponseEntity.badRequest().body(Map.of("message", "请输入充值金额"));
        }
        if (amount < 1 || amount > 500) {
            return ResponseEntity.badRequest().body(Map.of("message", "单次充值 1~500 元"));
        }
        String channel = "CAMPUS_CARD".equalsIgnoreCase(String.valueOf(body.get("channel")))
                ? "CAMPUS_CARD" : "BALANCE";

        // 复用 accountView 的懒创建逻辑，保证账户一定存在
        authService.accountView(user.getId());
        Account account = accountRepository.findByUserId(user.getId()).orElseThrow();
        int balanceAfter;
        if ("CAMPUS_CARD".equals(channel)) {
            balanceAfter = (account.getCampusCard() == null ? 0 : account.getCampusCard()) + amount;
            account.setCampusCard(balanceAfter);
        } else {
            balanceAfter = (account.getBalance() == null ? 0 : account.getBalance()) + amount;
            account.setBalance(balanceAfter);
        }
        accountRepository.save(account);

        AccountTransaction tx = new AccountTransaction();
        tx.setUserId(user.getId());
        tx.setType("RECHARGE");
        tx.setChannel(channel);
        tx.setAmount(amount);
        tx.setBalanceAfter(balanceAfter);
        tx.setNote(("CAMPUS_CARD".equals(channel) ? "校园卡" : "余额") + "充值 " + amount + " 元");
        transactionRepository.save(tx);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("account", authService.accountView(user.getId()));
        result.put("transaction", tx);
        return ResponseEntity.ok(result);
    }

    /** GET /api/coupons 可用优惠券（公开） */
    @GetMapping("/coupons")
    public List<Coupon> coupons() {
        return couponRepository.findAllByEnabledTrueOrderByThresholdAsc();
    }

    /** GET /api/coupons/used 当前用户已使用的优惠券码（取消的订单不占用） */
    @GetMapping("/coupons/used")
    public Map<String, Object> usedCoupons(HttpServletRequest request) {
        User user = authService.requireUser(request);
        return Map.of("codes", orderRepository.findUsedCouponCodes(user.getId()));
    }
}
