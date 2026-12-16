package com.campus.order.web;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.campus.order.entity.Dish;
import com.campus.order.entity.Favorite;
import com.campus.order.entity.User;
import com.campus.order.repository.DishRepository;
import com.campus.order.repository.FavoriteRepository;
import com.campus.order.service.AuthService;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 菜品收藏
 */
@RestController
@RequestMapping("/api/favorites")
public class FavoriteController {

    private final FavoriteRepository favoriteRepository;
    private final DishRepository dishRepository;
    private final AuthService authService;

    public FavoriteController(FavoriteRepository favoriteRepository,
                              DishRepository dishRepository,
                              AuthService authService) {
        this.favoriteRepository = favoriteRepository;
        this.dishRepository = dishRepository;
        this.authService = authService;
    }

    /** GET /api/favorites 收藏的菜品列表 */
    @GetMapping
    public List<Dish> list(HttpServletRequest request) {
        User user = authService.requireUser(request);
        List<Dish> dishes = new ArrayList<>();
        for (Favorite favorite : favoriteRepository.findByUserIdOrderByIdDesc(user.getId())) {
            dishRepository.findById(favorite.getDishId())
                    .filter(dish -> !Boolean.TRUE.equals(dish.getDeleted()))
                    .ifPresent(dishes::add);
        }
        return dishes;
    }

    /** GET /api/favorites/ids 收藏的菜品 id（用于详情页状态） */
    @GetMapping("/ids")
    public List<Long> ids(HttpServletRequest request) {
        User user = authService.requireUser(request);
        return favoriteRepository.findByUserIdOrderByIdDesc(user.getId()).stream()
                .map(Favorite::getDishId)
                .toList();
    }

    @PostMapping("/{dishId}")
    public Map<String, Object> add(HttpServletRequest request, @PathVariable Long dishId) {
        User user = authService.requireUser(request);
        dishRepository.findById(dishId)
                .filter(dish -> !Boolean.TRUE.equals(dish.getDeleted()))
                .orElseThrow(() -> new ApiException(404, "菜品不存在"));
        if (!favoriteRepository.existsByUserIdAndDishId(user.getId(), dishId)) {
            Favorite favorite = new Favorite();
            favorite.setUserId(user.getId());
            favorite.setDishId(dishId);
            favoriteRepository.save(favorite);
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("favorited", true);
        body.put("dishId", dishId);
        return body;
    }

    @DeleteMapping("/{dishId}")
    public Map<String, Object> remove(HttpServletRequest request, @PathVariable Long dishId) {
        User user = authService.requireUser(request);
        favoriteRepository.findByUserIdAndDishId(user.getId(), dishId)
                .ifPresent(favoriteRepository::delete);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("favorited", false);
        body.put("dishId", dishId);
        return body;
    }
}
