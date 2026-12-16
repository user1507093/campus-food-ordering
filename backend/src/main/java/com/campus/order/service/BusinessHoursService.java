package com.campus.order.service;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * 食堂营业时段：控制菜单页状态条与下单入口
 */
@Service
public class BusinessHoursService {

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("HH:mm");

    private final LocalTime openTime;
    private final LocalTime closeTime;

    public BusinessHoursService(@Value("${campus.business.open-time:07:00}") String open,
                                @Value("${campus.business.close-time:20:30}") String close) {
        this.openTime = LocalTime.parse(open);
        this.closeTime = LocalTime.parse(close);
    }

    /** 当前是否处于营业时段 */
    public boolean isOpen() {
        LocalTime now = LocalTime.now();
        return !now.isBefore(openTime) && now.isBefore(closeTime);
    }

    /** 指定时间是否在营业时段内（预约取餐校验用） */
    public boolean isWithin(LocalTime time) {
        return !time.isBefore(openTime) && time.isBefore(closeTime);
    }

    public String openText() {
        return openTime.format(FORMATTER);
    }

    public String closeText() {
        return closeTime.format(FORMATTER);
    }

    /** 营业状态视图，供前端展示 */
    public Map<String, Object> view() {
        boolean open = isOpen();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("open", open);
        body.put("openTime", openTime.format(FORMATTER));
        body.put("closeTime", closeTime.format(FORMATTER));
        body.put("serverTime", LocalTime.now().format(FORMATTER));
        body.put("label", open ? "营业中" : "休息中");
        body.put("message", open
                ? "今日 " + closeTime.format(FORMATTER) + " 截单"
                : "今日已截单，明天 " + openTime.format(FORMATTER) + " 开始接单");
        return body;
    }

    /** 休息时段下单时的提示文案 */
    public String closedMessage() {
        return "当前为休息时段（营业时间 " + openTime.format(FORMATTER) + "-"
                + closeTime.format(FORMATTER) + "），请营业后再下单";
    }
}
