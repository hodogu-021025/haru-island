package com.haruisland.ai.domain;

import com.haruisland.common.jpa.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * AI 호출 한 번의 기록. 관리자 화면의 사용량·실패 로그가 읽는다.
 *
 * <p>사용자가 말한 내용과 LLM 응답 원문은 넣지 않는다 (specs/ai.md#ai-usage). 호출 시각은 {@code createdAt}이다.
 */
@Entity
@Table(name = "ai_calls")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AiCall extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "island_id", nullable = false)
    private Long islandId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private AiCallKind kind;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AiCallResult result;

    @Column(name = "failure_status")
    private Integer failureStatus;

    @Column(name = "failure_type", length = 100)
    private String failureType;

    @Column(name = "failure_message", length = 200)
    private String failureMessage;

    @Column(name = "duration_ms", nullable = false)
    private int durationMs;

    private AiCall(
            Long userId, Long islandId, AiCallKind kind, AiCallResult result, AiFailure failure, int durationMs) {
        this.userId = userId;
        this.islandId = islandId;
        this.kind = kind;
        this.result = result;
        if (failure != null) {
            this.failureStatus = failure.status();
            this.failureType = failure.type();
            this.failureMessage = failure.message();
        }
        this.durationMs = Math.max(durationMs, 0);
    }

    public static AiCall success(Long userId, Long islandId, AiCallKind kind, int durationMs) {
        return new AiCall(userId, islandId, kind, AiCallResult.SUCCESS, null, durationMs);
    }

    public static AiCall failure(
            Long userId, Long islandId, AiCallKind kind, AiCallResult result, AiFailure failure, int durationMs) {
        if (result == AiCallResult.SUCCESS) {
            throw new IllegalArgumentException("실패 기록에 SUCCESS를 쓰지 않습니다");
        }
        return new AiCall(userId, islandId, kind, result, failure, durationMs);
    }
}
