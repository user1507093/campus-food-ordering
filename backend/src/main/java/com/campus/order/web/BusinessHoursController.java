package com.campus.order.web;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.campus.order.service.BusinessHoursService;

/**
 * 营业时段接口（公开，菜单页状态条使用）
 */
@RestController
@RequestMapping("/api")
public class BusinessHoursController {

    private final BusinessHoursService businessHoursService;

    public BusinessHoursController(BusinessHoursService businessHoursService) {
        this.businessHoursService = businessHoursService;
    }

    @GetMapping("/business-hours")
    public Map<String, Object> hours() {
        return businessHoursService.view();
    }
}
