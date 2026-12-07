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
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 관리자 조치 한 건. 남기기만 하고 바꾸지 않는다 (값을 바꾸는 메서드가 없다). 조치 시각은 {@code createdAt}이다.
 *
 * <p>사유에는 신고된 채팅 원문이나 일정·하루 기록 같은 개인 기록을 넣지 않는다 (specs/admin.md "관리자도 개인 기록은 보지 못합니다").
 */
@Entity
@Table(name = "admin_actions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AdminAction extends BaseTimeEntity {

    public static final int REASON_MAX_LENGTH = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "admin_id", nullable = false)
    private Long adminId;

    @Enumerated(EnumType.STRING)
    @Column(name = "action_type", nullable = false, length = 40)
    private AdminActionType actionType;

    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", nullable = false, length = 20)
    private AdminTargetType targetType;

    @Column(name = "target_id")
    private Long targetId;

    @Column(length = REASON_MAX_LENGTH)
    private String reason;

    private AdminAction(
            Long adminId, AdminActionType actionType, AdminTargetType targetType, Long targetId, String reason) {
        this.adminId = Objects.requireNonNull(adminId, "adminId");
        this.actionType = Objects.requireNonNull(actionType, "actionType");
        this.targetType = Objects.requireNonNull(targetType, "targetType");
        this.targetId = targetId;
        this.reason = normalizeReason(reason);
    }

    public static AdminAction of(
            Long adminId, AdminActionType actionType, AdminTargetType targetType, Long targetId, String reason) {
        return new AdminAction(adminId, actionType, targetType, targetId, reason);
    }

    /** 앞뒤 공백을 빼고, 비었으면 null, 길면 500글자(코드 포인트)로 자른다. 기록은 사유 때문에 실패하지 않게 한다. */
    static String normalizeReason(String reason) {
        if (reason == null || reason.isBlank()) {
            return null;
        }
        String text = reason.strip();
        if (text.codePointCount(0, text.length()) <= REASON_MAX_LENGTH) {
            return text;
        }
        return text.substring(0, text.offsetByCodePoints(0, REASON_MAX_LENGTH)).strip();
    }
}
