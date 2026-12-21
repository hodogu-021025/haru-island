package com.haruisland.chat.controller;

import com.haruisland.chat.dto.ChatSendRequest;
import com.haruisland.chat.dto.TypingRequest;
import com.haruisland.chat.dto.WhisperSendRequest;
import com.haruisland.chat.service.ChatMessageService;
import com.haruisland.chat.service.LocalChatService;
import com.haruisland.chat.service.TypingService;
import com.haruisland.chat.service.WhisperService;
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
    private final LocalChatService localChatService;
    private final WhisperService whisperService;
    private final TypingService typingService;

    /** 전체 채팅 보내기. 저장한 뒤 {@code /topic/island/{islandId}/chat} 으로 그 섬에 뿌린다. */
    @MessageMapping("/island/{islandId}/chat")
    public void send(
            @DestinationVariable Long islandId, @Payload @Valid ChatSendRequest request, StompPrincipal principal) {
        chatMessageService.send(islandId, principal.user().userId(), request);
    }

    /** 근접 말풍선 보내기. 가까이 있는 사람 각자의 {@code /user/queue/chat/local} 로만 간다. 저장하지 않는다. */
    @MessageMapping("/island/{islandId}/chat/local")
    public void sendLocal(
            @DestinationVariable Long islandId, @Payload @Valid ChatSendRequest request, StompPrincipal principal) {
        localChatService.send(islandId, principal.user().userId(), request);
    }

    /** 귓속말 보내기. 같은 섬에 있는 받는 사람의 {@code /user/queue/whisper} 로만 간다. 저장하지 않는다. */
    @MessageMapping("/island/{islandId}/whisper")
    public void whisper(
            @DestinationVariable Long islandId, @Payload @Valid WhisperSendRequest request, StompPrincipal principal) {
        whisperService.send(islandId, principal.user().userId(), request);
    }

    /**
     * 채팅을 쓰는 중인지 알리기. 가까이 있는 사람 각자의 {@code /user/queue/chat/typing} 으로만 간다. 저장하지 않는다.
     *
     * <p>그 섬에 없거나 너무 자주 보내면 에러를 보내지 않고 버린다 ({@link TypingService}).
     */
    @MessageMapping("/island/{islandId}/typing")
    public void typing(
            @DestinationVariable Long islandId, @Payload @Valid TypingRequest request, StompPrincipal principal) {
        typingService.announce(islandId, principal.user().userId(), request.typing());
    }
}
