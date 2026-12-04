package com.haruisland.calendar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.haruisland.auth.domain.User;
import com.haruisland.calendar.domain.Schedule;
import com.haruisland.calendar.repository.ScheduleRepository;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.MutableClock;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * schedules 테이블과 Schedule 엔티티를 실제 PostgreSQL로 확인한다.
 *
 * <p>테스트마다 끝나면 되돌린다(@Transactional). 작성자와 섬은 SQL로 직접 만든다.
 */
@IntegrationTest
@Transactional
class SchedulePersistenceTest {

    @Autowired
    ScheduleRepository scheduleRepository;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    EntityManager entityManager;

    @Autowired
    MutableClock clock;

    Long authorId;
    User author;
    Long islandId;

    @BeforeEach
    void createAuthorAndIsland() {
        authorId = jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, created_at, updated_at)"
                        + " VALUES ('일정작성자', 'USER', 'ACTIVE', now(), now()) RETURNING id",
                Long.class);
        author = entityManager.getReference(User.class, authorId);
        islandId = jdbcTemplate.queryForObject(
                "INSERT INTO islands (owner_id, name, created_at, updated_at)"
                        + " VALUES (?, '일정작성자의 섬', now(), now()) RETURNING id",
                Long.class,
                authorId);
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    @DisplayName("시간 일정을 저장하면 시각 쌍만 채워지고 제목은 앞뒤 공백이 빠진다")
    void savesTimedSchedule() {
        clock.fixAt(Instant.parse("2026-12-03T09:00:00Z"));
        Instant start = Instant.parse("2026-12-03T10:00:00Z");
        Instant end = Instant.parse("2026-12-03T11:00:00Z");

        Schedule saved = scheduleRepository.saveAndFlush(Schedule.timed(islandId, author, "  회의 ", start, end));
        entityManager.clear();
        Schedule found = scheduleRepository.findById(saved.getId()).orElseThrow();

        assertThat(found.getIslandId()).isEqualTo(islandId);
        assertThat(found.getAuthor().getId()).isEqualTo(authorId);
        assertThat(found.getTitle()).isEqualTo("회의");
        assertThat(found.isAllDay()).isFalse();
        assertThat(found.getStartAt()).isEqualTo(start);
        assertThat(found.getEndAt()).isEqualTo(end);
        assertThat(found.getStartDate()).isNull();
        assertThat(found.getEndDate()).isNull();
        assertThat(found.getCreatedAt()).isEqualTo(Instant.parse("2026-12-03T09:00:00Z"));
        assertThat(found.isWrittenBy(authorId)).isTrue();
        assertThat(found.isWrittenBy(authorId + 1)).isFalse();
    }

    @Test
    @DisplayName("종일 일정을 저장하면 날짜 쌍만 채워진다 (끝 날짜는 포함하지 않음)")
    void savesAllDaySchedule() {
        LocalDate start = LocalDate.parse("2026-12-03");
        LocalDate end = LocalDate.parse("2026-12-04");

        Schedule saved = scheduleRepository.saveAndFlush(Schedule.allDay(islandId, author, "생일", start, end));
        entityManager.clear();
        Schedule found = scheduleRepository.findById(saved.getId()).orElseThrow();

        assertThat(found.isAllDay()).isTrue();
        assertThat(found.getStartDate()).isEqualTo(start);
        assertThat(found.getEndDate()).isEqualTo(end);
        assertThat(found.getStartAt()).isNull();
        assertThat(found.getEndAt()).isNull();
    }

    @Test
    @DisplayName("작성자가 탈퇴해도 일정은 남는다")
    void scheduleSurvivesWithdrawnAuthor() {
        Schedule saved = scheduleRepository.saveAndFlush(Schedule.allDay(
                islandId, author, "남는 일정", LocalDate.parse("2026-12-03"), LocalDate.parse("2026-12-04")));

        jdbcTemplate.update(
                "UPDATE users SET nickname = NULL, status = 'WITHDRAWN', withdrawn_at = now() WHERE id = ?", authorId);
        entityManager.clear();

        Schedule found = scheduleRepository.findById(saved.getId()).orElseThrow();
        assertThat(found.getAuthor().displayName()).isEqualTo(User.WITHDRAWN_DISPLAY_NAME);
    }

    static Stream<Arguments> invalidRows() {
        return Stream.of(
                Arguments.of("시간 일정인데 시각이 없음", "'제목', false, NULL, NULL, NULL, NULL"),
                Arguments.of(
                        "시간 일정인데 날짜도 있음",
                        "'제목', false, '2026-12-03T10:00:00Z', '2026-12-03T11:00:00Z', '2026-12-03', '2026-12-04'"),
                Arguments.of("종일 일정인데 날짜가 없음", "'제목', true, NULL, NULL, NULL, NULL"),
                Arguments.of(
                        "종일 일정인데 시각도 있음",
                        "'제목', true, '2026-12-03T10:00:00Z', '2026-12-03T11:00:00Z', '2026-12-03', '2026-12-04'"),
                Arguments.of("종일 일정인데 끝 날짜만 있음", "'제목', true, NULL, NULL, NULL, '2026-12-04'"),
                Arguments.of("끝 시각이 시작과 같음", "'제목', false, '2026-12-03T10:00:00Z', '2026-12-03T10:00:00Z', NULL, NULL"),
                Arguments.of(
                        "끝 시각이 시작보다 이름", "'제목', false, '2026-12-03T10:00:00Z', '2026-12-03T09:00:00Z', NULL, NULL"),
                Arguments.of("끝 날짜가 시작과 같음 (끝은 포함하지 않음)", "'제목', true, NULL, NULL, '2026-12-03', '2026-12-03'"),
                Arguments.of("빈 제목", "'', true, NULL, NULL, '2026-12-03', '2026-12-04'"),
                Arguments.of("앞뒤 공백이 있는 제목", "' 제목 ', true, NULL, NULL, '2026-12-03', '2026-12-04'"),
                Arguments.of("101자 제목", "'" + "가".repeat(101) + "', true, NULL, NULL, '2026-12-03', '2026-12-04'"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidRows")
    @DisplayName("잘못된 일정 행은 DB 제약이 막는다")
    void databaseRejectsInvalidRows(String reason, String titleAllDayStartEnd) {
        assertThatThrownBy(() -> insert(authorId, titleAllDayStartEnd))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("없는 섬에 일정을 둘 수 없다")
    void islandMustExist() {
        assertThatThrownBy(() -> jdbcTemplate.update(
                        "INSERT INTO schedules (island_id, author_id, title, all_day, start_date, end_date,"
                                + " created_at, updated_at) VALUES (-1, ?, '제목', true, '2026-12-03', '2026-12-04',"
                                + " now(), now())",
                        authorId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("섬이 지워지면 그 섬의 일정도 함께 지워진다")
    void schedulesAreDeletedWithIsland() {
        Long scheduleId = insert(authorId, "'제목', true, NULL, NULL, '2026-12-03', '2026-12-04'");

        jdbcTemplate.update("DELETE FROM islands WHERE id = ?", islandId);

        Integer count =
                jdbcTemplate.queryForObject("SELECT count(*) FROM schedules WHERE id = ?", Integer.class, scheduleId);
        assertThat(count).isZero();
    }

    @Test
    @DisplayName("없는 회원을 작성자로 둘 수 없다")
    void authorMustExist() {
        assertThatThrownBy(() -> insert(-1L, "'제목', true, NULL, NULL, '2026-12-03', '2026-12-04'"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("100자 제목은 저장된다")
    void hundredCharacterTitleIsAllowed() {
        insert(authorId, "'" + "가".repeat(100) + "', true, NULL, NULL, '2026-12-03', '2026-12-04'");
    }

    /** 엔티티를 거치지 않고 SQL로 직접 넣는다. 엔티티는 잘못된 조합을 만들기 어려워서, DB 제약은 이렇게 확인한다. */
    private Long insert(Long author, String titleAllDayStartAtEndAtStartDateEndDate) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO schedules (island_id, author_id, title, all_day, start_at, end_at, start_date, end_date,"
                        + " created_at, updated_at) VALUES (" + islandId + ", " + author + ", "
                        + titleAllDayStartAtEndAtStartDateEndDate + ", now(), now()) RETURNING id",
                Long.class);
    }
}
