package com.haruisland.admin.domain;

import com.haruisland.common.jpa.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 사용자가 쓴 문의 한 건. 사용자는 고치거나 지울 수 없고, 답변과 상태는 관리자만 바꾼다.
 *
 * <p>내용은 일반 텍스트로만 보여 주고 HTML로 그리지 않는다. 내용은 로그에 남기지 않으므로 {@code toString}을 만들지 않는다.
 */
@Entity
@Table(name = "inquiries")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Inquiry extends BaseTimeEntity {

    /** 제목 최대 길이. DB 컬럼(VARCHAR(100))과 맞춘다. */
    public static final int TITLE_MAX_LENGTH = 100;

    /** 내용·답변 최대 길이. DB 컬럼(VARCHAR(2000))과 맞춘다. */
    public static final int CONTENT_MAX_LENGTH = 2000;

    /** 한 사람이 답변을 기다리는(OPEN) 문의를 몇 개까지 둘 수 있는지. 관리자 화면 도배를 막는다. */
    public static final int MAX_OPEN_PER_USER = 5;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private InquiryCategory category;

    @Column(nullable = false, length = TITLE_MAX_LENGTH, updatable = false)
    private String title;

    @Column(nullable = false, length = CONTENT_MAX_LENGTH, updatable = false)
    private String content;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private InquiryStatus status;

    @Column(length = CONTENT_MAX_LENGTH)
    private String answer;

    @Column(name = "answered_by")
    private Long answeredBy;

    @Column(name = "answered_at")
    private Instant answeredAt;

    private Inquiry(Long userId, InquiryCategory category, String title, String content) {
        this.userId = Objects.requireNonNull(userId, "userId");
        this.category = Objects.requireNonNull(category, "category");
        this.title = Objects.requireNonNull(title, "title").strip();
        this.content = Objects.requireNonNull(content, "content").strip();
        this.status = InquiryStatus.OPEN;
    }

    /** 새 문의. 제목·내용은 앞뒤 공백을 빼고 저장한다 (길이 검사는 요청 DTO에서 한다). */
    public static Inquiry write(Long userId, InquiryCategory category, String title, String content) {
        return new Inquiry(userId, category, title, content);
    }
}
