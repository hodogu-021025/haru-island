package com.haruisland.world.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willDoNothing;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.haruisland.auth.AuthFacade;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.ratelimit.RateLimitProperties;
import com.haruisland.common.ratelimit.RateLimiter;
import com.haruisland.common.time.AppTime;
import com.haruisland.island.IslandFacade;
import com.haruisland.world.dto.IslandSnapshot;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.messaging.simp.SimpMessageSendingOperations;

/**
 * 멤버 확인과 섬에 넣기 사이에 내보내기가 커밋되는 경합. 통합 테스트로는 그 틈을 만들기 어려워, 두 번의 멤버 확인 결과를 정해 놓고 본다.
 */
class IslandEnterServiceTest {

    private static final long USER = 1L;
    private static final long ISLAND = 10L;
    private static final String SESSION = "session-1";

    private final IslandFacade islandFacade = mock(IslandFacade.class);
    private final StompSessionRegistry registry = mock(StompSessionRegistry.class);
    private final SimpMessageSendingOperations messaging = mock(SimpMessageSendingOperations.class);
    private final DailyVisitors dailyVisitors = mock(DailyVisitors.class);
    private final IslandEnterService service = new IslandEnterService(
            islandFacade,
            mock(AuthFacade.class),
            registry,
            messaging,
            mock(AppTime.class),
            dailyVisitors,
            mock(RateLimiter.class),
            mock(RateLimitProperties.class));

    @Test
    @DisplayName("넣은 뒤 다시 본 멤버 확인이 실패하면(그 사이 내보내기가 커밋됨) 섬 접근을 거두고 스냅샷을 보내지 않는다")
    void revokesWhenRemovedBetweenCheckAndEnter() {
        willDoNothing()
                .willThrow(new BusinessException(CommonErrorCode.ACCESS_DENIED))
                .given(islandFacade)
                .requireMember(ISLAND, USER);
        given(registry.enterIfCurrent(any(), anyString(), any(), any())).willReturn(Optional.of(List.of()));

        service.enter(USER, SESSION, ISLAND);

        verify(registry).revokeIslandAccess(USER, ISLAND);
        verify(messaging, never()).convertAndSendToUser(anyString(), anyString(), any());
        verify(dailyVisitors, never()).record(any());
    }

    @Test
    @DisplayName("다시 본 멤버 확인도 통과하면 거두지 않고 오늘 접속자로 센 뒤 스냅샷을 보낸다")
    void sendsSnapshotWhenStillMember() {
        given(registry.enterIfCurrent(any(), anyString(), any(), any())).willReturn(Optional.of(List.of()));

        service.enter(USER, SESSION, ISLAND);

        verify(registry, never()).revokeIslandAccess(any(), any());
        verify(dailyVisitors).record(USER);
        verify(messaging).convertAndSendToUser(anyString(), anyString(), any());
    }

    @Test
    @DisplayName("스냅샷에 그 섬에 적용한 테마 이름을 넣는다")
    void snapshotCarriesTheme() {
        given(islandFacade.themeName(ISLAND)).willReturn("sunset");
        given(registry.enterIfCurrent(any(), anyString(), any(), any())).willReturn(Optional.of(List.of()));

        service.enter(USER, SESSION, ISLAND);

        ArgumentCaptor<Object> sent = ArgumentCaptor.forClass(Object.class);
        verify(messaging).convertAndSendToUser(eq(String.valueOf(USER)), anyString(), sent.capture());
        assertThat(sent.getValue())
                .isInstanceOfSatisfying(
                        IslandSnapshot.class,
                        snapshot -> assertThat(snapshot.theme()).isEqualTo("sunset"));
    }

    @Test
    @DisplayName("처음 멤버 확인이 실패하면 넣지 않는다 (NOT_ISLAND_MEMBER는 에러 큐로)")
    void firstCheckFailureDoesNotEnter() {
        willThrow(new BusinessException(CommonErrorCode.ACCESS_DENIED))
                .given(islandFacade)
                .requireMember(ISLAND, USER);

        assertThatThrownBy(() -> service.enter(USER, SESSION, ISLAND)).isInstanceOf(BusinessException.class);

        verify(registry, never()).enterIfCurrent(any(), anyString(), any(), any());
        verify(dailyVisitors, never()).record(any());
    }
}
