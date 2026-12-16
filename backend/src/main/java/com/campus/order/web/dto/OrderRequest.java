package com.campus.order.web.dto;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 下单请求体
 */
public class OrderRequest {

    @NotEmpty(message = "购物车不能为空")
    private List<@Valid Item> items;

    private String address;

    /** 收货联系人 */
    private String contactName;

    /** 收货电话 */
    private String contactPhone;

    /** 餐具：1 需要，0 不需要 */
    private Integer tableware;

    /** 预约取餐时间（HH:mm，仅自取） */
    private String pickupTime;

    /** DELIVERY 配送 | PICKUP 自取 */
    private String pickupType;

    /** 备注（少辣、不要葱等） */
    @Size(max = 200, message = "备注不能超过 200 字")
    private String remark;

    /** 优惠券码（可选） */
    @Size(max = 20, message = "优惠券码不合法")
    private String couponCode;

    public List<Item> getItems() {
        return items;
    }

    public void setItems(List<Item> items) {
        this.items = items;
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public String getContactName() {
        return contactName;
    }

    public void setContactName(String contactName) {
        this.contactName = contactName;
    }

    public String getContactPhone() {
        return contactPhone;
    }

    public void setContactPhone(String contactPhone) {
        this.contactPhone = contactPhone;
    }

    public Integer getTableware() {
        return tableware;
    }

    public void setTableware(Integer tableware) {
        this.tableware = tableware;
    }

    public String getPickupTime() {
        return pickupTime;
    }

    public void setPickupTime(String pickupTime) {
        this.pickupTime = pickupTime;
    }

    public String getPickupType() {
        return pickupType;
    }

    public void setPickupType(String pickupType) {
        this.pickupType = pickupType;
    }

    public String getRemark() {
        return remark;
    }

    public void setRemark(String remark) {
        this.remark = remark;
    }

    public String getCouponCode() {
        return couponCode;
    }

    public void setCouponCode(String couponCode) {
        this.couponCode = couponCode;
    }

    public static class Item {

        @NotNull(message = "菜品 id 不能为空")
        private Long dishId;

        @NotNull(message = "数量不能为空")
        @Min(value = 1, message = "数量至少为 1")
        private Integer count;

        /** 规格键：份量|辣度|加料，默认 default */
        @Size(max = 100, message = "规格不合法")
        private String specKey;

        public Long getDishId() {
            return dishId;
        }

        public void setDishId(Long dishId) {
            this.dishId = dishId;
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
    }
}
