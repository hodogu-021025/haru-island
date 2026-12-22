package com.haruisland.world.controller;

import com.haruisland.common.websocket.StompPrincipal;
import com.haruisland.world.dto.MeetingRequest;
import com.haruisland.world.dto.Pose;
import com.haruisland.world.service.IslandEnterService;
import com.haruisland.world.service.IslandMeetings;
import com.haruisland.world.service.IslandPresence;
import com.haruisland.world.service.StompSessionRegistry;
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
    private final IslandMeetings meetings;
    private final StompSessionRegistry registry;

    /** 섬 입장. 응답은 {@code /user/queue/island/snapshot}, 다른 사람에게는 presence 채널의 {@code JOIN}. */
    @MessageMapping("/island/{islandId}/enter")
    public void enter(
            @DestinationVariable Long islandId,
            @Header(SimpMessageHeaderAccessor.SESSION_ID_HEADER) String sessionId,
            StompPrincipal principal) {
        enterService.enter(principal.user().userId(), sessionId, islandId);
    }

    /**
     * 섬 화면을 떠났다 (관리자 화면·결제 화면으로 이동). 기다리지 않고 바로 퇴장시켜 다른 사람에게 {@code LEAVE}를 보낸다.
     *
     * <p>실시간 연결은 화면을 옮겨도 유지되므로(사용자당 연결 하나), 이 메시지가 없으면 서버는 계속 섬에 있는 것으로 본다: 다른 사람 화면에
     * 멈춘 아바타가 남고, 근접 말풍선·음성 방의 대상에도 남는다. 섬에 없으면 아무 일도 하지 않는다.
     */
    @MessageMapping("/island/leave")
    public void leave(@Header(SimpMessageHeaderAccessor.SESSION_ID_HEADER) String sessionId, StompPrincipal principal) {
        registry.leaveIfCurrent(principal.user().userId(), sessionId);
    }

    /** 내 위치. 지금 들어가 있는 섬이면 {@code /topic/island/{islandId}/move}로 userId를 붙여 중계한다. */
    @MessageMapping("/island/{islandId}/move")
    public void move(@DestinationVariable Long islandId, @Payload @Valid Pose pose, StompPrincipal principal) {
        presence.move(principal.user().userId(), islandId, pose);
    }

    /**
     * 섬 회의 요청 (열기·참석·나가기·진행·끝내기, 발언권). 받아들이면 바뀐 상태를 {@code /topic/island/{islandId}/meeting}으로 그 섬에 알린다.
     * 그 섬에 들어와 있지 않거나 할 수 없는 요청이면 아무 일도 하지 않는다 (specs/world.md "회의 알림과 참석").
     */
    @MessageMapping("/island/{islandId}/meeting")
    public void meeting(
            @DestinationVariable Long islandId, @Payload @Valid MeetingRequest request, StompPrincipal principal) {
        meetings.handle(principal.user().userId(), islandId, request.action(), request.userId());
    }
}
