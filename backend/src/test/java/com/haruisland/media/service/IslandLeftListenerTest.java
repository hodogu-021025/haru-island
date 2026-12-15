package com.haruisland.media.service;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.haruisland.common.time.AppTime;
import com.haruisland.media.client.LiveKitRoomClient;
import com.haruisland.media.config.LiveKitProperties;
import com.haruisland.world.IslandLeftEvent;
import com.haruisland.world.WorldFacade;
import java.time.Clock;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 퇴장 이벤트를 받아 LiveKit 방에서 내보내는지 (specs/media.md "토큰 발급"). 넘기는 스레드는 그 자리에서 바로 실행하는 것으로 바꾼다. */
class IslandLeftListenerTest {

    private final LiveKitRoomClient roomClient = mock(LiveKitRoomClient.class);
    private final WorldFacade worldFacade = mock(WorldFacade.class);

    @Test
    @DisplayName("퇴장하면 그 섬의 열린 공간 방에서 내보낸다")
    void removesFromIslandRoom() {
        listener(true).onIslandLeft(new IslandLeftEvent(7L, 4L));

        verify(worldFacade).isIn(7L, 4L);
        verify(roomClient).removeParticipant("island-4", 7L);
    }

    @Test
    @DisplayName("보내기 직전에 그 섬에 다시 들어와 있으면 내보내지 않는다 (새 음성 연결을 끊지 않게)")
    void skipsWhenBackInIsland() {
        given(worldFacade.isIn(7L, 4L)).willReturn(true);

        listener(true).onIslandLeft(new IslandLeftEvent(7L, 4L));

        verifyNoInteractions(roomClient);
    }

    @Test
    @DisplayName("LiveKit 설정이 없으면 아무것도 하지 않는다")
    void skipsWithoutSettings() {
        listener(false).onIslandLeft(new IslandLeftEvent(7L, 4L));

        verifyNoInteractions(roomClient, worldFacade);
    }

    private IslandLeftListener listener(boolean configured) {
        LiveKitProperties properties = configured
                ? new LiveKitProperties(
                        "wss://test.livekit.invalid",
                        "test-livekit-key",
                        "test-livekit-secret-0123456789-abcdefghij",
                        Duration.ofMinutes(10))
                : new LiveKitProperties(null, null, null, Duration.ofMinutes(10));
        LiveKitTokenIssuer issuer = new LiveKitTokenIssuer(properties, new AppTime(Clock.systemUTC()));
        return new IslandLeftListener(issuer, roomClient, worldFacade, Runnable::run);
    }
}
