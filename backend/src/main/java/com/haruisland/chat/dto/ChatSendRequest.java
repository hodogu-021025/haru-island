package com.haruisland.chat.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 채팅 보내기 요청 (specs/chat.md).
 *
 * <p>STOMP {@code /app/island/{islandId}/chat}(전체 채팅)과 {@code /app/island/{islandId}/chat/local}(근접 말풍선)이 같이
 * 쓴다. 둘 다 보낸 사람과 섬을 주소와 연결 정보에서 알아내므로 내용만 받는다.
 */
public record ChatSendRequest(
        @NotBlank(message = "보낼 내용을 입력해 주세요") @ChatContent String content) {}
