package com.haruisland.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.haruisland.chat.domain.ReportResolveAction;
import com.haruisland.chat.dto.ReportResolveRequest;
import com.haruisland.chat.service.AdminReportService;
import com.haruisland.support.IntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 경고 알림은 커밋된 뒤에만 보낸다 (specs/admin.md "접속 중이면 /user/queue/notifications로 바로").
 *
 * <p>커밋을 확인해야 하므로 이 테스트는 트랜잭션으로 감싸지 않는다. 넣은 행은 끝날 때 지운다 ({@code InviteNotificationTest}와
 * 같은 방식).
 */
@IntegrationTest
class WarningNotificationTest {

    @Autowired
    AdminReportService adminReportService;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    TransactionTemplate transactionTemplate;

    @MockitoSpyBean
    SimpMessagingTemplate messagingTemplate;

    long admin;
    long reporter;
    long target;
    long reportId;

    @BeforeEach
    void setUp() {
        admin = insertUser("경고알림관리자", "ADMIN");
        reporter = insertUser("경고알림신고자", "USER");
        target = insertUser("경고알림대상", "USER");
        reportId = jdbcTemplate.queryForObject(
                "INSERT INTO reports (reporter_id, target_type, target_id, reason, status, created_at, updated_at)"
                        + " VALUES (?, 'USER', ?, 'ABUSE', 'OPEN', now(), now()) RETURNING id",
                Long.class,
                reporter,
                target);
    }

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("DELETE FROM admin_actions WHERE admin_id = ?", admin);
        jdbcTemplate.update("DELETE FROM warnings WHERE user_id = ?", target);
        jdbcTemplate.update("DELETE FROM reports WHERE reporter_id = ?", reporter);
        jdbcTemplate.update("DELETE FROM users WHERE id IN (?, ?, ?)", admin, reporter, target);
    }

    @Test
    @DisplayName("경고가 커밋되면 받은 사람에게 알림을 보낸다")
    void notifiesAfterCommit() {
        warn();

        assertThat(warningsOf(target)).isEqualTo(1);
        verify(messagingTemplate)
                .convertAndSendToUser(eq(String.valueOf(target)), eq("/queue/notifications"), any(Object.class));
    }

    @Test
    @DisplayName("경고가 되돌려지면 알림을 보내지 않는다 (저장되지 않은 경고의 배너가 뜨면 안 된다)")
    void noNotificationOnRollback() {
        transactionTemplate.executeWithoutResult(status -> {
            warn();
            status.setRollbackOnly();
        });

        assertThat(warningsOf(target)).isZero();
        verify(messagingTemplate, never())
                .convertAndSendToUser(any(String.class), any(String.class), any(Object.class));
    }

    /** 관리자가 신고를 경고로 처리한다. 경고가 나오는 길은 이것 하나다. */
    private void warn() {
        adminReportService.resolve(admin, reportId, new ReportResolveRequest(ReportResolveAction.WARN, "욕설", null));
    }

    private long insertUser(String nickname, String role) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, created_at, updated_at)"
                        + " VALUES (?, ?, 'ACTIVE', now(), now()) RETURNING id",
                Long.class,
                nickname,
                role);
    }

    private long warningsOf(long userId) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM warnings WHERE user_id = ?", Long.class, userId);
    }
}
