package com.haruisland.world.controller;

import com.haruisland.common.websocket.StompPrincipal;
import com.haruisland.world.dto.Pose;
import com.haruisland.world.service.IslandEnterService;
import com.haruisland.world.service.IslandPresence;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.stereotype.Controller;

/**
 * 섬 안에서 주고받는 STOMP 메시지 ({@code /app/island/{islandId}/...}). 보낸 사람은 연결의 {@link StompPrincipal}에서 꺼내고 본문의
 * userId는 받지 않는다.
 */
@Controller
@RequiredArgsConstructor
public class IslandStompController {

    private final IslandEnterService enterService;
    private final IslandPresence presence;

    /** 섬 입장. 응답은 {@code /user/queue/island/snapshot}, 다른 사람에게는 presence 채널의 {@code JOIN}. */
    @MessageMapping("/island/{islandId}/enter")
    public void enter(
            @DestinationVariable Long islandId,
            @Header(SimpMessageHeaderAccessor.SESSION_ID_HEADER) String sessionId,
            StompPrincipal principal) {
        enterService.enter(principal.user().userId(), sessionId, islandId);
    }

    /** 내 위치. 지금 들어가 있는 섬이면 {@code /topic/island/{islandId}/move}로 userId를 붙여 중계한다. */
    @MessageMapping("/island/{islandId}/move")
    public void move(@DestinationVariable Long islandId, @Payload @Valid Pose pose, StompPrincipal principal) {
        presence.move(principal.user().userId(), islandId, pose);
    }
}
