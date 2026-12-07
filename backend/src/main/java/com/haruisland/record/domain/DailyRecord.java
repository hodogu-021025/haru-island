package com.haruisland.record.domain;

import com.haruisland.common.jpa.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 한 회원의 하루 기록. 회원 + 날짜마다 1개이고 다시 쓰면 덮어쓴다.
 *
 * <p>나만 보는 기록이라 회원을 연관 관계로 읽을 일이 없어 id만 둔다. 내용은 로그에 남기지 않으므로 {@code toString}을 만들지 않는다.
 */
@Entity
@Table(name = "daily_records")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DailyRecord extends BaseTimeEntity {

    /** 한 줄 최대 길이. DB 컬럼(VARCHAR(100))과 맞춘다. */
    public static final int CONTENT_MAX_LENGTH = 100;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "record_date", nullable = false, updatable = false)
    private LocalDate recordDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Mood mood;

    @Column(length = CONTENT_MAX_LENGTH)
    private String content;

    private DailyRecord(Long userId, LocalDate recordDate) {
        this.userId = Objects.requireNonNull(userId, "userId");
        this.recordDate = Objects.requireNonNull(recordDate, "recordDate");
    }

    public static DailyRecord write(Long userId, LocalDate recordDate, Mood mood, String content) {
        DailyRecord record = new DailyRecord(userId, recordDate);
        record.rewrite(mood, content);
        return record;
    }

    /** 기분과 한 줄을 덮어쓴다. */
    public void rewrite(Mood mood, String content) {
        this.mood = Objects.requireNonNull(mood, "mood");
        this.content = normalizeContent(content);
    }

    /** 한 줄을 저장할 모양으로 바꾼다: 앞뒤 공백을 빼고, 비었으면 {@code null}. */
    public static String normalizeContent(String content) {
        if (content == null) {
            return null;
        }
        String stripped = content.strip();
        return stripped.isEmpty() ? null : stripped;
    }
}
