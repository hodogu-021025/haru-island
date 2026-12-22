package com.haruisland.world.service;

import com.haruisland.auth.AuthFacade;
import com.haruisland.auth.AvatarLook;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.ratelimit.RateLimitProperties;
import com.haruisland.common.ratelimit.RateLimiter;
import com.haruisland.common.time.AppTime;
import com.haruisland.island.IslandFacade;
import com.haruisland.world.dto.IslandSnapshot;
import com.haruisland.world.dto.PresentUser;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 섬 입장 (specs/island.md의 섬 입장). */
@Service
@RequiredArgsConstructor
public class IslandEnterService {

    static final String SNAPSHOT_QUEUE = "/queue/island/snapshot";

    private static final String RATE_LIMIT_NAME = "island-enter";

    private final IslandFacade islandFacade;
    private final AuthFacade authFacade;
    private final StompSessionRegistry registry;
    private final SnapshotSender snapshotSender;
    private final IslandMeetings meetings;
    private final AppTime appTime;
    private final DailyVisitors dailyVisitors;
    private final RateLimiter rateLimiter;
    private final RateLimitProperties rateLimits;

    /**
     * 그 섬에 들어가고, 들어간 사람에게 섬의 현재 상태를 보낸다. 프론트는 {@code /user/queue/island/snapshot}을 먼저 구독한 뒤 입장
     * 메시지를 보낸다.
     *
     * <p>멤버가 아니면 {@code NOT_ISLAND_MEMBER}. 섬에서 막 내보내져 화면이 아직 바뀌지 않았을 때처럼 정상 사용 중에도 생길 수 있어서
     * 연결은 끊지 않고 {@code /user/queue/errors}로 알린다.
     *
     * <p>한 사람의 입장은 {@code app.rate-limit.island-enter}(10초에 10번)까지만 받고, 넘으면 {@code TOO_MANY_REQUESTS}를 같은 큐로
     * 알린다. 입장마다 DB를 읽고, 섬을 바꾸면 두 섬 사람 모두에게 {@code LEAVE}·{@code JOIN}이 가기 때문이다. DB를 읽기 전에 센다.
     * 정상 프론트는 연결마다 한 번에, 스냅샷을 못 받았을 때 3초마다 다시 보내는 것이 전부라 걸리지 않는다.
     */
    public void enter(Long userId, String sessionId, Long islandId) {
        rateLimiter.checkUser(RATE_LIMIT_NAME, userId, rateLimits.islandEnter());
        islandFacade.requireMember(islandId, userId);
        // 생김새(캐릭터·펫)는 들어올 때 한 번 읽어 접속자 정보에 둔다. 바뀌면 AvatarChangedEvent로 받아 고친다 (AvatarChangeListener).
        // 잠금 안에서 DB를 읽지 않으려고 넣기 전에 읽는다.
        AvatarLook avatar = authFacade.findAvatar(userId);
        // 섬 테마도 넣기 전에 읽는다. 읽은 뒤 바뀌면 THEME이 따로 가고, 프론트는 스냅샷 전에 온 THEME을 모아 두었다가 스냅샷 뒤에 적용한다.
        String theme = islandFacade.themeName(islandId);
        // 확인 뒤 그 사이에 섬에서 내보내져 연결이 끊겼으면 넣지 않는다. 연결이 닫히는 중이라 스냅샷도 보내지 않는다.
        Optional<List<PresentUser>> entered = registry.enterIfCurrent(userId, sessionId, islandId, avatar);
        if (entered.isEmpty()) {
            return;
        }
        // 넣은 뒤 멤버인지 한 번 더 본다. 첫 확인과 넣기 사이에 내보내기가 커밋되면, 그 커밋 뒤의 revokeIslandAccess는 아직 섬에 없는
        // 사람이라 아무것도 하지 않고 지나간다. 그 커밋이 여기보다 늦으면 revokeIslandAccess가 이미 들어간 사람을 보고 끊는다.
        if (!stillMember(islandId, userId)) {
            registry.revokeIslandAccess(userId, islandId);
            return;
        }
        // 관리자 대시보드의 오늘 접속자. 섬에 실제로 들어간 사람만 센다.
        dailyVisitors.record(userId);
        List<PresentUser> users = entered.get();
        IslandSnapshot snapshot = new IslandSnapshot(islandId, users, theme, appTime.now(), meetings.current(islandId));
        // 브로커가 스냅샷 구독을 아직 등록하지 못했어도 버려지지 않게 그 구독으로 바로 보낸다 (SnapshotSender).
        snapshotSender.send(userId, sessionId, snapshot);
    }

    private boolean stillMember(Long islandId, Long userId) {
        try {
            islandFacade.requireMember(islandId, userId);
            return true;
        } catch (BusinessException e) {
            return false;
        }
    }
}
