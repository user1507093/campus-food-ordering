package com.campus.order.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.campus.order.entity.AccountTransaction;

/**
 * 账户流水仓库
 */
public interface AccountTransactionRepository extends JpaRepository<AccountTransaction, Long> {

    /** 当前用户最近 20 条流水 */
    List<AccountTransaction> findTop20ByUserIdOrderByIdDesc(Long userId);
}
