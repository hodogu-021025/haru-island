package com.haruisland.world.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.haruisland.auth.AvatarLook;
import com.haruisland.world.WorldFacade;
import com.haruisland.world.dto.Pose;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/**
 * 근접 말풍선 대상 고르기({@link IslandPresence#nearby}). 메모리의 위치만 보므로 서버를 띄우지 않고 직접 넣어 확인한다.
 *
 * <p>알림 보내기는 가짜로 둔다. 스케줄러는 퇴장 대기 타이머에 쓰고, 5초가 지나기 전에 테스트가 끝나 내린다.
 */
class IslandPresenceNearbyTest {

    private static final double RADIUS = WorldFacade.NEARBY_RADIUS_METERS;
    private static final AvatarLook LOOK = new AvatarLook("character-robot", null);
    private static final Long HOME = 1L;
    private static final Long OTHER = 2L;

    private final ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();

    private IslandPresence presence;

    private long seq;

    @BeforeEach
    void setUp() {
        scheduler.initialize();
        presence = new IslandPresence(
                mock(SimpMessageSendingOperations.class), scheduler, mock(ApplicationEventPublisher.class));
    }

    @AfterEach
    void tearDown() {
        scheduler.shutdown();
    }

    @Test
    @DisplayName("반경 안의 같은 섬 사람만 돌려주고, 보낸 사람 자신과 다른 섬 사람은 넣지 않는다")
    void returnsOnlyNearbyInSameIsland() {
        at(1L, HOME, 0, 0);
        at(2L, HOME, 3, 4); // 5m
        at(3L, HOME, 6, 6); // 약 8.49m
        at(4L, OTHER, 1, 1);

        assertThat(presence.nearby(1L, HOME, RADIUS)).containsExactly(2L);
    }

    @Test
    @DisplayName("거리는 땅 위 x·z로 재고, 정확히 반경이면 넣는다")
    void includesExactlyAtRadius() {
        at(1L, HOME, 10, -2);
        at(2L, HOME, 10, -2 + RADIUS);
        at(3L, HOME, 10 - RADIUS - 0.01, -2);

        assertThat(presence.nearby(1L, HOME, RADIUS)).containsExactly(2L);
    }

    @Test
    @DisplayName("첫 위치를 아직 보내지 않은 사람은 서버가 위치를 몰라 넣지 않고, 위치가 오면 넣는다")
    void skipsUsersWithoutPose() {
        at(1L, HOME, 0, 0);
        presence.enter(2L, HOME, LOOK);

        assertThat(presence.nearby(1L, HOME, RADIUS)).isEmpty();

        presence.move(2L, HOME, pose(1, 1));
        assertThat(presence.nearby(1L, HOME, RADIUS)).containsExactly(2L);
    }

    @Test
    @DisplayName("보낸 사람이 그 섬에 없거나 첫 위치를 아직 보내지 않아 위치를 모르면 빈 목록이다")
    void emptyWhenSenderNotPlaced() {
        at(2L, HOME, 0, 0);
        presence.enter(1L, HOME, LOOK);

        assertThat(presence.nearby(1L, HOME, RADIUS)).isEmpty();
        assertThat(presence.nearby(1L, OTHER, RADIUS)).isEmpty();
        assertThat(presence.nearby(9L, HOME, RADIUS)).isEmpty();
    }

    @Test
    @DisplayName("다른 섬으로 옮기면 앞 섬의 위치는 남지 않아 앞 섬 사람과 이어지지 않는다")
    void forgetsPoseAfterSwitchingIslands() {
        at(1L, HOME, 0, 0);
        at(2L, HOME, 1, 0);
        presence.enter(2L, OTHER, LOOK);

        assertThat(presence.nearby(1L, HOME, RADIUS)).isEmpty();
        assertThat(presence.nearby(2L, OTHER, RADIUS)).isEmpty();
    }

    @Test
    @DisplayName("연결이 끊겨 퇴장 대기 중인 사람도 넣는다 (isIn과 같은 기준)")
    void includesUsersWaitingToLeave() {
        at(1L, HOME, 0, 0);
        at(2L, HOME, 2, 2);
        presence.startLeaveTimer(2L);

        assertThat(presence.isIn(2L, HOME)).isTrue();
        assertThat(presence.nearby(1L, HOME, RADIUS)).containsExactly(2L);
    }

    private void at(Long userId, Long islandId, double x, double z) {
        presence.enter(userId, islandId, LOOK);
        assertThat(presence.move(userId, islandId, pose(x, z))).isTrue();
    }

    private Pose pose(double x, double z) {
        return new Pose(seq++, x, z, 0.0, "IDLE");
    }
}
