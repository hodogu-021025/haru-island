package com.haruisland.world.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.common.websocket.StompPrincipal;
import com.haruisland.island.IslandFacade;
import com.haruisland.island.domain.IslandErrorCode;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.web.socket.messaging.SessionSubscribeEvent;

/** 구독 직후 재확인에서 멤버가 아니면 그 섬 번호를 붙여 닫는지 ({@link IslandSubscribeRecheck}). */
class IslandSubscribeRecheckTest {

    static final long USER = 7;
    static final long ISLAND = 42;

    final IslandFacade islandFacade = mock(IslandFacade.class);
    final StompSessionRegistry registry = mock(StompSessionRegistry.class);
    final IslandSubscribeRecheck recheck = new IslandSubscribeRecheck(islandFacade, registry);

    @Test
    @DisplayName("멤버가 아니면 구독한 섬 번호로 그 연결을 닫는다 (프론트가 그 섬 구독만 지우게)")
    void revokesWithSubscribedIsland() {
        doThrow(new BusinessException(IslandErrorCode.NOT_ISLAND_MEMBER))
                .when(islandFacade)
                .requireMember(ISLAND, USER);

        recheck.recheckAfterSubscribe(subscribe("/topic/island/" + ISLAND + "/move"));

        verify(registry).revokeSession(USER, "s1", ISLAND);
    }

    @Test
    @DisplayName("섬 채널이 아니면 확인하지 않는다")
    void ignoresOtherDestinations() {
        recheck.recheckAfterSubscribe(subscribe("/user/queue/errors"));

        verifyNoInteractions(islandFacade);
        verify(registry, never()).revokeSession(any(), any(), any());
    }

    private static SessionSubscribeEvent subscribe(String destination) {
        SimpMessageHeaderAccessor accessor = SimpMessageHeaderAccessor.create(SimpMessageType.SUBSCRIBE);
        accessor.setDestination(destination);
        accessor.setSessionId("s1");
        accessor.setLeaveMutable(true);
        Message<byte[]> message = MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
        StompPrincipal user = new StompPrincipal(new AuthUser(USER, Role.USER), Instant.now());
        return new SessionSubscribeEvent(new Object(), message, user);
    }
}
