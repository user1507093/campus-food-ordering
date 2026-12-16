package com.campus.order.web;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.campus.order.entity.Category;
import com.campus.order.entity.Dish;
import com.campus.order.repository.CategoryRepository;
import com.campus.order.repository.DishRepository;

/**
 * 菜品与分类接口
 */
@RestController
@RequestMapping("/api")
public class DishController {

    private final DishRepository dishRepository;
    private final CategoryRepository categoryRepository;

    public DishController(DishRepository dishRepository, CategoryRepository categoryRepository) {
        this.dishRepository = dishRepository;
        this.categoryRepository = categoryRepository;
    }

    /** GET /api/dishes 菜品列表（只返回上架菜品，支持销量/价格排序） */
    @GetMapping("/dishes")
    public List<Dish> dishes(@RequestParam(defaultValue = "default") String sort) {
        List<Dish> dishes = dishRepository.findAllByOrderByIdAsc().stream()
                .filter(dish -> !Boolean.FALSE.equals(dish.getActive()))
                .filter(dish -> !Boolean.TRUE.equals(dish.getDeleted()))
                .toList();
        if ("sales".equalsIgnoreCase(sort)) {
            return dishes.stream()
                    .sorted(Comparator
                            .comparingInt((Dish dish) -> dish.getSales() == null ? 0 : dish.getSales())
                            .reversed()
                            .thenComparing(Dish::getId))
                    .toList();
        }
        if ("price".equalsIgnoreCase(sort)) {
            return dishes.stream()
                    .sorted(Comparator
                            .comparingInt((Dish dish) -> dish.getPrice() == null ? 0 : dish.getPrice())
                            .thenComparing(Dish::getId))
                    .toList();
        }
        return dishes;
    }

    /** GET /api/dishes/{id} 菜品详情 */
    @GetMapping("/dishes/{id}")
    public ResponseEntity<Dish> dish(@PathVariable Long id) {
        return dishRepository.findById(id)
                .filter(dish -> !Boolean.TRUE.equals(dish.getDeleted()))
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /** GET /api/categories 分类列表（全部 + 启用分类） */
    @GetMapping("/categories")
    public List<Map<String, String>> categories() {
        List<Map<String, String>> result = new ArrayList<>();
        result.add(Map.of("key", "all", "label", "全部"));
        for (Category category : categoryRepository.findByActiveTrueOrderBySortOrderAscIdAsc()) {
            result.add(Map.of("key", category.getCategoryKey(), "label", category.getLabel()));
        }
        return result;
    }
}
