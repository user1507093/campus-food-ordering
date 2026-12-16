package com.campus.order.web;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.campus.order.entity.Review;
import com.campus.order.entity.User;
import com.campus.order.service.AuthService;
import com.campus.order.service.ReviewService;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 订单评价与菜品评分
 */
@RestController
@RequestMapping("/api")
public class ReviewController {

    private final ReviewService reviewService;
    private final AuthService authService;

    public ReviewController(ReviewService reviewService, AuthService authService) {
        this.reviewService = reviewService;
        this.authService = authService;
    }

    public record ReviewRequest(Integer rating, String comment, List<String> tags) {
    }

    @PostMapping("/orders/{id}/review")
    public Review create(HttpServletRequest request,
                         @PathVariable Long id,
                         @RequestBody ReviewRequest body) {
        User user = authService.requireUser(request);
        return reviewService.create(user.getId(), id, body.rating(), body.comment(), body.tags());
    }

    @GetMapping("/orders/{id}/review")
    public Map<String, Object> orderReview(HttpServletRequest request, @PathVariable Long id) {
        User user = authService.requireUser(request);
        Review review = reviewService.orderReview(user.getId(), id);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("review", review);
        return body;
    }

    @GetMapping("/dishes/{id}/reviews")
    public Map<String, Object> dishReviews(@PathVariable Long id) {
        return reviewService.dishSummary(id);
    }
}
