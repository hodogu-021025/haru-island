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
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 섬의 여행 계획 (specs/trip.md). 끝 날짜({@code endDate})는 포함하지 않는다: 12월 5일~6일 1박 2일은 {@code startDate=12-05},
 * {@code endDate=12-07}이고 {@link #dayCount()}는 2.
 *
 * <p>장소({@link TripPlace})는 연관 관계로 두지 않는다. 여행을 지우면 DB가 장소도 함께 지운다 ({@code ON DELETE CASCADE}).
 */
@Entity
@Table(name = "trips")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Trip extends BaseTimeEntity {

    /** 제목 최대 길이. DB 컬럼(VARCHAR(50))과 맞춘다. */
    public static final int TITLE_MAX_LENGTH = 50;

    /** 여행 기간 최대 일수. DB 제약({@code ck_trips_date_range})과 맞춘다. */
    public static final int MAX_DAYS = 30;

    /** 여행 하나에 담을 수 있는 장소 수. */
    public static final int MAX_PLACES = 100;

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

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    public static Trip plan(Long islandId, User author, String title, LocalDate startDate, LocalDate endDate) {
        Trip trip = new Trip();
        trip.islandId = Objects.requireNonNull(islandId, "islandId");
        trip.author = Objects.requireNonNull(author, "author");
        trip.change(title, startDate, endDate);
        return trip;
    }

    /** 제목과 기간을 고친다. 줄어든 날에 장소가 남는지는 서비스가 먼저 확인한다. */
    public void change(String title, LocalDate startDate, LocalDate endDate) {
        this.title = Objects.requireNonNull(title, "title").strip();
        this.startDate = Objects.requireNonNull(startDate, "startDate");
        this.endDate = Objects.requireNonNull(endDate, "endDate");
    }

    /** 여행 일수 (1박 2일이면 2). 장소의 {@code dayNumber}는 1부터 이 값까지다. */
    public int dayCount() {
        return daysBetween(startDate, endDate);
    }

    public static int daysBetween(LocalDate startDate, LocalDate endDate) {
        return (int) ChronoUnit.DAYS.between(startDate, endDate);
    }

    public boolean isMadeBy(Long userId) {
        return author.getId().equals(userId);
    }
}
