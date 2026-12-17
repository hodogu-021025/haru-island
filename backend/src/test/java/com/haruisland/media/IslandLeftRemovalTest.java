package com.haruisland.media;

import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import com.haruisland.media.client.LiveKitRoomClient;
import com.haruisland.support.IntegrationTest;
import com.haruisland.world.IslandLeftEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 앱을 띄웠을 때 퇴장 이벤트가 실제로 media의 리스너와 그 스레드를 거쳐 내보내기 요청까지 가는지. LiveKit을 부르는 부분만 가짜로 바꾼다. 테스트 설정에는
 * 가짜 LiveKit 키가 있어 설정이 있는 것으로 동작한다.
 */
@IntegrationTest
class IslandLeftRemovalTest {

    private static final long USER_ID = 20201;
    private static final long ISLAND_ID = 4;

    @Autowired
    ApplicationEventPublisher events;

    @MockitoBean
    LiveKitRoomClient roomClient;

    @Test
    @DisplayName("퇴장 이벤트가 나면 다른 스레드에서 그 섬 방의 내보내기를 부른다")
    void removesAfterIslandLeft() {
        events.publishEvent(new IslandLeftEvent(USER_ID, ISLAND_ID));

        verify(roomClient, timeout(3000)).removeParticipant("island-4", USER_ID);
    }
}
