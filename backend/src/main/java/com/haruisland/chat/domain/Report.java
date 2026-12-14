package com.haruisland.chat.domain;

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
 * 신고 한 건 (specs/admin.md "신고"). 사용자가 넣고 관리자가 처리한다. 사용자는 고치거나 지울 수 없다.
 *
 * <p>메시지 신고는 신고할 때 원문을 복사해 둔다. 섬이 지워지면 그 섬의 채팅 기록도 함께 지워지는데, 복사해 두면 그래도 처리할 수 있다
 * (specs/chat.md). 그래서 {@code targetId}에는 FK가 없다.
 */
@Entity
@Table(name = "reports")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Report extends BaseTimeEntity {

    /** 설명 최대 길이. DB 컬럼(VARCHAR(500))과 맞춘다. */
    public static final int DESCRIPTION_MAX_LENGTH = 500;

    /** 복사한 원문 최대 길이. 채팅 메시지와 같다. */
    public static final int COPIED_CONTENT_MAX_LENGTH = ChatMessage.CONTENT_MAX_LENGTH;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "reporter_id", nullable = false, updatable = false)
    private Long reporterId;

    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", nullable = false, length = 20, updatable = false)
    private ReportTargetType targetType;

    /** 대상 행의 id. 회원 신고면 회원 id, 메시지 신고면 메시지 id. FK는 걸지 않는다. */
    @Column(name = "target_id", nullable = false, updatable = false)
    private Long targetId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private ReportReason reason;

    /** 신고자가 쓴 설명. 사유만 고르고 비워 둘 수 있다. */
    @Column(length = DESCRIPTION_MAX_LENGTH, updatable = false)
    private String description;

    /** 신고할 때 복사해 둔 메시지 원문. 회원 신고면 null. */
    @Column(name = "copied_content", length = COPIED_CONTENT_MAX_LENGTH, updatable = false)
    private String copiedContent;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReportStatus status;

    @Column(name = "resolved_by")
    private Long resolvedBy;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    private Report(
            Long reporterId,
            ReportTargetType targetType,
            Long targetId,
            ReportReason reason,
            String description,
            String copiedContent) {
        this.reporterId = Objects.requireNonNull(reporterId, "reporterId");
        this.targetType = Objects.requireNonNull(targetType, "targetType");
        this.targetId = Objects.requireNonNull(targetId, "targetId");
        this.reason = Objects.requireNonNull(reason, "reason");
        this.description = normalizeDescription(description);
        this.copiedContent = copiedContent;
        this.status = ReportStatus.OPEN;
    }

    /** 회원 신고. 복사할 원문이 없다. */
    public static Report ofUser(Long reporterId, Long targetUserId, ReportReason reason, String description) {
        return new Report(reporterId, ReportTargetType.USER, targetUserId, reason, description, null);
    }

    /** 전체 채팅 메시지 신고. 원문을 복사해 둔다 (원본이 지워져도 처리할 수 있게). */
    public static Report ofChatMessage(
            Long reporterId, Long messageId, ReportReason reason, String description, String copiedContent) {
        return new Report(
                reporterId,
                ReportTargetType.CHAT_MESSAGE,
                messageId,
                reason,
                description,
                Objects.requireNonNull(copiedContent, "copiedContent"));
    }

    /**
     * 설명을 저장할 모양으로. 비어 있거나 공백뿐이면 null로 둔다.
     *
     * <p>DB가 빈 문자열을 받지 않는다 ({@code ck_reports_description}). 설명란을 비워 두고 보내면 ""가 오는데, 그건 "설명 없음"이지
     * 잘못된 입력이 아니다.
     */
    private static String normalizeDescription(String description) {
        if (description == null) {
            return null;
        }
        String stripped = description.strip();
        return stripped.isEmpty() ? null : stripped;
    }

    public boolean isOpen() {
        return status == ReportStatus.OPEN;
    }

    /**
     * 관리자가 처리한다. 상태·처리 관리자·처리 시각을 한꺼번에 바꾼다 (DB CHECK가 셋을 함께 묶는다).
     *
     * <p>이미 처리한 신고는 다시 처리하지 않는다. 두 관리자가 동시에 눌렀을 때 나중 것이 말없이 덮어쓰기 때문이다. 부르는 쪽이 먼저
     * {@link #isOpen()}으로 확인한다.
     */
    public void resolve(Long adminId, ReportStatus result, Instant now) {
        if (!isOpen()) {
            throw new IllegalStateException("이미 처리한 신고");
        }
        if (result == ReportStatus.OPEN) {
            throw new IllegalArgumentException("처리 결과가 OPEN일 수 없음");
        }
        this.status = Objects.requireNonNull(result, "result");
        this.resolvedBy = Objects.requireNonNull(adminId, "adminId");
        this.resolvedAt = Objects.requireNonNull(now, "now");
    }
}
