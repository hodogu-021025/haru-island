package com.haruisland.world;

import com.haruisland.common.websocket.WsCloseReason;
import com.haruisland.world.service.IslandPresence;
import com.haruisland.world.service.StompSessionRegistry;
import java.util.EnumSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 다른 기능이 실시간 연결(world) 기능을 쓸 때 부르는 유일한 입구. */
@Component
@RequiredArgsConstructor
public class WorldFacade {

    /** 다른 기능이 연결을 끊을 때 쓸 수 있는 사유. 만료·교체·토큰 오류는 world 기능이 스스로 판단한다. */
    private static final Set<WsCloseReason> EXTERNAL_REASONS = EnumSet.of(
            WsCloseReason.OTHER_DEVICE_LOGIN,
            WsCloseReason.LOGGED_OUT,
            WsCloseReason.ISLAND_ACCESS_REVOKED,
            WsCloseReason.ACCOUNT_SUSPENDED,
            WsCloseReason.FORCE_DISCONNECTED);

    private final StompSessionRegistry sessionRegistry;
    private final IslandPresence presence;

    /**
     * 그 사람이 지금 그 섬에 들어가 있는지 (섬 입장 메시지로 들어간 섬). {@code /app/island/{islandId}/...}로 온 채팅·말풍선이 보낸 사람이
     * 지금 있는 섬으로 온 것인지 확인할 때 쓴다 (specs/chat.md "공통 규칙"). 아닐 때 버릴지 에러로 알릴지는 부르는 쪽이 정한다.
     *
     * <p>메모리만 보고 DB는 보지 않아 메시지마다 불러도 된다. 멤버 확인은 입장할 때 했고, 섬에서 나가거나 내보내지면 연결이 끊기며 바로 false가 된다.
     *
     * <p>예: {@code if (!worldFacade.isIn(principal.user().userId(), islandId)) return;}
     */
    public boolean isIn(Long userId, Long islandId) {
        return presence.isIn(userId, islandId);
    }

    /**
     * 그 사용자의 실시간 연결을 사유 코드로 끊고, 섬에 들어가 있었으면 바로 퇴장(LEAVE)시킨다. 연결돼 있지 않으면 아무것도 하지 않는다
     * (specs/world.md의 연결 종료 사유 코드).
     *
     * <ul>
     *   <li>로그인: 다른 기기 로그인 {@code OTHER_DEVICE_LOGIN}, 로그아웃·재사용 감지·강제 로그아웃 {@code LOGGED_OUT}
     *   <li>섬: 섬에서 나감·내보내짐 {@code ISLAND_ACCESS_REVOKED}
     *   <li>관리자: 계정 정지 {@code ACCOUNT_SUSPENDED}, 강제 접속 종료 {@code FORCE_DISCONNECTED}
     * </ul>
     *
     * <p>DB를 바꾸는 일과 함께라면 서비스 메서드 안에서 바로 부르지 말고, 이벤트를 발행해 {@code @TransactionalEventListener(phase =
     * AFTER_COMMIT)}에서 부른다 (CONVENTIONS §6). 롤백됐는데 연결만 끊기는 일을 막는다.
     *
     * <p>예: {@code worldFacade.disconnect(event.userId(), WsCloseReason.ACCOUNT_SUSPENDED);}
     *
     * @throws IllegalArgumentException 위 목록에 없는 사유
     */
    public void disconnect(Long userId, WsCloseReason reason) {
        if (!EXTERNAL_REASONS.contains(reason)) {
            throw new IllegalArgumentException("다른 기능이 쓸 수 없는 종료 사유: " + reason);
        }
        sessionRegistry.disconnect(userId, reason);
    }
}
