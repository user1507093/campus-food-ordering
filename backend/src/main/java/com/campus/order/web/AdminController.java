package com.campus.order.web;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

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

import com.campus.order.entity.Dish;
import com.campus.order.entity.OrderEntity;
import com.campus.order.entity.OrderItem;
import com.campus.order.repository.CategoryRepository;
import com.campus.order.repository.DishRepository;
import com.campus.order.repository.OrderRepository;
import com.campus.order.service.AuthService;
import com.campus.order.service.DishSpecService;
import com.campus.order.service.OrderExpiryService;
import com.campus.order.service.OrderRefundService;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 商家后台接口：订单、经营看板、菜品增删改、超时订单清理（需要 ADMIN 角色）
 */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private static final List<String> ACTIVE_STATUSES = List.of(
            "PENDING_PAYMENT", "CREATED", "PREPARING", "READY");
    private static final List<String> KITCHEN_STATUSES = List.of("CREATED", "PREPARING", "READY");

    private final OrderRepository orderRepository;
    private final DishRepository dishRepository;
    private final CategoryRepository categoryRepository;
    private final OrderExpiryService orderExpiryService;
    private final AuthService authService;
    private final DishSpecService dishSpecService;
    private final OrderRefundService orderRefundService;

    public AdminController(OrderRepository orderRepository,
                           DishRepository dishRepository,
                           CategoryRepository categoryRepository,
                           OrderExpiryService orderExpiryService,
                           AuthService authService,
                           DishSpecService dishSpecService,
                           OrderRefundService orderRefundService) {
        this.orderRepository = orderRepository;
        this.dishRepository = dishRepository;
        this.categoryRepository = categoryRepository;
        this.orderExpiryService = orderExpiryService;
        this.authService = authService;
        this.dishSpecService = dishSpecService;
        this.orderRefundService = orderRefundService;
    }

    /** GET /api/admin/orders 全部订单分页（含所有用户） */
    @GetMapping("/orders")
    public Map<String, Object> orders(HttpServletRequest request,
                                      @RequestParam(defaultValue = "ALL") String group,
                                      @RequestParam(defaultValue = "0") int page,
                                      @RequestParam(defaultValue = "50") int size) {
        authService.requireAdmin(request);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(100, Math.max(1, size));
        Pageable pageable = PageRequest.of(safePage, safeSize);
        String safeGroup = group == null ? "ALL" : group.toUpperCase(Locale.ROOT);

        Page<OrderEntity> result = switch (safeGroup) {
            case "ACTIVE" -> orderRepository.findByStatusInOrderByIdDesc(ACTIVE_STATUSES, pageable);
            case "KITCHEN" -> orderRepository.findByStatusInOrderByIdDesc(KITCHEN_STATUSES, pageable);
            case "REFUND" -> orderRepository.findByRefundStatusOrderByIdDesc("REQUESTED", pageable);
            case "DONE" -> orderRepository.findByStatusOrderByIdDesc("COMPLETED", pageable);
            case "CANCELLED" -> orderRepository.findByStatusOrderByIdDesc("CANCELLED", pageable);
            default -> orderRepository.findAllByOrderByIdDesc(pageable);
        };

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("content", result.getContent());
        body.put("page", result.getNumber());
        body.put("size", result.getSize());
        body.put("total", result.getTotalElements());
        body.put("hasNext", result.hasNext());
        return body;
    }

    /** GET /api/admin/stats 经营看板：今日指标、近 7 日趋势、状态/分类/时段分布 */
    @GetMapping("/stats")
    public Map<String, Object> stats(HttpServletRequest request) {
        authService.requireAdmin(request);
        LocalDate today = LocalDate.now();
        LocalDateTime start = today.atStartOfDay();
        List<Dish> dishes = dishRepository.findAllByOrderByIdAsc().stream()
                .filter(dish -> !Boolean.TRUE.equals(dish.getDeleted()))
                .toList();
        long onSale = dishes.stream()
                .filter(dish -> !Boolean.FALSE.equals(dish.getActive()))
                .filter(dish -> dish.getStock() != null && dish.getStock() > 0)
                .count();

        Map<Long, String> dishCategories = new HashMap<>();
        for (Dish dish : dishes) {
            dishCategories.put(dish.getId(), dish.getCategory());
        }

        List<OrderEntity> todayOrders = orderRepository.findByCreatedAtAfter(start);
        int revenue = 0;
        int paidCount = 0;
        int completed = 0;
        int cancelled = 0;
        int[] hourly = new int[24];
        Map<String, Integer> statusCounts = new LinkedHashMap<>();
        for (String status : List.of(
                "PENDING_PAYMENT", "CREATED", "PREPARING", "READY", "COMPLETED", "CANCELLED")) {
            statusCounts.put(status, 0);
        }
        Map<String, Integer> topDishMap = new HashMap<>();
        Map<String, Integer> categoryMap = new HashMap<>();

        for (OrderEntity order : todayOrders) {
            if (order.getCreatedAt() != null) {
                hourly[order.getCreatedAt().getHour()]++;
            }
            statusCounts.merge(order.getStatus(), 1, Integer::sum);
            if ("CANCELLED".equals(order.getStatus())) {
                cancelled++;
                continue;
            }
            if (order.getPayStatus() == null || "PAID".equals(order.getPayStatus())) {
                revenue += order.getTotalPrice() == null ? 0 : order.getTotalPrice();
                paidCount++;
            }
            if ("COMPLETED".equals(order.getStatus())) {
                completed++;
            }
            if (order.getItems() != null) {
                for (OrderItem item : order.getItems()) {
                    topDishMap.merge(item.getName(), item.getCount(), Integer::sum);
                    categoryMap.merge(
                            dishCategories.getOrDefault(item.getDishId(), "other"),
                            item.getCount(), Integer::sum);
                }
            }
        }

        List<Map<String, Object>> topDishes = new ArrayList<>();
        topDishMap.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(5)
                .forEach(entry -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("name", entry.getKey());
                    item.put("count", entry.getValue());
                    topDishes.add(item);
                });

        List<Map<String, Object>> categorySales = new ArrayList<>();
        categoryMap.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .forEach(entry -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("category", entry.getKey());
                    item.put("count", entry.getValue());
                    categorySales.add(item);
                });

        // 近 7 日营业额与订单量
        LocalDateTime weekStart = today.minusDays(6).atStartOfDay();
        List<OrderEntity> weekOrders = orderRepository.findByCreatedAtAfter(weekStart);
        Map<LocalDate, int[]> dayStats = new HashMap<>();
        for (int i = 0; i < 7; i++) {
            dayStats.put(today.minusDays(i), new int[2]);
        }
        for (OrderEntity order : weekOrders) {
            if (order.getCreatedAt() == null) {
                continue;
            }
            int[] day = dayStats.get(order.getCreatedAt().toLocalDate());
            if (day == null) {
                continue;
            }
            day[0]++;
            if (!"CANCELLED".equals(order.getStatus())
                    && (order.getPayStatus() == null || "PAID".equals(order.getPayStatus()))) {
                day[1] += order.getTotalPrice() == null ? 0 : order.getTotalPrice();
            }
        }
        DateTimeFormatter labelFormat = DateTimeFormatter.ofPattern("MM-dd");
        List<Map<String, Object>> trend = new ArrayList<>();
        for (int i = 6; i >= 0; i--) {
            LocalDate date = today.minusDays(i);
            int[] day = dayStats.get(date);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("date", date.toString());
            item.put("label", date.format(labelFormat));
            item.put("orders", day[0]);
            item.put("revenue", day[1]);
            trend.add(item);
        }

        List<Map<String, Object>> hourlyOrders = new ArrayList<>();
        for (int hour = 8; hour <= 21; hour++) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("hour", String.format("%02d:00", hour));
            item.put("count", hourly[hour]);
            hourlyOrders.add(item);
        }

        List<Map<String, Object>> lowStock = dishes.stream()
                .filter(dish -> !Boolean.FALSE.equals(dish.getActive()))
                .filter(dish -> dish.getStock() != null && dish.getStock() <= 5)
                .sorted((a, b) -> Integer.compare(a.getStock(), b.getStock()))
                .limit(6)
                .map(dish -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("id", dish.getId());
                    item.put("name", dish.getName());
                    item.put("stock", dish.getStock());
                    return item;
                })
                .toList();

        List<Map<String, Object>> recentOrders = new ArrayList<>();
        for (OrderEntity order : orderRepository.findTop5ByOrderByIdDesc()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", order.getId());
            item.put("orderNo", order.getOrderNo());
            item.put("status", order.getStatus());
            item.put("pickupType", order.getPickupType());
            item.put("totalPrice", order.getTotalPrice());
            item.put("createdAt", order.getCreatedAt());
            recentOrders.add(item);
        }

        double avgOrderValue = paidCount == 0 ? 0.0 : Math.round(revenue * 10.0 / paidCount) / 10.0;

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("todayOrders", todayOrders.size());
        body.put("todayRevenue", revenue);
        body.put("pendingOrders", orderRepository.countByStatusIn(KITCHEN_STATUSES));
        body.put("pendingRefunds", orderRepository.countByRefundStatus("REQUESTED"));
        body.put("todayCompleted", completed);
        body.put("todayCancelled", cancelled);
        body.put("avgOrderValue", avgOrderValue);
        body.put("topDishes", topDishes);
        body.put("categorySales", categorySales);
        body.put("statusCounts", statusCounts);
        body.put("trend", trend);
        body.put("hourlyOrders", hourlyOrders);
        body.put("lowStock", lowStock);
        body.put("recentOrders", recentOrders);
        body.put("dishCount", dishes.size());
        body.put("onSaleDishes", onSale);
        return body;
    }

    /** POST /api/admin/orders/{id}/refund/approve 同意退款并取消订单 */
    @PostMapping("/orders/{id}/refund/approve")
    @Transactional
    public ResponseEntity<?> approveRefund(HttpServletRequest request, @PathVariable Long id) {
        authService.requireAdmin(request);
        OrderEntity order = orderRepository.findById(id).orElse(null);
        if (order == null) {
            return ResponseEntity.status(404).body(Map.of("message", "订单不存在"));
        }
        if (!"REQUESTED".equals(order.getRefundStatus())) {
            return ResponseEntity.badRequest().body(Map.of("message", "该订单没有待处理的退款申请"));
        }
        int refunded = orderRefundService.cancelAndRefund(order, "商家已同意退款");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", order.getId());
        body.put("status", order.getStatus());
        body.put("payStatus", order.getPayStatus());
        body.put("refundStatus", order.getRefundStatus());
        body.put("refunded", refunded);
        return ResponseEntity.ok(body);
    }

    /** POST /api/admin/orders/{id}/refund/reject 拒绝退款申请 */
    @PostMapping("/orders/{id}/refund/reject")
    @Transactional
    public ResponseEntity<?> rejectRefund(HttpServletRequest request,
                                          @PathVariable Long id,
                                          @RequestBody(required = false) Map<String, String> body) {
        authService.requireAdmin(request);
        OrderEntity order = orderRepository.findById(id).orElse(null);
        if (order == null) {
            return ResponseEntity.status(404).body(Map.of("message", "订单不存在"));
        }
        if (!"REQUESTED".equals(order.getRefundStatus())) {
            return ResponseEntity.badRequest().body(Map.of("message", "该订单没有待处理的退款申请"));
        }
        String reply = body == null ? "" : body.getOrDefault("reply", "").trim();
        if (reply.length() > 100) {
            reply = reply.substring(0, 100);
        }
        order.setRefundStatus("REJECTED");
        order.setRefundReply(reply.isEmpty() ? "商家已拒绝退款，如有疑问请联系食堂" : reply);
        order.setRefundAt(LocalDateTime.now());
        orderRepository.save(order);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", order.getId());
        result.put("refundStatus", order.getRefundStatus());
        result.put("refundReply", order.getRefundReply());
        return ResponseEntity.ok(result);
    }

    /** POST /api/admin/orders/expire 手动触发超时未支付订单清理 */
    @PostMapping("/orders/expire")
    public Map<String, Object> expireOrders(HttpServletRequest request) {
        authService.requireAdmin(request);
        return Map.of("expired", orderExpiryService.expireNow());
    }

    /** GET /api/admin/dishes 全部菜品（含下架，不含已删除） */
    @GetMapping("/dishes")
    public List<Dish> dishes(HttpServletRequest request) {
        authService.requireAdmin(request);
        return dishRepository.findAllByOrderByIdAsc().stream()
                .filter(dish -> !Boolean.TRUE.equals(dish.getDeleted()))
                .toList();
    }

    /** POST /api/admin/dishes 新增菜品 */
    @PostMapping("/dishes")
    @Transactional
    public ResponseEntity<?> createDish(HttpServletRequest request, @RequestBody DishCreateRequest body) {
        authService.requireAdmin(request);
        String name = body.name() == null ? "" : body.name().trim();
        if (name.isEmpty() || name.length() > 50) {
            return ResponseEntity.badRequest().body(Map.of("message", "菜名需为 1~50 个字符"));
        }
        if (body.price() == null || body.price() <= 0) {
            return ResponseEntity.badRequest().body(Map.of("message", "价格必须大于 0"));
        }
        String category = body.category() == null ? "" : body.category().trim();
        if (!categoryRepository.existsByCategoryKey(category)) {
            return ResponseEntity.badRequest().body(Map.of("message", "分类不存在"));
        }
        int stock = body.stock() == null ? 20 : body.stock();
        if (stock < 0) {
            return ResponseEntity.badRequest().body(Map.of("message", "库存不能为负数"));
        }
        int limit = body.limitPerOrder() == null ? 5 : body.limitPerOrder();
        if (limit < 1) {
            return ResponseEntity.badRequest().body(Map.of("message", "限购份数至少为 1"));
        }
        String supplyStart = normalizeSupplyTime(body.supplyStart());
        String supplyEnd = normalizeSupplyTime(body.supplyEnd());
        if ((supplyStart == null) != (supplyEnd == null)) {
            return ResponseEntity.badRequest().body(Map.of("message", "供应时段需同时填写开始和结束时间"));
        }

        Dish dish = new Dish();
        dish.setName(name);
        dish.setDescription(body.desc() == null ? "" : body.desc().trim());
        dish.setPrice(body.price());
        dish.setCategory(category);
        dish.setImage(body.image() == null || body.image().isBlank() ? "正餐" : body.image().trim());
        dish.setPhoto(body.photo() == null ? null : body.photo().trim());
        dish.setStock(stock);
        dish.setActive(body.active() == null || body.active());
        dish.setSales(0);
        dish.setSpecs(dishSpecService.validateSpecs(body.specs()));
        dish.setLimitPerOrder(limit);
        dish.setSupplyStart(supplyStart);
        dish.setSupplyEnd(supplyEnd);
        dish.setDeleted(false);
        return ResponseEntity.ok(dishRepository.save(dish));
    }

    /** PATCH /api/admin/dishes/{id} 更新菜品字段 */
    @PatchMapping("/dishes/{id}")
    @Transactional
    public ResponseEntity<?> updateDish(HttpServletRequest request,
                                        @PathVariable Long id,
                                        @RequestBody DishPatch patch) {
        authService.requireAdmin(request);
        Dish dish = dishRepository.findById(id)
                .filter(item -> !Boolean.TRUE.equals(item.getDeleted()))
                .orElse(null);
        if (dish == null) {
            return ResponseEntity.status(404).body(Map.of("message", "菜品不存在"));
        }
        if (patch.name() != null) {
            String name = patch.name().trim();
            if (name.isEmpty() || name.length() > 50) {
                return ResponseEntity.badRequest().body(Map.of("message", "菜名需为 1~50 个字符"));
            }
            dish.setName(name);
        }
        if (patch.desc() != null) {
            dish.setDescription(patch.desc().trim());
        }
        if (patch.category() != null) {
            if (!categoryRepository.existsByCategoryKey(patch.category())) {
                return ResponseEntity.badRequest().body(Map.of("message", "分类不存在"));
            }
            dish.setCategory(patch.category());
        }
        if (patch.stock() != null) {
            if (patch.stock() < 0) {
                return ResponseEntity.badRequest().body(Map.of("message", "库存不能为负数"));
            }
            dish.setStock(patch.stock());
        }
        if (patch.price() != null) {
            if (patch.price() <= 0) {
                return ResponseEntity.badRequest().body(Map.of("message", "价格必须大于 0"));
            }
            dish.setPrice(patch.price());
        }
        if (patch.active() != null) {
            dish.setActive(patch.active());
        }
        if (patch.photo() != null) {
            String photo = patch.photo().trim();
            if (photo.length() > 100) {
                return ResponseEntity.badRequest().body(Map.of("message", "图片地址过长"));
            }
            dish.setPhoto(photo);
        }
        if (patch.specs() != null) {
            dish.setSpecs(dishSpecService.validateSpecs(patch.specs()));
        }
        if (patch.limitPerOrder() != null) {
            if (patch.limitPerOrder() < 1) {
                return ResponseEntity.badRequest().body(Map.of("message", "限购份数至少为 1"));
            }
            dish.setLimitPerOrder(patch.limitPerOrder());
        }
        if (patch.supplyStart() != null) {
            dish.setSupplyStart(normalizeSupplyTime(patch.supplyStart()));
        }
        if (patch.supplyEnd() != null) {
            dish.setSupplyEnd(normalizeSupplyTime(patch.supplyEnd()));
        }
        if ((dish.getSupplyStart() == null) != (dish.getSupplyEnd() == null)) {
            return ResponseEntity.badRequest().body(Map.of("message", "供应时段需同时填写开始和结束时间"));
        }
        return ResponseEntity.ok(dishRepository.save(dish));
    }

    /** DELETE /api/admin/dishes/{id} 软删除菜品 */
    @DeleteMapping("/dishes/{id}")
    @Transactional
    public ResponseEntity<?> deleteDish(HttpServletRequest request, @PathVariable Long id) {
        authService.requireAdmin(request);
        Dish dish = dishRepository.findById(id)
                .filter(item -> !Boolean.TRUE.equals(item.getDeleted()))
                .orElse(null);
        if (dish == null) {
            return ResponseEntity.status(404).body(Map.of("message", "菜品不存在"));
        }
        dish.setDeleted(true);
        dish.setActive(false);
        dishRepository.save(dish);
        return ResponseEntity.ok(Map.of("deleted", true, "id", id));
    }

    /** 校验 HH:mm，空字符串表示清除 */
    private String normalizeSupplyTime(String value) {
        String text = value == null ? "" : value.trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            LocalTime.parse(text);
        } catch (Exception e) {
            throw new ApiException(400, "供应时间格式应为 HH:mm");
        }
        return text;
    }

    /** 新增菜品请求体 */
    public record DishCreateRequest(String name, String desc, Integer price, String category,
                                    String image, String photo, Integer stock, Boolean active,
                                    Integer limitPerOrder, String specs,
                                    String supplyStart, String supplyEnd) {
    }

    /** PATCH 请求体（只更新传入的字段） */
    public record DishPatch(String name, String desc, String category, Integer stock, Integer price,
                            Boolean active, String photo, String specs,
                            Integer limitPerOrder, String supplyStart, String supplyEnd) {
    }
}
