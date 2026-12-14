package com.haruisland.shop.repository;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** 지급·회수 재시도 여부를 판별한다. 이 기록도 잔액 및 내역과 같은 트랜잭션에서 저장한다. */
@Repository
@RequiredArgsConstructor
public class WalletAdjustmentRequests {

    private final JdbcTemplate jdbcTemplate;

    public boolean insert(Long adminId, UUID requestId, Long userId, long amount, String reason) {
        return jdbcTemplate.update("""
                        INSERT INTO wallet_adjustment_requests (admin_id, request_id, user_id, amount, reason)
                        VALUES (?, ?, ?, ?, ?)
                        ON CONFLICT (admin_id, request_id) DO NOTHING
                        """, adminId, requestId, userId, amount, reason) == 1;
    }

    public boolean matches(Long adminId, UUID requestId, Long userId, long amount, String reason) {
        return Boolean.TRUE.equals(
                jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM wallet_adjustment_requests
                    WHERE admin_id = ? AND request_id = ? AND user_id = ? AND amount = ? AND reason = ?
                )
                """, Boolean.class, adminId, requestId, userId, amount, reason));
    }
}
