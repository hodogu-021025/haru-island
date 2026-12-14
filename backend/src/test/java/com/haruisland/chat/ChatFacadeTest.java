package com.haruisland.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.haruisland.support.IntegrationTest;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * 다른 기능(관리자)이 읽는 두 숫자를 확인한다 (specs/admin.md "대시보드 숫자", "회원 상세").
 *
 * <p>회원 번호를 고정하지 않고 DB가 만들게 둔다. 미처리 신고 수는 섬을 가리지 않는 전체 수라, 앞뒤 테스트가 넣은 행이 섞이지 않게
 * 넣기 전 수와 견준다.
 */
@IntegrationTest
@Transactional
class ChatFacadeTest {

    private static final AtomicInteger NICKNAMES = new AtomicInteger();

    @Autowired
    ChatFacade chatFacade;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("미처리 신고만 센다 (처리를 끝낸 신고는 빼고)")
    void countOpenReports() {
        long before = chatFacade.countOpenReports();
        long reporter = insertUser();
        long admin = insertUser();
        insertOpenReport(reporter, insertUser());
        insertOpenReport(reporter, insertUser());
        insertResolvedReport(reporter, insertUser(), "WARNED", admin);
        insertResolvedReport(reporter, insertUser(), "DISMISSED", admin);

        assertThat(chatFacade.countOpenReports()).isEqualTo(before + 2);
    }

    @Test
    @DisplayName("그 회원이 받은 경고만 센다. 이미 확인한 경고도 센다")
    void countWarnings() {
        long warned = insertUser();
        long other = insertUser();
        long reporter = insertUser();
        insertWarning(warned, insertOpenReport(reporter, warned));
        long confirmed = insertOpenReport(reporter, insertUser());
        insertWarning(warned, confirmed);
        jdbcTemplate.update("UPDATE warnings SET confirmed_at = now() WHERE report_id = ?", confirmed);
        insertWarning(other, insertOpenReport(reporter, other));

        assertThat(chatFacade.countWarnings(warned)).isEqualTo(2);
        assertThat(chatFacade.countWarnings(other)).isEqualTo(1);
    }

    @Test
    @DisplayName("경고가 없거나 없는 회원이면 0이고, 예외를 던지지 않는다")
    void countWarningsIsZero() {
        assertThat(chatFacade.countWarnings(insertUser())).isZero();
        assertThat(chatFacade.countWarnings(Long.MAX_VALUE)).isZero();
    }

    private long insertUser() {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, created_at, updated_at)"
                        + " VALUES (?, 'USER', 'ACTIVE', now(), now()) RETURNING id",
                Long.class,
                "경고" + NICKNAMES.incrementAndGet());
    }

    /** 아직 처리하지 않은 회원 신고. 회원 신고라 복사할 원문이 없다 (ck_reports_copied_content). */
    private long insertOpenReport(long reporterId, long targetId) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO reports (reporter_id, target_type, target_id, reason, status, created_at, updated_at)"
                        + " VALUES (?, 'USER', ?, 'ABUSE', 'OPEN', now(), now()) RETURNING id",
                Long.class,
                reporterId,
                targetId);
    }

    /** 처리를 끝낸 신고. 처리한 관리자와 시각은 함께 있어야 한다 (ck_reports_resolved_fields). */
    private long insertResolvedReport(long reporterId, long targetId, String status, long adminId) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO reports (reporter_id, target_type, target_id, reason, status,"
                        + " resolved_by, resolved_at, created_at, updated_at)"
                        + " VALUES (?, 'USER', ?, 'ABUSE', ?, ?, now(), now(), now()) RETURNING id",
                Long.class,
                reporterId,
                targetId,
                status,
                adminId);
    }

    /** 아직 확인하지 않은 경고. 경고 하나에 신고 하나다 (uq_warnings_report_id). */
    private void insertWarning(long userId, long reportId) {
        jdbcTemplate.update(
                "INSERT INTO warnings (user_id, report_id, reason, created_at, updated_at)"
                        + " VALUES (?, ?, '욕설', now(), now())",
                userId,
                reportId);
    }
}
