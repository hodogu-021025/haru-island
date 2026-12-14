package com.haruisland.chat.controller;

import com.haruisland.chat.dto.ChatSendRequest;
import com.haruisland.chat.service.ChatMessageService;
import com.haruisland.common.websocket.StompPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Controller;

/**
 * 섬 안에서 주고받는 채팅 STOMP 메시지 ({@code /app/island/{islandId}/...}). 보낸 사람은 연결의 {@link StompPrincipal}에서 꺼내고
 * 본문의 userId는 받지 않는다.
 */
@Controller
@RequiredArgsConstructor
public class ChatStompController {

    private final ChatMessageService chatMessageService;

    /** 전체 채팅 보내기. 저장한 뒤 {@code /topic/island/{islandId}/chat} 으로 그 섬에 뿌린다. */
    @MessageMapping("/island/{islandId}/chat")
    public void send(
            @DestinationVariable Long islandId, @Payload @Valid ChatSendRequest request, StompPrincipal principal) {
        chatMessageService.send(islandId, principal.user().userId(), request);
    }
}
