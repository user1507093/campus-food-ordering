package com.campus.order.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.campus.order.entity.OrderEntity;
import com.campus.order.entity.OrderItem;
import com.campus.order.entity.Review;
import com.campus.order.entity.User;
import com.campus.order.repository.OrderRepository;
import com.campus.order.repository.ReviewRepository;
import com.campus.order.repository.UserRepository;
import com.campus.order.web.ApiException;

/**
 * 订单评价与菜品评分汇总
 */
@Service
public class ReviewService {

    private final ReviewRepository reviewRepository;
    private final OrderRepository orderRepository;
    private final UserRepository userRepository;

    public ReviewService(ReviewRepository reviewRepository,
                         OrderRepository orderRepository,
                         UserRepository userRepository) {
        this.reviewRepository = reviewRepository;
        this.orderRepository = orderRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public Review create(Long userId, Long orderId, Integer rating, String comment, List<String> tags) {
        if (rating == null || rating < 1 || rating > 5) {
            throw new ApiException(400, "评分需在 1~5 星之间");
        }
        OrderEntity order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ApiException(404, "订单不存在"));
        if (order.getUserId() == null || !order.getUserId().equals(userId)) {
            throw new ApiException(403, "无权评价该订单");
        }
        if (!"COMPLETED".equals(order.getStatus())) {
            throw new ApiException(400, "订单完成后才能评价");
        }
        if (reviewRepository.findByOrderId(orderId).isPresent()) {
            throw new ApiException(400, "该订单已评价");
        }
        String text = comment == null ? "" : comment.trim();
        if (text.length() > 200) {
            throw new ApiException(400, "评价不能超过 200 字");
        }

        Review review = new Review();
        review.setOrderId(orderId);
        review.setUserId(userId);
        review.setRating(rating);
        review.setComment(text);
        // 标签最多 3 个、每个不超过 8 字，入库为逗号分隔
        List<String> cleanTags = tags == null ? List.of() : tags.stream()
                .filter(tag -> tag != null && !tag.isBlank())
                .map(String::trim)
                .filter(tag -> tag.length() <= 8)
                .distinct()
                .limit(3)
                .collect(Collectors.toList());
        review.setTags(cleanTags.isEmpty() ? null : String.join(",", cleanTags));
        return reviewRepository.save(review);
    }

    public Review orderReview(Long userId, Long orderId) {
        OrderEntity order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ApiException(404, "订单不存在"));
        if (order.getUserId() == null || !order.getUserId().equals(userId)) {
            throw new ApiException(403, "无权查看该订单评价");
        }
        return reviewRepository.findByOrderId(orderId).orElse(null);
    }

    /** 菜品评分汇总：平均分、评价数、标签分布、最新评价 */
    public Map<String, Object> dishSummary(Long dishId) {
        List<Review> reviews = reviewRepository.findAllByOrderByCreatedAtDesc();
        List<Map<String, Object>> items = new ArrayList<>();
        Map<String, Integer> tagCount = new LinkedHashMap<>();
        int sum = 0;
        int count = 0;

        for (Review review : reviews) {
            OrderEntity order = orderRepository.findById(review.getOrderId()).orElse(null);
            if (order == null || order.getItems() == null) {
                continue;
            }
            boolean containsDish = order.getItems().stream()
                    .map(OrderItem::getDishId)
                    .anyMatch(id -> id.equals(dishId));
            if (!containsDish) {
                continue;
            }
            sum += review.getRating();
            count++;
            List<String> reviewTags = review.getTags() == null || review.getTags().isBlank()
                    ? List.of()
                    : Arrays.stream(review.getTags().split(","))
                            .map(String::trim)
                            .filter(tag -> !tag.isEmpty())
                            .toList();
            reviewTags.forEach(tag -> tagCount.merge(tag, 1, Integer::sum));
            if (items.size() < 10) {
                String nickname = userRepository.findById(review.getUserId())
                        .map(User::getNickname)
                        .orElse("同学");
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("rating", review.getRating());
                item.put("comment", review.getComment());
                item.put("createdAt", review.getCreatedAt());
                item.put("nickname", nickname);
                item.put("tags", reviewTags);
                items.add(item);
            }
        }

        // 标签按出现次数降序，最多展示 5 个
        List<Map<String, Object>> tagList = tagCount.entrySet().stream()
                .sorted((a, b) -> b.getValue() - a.getValue())
                .limit(5)
                .map(entry -> {
                    Map<String, Object> tag = new LinkedHashMap<>();
                    tag.put("tag", entry.getKey());
                    tag.put("count", entry.getValue());
                    return tag;
                })
                .collect(Collectors.toList());

        double average = count == 0 ? 0.0 : Math.round(sum * 10.0 / count) / 10.0;
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("average", average);
        body.put("count", count);
        body.put("tags", tagList);
        body.put("reviews", items);
        return body;
    }
}
