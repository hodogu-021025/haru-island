package com.haruisland.world.dto;

import com.haruisland.world.domain.MeetingAction;
import jakarta.validation.constraints.NotNull;

/**
 * 섬 회의 요청 ({@code /app/island/{islandId}/meeting}). 누가 보냈는지는 연결에서 꺼낸다.
 *
 * <p>예: {@code { "action": "JOIN" }}
 */
public record MeetingRequest(
        @NotNull(message = "회의 요청의 종류가 필요합니다") MeetingAction action) {}
