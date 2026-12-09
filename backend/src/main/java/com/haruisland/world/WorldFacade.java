package com.haruisland.world;

import com.haruisland.common.websocket.WsCloseReason;
import com.haruisland.world.service.DailyVisitors;
import com.haruisland.world.service.IslandPresence;
import com.haruisland.world.service.StompSessionRegistry;
import java.util.EnumSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

/** 다른 기능이 실시간 연결(world) 기능을 쓸 때 부르는 유일한 입구. */
@Slf4j
@Component
@RequiredArgsConstructor
public class WorldFacade {

    /**
     * 다른 기능이 연결을 끊을 때 쓸 수 있는 사유. 만료·교체·토큰 오류는 world 기능이 스스로 판단한다. 섬 접근이 없어진 경우
     * ({@code ISLAND_ACCESS_REVOKED})는 섬을 가려야 해서 {@link #revokeIslandAccess}로만 끊는다.
     */
    private static final Set<WsCloseReason> EXTERNAL_REASONS = EnumSet.of(
            WsCloseReason.OTHER_DEVICE_LOGIN,
            WsCloseReason.LOGGED_OUT,
            WsCloseReason.ACCOUNT_SUSPENDED,
            WsCloseReason.FORCE_DISCONNECTED);

    private final StompSessionRegistry sessionRegistry;
    private final IslandPresence presence;
    private final DailyVisitors dailyVisitors;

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
     *   <li>관리자: 계정 정지 {@code ACCOUNT_SUSPENDED}, 강제 접속 종료 {@code FORCE_DISCONNECTED}
     * </ul>
     *
     * <p>DB를 바꾸는 일과 함께라면 서비스 메서드 안에서 바로 부르지 말고, 이벤트를 발행해 {@code @TransactionalEventListener(phase =
     * AFTER_COMMIT)}에서 부른다 (CONVENTIONS §6). 롤백됐는데 연결만 끊기는 일을 막는다.
     *
     * <p>예: {@code worldFacade.disconnect(event.userId(), WsCloseReason.ACCOUNT_SUSPENDED);}
     *
     * <p>섬에서 나감·내보내짐은 이 메서드가 아니라 {@link #revokeIslandAccess}를 부른다.
     *
     * @throws IllegalArgumentException 위 목록에 없는 사유
     */
    public void disconnect(Long userId, WsCloseReason reason) {
        if (!EXTERNAL_REASONS.contains(reason)) {
            throw new IllegalArgumentException("다른 기능이 쓸 수 없는 종료 사유: " + reason);
        }
        sessionRegistry.disconnect(userId, reason);
    }

    /**
     * 그 섬에 대한 접근이 없어졌을 때 부른다: 섬에서 나감·내보내짐, 섬장 탈퇴로 섬이 지워짐(남은 섬원마다). specs/island.md "나가기 ·
     * 내보내기".
     *
     * <ul>
     *   <li>그 섬에 들어가 있거나 그 섬 채널을 구독 중이면 연결을 {@code ISLAND_ACCESS_REVOKED}(4006)로 닫고 바로 퇴장(LEAVE)시킨다.
     *       연결이 끊겨 퇴장 대기 중이어도 바로 퇴장시킨다. → true
     *   <li>다른 섬에 있거나 접속하지 않았으면 아무것도 하지 않는다. → false. 이때는 부르는 쪽이 알림을 보낸다 ("다른 섬에 있으면 닫지 않고
     *       알림만").
     * </ul>
     *
     * <p>소속 변경과 함께이므로 {@code @TransactionalEventListener(phase = AFTER_COMMIT)}에서 부른다 (CONVENTIONS §6).
     *
     * <p>예: {@code if (!worldFacade.revokeIslandAccess(event.userId(), event.islandId())) { 알림 보내기 }}
     *
     * @return 연결을 닫았거나 섬에서 퇴장시켰으면 true
     */
    public boolean revokeIslandAccess(Long userId, Long islandId) {
        return sessionRegistry.revokeIslandAccess(userId, islandId);
    }

    /**
     * 오늘(한국 날짜) 섬에 들어온 사람 수. 관리자 대시보드의 "오늘 접속자"에 쓴다 (specs/admin.md "대시보드 오늘 접속자"). 섬 입장 메시지를 받을
     * 때마다 세고, 같은 사람은 하루에 한 번만 센다.
     *
     * <p>Redis를 읽지 못하면 null을 돌려준다. 대시보드의 다른 숫자는 그대로 보이고 이 칸만 비게 하려는 것이다.
     *
     * <p>예: {@code Long todayVisitors = worldFacade.countTodayVisitors();}
     */
    public Long countTodayVisitors() {
        try {
            return dailyVisitors.countToday();
        } catch (DataAccessException e) {
            log.warn("오늘 접속자 수를 읽지 못했습니다", e);
            return null;
        }
    }
}
