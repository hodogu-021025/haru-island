package com.haruisland.calendar.domain;

import com.haruisland.auth.domain.User;
import com.haruisland.common.jpa.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 섬의 공유 일정.
 *
 * <p>시간 일정은 {@code startAt}·{@code endAt}(시각), 종일 일정은 {@code startDate}·{@code endDate}(날짜)만 채운다. 둘 다 끝은 포함하지
 * 않는다 (12월 3일 하루 종일은 {@code startDate=2026-12-03}, {@code endDate=2026-12-04}). 잘못된 조합은 DB 제약이 마지막으로 막는다.
 *
 * <p>작성자가 섬을 나가거나 탈퇴해도 일정은 지우지 않는다. 권한 판단은 서비스에서 한다.
 */
@Entity
@Table(name = "schedules")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Schedule extends BaseTimeEntity {

    /** 제목 최대 길이. DB 컬럼(VARCHAR(100))과 맞춘다. AI 초안도 제목을 100자로 자른다. */
    public static final int TITLE_MAX_LENGTH = 100;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "island_id", nullable = false, updatable = false)
    private Long islandId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "author_id", nullable = false, updatable = false)
    private User author;

    @Column(nullable = false, length = TITLE_MAX_LENGTH)
    private String title;

    @Column(name = "all_day", nullable = false)
    private boolean allDay;

    @Column(name = "start_at")
    private Instant startAt;

    @Column(name = "end_at")
    private Instant endAt;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    private Schedule(Long islandId, User author, String title) {
        this.islandId = Objects.requireNonNull(islandId, "islandId");
        this.author = Objects.requireNonNull(author, "author");
        this.title = normalizeTitle(Objects.requireNonNull(title, "title"));
    }

    /** 시각이 있는 일정. {@code endAt}은 포함하지 않는다. */
    public static Schedule timed(Long islandId, User author, String title, Instant startAt, Instant endAt) {
        Schedule schedule = new Schedule(islandId, author, title);
        schedule.allDay = false;
        schedule.startAt = Objects.requireNonNull(startAt, "startAt");
        schedule.endAt = Objects.requireNonNull(endAt, "endAt");
        return schedule;
    }

    /** 종일 일정. {@code endDate}는 포함하지 않는다. */
    public static Schedule allDay(Long islandId, User author, String title, LocalDate startDate, LocalDate endDate) {
        Schedule schedule = new Schedule(islandId, author, title);
        schedule.allDay = true;
        schedule.startDate = Objects.requireNonNull(startDate, "startDate");
        schedule.endDate = Objects.requireNonNull(endDate, "endDate");
        return schedule;
    }

    /** 제목을 저장할 모양으로 바꾼다: 앞뒤 공백 제거. */
    public static String normalizeTitle(String title) {
        return title.strip();
    }

    /** 이 일정을 쓴 회원인지. */
    public boolean isWrittenBy(Long userId) {
        return author.getId().equals(userId);
    }

    /** 시간 일정으로 고친다. 종일 일정이었으면 날짜 쌍을 비운다. */
    public void changeToTimed(String title, Instant startAt, Instant endAt) {
        this.title = normalizeTitle(Objects.requireNonNull(title, "title"));
        this.allDay = false;
        this.startAt = Objects.requireNonNull(startAt, "startAt");
        this.endAt = Objects.requireNonNull(endAt, "endAt");
        this.startDate = null;
        this.endDate = null;
    }

    /** 종일 일정으로 고친다. 시간 일정이었으면 시각 쌍을 비운다. */
    public void changeToAllDay(String title, LocalDate startDate, LocalDate endDate) {
        this.title = normalizeTitle(Objects.requireNonNull(title, "title"));
        this.allDay = true;
        this.startDate = Objects.requireNonNull(startDate, "startDate");
        this.endDate = Objects.requireNonNull(endDate, "endDate");
        this.startAt = null;
        this.endAt = null;
    }
}
