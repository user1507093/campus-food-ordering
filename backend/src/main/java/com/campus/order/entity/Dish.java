package com.campus.order.entity;

import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 菜品实体（对应表 dish）
 */
@Entity
@Table(name = "dish")
public class Dish {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 50)
    private String name;

    /** 前端字段名为 desc，数据库列名避免使用 SQL 关键字 */
    @JsonProperty("desc")
    @Column(name = "description", length = 100)
    private String description;

    /** 价格（元，整数，与前端参考图一致） */
    @Column(nullable = false)
    private Integer price;

    /** rice 米饭 | noodle 面食 | side 小菜 */
    @Column(nullable = false, length = 20)
    private String category;

    /** 图标名（无照片时的占位） */
    @Column(length = 50)
    private String image;

    /** 实拍图文件名（前端 src/assets/dishes/ 下） */
    @Column(length = 100)
    private String photo;

    /** 库存（<=0 视为售罄） */
    @Column
    private Integer stock;

    /** 是否上架（null 兼容旧数据，视为上架） */
    @Column
    private Boolean active = true;

    /** 累计销量（下单增加，取消回退） */
    @Column
    private Integer sales = 0;

    /** 规格配置 JSON：sizes/spices/extras，每项 {name, delta} */
    @Column(columnDefinition = "TEXT")
    private String specs;

    /** 每单限购份数（null 不限） */
    @Column
    private Integer limitPerOrder;

    /** 供应开始时间 HH:mm（null 全天） */
    @Column(length = 5)
    private String supplyStart;

    /** 供应结束时间 HH:mm（null 全天） */
    @Column(length = 5)
    private String supplyEnd;

    /** 软删除标记：删除后顾客不可见，历史订单快照不受影响 */
    @Column
    private Boolean deleted = false;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Integer getPrice() {
        return price;
    }

    public void setPrice(Integer price) {
        this.price = price;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getImage() {
        return image;
    }

    public void setImage(String image) {
        this.image = image;
    }

    public String getPhoto() {
        return photo;
    }

    public void setPhoto(String photo) {
        this.photo = photo;
    }

    public Integer getStock() {
        return stock;
    }

    public void setStock(Integer stock) {
        this.stock = stock;
    }

    public Boolean getActive() {
        return active;
    }

    public void setActive(Boolean active) {
        this.active = active;
    }

    public Integer getSales() {
        return sales;
    }

    public void setSales(Integer sales) {
        this.sales = sales;
    }

    public String getSpecs() {
        return specs;
    }

    public void setSpecs(String specs) {
        this.specs = specs;
    }

    public Integer getLimitPerOrder() {
        return limitPerOrder;
    }

    public void setLimitPerOrder(Integer limitPerOrder) {
        this.limitPerOrder = limitPerOrder;
    }

    public String getSupplyStart() {
        return supplyStart;
    }

    public void setSupplyStart(String supplyStart) {
        this.supplyStart = supplyStart;
    }

    public String getSupplyEnd() {
        return supplyEnd;
    }

    public void setSupplyEnd(String supplyEnd) {
        this.supplyEnd = supplyEnd;
    }

    public Boolean getDeleted() {
        return deleted;
    }

    public void setDeleted(Boolean deleted) {
        this.deleted = deleted;
    }
}
