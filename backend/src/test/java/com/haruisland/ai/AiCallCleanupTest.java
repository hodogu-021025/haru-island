package com.haruisland.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.haruisland.ai.service.AiCallCleanup;
import com.haruisland.ai.service.AiCallCleanupJob;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.MutableClock;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** 30일 지난 AI 호출 기록 지우기 (specs/ai.md#ai-usage). */
@IntegrationTest
class AiCallCleanupTest {

    /** 한국 시각 2026-12-31(목) 04:30. 지우는 기준은 한국 날짜 12-01 0시 = UTC 11-30 15:00. */
    private static final Instant NOW = Instant.parse("2026-12-30T19:30:00Z");

    private static final long USER_ID = 9401;

    @Autowired
    AiCallCleanup cleanup;

    @Autowired
    AiCallCleanupJob job;

    @Autowired
    MutableClock clock;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        clock.fixAt(NOW);
        jdbcTemplate.update(
                "INSERT INTO users (id, nickname, role, status, created_at, updated_at)"
                        + " OVERRIDING SYSTEM VALUE VALUES (?, ?, 'USER', 'ACTIVE', now(), now())"
                        + " ON CONFLICT (id) DO NOTHING",
                USER_ID,
                "정리테스트");
        jdbcTemplate.update("DELETE FROM ai_calls");
    }

    @AfterEach
    void cleanUp() {
        clock.reset();
        // 이 테스트는 실제로 커밋하므로, 넣은 기록과 회원을 직접 지운다.
        jdbcTemplate.update("DELETE FROM ai_calls WHERE user_id = ?", USER_ID);
        jdbcTemplate.update("DELETE FROM users WHERE id = ?", USER_ID);
    }

    @Test
    @DisplayName("한국 날짜로 30일 전 0시보다 앞선 기록만 지우고, 그 뒤 기록은 남긴다")
    void deletesOnlyExpiredCalls() {
        insertCall("2026-11-01T00:00:00Z"); // 오래됨
        insertCall("2026-11-30T14:59:59Z"); // 한국 11-30 23:59:59 → 지움
        insertCall("2026-11-30T15:00:00Z"); // 한국 12-01 00:00 → 남김
        insertCall("2026-12-30T19:00:00Z"); // 오늘 → 남김

        int deleted = cleanup.deleteExpired();

        assertThat(deleted).isEqualTo(2);
        List<Instant> left =
                jdbcTemplate
                        .queryForList("SELECT created_at FROM ai_calls ORDER BY created_at", Timestamp.class)
                        .stream()
                        .map(Timestamp::toInstant)
                        .toList();
        assertThat(left).containsExactly(Instant.parse("2026-11-30T15:00:00Z"), Instant.parse("2026-12-30T19:00:00Z"));
    }

    @Test
    @DisplayName("스케줄러가 부르는 runDaily()도 트랜잭션 안에서 지운다")
    void scheduledRunDeletes() {
        insertCall("2026-11-01T00:00:00Z");
        insertCall("2026-12-30T19:00:00Z");

        job.runDaily();

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM ai_calls", Integer.class))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("지울 기록이 없으면 0")
    void nothingToDelete() {
        insertCall("2026-12-30T19:00:00Z");

        assertThat(cleanup.deleteExpired()).isZero();
    }

    private void insertCall(String createdAt) {
        Timestamp at = Timestamp.from(Instant.parse(createdAt));
        jdbcTemplate.update(
                "INSERT INTO ai_calls (user_id, island_id, kind, result, duration_ms, created_at, updated_at)"
                        + " VALUES (?, 1, 'DRAFT', 'SUCCESS', 100, ?, ?)",
                USER_ID,
                at,
                at);
    }
}
