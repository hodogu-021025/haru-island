package com.haruisland.chat.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 전체 채팅 보내기 요청 (specs/chat.md).
 *
 * <p>STOMP {@code /app/islands/{islandId}/chat} 으로 받는다. 보낸 사람과 섬은 주소와 연결 정보에서 알아내므로 내용만 받는다.
 */
public record ChatSendRequest(
        @NotBlank(message = "보낼 내용을 입력해 주세요") @ChatContent String content) {}
