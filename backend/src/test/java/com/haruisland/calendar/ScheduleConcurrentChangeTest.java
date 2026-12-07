package com.haruisland.calendar;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.haruisland.auth.domain.User;
import com.haruisland.calendar.domain.Schedule;
import com.haruisland.calendar.repository.ScheduleRepository;
import com.haruisland.support.IntegrationTest;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 한 일정을 두 요청이 동시에 지우거나 고칠 때 늦은 쪽에서 어떤 예외가 나는지 실제 PostgreSQL로 확인한다.
 *
 * <p>일정 서비스는 일정을 읽은 뒤 지우거나 고친다. 그 사이에 다른 요청이 먼저 지우면 늦은 쪽의 DELETE·UPDATE가 0행이 된다. 이때 나는
 * 예외를 공통 처리기가 {@code 409 CONFLICT}로 바꾼다 (GlobalExceptionHandlerTest). 실제로 커밋해야 재현되므로 테스트가 끝나면 직접 지운다.
 */
@IntegrationTest
class ScheduleConcurrentChangeTest {

    @Autowired
    ScheduleRepository scheduleRepository;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    EntityManager entityManager;

    @Autowired
    PlatformTransactionManager transactionManager;

    Long authorId;
    Long islandId;
    Long scheduleId;

    @BeforeEach
    void createSchedule() {
        // 닉네임은 unique라서 다른 테스트와 겹치지 않게 만든다 (2~12자, 영문·숫자).
        String nickname = "race" + (System.nanoTime() % 100_000_000);
        authorId = jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, created_at, updated_at)"
                        + " VALUES (?, 'USER', 'ACTIVE', now(), now()) RETURNING id",
                Long.class,
                nickname);
        islandId = jdbcTemplate.queryForObject(
                "INSERT INTO islands (owner_id, name, created_at, updated_at) VALUES (?, '동시 요청 섬', now(), now())"
                        + " RETURNING id",
                Long.class,
                authorId);
        scheduleId = inTransaction()
                .execute(status -> scheduleRepository
                        .saveAndFlush(Schedule.timed(
                                islandId,
                                entityManager.getReference(User.class, authorId),
                                "회의",
                                Instant.parse("2026-12-03T01:00:00Z"),
                                Instant.parse("2026-12-03T02:00:00Z")))
                        .getId());
    }

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("DELETE FROM schedules WHERE island_id = ?", islandId);
        jdbcTemplate.update("DELETE FROM islands WHERE id = ?", islandId);
        jdbcTemplate.update("DELETE FROM users WHERE id = ?", authorId);
    }

    @Test
    @DisplayName("읽은 뒤 다른 요청이 먼저 지운 일정을 지우면 OptimisticLockingFailureException이 난다")
    void deleteAfterAnotherRequestDeleted() {
        assertThatThrownBy(() -> afterAnotherRequestDeleted(scheduleRepository::delete))
                .isInstanceOf(OptimisticLockingFailureException.class);
    }

    @Test
    @DisplayName("읽은 뒤 다른 요청이 먼저 지운 일정을 고쳐도 OptimisticLockingFailureException이 난다")
    void updateAfterAnotherRequestDeleted() {
        assertThatThrownBy(() -> afterAnotherRequestDeleted(schedule -> schedule.changeToTimed(
                        "바꾼 회의", Instant.parse("2026-12-04T01:00:00Z"), Instant.parse("2026-12-04T02:00:00Z"))))
                .isInstanceOf(OptimisticLockingFailureException.class);
    }

    /** 일정 서비스와 같은 순서: 일정을 읽고 → (그 사이 다른 요청이 지우고 커밋) → 바꾸거나 지우고 flush. */
    private void afterAnotherRequestDeleted(Consumer<Schedule> change) {
        inTransaction().executeWithoutResult(status -> {
            Schedule schedule =
                    scheduleRepository.findByIdAndIslandId(scheduleId, islandId).orElseThrow();
            TransactionTemplate anotherRequest = inTransaction();
            anotherRequest.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            anotherRequest.executeWithoutResult(
                    other -> jdbcTemplate.update("DELETE FROM schedules WHERE id = ?", scheduleId));
            change.accept(schedule);
            scheduleRepository.flush();
        });
    }

    private TransactionTemplate inTransaction() {
        return new TransactionTemplate(transactionManager);
    }
}
