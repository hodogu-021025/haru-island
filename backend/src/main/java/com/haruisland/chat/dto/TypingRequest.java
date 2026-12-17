package com.haruisland.chat.dto;

import jakarta.validation.constraints.NotNull;

/**
 * "쓰는 중" 알리기 요청 (specs/chat.md "쓰는 중 표시"). STOMP {@code /app/island/{islandId}/typing}.
 *
 * <p>누가 쓰는지와 어느 섬인지는 연결 정보와 주소에서 알아내므로 쓰는 중인지만 받는다.
 *
 * @param typing 쓰고 있으면 true (쓰는 동안 되풀이해 보낸다), 그만 썼으면 false
 */
public record TypingRequest(
        @NotNull(message = "쓰는 중인지 알려 주세요") Boolean typing) {}
