package com.haruisland.ai.dto;

import com.haruisland.ai.domain.AiCall;
import com.haruisland.ai.domain.AiCallKind;
import com.haruisland.ai.domain.AiCallResult;
import java.time.Instant;

/** 실패한 AI 호출 한 건. 말한 내용과 LLM 답은 저장하지 않으므로 원인만 있다. */
public record AiFailureResponse(
        Long id,
        Instant createdAt,
        Long userId,
        Long islandId,
        AiCallKind kind,
        AiCallResult result,
        Integer failureStatus,
        String failureType,
        String failureMessage,
        int durationMs) {

    public static AiFailureResponse from(AiCall call) {
        return new AiFailureResponse(
                call.getId(),
                call.getCreatedAt(),
                call.getUserId(),
                call.getIslandId(),
                call.getKind(),
                call.getResult(),
                call.getFailureStatus(),
                call.getFailureType(),
                call.getFailureMessage(),
                call.getDurationMs());
    }
}
