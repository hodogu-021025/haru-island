package com.haruisland.chat.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 귓속말 보내기 요청 (specs/chat.md).
 *
 * <p>STOMP {@code /app/whisper} 로 받는다. 보낸 사람은 연결 정보에서 알아내므로 받지 않는다.
 *
 * <p>주소에 섬 번호가 없어서 {@code islandId}를 본문으로 받는다. 서버는 보낸 사람과 받는 사람이 <b>둘 다 이 섬에 들어가 있는지</b>
 * 확인하므로, 섬 번호를 거짓으로 보내도 얻는 것이 없다. 거짓이면 보낸 사람이 그 섬에 없어 먼저 거절되고, 맞더라도 받는 사람이
 * 거기 없으면 거절된다. "둘 다 X섬에 있다"는 "같은 섬에 있다"와 같은 말이다 (specs/chat.md "같은 섬에 접속 중인 사람에게만").
 */
public record WhisperSendRequest(
        @NotNull(message = "받는 사람을 지정해 주세요") Long toUserId,
        @NotNull(message = "섬을 지정해 주세요") Long islandId,
        @NotBlank(message = "보낼 내용을 입력해 주세요") @ChatContent String content) {}
