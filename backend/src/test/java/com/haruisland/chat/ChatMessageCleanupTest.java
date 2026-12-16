package com.haruisland.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.haruisland.chat.service.ChatMessageCleanup;
import com.haruisland.chat.service.ChatMessageCleanupJob;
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

/** 6개월 지난 전체 채팅 메시지 지우기 (specs/chat.md). */
@IntegrationTest
class ChatMessageCleanupTest {

    /** 한국 시각 2026-12-16(수) 05:00. 지우는 기준은 한국 날짜 06-16 0시 = UTC 06-15 15:00. */
    private static final Instant NOW = Instant.parse("2026-12-15T20:00:00Z");

    private static final long USER_ID = 10401;

    @Autowired
    ChatMessageCleanup cleanup;

    @Autowired
    ChatMessageCleanupJob job;

    @Autowired
    MutableClock clock;

    @Autowired
    JdbcTemplate jdbcTemplate;

    private long islandId;

    @BeforeEach
    void setUp() {
        clock.fixAt(NOW);
        jdbcTemplate.update(
                "INSERT INTO users (id, nickname, role, status, created_at, updated_at)"
                        + " OVERRIDING SYSTEM VALUE VALUES (?, ?, 'USER', 'ACTIVE', now(), now())"
                        + " ON CONFLICT (id) DO NOTHING",
                USER_ID,
                "채팅정리테스트");
        islandId = jdbcTemplate.queryForObject(
                "INSERT INTO islands (name, owner_id, created_at, updated_at) VALUES ('정리섬', ?, now(), now()) RETURNING id",
                Long.class,
                USER_ID);
    }

    @AfterEach
    void cleanUp() {
        clock.reset();
        // 이 테스트는 실제로 커밋하므로, 넣은 행을 직접 지운다 (메시지는 섬과 함께 지워진다).
        jdbcTemplate.update("DELETE FROM reports WHERE reporter_id = ?", USER_ID);
        jdbcTemplate.update("DELETE FROM islands WHERE id = ?", islandId);
        jdbcTemplate.update("DELETE FROM users WHERE id = ?", USER_ID);
    }

    @Test
    @DisplayName("한국 날짜로 6개월 전 0시보다 앞선 메시지만 지우고, 그 뒤 메시지는 남긴다")
    void deletesOnlyExpiredMessages() {
        insertMessage("2026-01-01T00:00:00Z"); // 오래됨
        insertMessage("2026-06-15T14:59:59Z"); // 한국 06-15 23:59:59 → 지움
        insertMessage("2026-06-15T15:00:00Z"); // 한국 06-16 00:00 → 남김
        insertMessage("2026-12-15T19:00:00Z"); // 오늘 → 남김

        int deleted = cleanup.deleteExpired();

        assertThat(deleted).isEqualTo(2);
        assertThat(sentAtOfLeft())
                .containsExactly(Instant.parse("2026-06-15T15:00:00Z"), Instant.parse("2026-12-15T19:00:00Z"));
    }

    @Test
    @DisplayName("스케줄러가 부르는 runDaily()도 트랜잭션 안에서 지운다")
    void scheduledRunDeletes() {
        insertMessage("2026-01-01T00:00:00Z");
        insertMessage("2026-12-15T19:00:00Z");

        job.runDaily();

        assertThat(sentAtOfLeft()).containsExactly(Instant.parse("2026-12-15T19:00:00Z"));
    }

    @Test
    @DisplayName("처리하지 않은 신고가 걸린 메시지는 오래돼도 남기고, 신고를 처리하면 다음 정리에서 지운다")
    void keepsMessagesWithOpenReport() {
        insertMessage("2026-01-01T00:00:00Z");
        long reported =
                jdbcTemplate.queryForObject("SELECT id FROM chat_messages WHERE island_id = ?", Long.class, islandId);
        jdbcTemplate.update(
                "INSERT INTO reports (reporter_id, target_type, target_id, reason, copied_content, status, created_at,"
                        + " updated_at) VALUES (?, 'CHAT_MESSAGE', ?, 'ABUSE', '안녕', 'OPEN', now(), now())",
                USER_ID,
                reported);
        insertMessage("2026-01-02T00:00:00Z"); // 신고가 없는 오래된 메시지

        cleanup.deleteExpired();
        assertThat(sentAtOfLeft()).containsExactly(Instant.parse("2026-01-01T00:00:00Z"));

        jdbcTemplate.update(
                "UPDATE reports SET status = 'DISMISSED', resolved_by = ?, resolved_at = now() WHERE reporter_id = ?",
                USER_ID,
                USER_ID);
        cleanup.deleteExpired();
        assertThat(sentAtOfLeft()).isEmpty();
    }

    private List<Instant> sentAtOfLeft() {
        return jdbcTemplate
                .queryForList(
                        "SELECT sent_at FROM chat_messages WHERE island_id = ? ORDER BY sent_at",
                        Timestamp.class,
                        islandId)
                .stream()
                .map(Timestamp::toInstant)
                .toList();
    }

    private void insertMessage(String sentAt) {
        jdbcTemplate.update(
                "INSERT INTO chat_messages (island_id, sender_id, content, sent_at) VALUES (?, ?, '안녕', ?)",
                islandId,
                USER_ID,
                Timestamp.from(Instant.parse(sentAt)));
    }
}
