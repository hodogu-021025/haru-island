package com.haruisland.world.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.haruisland.island.IslandThemeChangedEvent;
import com.haruisland.world.dto.ThemeEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import tools.jackson.databind.json.JsonMapper;

/** 섬 테마가 바뀌면 그 섬 presence 채널로 THEME을 보낸다 (specs/world.md "접속자 알림"). */
class IslandThemeListenerTest {

    private final SimpMessageSendingOperations messaging = mock(SimpMessageSendingOperations.class);
    private final IslandThemeListener listener = new IslandThemeListener(messaging);

    @Test
    @DisplayName("이벤트의 테마 이름을 그 섬 presence 채널로 보낸다")
    void sendsThemeToIslandPresence() {
        listener.onThemeChanged(new IslandThemeChangedEvent(12L, 5L, "sunset"));

        verify(messaging).convertAndSend("/topic/island/12/presence", ThemeEvent.of("sunset"));
    }

    @Test
    @DisplayName("기본 테마로 돌아가면 theme을 빼지 않고 null로 보낸다")
    void defaultThemeIsExplicitNull() {
        listener.onThemeChanged(new IslandThemeChangedEvent(12L, null, null));

        verify(messaging).convertAndSend("/topic/island/12/presence", ThemeEvent.of(null));
        assertThat(JsonMapper.builder().build().writeValueAsString(ThemeEvent.of(null)))
                .isEqualTo("{\"type\":\"THEME\",\"theme\":null}");
    }
}
