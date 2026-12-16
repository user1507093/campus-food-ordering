package com.campus.order.entity;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

/**
 * 订单实体（对应表 orders）
 */
@Entity
@Table(name = "orders")
public class OrderEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 下单用户（历史订单启动时归属 demo 账号） */
    @Column
    private Long userId;

    /** 业务单号 */
    @Column(length = 32)
    private String orderNo;

    /** 4 位取餐码（自取订单核销用） */
    @Column(length = 8)
    private String pickupCode;

    /** 支付状态：UNPAID 待支付 | PAID 已支付 | REFUNDED 已退款（null 为历史订单，视为已支付） */
    @Column(length = 20)
    private String payStatus;

    /** 支付方式：BALANCE 余额 | CAMPUS_CARD 校园卡 */
    @Column(length = 20)
    private String payMethod;

    @Column
    private LocalDateTime paidAt;

    /** 使用的优惠券码 */
    @Column(length = 20)
    private String couponCode;

    /** 优惠金额（元） */
    @Column
    private Integer discount = 0;

    /** DELIVERY 配送 | PICKUP 自取 */
    @Column(length = 20)
    private String pickupType;

    /** 备注（少辣、不要葱等） */
    @Column(length = 200)
    private String remark;

    @Column(nullable = false)
    private Integer totalCount;

    @Column(nullable = false)
    private Integer totalPrice;

    @Column(length = 100)
    private String address;

    /** 收货联系人（配送订单） */
    @Column(length = 20)
    private String contactName;

    /** 收货电话（配送订单） */
    @Column(length = 20)
    private String contactPhone;

    /** 餐具：1 需要，0 不需要 */
    @Column
    private Integer tableware = 1;

    /** 预约取餐时间（HH:mm，自取订单可预约错峰取餐） */
    @Column(length = 5)
    private String pickupTime;

    /** 顾客删除标记：true 时不在顾客订单列表展示，商家数据保留 */
    @Column(name = "user_deleted")
    private Boolean userDeleted;

    /** CREATED 已提交 */
    @Column(nullable = false, length = 20)
    private String status;

    /** 退款状态：NONE 无 | REQUESTED 待商家处理 | APPROVED 已同意 | REJECTED 已拒绝 */
    @Column(length = 20)
    private String refundStatus = "NONE";

    /** 顾客申请退款的原因 */
    @Column(length = 200)
    private String refundReason;

    /** 商家处理退款的回复 */
    @Column(length = 200)
    private String refundReply;

    @Column
    private LocalDateTime refundAt;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "order_id")
    private List<OrderItem> items = new ArrayList<>();

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getOrderNo() {
        return orderNo;
    }

    public void setOrderNo(String orderNo) {
        this.orderNo = orderNo;
    }

    public String getPickupCode() {
        return pickupCode;
    }

    public void setPickupCode(String pickupCode) {
        this.pickupCode = pickupCode;
    }

    public String getPayStatus() {
        return payStatus;
    }

    public void setPayStatus(String payStatus) {
        this.payStatus = payStatus;
    }

    public String getPayMethod() {
        return payMethod;
    }

    public void setPayMethod(String payMethod) {
        this.payMethod = payMethod;
    }

    public LocalDateTime getPaidAt() {
        return paidAt;
    }

    public void setPaidAt(LocalDateTime paidAt) {
        this.paidAt = paidAt;
    }

    public String getCouponCode() {
        return couponCode;
    }

    public void setCouponCode(String couponCode) {
        this.couponCode = couponCode;
    }

    public Integer getDiscount() {
        return discount;
    }

    public void setDiscount(Integer discount) {
        this.discount = discount;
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

    public Integer getTotalCount() {
        return totalCount;
    }

    public void setTotalCount(Integer totalCount) {
        this.totalCount = totalCount;
    }

    public Integer getTotalPrice() {
        return totalPrice;
    }

    public void setTotalPrice(Integer totalPrice) {
        this.totalPrice = totalPrice;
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

    public Boolean getUserDeleted() {
        return userDeleted;
    }

    public void setUserDeleted(Boolean userDeleted) {
        this.userDeleted = userDeleted;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getRefundStatus() {
        return refundStatus;
    }

    public void setRefundStatus(String refundStatus) {
        this.refundStatus = refundStatus;
    }

    public String getRefundReason() {
        return refundReason;
    }

    public void setRefundReason(String refundReason) {
        this.refundReason = refundReason;
    }

    public String getRefundReply() {
        return refundReply;
    }

    public void setRefundReply(String refundReply) {
        this.refundReply = refundReply;
    }

    public LocalDateTime getRefundAt() {
        return refundAt;
    }

    public void setRefundAt(LocalDateTime refundAt) {
        this.refundAt = refundAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public List<OrderItem> getItems() {
        return items;
    }

    public void setItems(List<OrderItem> items) {
        this.items = items;
    }
}
