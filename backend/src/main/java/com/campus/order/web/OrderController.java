package com.campus.order.web;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.campus.order.entity.Account;
import com.campus.order.entity.AccountTransaction;
import com.campus.order.entity.Coupon;
import com.campus.order.entity.Dish;
import com.campus.order.entity.OrderEntity;
import com.campus.order.entity.OrderItem;
import com.campus.order.entity.User;
import com.campus.order.repository.AccountRepository;
import com.campus.order.repository.AccountTransactionRepository;
import com.campus.order.repository.CouponRepository;
import com.campus.order.repository.DishRepository;
import com.campus.order.repository.OrderRepository;
import com.campus.order.service.AuthService;
import com.campus.order.service.BusinessHoursService;
import com.campus.order.service.DishSpecService;
import com.campus.order.service.OrderRefundService;
import com.campus.order.web.dto.OrderRequest;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/**
 * 订单接口：下单（优惠券/扣库存）、支付、列表筛选、详情、状态流转、取消（退款/回补）
 */
@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private static final String DELIVERY = "DELIVERY";
    private static final String PICKUP = "PICKUP";
    private static final String PENDING_PAYMENT = "PENDING_PAYMENT";
    private static final List<String> KITCHEN_STATUSES = List.of("CREATED", "PREPARING", "READY");
    private static final List<String> ACTIVE_STATUSES = List.of("PENDING_PAYMENT", "CREATED", "PREPARING", "READY");
    private static final Set<String> STATUSES = Set.of(
            "PENDING_PAYMENT", "CREATED", "PREPARING", "READY", "COMPLETED", "CANCELLED");
    private static final Set<String> PAY_METHODS = Set.of("BALANCE", "CAMPUS_CARD");

    private final OrderRepository orderRepository;
    private final DishRepository dishRepository;
    private final CouponRepository couponRepository;
    private final AccountRepository accountRepository;
    private final AccountTransactionRepository transactionRepository;
    private final AuthService authService;
    private final DishSpecService dishSpecService;
    private final OrderRefundService orderRefundService;
    private final BusinessHoursService businessHoursService;

    public OrderController(OrderRepository orderRepository,
                           DishRepository dishRepository,
                           CouponRepository couponRepository,
                           AccountRepository accountRepository,
                           AccountTransactionRepository transactionRepository,
                           AuthService authService,
                           DishSpecService dishSpecService,
                           OrderRefundService orderRefundService,
                           BusinessHoursService businessHoursService) {
        this.orderRepository = orderRepository;
        this.dishRepository = dishRepository;
        this.couponRepository = couponRepository;
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.authService = authService;
        this.dishSpecService = dishSpecService;
        this.orderRefundService = orderRefundService;
        this.businessHoursService = businessHoursService;
    }

    /**
     * GET /api/orders 订单分页列表
     * group：ALL 全部 / ACTIVE 进行中（含待支付）/ KITCHEN 后厨待处理 / DONE 已完成 / CANCELLED 已取消
     */
    @GetMapping
    public Map<String, Object> list(HttpServletRequest request,
                                    @RequestParam(defaultValue = "ALL") String group,
                                    @RequestParam(defaultValue = "0") int page,
                                    @RequestParam(defaultValue = "10") int size,
                                    @RequestParam(required = false) String date) {
        User user = authService.requireUser(request);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(50, Math.max(1, size));
        Pageable pageable = PageRequest.of(safePage, safeSize);
        String safeGroup = group == null ? "ALL" : group.toUpperCase(Locale.ROOT);

        Page<OrderEntity> result;
        LocalDate day = null;
        if (date != null && date.matches("\\d{4}-\\d{2}-\\d{2}")) {
            try {
                day = LocalDate.parse(date);
            } catch (Exception ignored) {
                day = null;
            }
        }
        if (day != null) {
            result = orderRepository.findVisibleByUserIdAndCreatedAt(
                    user.getId(), day.atStartOfDay(), day.plusDays(1).atStartOfDay(), pageable);
        } else {
            result = switch (safeGroup) {
                case "ACTIVE" -> orderRepository.findVisibleByUserIdAndStatusIn(
                        user.getId(), ACTIVE_STATUSES, pageable);
                case "KITCHEN" -> orderRepository.findVisibleByUserIdAndStatusIn(
                        user.getId(), KITCHEN_STATUSES, pageable);
                case "DONE" -> orderRepository.findVisibleByUserIdAndStatus(
                        user.getId(), "COMPLETED", pageable);
                case "CANCELLED" -> orderRepository.findVisibleByUserIdAndStatus(
                        user.getId(), "CANCELLED", pageable);
                default -> orderRepository.findVisibleByUserId(user.getId(), pageable);
            };
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("content", result.getContent());
        body.put("page", result.getNumber());
        body.put("size", result.getSize());
        body.put("total", result.getTotalElements());
        body.put("hasNext", result.hasNext());
        return body;
    }

    /** GET /api/orders/{id} 订单详情（本人或商家） */
    @GetMapping("/{id}")
    public ResponseEntity<?> detail(HttpServletRequest request, @PathVariable Long id) {
        User user = authService.requireUser(request);
        OrderEntity order = orderRepository.findById(id).orElse(null);
        if (order == null) {
            return ResponseEntity.status(404).body(Map.of("message", "订单不存在"));
        }
        checkAccess(user, order);
        return ResponseEntity.ok(order);
    }

    /** POST /api/orders 提交订单：价格以数据库为准，优惠券校验后生成待支付订单 */
    @PostMapping
    @Transactional
    public ResponseEntity<?> create(HttpServletRequest httpRequest, @Valid @RequestBody OrderRequest request) {
        User user = authService.requireUser(httpRequest);
        if (!businessHoursService.isOpen()) {
            return ResponseEntity.badRequest().body(Map.of("message", businessHoursService.closedMessage()));
        }
        List<Long> dishIds = request.getItems().stream().map(OrderRequest.Item::getDishId).toList();
        Map<Long, Dish> dishMap = dishRepository.findAllById(dishIds).stream()
                .collect(Collectors.toMap(Dish::getId, Function.identity()));

        List<OrderItem> items = new ArrayList<>();
        Map<Long, Integer> countByDish = new LinkedHashMap<>();
        int totalCount = 0;
        int totalPrice = 0;

        for (OrderRequest.Item item : request.getItems()) {
            Dish dish = dishMap.get(item.getDishId());
            if (dish == null) {
                return ResponseEntity.badRequest().body(Map.of("message", "菜品不存在: " + item.getDishId()));
            }
            if (Boolean.FALSE.equals(dish.getActive())) {
                return ResponseEntity.badRequest().body(Map.of("message", dish.getName() + "已下架"));
            }
            if (Boolean.TRUE.equals(dish.getDeleted())) {
                return ResponseEntity.badRequest().body(Map.of("message", dish.getName() + "已下架"));
            }
            if (!dishSpecService.isSupplyAvailable(dish)) {
                return ResponseEntity.badRequest().body(Map.of("message",
                        dish.getName() + "当前不在供应时段（" + dishSpecService.supplyText(dish) + "）"));
            }

            DishSpecService.Spec spec = dishSpecService.resolve(dish, item.getSpecKey());
            OrderItem orderItem = new OrderItem(dish.getId(), dish.getName(), spec.price(), item.getCount(),
                    spec.key(), spec.text());
            orderItem.setPhoto(dish.getPhoto());
            items.add(orderItem);
            countByDish.merge(dish.getId(), item.getCount(), Integer::sum);
            totalCount += item.getCount();
            totalPrice += spec.price() * item.getCount();
        }

        for (Map.Entry<Long, Integer> entry : countByDish.entrySet()) {
            Dish dish = dishMap.get(entry.getKey());
            int count = entry.getValue();
            Integer limit = dish.getLimitPerOrder();
            if (limit != null && count > limit) {
                return ResponseEntity.badRequest()
                        .body(Map.of("message", dish.getName() + "每单限购 " + limit + " 份"));
            }
            int stock = dish.getStock() == null ? 0 : dish.getStock();
            if (stock < count) {
                return ResponseEntity.badRequest()
                        .body(Map.of("message", dish.getName() + "库存不足，仅剩 " + stock + " 份"));
            }
        }

        // 优惠券校验（演示期全局券）
        int discount = 0;
        String couponCode = request.getCouponCode() == null ? null : request.getCouponCode().trim().toUpperCase(Locale.ROOT);
        if (couponCode != null && !couponCode.isEmpty()) {
            Coupon coupon = couponRepository.findByCodeAndEnabledTrue(couponCode).orElse(null);
            if (coupon == null) {
                return ResponseEntity.badRequest().body(Map.of("message", "优惠券不存在或已失效"));
            }
            if (coupon.getExpireAt() != null && coupon.getExpireAt().isBefore(LocalDate.now())) {
                return ResponseEntity.badRequest().body(Map.of("message", "优惠券已过期，请重新选择"));
            }
            if (totalPrice < coupon.getThreshold()) {
                return ResponseEntity.badRequest()
                        .body(Map.of("message", "未达到优惠券使用门槛（满 " + coupon.getThreshold() + " 元可用）"));
            }
            if (orderRepository.existsByUserIdAndCouponCodeAndStatusNot(user.getId(), couponCode, "CANCELLED")) {
                return ResponseEntity.badRequest()
                        .body(Map.of("message", "该优惠券已使用过，不能重复使用"));
            }
            discount = coupon.getAmount();
        }
        int payable = Math.max(0, totalPrice - discount);

        // 预约取餐时间先校验，避免扣减库存后才失败导致库存泄漏
        String pickupTimeValue = null;
        if (PICKUP.equalsIgnoreCase(request.getPickupType())) {
            String pickupTime = request.getPickupTime() == null ? "" : request.getPickupTime().trim();
            if (!pickupTime.isEmpty()) {
                String timeError = validatePickupTime(pickupTime);
                if (timeError != null) {
                    return ResponseEntity.badRequest().body(Map.of("message", timeError));
                }
                pickupTimeValue = pickupTime;
            }
        }

        // 原子扣库存：并发下只有库存足够的那一单能成功
        for (Map.Entry<Long, Integer> entry : countByDish.entrySet()) {
            int updated = dishRepository.deductStock(entry.getKey(), entry.getValue());
            if (updated == 0) {
                Dish dish = dishMap.get(entry.getKey());
                throw new ApiException(400, dish.getName() + "库存不足，请刷新后重试");
            }
        }

        String pickupType = PICKUP.equalsIgnoreCase(request.getPickupType()) ? PICKUP : DELIVERY;

        OrderEntity order = new OrderEntity();
        order.setUserId(user.getId());
        order.setOrderNo(generateOrderNo());
        order.setPickupCode(generatePickupCode());
        order.setPickupType(pickupType);
        order.setRemark(request.getRemark());
        order.setCouponCode(couponCode == null || couponCode.isEmpty() ? null : couponCode);
        order.setDiscount(discount);
        order.setTotalCount(totalCount);
        order.setTotalPrice(payable);
        if (PICKUP.equals(pickupType)) {
            order.setAddress("第一食堂自取窗口");
        } else {
            order.setAddress(request.getAddress() == null ? "一号宿舍楼下" : request.getAddress());
            String contactName = request.getContactName() == null ? "" : request.getContactName().trim();
            if (!contactName.isEmpty()) {
                order.setContactName(contactName.substring(0, Math.min(contactName.length(), 20)));
            }
            String contactPhone = request.getContactPhone() == null ? "" : request.getContactPhone().trim();
            if (!contactPhone.isEmpty()) {
                order.setContactPhone(contactPhone.substring(0, Math.min(contactPhone.length(), 20)));
            }
        }
        order.setTableware(request.getTableware() != null && request.getTableware() == 0 ? 0 : 1);

        if (pickupTimeValue != null) {
            order.setPickupTime(pickupTimeValue);
        }

        order.setStatus(PENDING_PAYMENT);
        order.setPayStatus("UNPAID");
        order.setCreatedAt(LocalDateTime.now());
        order.setItems(items);

        OrderEntity saved = orderRepository.save(order);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", saved.getId());
        body.put("orderNo", saved.getOrderNo());
        body.put("pickupCode", saved.getPickupCode());
        body.put("totalCount", saved.getTotalCount());
        body.put("totalPrice", saved.getTotalPrice());
        body.put("discount", saved.getDiscount());
        body.put("couponCode", saved.getCouponCode());
        body.put("status", saved.getStatus());
        body.put("payStatus", saved.getPayStatus());
        body.put("pickupType", saved.getPickupType());
        return ResponseEntity.ok(body);
    }

    /** POST /api/orders/{id}/pay 模拟支付（余额 / 校园卡） */
    @PostMapping("/{id}/pay")
    @Transactional
    public ResponseEntity<?> pay(HttpServletRequest request,
                                 @PathVariable Long id,
                                 @RequestBody(required = false) Map<String, String> body) {
        String method = body == null ? null : body.get("method");
        method = method == null ? "" : method.trim().toUpperCase(Locale.ROOT);
        if (!PAY_METHODS.contains(method)) {
            return ResponseEntity.badRequest().body(Map.of("message", "支付方式不合法"));
        }

        User user = authService.requireUser(request);
        OrderEntity order = orderRepository.findById(id).orElse(null);
        if (order == null) {
            return ResponseEntity.status(404).body(Map.of("message", "订单不存在"));
        }
        checkOwner(user, order);
        if (!PENDING_PAYMENT.equals(order.getStatus())) {
            return ResponseEntity.badRequest().body(Map.of("message", "订单当前不可支付"));
        }

        Account account = accountRepository.findByUserId(user.getId()).orElseGet(() -> {
            Account created = new Account();
            created.setId(System.currentTimeMillis() * 1000 + ThreadLocalRandom.current().nextInt(1000));
            created.setUserId(user.getId());
            created.setBalance(100);
            created.setCampusCard(200);
            created.setPoints(0);
            return accountRepository.save(created);
        });

        int amount = order.getTotalPrice();
        if ("BALANCE".equals(method)) {
            int balance = account.getBalance() == null ? 0 : account.getBalance();
            if (balance < amount) {
                return ResponseEntity.badRequest().body(Map.of("message", "余额不足，当前余额 ¥" + balance));
            }
            account.setBalance(balance - amount);
        } else {
            int card = account.getCampusCard() == null ? 0 : account.getCampusCard();
            if (card < amount) {
                return ResponseEntity.badRequest().body(Map.of("message", "校园卡余额不足，当前余额 ¥" + card));
            }
            account.setCampusCard(card - amount);
        }
        account.setPoints((account.getPoints() == null ? 0 : account.getPoints()) + amount);
        accountRepository.save(account);

        order.setPayStatus("PAID");
        order.setPayMethod(method);
        order.setPaidAt(LocalDateTime.now());
        order.setStatus("CREATED");
        orderRepository.save(order);

        AccountTransaction tx = new AccountTransaction();
        tx.setUserId(user.getId());
        tx.setType("PAYMENT");
        tx.setChannel(method);
        tx.setAmount(-amount);
        tx.setBalanceAfter("BALANCE".equals(method) ? account.getBalance() : account.getCampusCard());
        tx.setNote("订单 " + order.getOrderNo() + " 支付");
        transactionRepository.save(tx);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", order.getId());
        result.put("status", order.getStatus());
        result.put("payStatus", order.getPayStatus());
        result.put("payMethod", order.getPayMethod());
        result.put("balance", account.getBalance());
        result.put("campusCard", account.getCampusCard());
        result.put("points", account.getPoints());
        return ResponseEntity.ok(result);
    }

    /**
     * POST /api/orders/{id}/status 商家推进订单状态
     * 未支付订单不可接单；只允许 CREATED→PREPARING→READY→COMPLETED 相邻流转
     */
    @PostMapping("/{id}/status")
    @Transactional
    public ResponseEntity<?> updateStatus(HttpServletRequest httpRequest,
                                          @PathVariable Long id,
                                          @RequestBody Map<String, String> body) {
        authService.requireAdmin(httpRequest);
        String next = body.get("status");
        if (next == null || !STATUSES.contains(next)) {
            return ResponseEntity.badRequest().body(Map.of("message", "订单状态不合法"));
        }
        OrderEntity order = orderRepository.findById(id).orElse(null);
        if (order == null) {
            return ResponseEntity.status(404).body(Map.of("message", "订单不存在"));
        }
        if ("REQUESTED".equals(order.getRefundStatus())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "顾客已申请退款，请先处理退款"));
        }
        if (PENDING_PAYMENT.equals(order.getStatus())
                || (order.getPayStatus() != null && !"PAID".equals(order.getPayStatus()))) {
            return ResponseEntity.badRequest().body(Map.of("message", "订单未支付，不能接单"));
        }

        String current = order.getStatus();
        boolean allowed = switch (current) {
            case "CREATED" -> "PREPARING".equals(next);
            case "PREPARING" -> "READY".equals(next);
            case "READY" -> "COMPLETED".equals(next);
            default -> false;
        };
        if (!allowed) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "订单状态不可从 " + current + " 变更为 " + next));
        }

        order.setStatus(next);
        orderRepository.save(order);
        return ResponseEntity.ok(Map.of("id", order.getId(), "status", order.getStatus()));
    }

    /** POST /api/orders/{id}/refund 顾客申请退款（已支付且尚未完成） */
    @PostMapping("/{id}/refund")
    @Transactional
    public ResponseEntity<?> requestRefund(HttpServletRequest request,
                                           @PathVariable Long id,
                                           @RequestBody(required = false) Map<String, String> body) {
        User user = authService.requireUser(request);
        OrderEntity order = orderRepository.findById(id).orElse(null);
        if (order == null) {
            return ResponseEntity.status(404).body(Map.of("message", "订单不存在"));
        }
        checkOwner(user, order);

        boolean paid = order.getPayStatus() == null || "PAID".equals(order.getPayStatus());
        if (!paid) {
            return ResponseEntity.badRequest().body(Map.of("message", "当前订单未支付，无需申请退款"));
        }
        if (!List.of("CREATED", "PREPARING", "READY").contains(order.getStatus())) {
            return ResponseEntity.badRequest().body(Map.of("message", "当前状态不能申请退款"));
        }
        if ("REQUESTED".equals(order.getRefundStatus())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "退款申请已提交，请等待商家处理"));
        }
        if ("APPROVED".equals(order.getRefundStatus())) {
            return ResponseEntity.badRequest().body(Map.of("message", "该订单已退款"));
        }

        String reason = body == null ? "" : body.getOrDefault("reason", "").trim();
        if (reason.length() > 100) {
            reason = reason.substring(0, 100);
        }
        order.setRefundStatus("REQUESTED");
        order.setRefundReason(reason.isEmpty() ? "顾客申请退款" : reason);
        order.setRefundReply(null);
        order.setRefundAt(LocalDateTime.now());
        orderRepository.save(order);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", order.getId());
        result.put("refundStatus", order.getRefundStatus());
        result.put("message", "退款申请已提交，等待商家处理");
        return ResponseEntity.ok(result);
    }

    /** PATCH /api/orders/{id}/info 待支付订单可修改取餐方式、配送地址与备注 */
    @PatchMapping("/{id}/info")
    @Transactional
    public ResponseEntity<?> updateInfo(HttpServletRequest request,
                                        @PathVariable Long id,
                                        @RequestBody Map<String, String> body) {
        User user = authService.requireUser(request);
        OrderEntity order = orderRepository.findById(id).orElse(null);
        if (order == null) {
            return ResponseEntity.status(404).body(Map.of("message", "订单不存在"));
        }
        checkOwner(user, order);
        if (!PENDING_PAYMENT.equals(order.getStatus())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "订单已支付，如需修改请取消后重新下单"));
        }

        String pickupType = body.get("pickupType");
        if (pickupType != null && !pickupType.isBlank()) {
            String type = PICKUP.equalsIgnoreCase(pickupType) ? PICKUP : DELIVERY;
            order.setPickupType(type);
            if (PICKUP.equals(type)) {
                order.setAddress("第一食堂自取窗口");
            }
        }

        String address = body.get("address");
        if (address != null && DELIVERY.equals(order.getPickupType())) {
            String value = address.trim();
            if (value.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("message", "请选择配送地址"));
            }
            if (value.length() > 100) {
                return ResponseEntity.badRequest().body(Map.of("message", "地址不能超过 100 字"));
            }
            order.setAddress(value);
        }

        String remark = body.get("remark");
        if (remark != null) {
            String value = remark.trim();
            if (value.length() > 200) {
                return ResponseEntity.badRequest().body(Map.of("message", "备注不能超过 200 字"));
            }
            order.setRemark(value);
        }

        String contactName = body.get("contactName");
        if (contactName != null) {
            String value = contactName.trim();
            if (value.length() > 20) {
                return ResponseEntity.badRequest().body(Map.of("message", "联系人不能超过 20 字"));
            }
            order.setContactName(value.isEmpty() ? null : value);
        }

        String contactPhone = body.get("contactPhone");
        if (contactPhone != null) {
            String value = contactPhone.trim();
            if (!value.isEmpty() && !value.matches("1\\d{10}")) {
                return ResponseEntity.badRequest().body(Map.of("message", "手机号格式不正确"));
            }
            order.setContactPhone(value.isEmpty() ? null : value);
        }

        String tableware = body.get("tableware");
        if (tableware != null) {
            order.setTableware("0".equals(tableware) ? 0 : 1);
        }

        String pickupTime = body.get("pickupTime");
        if (pickupTime != null) {
            String value = pickupTime.trim();
            if (value.isEmpty()) {
                order.setPickupTime(null);
            } else {
                if (!PICKUP.equals(order.getPickupType())) {
                    return ResponseEntity.badRequest().body(Map.of("message", "仅自取订单可预约取餐时间"));
                }
                String error = validatePickupTime(value);
                if (error != null) {
                    return ResponseEntity.badRequest().body(Map.of("message", error));
                }
                order.setPickupTime(value);
            }
        }

        orderRepository.save(order);
        return ResponseEntity.ok(order);
    }

    /** POST /api/orders/{id}/cancel 取消订单（待支付/已提交可取消，已支付原路退款） */
    @PostMapping("/{id}/cancel")
    @Transactional
    public ResponseEntity<?> cancel(HttpServletRequest request, @PathVariable Long id) {
        User user = authService.requireUser(request);
        OrderEntity order = orderRepository.findById(id).orElse(null);
        if (order == null) {
            return ResponseEntity.status(404).body(Map.of("message", "订单不存在"));
        }
        checkAccess(user, order);
        if (!PENDING_PAYMENT.equals(order.getStatus()) && !"CREATED".equals(order.getStatus())) {
            return ResponseEntity.badRequest().body(Map.of("message", "当前状态不可取消"));
        }

        int refunded = orderRefundService.cancelAndRefund(order, null);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", order.getId());
        result.put("status", order.getStatus());
        result.put("payStatus", order.getPayStatus());
        result.put("refunded", refunded);
        return ResponseEntity.ok(result);
    }

    /** 校验预约取餐时间：HH:mm、至少 10 分钟后、营业时段内 */
    private String validatePickupTime(String value) {
        if (!value.matches("\\d{2}:\\d{2}")) {
            return "取餐时间格式不正确";
        }
        LocalTime time;
        try {
            time = LocalTime.parse(value);
        } catch (Exception e) {
            return "取餐时间格式不正确";
        }
        if (time.isBefore(LocalTime.now().plusMinutes(10))) {
            return "预约取餐需至少 10 分钟后";
        }
        if (!businessHoursService.isWithin(time)) {
            return "预约取餐需在营业时间 " + businessHoursService.openText() + "-"
                    + businessHoursService.closeText() + " 内";
        }
        return null;
    }

    /** DELETE /api/orders/{id} 顾客删除已结束订单（软删除，商家数据保留） */
    @DeleteMapping("/{id}")
    @Transactional
    public ResponseEntity<?> deleteOrder(HttpServletRequest request, @PathVariable Long id) {
        User user = authService.requireUser(request);
        OrderEntity order = orderRepository.findById(id).orElse(null);
        if (order == null) {
            return ResponseEntity.status(404).body(Map.of("message", "订单不存在"));
        }
        checkOwner(user, order);
        if (!List.of("COMPLETED", "CANCELLED").contains(order.getStatus())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "进行中的订单不能删除，请先完成或取消"));
        }
        order.setUserDeleted(true);
        orderRepository.save(order);
        return ResponseEntity.ok(Map.of("id", id, "deleted", true));
    }

    /** POST /api/orders/clear-finished 一键清理本人已结束订单 */
    @PostMapping("/clear-finished")
    @Transactional
    public ResponseEntity<?> clearFinished(HttpServletRequest request) {
        User user = authService.requireUser(request);
        List<OrderEntity> visible = orderRepository
                .findVisibleByUserIdAndStatusIn(user.getId(),
                        List.of("COMPLETED", "CANCELLED"), PageRequest.of(0, 500))
                .getContent();
        for (OrderEntity order : visible) {
            order.setUserDeleted(true);
        }
        orderRepository.saveAll(visible);
        return ResponseEntity.ok(Map.of("cleared", visible.size()));
    }

    /** 业务单号：CO + 时间戳 + 3 位随机数 */
    private String generateOrderNo() {
        String time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
        return "CO" + time + String.format("%03d", ThreadLocalRandom.current().nextInt(1000));
    }

    /** 4 位取餐码：避免与进行中的订单重复 */
    private String generatePickupCode() {
        for (int i = 0; i < 30; i++) {
            String code = String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
            if (!orderRepository.existsByPickupCodeAndStatusIn(code, ACTIVE_STATUSES)) {
                return code;
            }
        }
        return String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
    }

    /** 管理员可访问全部订单，顾客只能访问自己的订单 */
    private void checkAccess(User user, OrderEntity order) {
        if ("ADMIN".equals(user.getRole())) {
            return;
        }
        if (order.getUserId() == null || !order.getUserId().equals(user.getId())) {
            throw new ApiException(403, "无权访问该订单");
        }
    }

    /** 支付等操作只允许订单本人 */
    private void checkOwner(User user, OrderEntity order) {
        if (order.getUserId() == null || !order.getUserId().equals(user.getId())) {
            throw new ApiException(403, "无权操作该订单");
        }
    }
}
