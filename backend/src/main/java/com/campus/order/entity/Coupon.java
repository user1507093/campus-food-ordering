package com.campus.order.entity;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 满减优惠券（演示期全局券，阶段 16 接入用户后改为用户券）
 */
@Entity
@Table(name = "coupon")
public class Coupon {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 券码，例如 NEW3 */
    @Column(nullable = false, unique = true, length = 20)
    private String code;

    /** 展示文案，例如 满 20 减 3 */
    @Column(nullable = false, length = 50)
    private String title;

    /** 使用门槛（元） */
    @Column(nullable = false)
    private Integer threshold;

    /** 抵扣金额（元） */
    @Column(nullable = false)
    private Integer amount;

    @Column(nullable = false)
    private Boolean enabled = true;

    /** 到期日期（null 表示长期有效） */
    @Column
    private LocalDate expireAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public Integer getThreshold() {
        return threshold;
    }

    public void setThreshold(Integer threshold) {
        this.threshold = threshold;
    }

    public Integer getAmount() {
        return amount;
    }

    public void setAmount(Integer amount) {
        this.amount = amount;
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    public LocalDate getExpireAt() {
        return expireAt;
    }

    public void setExpireAt(LocalDate expireAt) {
        this.expireAt = expireAt;
    }
}
