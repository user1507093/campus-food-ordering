package com.campus.order.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 订单明细（对应表 order_item）
 */
@Entity
@Table(name = "order_item")
public class OrderItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long dishId;

    @Column(nullable = false, length = 50)
    private String name;

    @Column(nullable = false)
    private Integer price;

    @Column(nullable = false)
    private Integer count;

    /** 规格键（份量|辣度|加料），默认 default */
    @Column(length = 100)
    private String specKey;

    /** 规格展示文案，例如 大份 · 微辣 · 加煎蛋 */
    @Column(length = 100)
    private String specText;

    /** 菜品图片（订单列表缩略图用，历史订单为空时前端回退图标） */
    @Column(length = 120)
    private String photo;

    public OrderItem() {
    }

    public OrderItem(Long dishId, String name, Integer price, Integer count) {
        this(dishId, name, price, count, null, null);
    }

    public OrderItem(Long dishId, String name, Integer price, Integer count, String specKey, String specText) {
        this.dishId = dishId;
        this.name = name;
        this.price = price;
        this.count = count;
        this.specKey = specKey;
        this.specText = specText;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getDishId() {
        return dishId;
    }

    public void setDishId(Long dishId) {
        this.dishId = dishId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Integer getPrice() {
        return price;
    }

    public void setPrice(Integer price) {
        this.price = price;
    }

    public Integer getCount() {
        return count;
    }

    public void setCount(Integer count) {
        this.count = count;
    }

    public String getSpecKey() {
        return specKey;
    }

    public void setSpecKey(String specKey) {
        this.specKey = specKey;
    }

    public String getSpecText() {
        return specText;
    }

    public void setSpecText(String specText) {
        this.specText = specText;
    }

    public String getPhoto() {
        return photo;
    }

    public void setPhoto(String photo) {
        this.photo = photo;
    }
}
