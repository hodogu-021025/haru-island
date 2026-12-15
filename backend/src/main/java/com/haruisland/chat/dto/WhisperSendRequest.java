package com.haruisland.chat.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 귓속말 보내기 요청 (specs/chat.md).
 *
 * <p>STOMP {@code /app/island/{islandId}/whisper} 로 받는다. 보낸 사람과 섬은 주소와 연결 정보에서 알아내므로 받는 사람과 내용만
 * 받는다. 전체 채팅과 주소 모양이 같아, 공통 규칙의 "보낸 사람이 지금 들어가 있는 섬인지 확인한다"가 그대로 적용된다.
 */
public record WhisperSendRequest(
        @NotNull(message = "받는 사람을 지정해 주세요") Long toUserId,
        @NotBlank(message = "보낼 내용을 입력해 주세요") @ChatContent String content) {}
