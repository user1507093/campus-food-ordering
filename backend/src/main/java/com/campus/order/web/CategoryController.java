package com.campus.order.web;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.campus.order.entity.Category;
import com.campus.order.repository.CategoryRepository;
import com.campus.order.repository.DishRepository;
import com.campus.order.service.AuthService;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 商家分类管理
 */
@RestController
@RequestMapping("/api/admin/categories")
public class CategoryController {

    private final CategoryRepository categoryRepository;
    private final DishRepository dishRepository;
    private final AuthService authService;

    public CategoryController(CategoryRepository categoryRepository,
                              DishRepository dishRepository,
                              AuthService authService) {
        this.categoryRepository = categoryRepository;
        this.dishRepository = dishRepository;
        this.authService = authService;
    }

    public record CategoryRequest(String key, String label, Integer sortOrder) {
    }

    @GetMapping
    public List<Category> list(HttpServletRequest request) {
        authService.requireAdmin(request);
        return categoryRepository.findAllByOrderBySortOrderAscIdAsc();
    }

    @PostMapping
    public Category create(HttpServletRequest request, @RequestBody CategoryRequest body) {
        authService.requireAdmin(request);
        String key = body.key() == null ? "" : body.key().trim();
        if (!key.matches("[a-z0-9_-]{2,20}")) {
            throw new ApiException(400, "分类标识需为 2~20 位小写字母/数字/下划线");
        }
        if (categoryRepository.existsByCategoryKey(key)) {
            throw new ApiException(400, "分类标识已存在");
        }
        String label = body.label() == null ? "" : body.label().trim();
        if (label.isEmpty() || label.length() > 20) {
            throw new ApiException(400, "分类名称需为 1~20 个字符");
        }
        Category category = new Category();
        category.setCategoryKey(key);
        category.setLabel(label);
        category.setSortOrder(body.sortOrder() == null ? 0 : body.sortOrder());
        category.setActive(true);
        return categoryRepository.save(category);
    }

    @PutMapping("/{id}")
    public Category update(HttpServletRequest request, @PathVariable Long id, @RequestBody CategoryRequest body) {
        authService.requireAdmin(request);
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> new ApiException(404, "分类不存在"));
        if (body.label() != null) {
            String label = body.label().trim();
            if (label.isEmpty() || label.length() > 20) {
                throw new ApiException(400, "分类名称需为 1~20 个字符");
            }
            category.setLabel(label);
        }
        if (body.sortOrder() != null) {
            category.setSortOrder(body.sortOrder());
        }
        return categoryRepository.save(category);
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> delete(HttpServletRequest request, @PathVariable Long id) {
        authService.requireAdmin(request);
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> new ApiException(404, "分类不存在"));
        long count = dishRepository.countByCategoryAndDeletedFalse(category.getCategoryKey());
        if (count > 0) {
            throw new ApiException(400, "该分类下还有 " + count + " 道菜品，不能删除");
        }
        categoryRepository.delete(category);
        return Map.of("deleted", true, "id", id);
    }
}
