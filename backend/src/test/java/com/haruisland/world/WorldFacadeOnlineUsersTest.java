package com.haruisland.world;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.haruisland.world.service.DailyVisitors;
import com.haruisland.world.service.IslandPresence;
import com.haruisland.world.service.StompSessionRegistry;
import com.haruisland.world.service.StompSessionRegistry.Connection;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 연결 매핑과 섬 접속자를 합쳐 관리자 "현재 접속자"를 만드는지 (specs/world.md "구현 위치와 다른 기능이 연결을 끊는 방법"). 연결 직후 끊겨 매핑에
 * 남은 연결은 실제 연결로 만들기 어려워서, 두 저장소를 가짜로 두고 합치는 규칙만 본다.
 */
class WorldFacadeOnlineUsersTest {

    private static final Instant AT = Instant.parse("2026-12-22T01:15:00Z");

    private StompSessionRegistry registry;
    private IslandPresence presence;
    private WorldFacade worldFacade;

    @BeforeEach
    void setUp() {
        registry = mock(StompSessionRegistry.class);
        presence = mock(IslandPresence.class);
        worldFacade = new WorldFacade(registry, presence, mock(DailyVisitors.class));
    }

    @Test
    @DisplayName("연결과 섬 접속을 사람마다 한 줄로 합친다")
    void mergesConnectionsAndIslands() {
        given(registry.connections())
                .willReturn(List.of(new Connection(1L, AT, true), new Connection(2L, AT.plusSeconds(5), true)));
        given(presence.islandsByUser()).willReturn(Map.of(1L, 30L, 3L, 30L));

        assertThat(worldFacade.onlineUsers())
                .containsExactlyInAnyOrder(
                        new OnlineUser(1L, 30L, true, AT),
                        new OnlineUser(2L, null, true, AT.plusSeconds(5)),
                        new OnlineUser(3L, 30L, false, null));
    }

    @Test
    @DisplayName("닫혔지만 매핑에 남은 연결은 연결이 끊긴 것으로 보이고 연결 시각이 없다")
    void closedConnectionIsNotConnected() {
        given(registry.connections()).willReturn(List.of(new Connection(4L, AT, false)));
        given(presence.islandsByUser()).willReturn(Map.of());

        assertThat(worldFacade.onlineUsers()).containsExactly(new OnlineUser(4L, null, false, null));
    }

    @Test
    @DisplayName("아무도 없으면 빈 목록이다")
    void emptyWhenNobody() {
        given(registry.connections()).willReturn(List.of());
        given(presence.islandsByUser()).willReturn(Map.of());

        assertThat(worldFacade.onlineUsers()).isEmpty();
    }

    @Test
    @DisplayName("목록에 나오는 사람이면 접속 중이다: 매핑에만 있거나 섬에만 있어도 된다")
    void isOnlineMatchesList() {
        given(registry.isMapped(5L)).willReturn(true);
        given(presence.isPresent(6L)).willReturn(true);

        assertThat(worldFacade.isOnline(5L)).isTrue();
        assertThat(worldFacade.isOnline(6L)).isTrue();
        assertThat(worldFacade.isOnline(7L)).isFalse();
    }
}
