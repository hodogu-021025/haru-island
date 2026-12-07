package com.haruisland.world.service;

import com.haruisland.common.time.AppTime;
import com.haruisland.island.IslandFacade;
import com.haruisland.world.dto.IslandSnapshot;
import com.haruisland.world.dto.UserPose;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.stereotype.Service;

/** 섬 입장 (specs/island.md의 섬 입장). */
@Service
@RequiredArgsConstructor
public class IslandEnterService {

    static final String SNAPSHOT_QUEUE = "/queue/island/snapshot";

    private final IslandFacade islandFacade;
    private final StompSessionRegistry registry;
    private final SimpMessageSendingOperations messaging;
    private final AppTime appTime;

    /**
     * 그 섬에 들어가고, 들어간 사람에게 섬의 현재 상태를 보낸다. 프론트는 {@code /user/queue/island/snapshot}을 먼저 구독한 뒤 입장
     * 메시지를 보낸다.
     *
     * <p>멤버가 아니면 {@code NOT_ISLAND_MEMBER}. 섬에서 막 내보내져 화면이 아직 바뀌지 않았을 때처럼 정상 사용 중에도 생길 수 있어서
     * 연결은 끊지 않고 {@code /user/queue/errors}로 알린다.
     */
    public void enter(Long userId, String sessionId, Long islandId) {
        islandFacade.requireMember(islandId, userId);
        // 확인 뒤 그 사이에 섬에서 내보내져 연결이 끊겼으면 넣지 않는다. 연결이 닫히는 중이라 스냅샷도 보내지 않는다.
        Optional<List<UserPose>> entered = registry.enterIfCurrent(userId, sessionId, islandId);
        if (entered.isEmpty()) {
            return;
        }
        List<UserPose> users = entered.get();
        // 테마는 상점의 아이템이 생기면 채운다. 착용 아이템은 섬 꾸미기 설계 때 형식을 정한다 (specs/shop.md).
        IslandSnapshot snapshot = new IslandSnapshot(islandId, users, null, appTime.now());
        messaging.convertAndSendToUser(String.valueOf(userId), SNAPSHOT_QUEUE, snapshot);
    }
}
