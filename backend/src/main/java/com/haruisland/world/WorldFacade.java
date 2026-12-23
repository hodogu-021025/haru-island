package com.haruisland.world;

import com.haruisland.common.websocket.WsCloseReason;
import com.haruisland.world.service.DailyVisitors;
import com.haruisland.world.service.IslandPresence;
import com.haruisland.world.service.StompSessionRegistry;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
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

    /**
     * 근접 말풍선이 닿는 거리 (m). 땅 위 직선거리로 잰다. 지금 섬은 가로세로 28m라 섬 넓이의 약 4분의 1을 덮고, 아바타(키 약 1.8m)로 네다섯
     * 걸음이다 (specs/world.md "근접 대상").
     */
    public static final double NEARBY_RADIUS_METERS = 8;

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
     * 그 섬에서 그 사람 가까이({@value #NEARBY_RADIUS_METERS}m 안)에 있는 사람들의 회원 번호. 근접 말풍선을 받을 사람을 고를 때 쓴다
     * (specs/chat.md "근접 말풍선은 서버가 대상을 고릅니다"). 클라이언트가 말한 위치가 아니라 서버 메모리의 마지막 위치로 판단한다 (specs/world.md).
     *
     * <ul>
     *   <li>그 사람 자신은 넣지 않는다. 자기 말풍선은 부르는 쪽이 따로 보낸다.
     *   <li>그 사람이 그 섬에 없거나, 들어온 뒤 첫 위치를 아직 보내지 않아 서버가 위치를 모르면 빈 목록이다.
     *   <li>첫 위치를 아직 보내지 않은 다른 사람도 넣지 않는다. 프론트는 처음 자리에 서자마자 그 자리를 보내므로 입장 직후 잠깐뿐이다.
     *   <li>연결이 끊겨 퇴장 대기 중(5초 안)인 사람도 넣는다 ({@link #isIn}과 같은 기준).
     * </ul>
     *
     * <p>메모리만 보고 DB는 보지 않아 메시지마다 불러도 된다. 순서는 정해져 있지 않다.
     *
     * <p>예: {@code for (Long to : worldFacade.nearbyUsers(senderId, islandId)) { 그 사람 개인 큐로 보내기 }}
     */
    public List<Long> nearbyUsers(Long userId, Long islandId) {
        return presence.nearby(userId, islandId, NEARBY_RADIUS_METERS);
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
     * 지금 접속해 있는 사람 모두. 관리자 "현재 접속자"에 쓴다 (specs/admin.md, specs/world.md "구현 위치와 다른 기능이 연결을 끊는 방법").
     *
     * <ul>
     *   <li>연결 매핑에 있는 사람과 섬에 들어가 있는 사람(5초 퇴장 대기 포함)을 합친다. 둘 다에 있으면 한 줄이다.
     *   <li>{@code connected}는 연결이 실제로 열려 있는지다. 연결 직후 끊겨 1분 만료 확인 전까지 매핑에 남은 연결은 false로 나온다.
     *   <li>순서는 정해져 있지 않다. 부르는 쪽이 정렬한다.
     * </ul>
     *
     * <p>메모리만 읽는다. 연결 매핑과 섬 접속자를 따로 읽으므로, 그 사이에 붙거나 나간 사람은 한쪽만 반영될 수 있다 (보기만 하는 목록).
     *
     * <p>예: {@code List<OnlineUser> users = worldFacade.onlineUsers();}
     */
    public List<OnlineUser> onlineUsers() {
        Map<Long, StompSessionRegistry.Connection> connections = new HashMap<>();
        for (StompSessionRegistry.Connection connection : sessionRegistry.connections()) {
            connections.put(connection.userId(), connection);
        }
        Map<Long, Long> islands = presence.islandsByUser();
        Set<Long> userIds = new HashSet<>(connections.keySet());
        userIds.addAll(islands.keySet());
        return userIds.stream()
                .map(userId -> {
                    StompSessionRegistry.Connection connection = connections.get(userId);
                    boolean connected = connection != null && connection.open();
                    return new OnlineUser(
                            userId, islands.get(userId), connected, connected ? connection.connectedAt() : null);
                })
                .toList();
    }

    /**
     * 그 사람이 {@link #onlineUsers}에 나오는지: 연결 매핑에 있거나(닫혔지만 남은 연결 포함) 섬에 들어가 있으면(퇴장 대기 포함) true.
     * 관리자 강제 접속 종료 전에 끊을 사람이 있는지 확인할 때 쓴다. 목록과 대상을 맞춰서, 목록에 보이는 사람을 끊으려다 "없음"이 나지 않게
     * 한다.
     *
     * <p>예: {@code if (!worldFacade.isOnline(userId)) throw new BusinessException(CommonErrorCode.NOT_FOUND, ...);}
     */
    public boolean isOnline(Long userId) {
        return sessionRegistry.isMapped(userId) || presence.isPresent(userId);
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
