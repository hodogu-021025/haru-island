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
import java.util.UUID;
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

    /** 종료 사유 최대 길이. DB 컬럼(VARCHAR(200))과 맞춘다. */
    public static final int CLOSE_REASON_MAX_LENGTH = 200;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "request_id", updatable = false)
    private UUID requestId;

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

    /** 관리자가 닫을 때 남긴 사유. 관리자만 본다. 닫힌 문의에만 있고, 비워 두고 닫았거나 닫히지 않았으면 null. */
    @Column(name = "close_reason", length = CLOSE_REASON_MAX_LENGTH)
    private String closeReason;

    private Inquiry(Long userId, InquiryCategory category, String title, String content, UUID requestId) {
        this.userId = Objects.requireNonNull(userId, "userId");
        this.category = Objects.requireNonNull(category, "category");
        this.title = Objects.requireNonNull(title, "title").strip();
        this.content = Objects.requireNonNull(content, "content").strip();
        this.requestId = requestId;
        this.status = InquiryStatus.OPEN;
    }

    /** 새 문의. 제목·내용은 앞뒤 공백을 빼고 저장한다 (길이 검사는 요청 DTO에서 한다). */
    public static Inquiry write(Long userId, InquiryCategory category, String title, String content, UUID requestId) {
        return new Inquiry(userId, category, title, content, requestId);
    }

    /** 답변이 있는지. */
    public boolean isAnswered() {
        return answer != null;
    }

    /**
     * 관리자가 답변한다. 상태는 {@code ANSWERED}가 된다 (답변 없이 닫힌 문의도 답하면 다시 열림). 답변은 앞뒤 공백을 빼고 저장한다.
     *
     * <p>이미 답변이 있으면 덮어쓰지 않는다. 처음 답변이 남지 않고, 두 관리자가 동시에 답하면 나중 답변이 말없이 덮어쓰기 때문이다. 부르는 쪽이 먼저
     * {@link #isAnswered()}로 확인한다.
     */
    public void answer(Long adminId, String answer, Instant now) {
        if (isAnswered()) {
            throw new IllegalStateException("이미 답변한 문의");
        }
        this.answer = Objects.requireNonNull(answer, "answer").strip();
        this.answeredBy = Objects.requireNonNull(adminId, "adminId");
        this.answeredAt = Objects.requireNonNull(now, "now");
        this.status = InquiryStatus.ANSWERED;
        this.closeReason = null;
    }

    /**
     * 처리 상태를 바꾼다. 닫기({@code CLOSED})는 언제나 되고, 다시 열기는 답변이 없으면 {@code OPEN}, 있으면 {@code ANSWERED}로만 된다
     * (DB CHECK와 같은 규칙). 답변을 다는 것은 {@link #answer}로 한다.
     *
     * <p>닫을 때는 {@code closeReason}(없으면 null)을 앞뒤 공백을 빼고 남기고, 다시 열면 지운다. 닫지 않을 때 넘긴 사유는 쓰지 않는다.
     *
     * @return 바꿀 수 있으면 true. 지금 상태와 맞지 않으면 false이고 아무것도 바꾸지 않는다
     */
    public boolean changeStatus(InquiryStatus next, String closeReason) {
        boolean allowed = switch (Objects.requireNonNull(next, "next")) {
            case CLOSED -> true;
            case OPEN -> !isAnswered();
            case ANSWERED -> isAnswered();
        };
        if (allowed) {
            this.status = next;
            this.closeReason = next == InquiryStatus.CLOSED && closeReason != null ? closeReason.strip() : null;
        }
        return allowed;
    }
}
