package com.haruisland.world.service;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.websocket.StompPrincipal;
import com.haruisland.island.IslandFacade;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionSubscribeEvent;

/**
 * 섬 채널 구독이 구독 기록({@code SimpUserRegistry})에 올라간 뒤 그 섬 멤버인지 한 번 더 확인한다.
 *
 * <p>{@link IslandSubscriptionGuard}를 통과한 직후, 구독이 등록되기 전에 내보내기·나가기가 커밋되면
 * {@link StompSessionRegistry#revokeIslandAccess}는 아직 구독을 보지 못해 연결을 닫지 않는다. 그러면 더는 멤버가 아닌 사람이 그 섬 채널을
 * 계속 받는다 (기본 브로커는 서버가 남의 구독을 취소할 수 없음). 이 이벤트는 구독 검사가 통과한 뒤에 오므로, 여기서 멤버가 아니면 그 사이에 접근이
 * 없어진 것이다.
 *
 * <p>구독 기록은 같은 이벤트를 받는 다른 리스너라서, 기록이 이 확인보다 먼저 돌아야 빈틈이 없다 (WebSocket 설정의
 * {@code setUserRegistryOrder}). 그러면 내보내기가 이 확인보다 먼저 커밋되면 여기서 닫고, 나중이면 {@code revokeIslandAccess}가 기록된 구독을
 * 보고 닫는다.
 *
 * <p>구독 검사({@link IslandSubscriptionGuard})는 WebSocket 설정이 만들 때 필요해서 {@link StompSessionRegistry}에 기대면 순환이 생긴다.
 * 그래서 따로 둔다.
 */
@Component
@RequiredArgsConstructor
class IslandSubscribeRecheck {

    private final IslandFacade islandFacade;
    private final StompSessionRegistry registry;

    @EventListener
    public void recheckAfterSubscribe(SessionSubscribeEvent event) {
        if (!(event.getUser() instanceof StompPrincipal principal)) {
            return;
        }
        Long islandId = IslandSubscriptionGuard.islandIdOf(
                SimpMessageHeaderAccessor.getDestination(event.getMessage().getHeaders()));
        if (islandId == null) {
            return;
        }
        Long userId = principal.user().userId();
        try {
            islandFacade.requireMember(islandId, userId);
        } catch (BusinessException notMember) {
            registry.revokeSession(
                    userId,
                    SimpMessageHeaderAccessor.getSessionId(event.getMessage().getHeaders()),
                    islandId);
        }
    }
}
