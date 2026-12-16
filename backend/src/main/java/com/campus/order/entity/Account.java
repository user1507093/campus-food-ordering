package com.campus.order.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 演示账户（阶段 16 接入登录后改为按用户存储）
 */
@Entity
@Table(name = "account")
public class Account {

    @Id
    private Long id;

    /** 所属用户（历史账户启动时归属 demo 账号） */
    @Column
    private Long userId;

    /** 余额（元） */
    @Column(nullable = false)
    private Integer balance = 100;

    /** 校园卡余额（元） */
    @Column(name = "campus_card", nullable = false)
    private Integer campusCard = 200;

    /** 积分（1 元 = 1 分） */
    @Column(nullable = false)
    private Integer points = 0;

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

    public Integer getBalance() {
        return balance;
    }

    public void setBalance(Integer balance) {
        this.balance = balance;
    }

    public Integer getCampusCard() {
        return campusCard;
    }

    public void setCampusCard(Integer campusCard) {
        this.campusCard = campusCard;
    }

    public Integer getPoints() {
        return points;
    }

    public void setPoints(Integer points) {
        this.points = points;
    }
}
