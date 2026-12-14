package com.haruisland.chat.controller;

import com.haruisland.chat.dto.WhisperSendRequest;
import com.haruisland.chat.service.WhisperService;
import com.haruisland.common.websocket.StompPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Controller;

/**
 * 귓속말 STOMP 메시지 ({@code /app/whisper}). 보낸 사람은 연결의 {@link StompPrincipal}에서 꺼내고 본문의 userId는 받지 않는다.
 *
 * <p>주소에 섬 번호가 없어 {@link ChatStompController}({@code /app/island/{islandId}/...})와 나눠 둔다.
 */
@Controller
@RequiredArgsConstructor
public class WhisperStompController {

    private final WhisperService whisperService;

    /** 같은 섬에 있는 사람에게 귓속말을 보낸다. 받는 사람의 {@code /user/queue/whisper} 로만 간다. */
    @MessageMapping("/whisper")
    public void whisper(@Payload @Valid WhisperSendRequest request, StompPrincipal principal) {
        whisperService.send(principal.user().userId(), request);
    }
}
