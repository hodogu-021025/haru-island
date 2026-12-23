package com.haruisland.world.dto;

import com.haruisland.world.domain.MeetingAction;
import jakarta.validation.constraints.NotNull;

/**
 * 섬 회의 요청 ({@code /app/island/{islandId}/meeting}). 누가 보냈는지는 연결에서 꺼낸다.
 *
 * <p>예: {@code { "action": "JOIN" }}, {@code { "action": "ACCEPT_FLOOR", "userId": 7 }}
 *
 * @param userId 발언권을 넘기거나 거절할 사람. {@code ACCEPT_FLOOR}·{@code DECLINE_FLOOR}에만 쓰고 나머지는 null
 */
public record MeetingRequest(
        @NotNull(message = "회의 요청의 종류가 필요합니다") MeetingAction action, Long userId) {}
