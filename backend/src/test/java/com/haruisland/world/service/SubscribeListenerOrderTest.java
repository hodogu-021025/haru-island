package com.haruisland.world.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.haruisland.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.Ordered;
import org.springframework.messaging.simp.user.SimpUserRegistry;

/**
 * 구독 이벤트를 받는 쪽의 순서를 확인한다 ({@link IslandSubscribeRecheck}).
 *
 * <p>구독 기록(SimpUserRegistry)이 구독 직후 멤버 재확인보다 먼저 돌아야, 그 사이 커밋된 내보내기를 둘 중 하나가 반드시 잡는다. 재확인은
 * {@code @EventListener} 기본 순서(LOWEST_PRECEDENCE)라 기록이 가장 앞이면 된다.
 */
@IntegrationTest
class SubscribeListenerOrderTest {

    @Autowired
    SimpUserRegistry userRegistry;

    @Test
    @DisplayName("구독 기록은 구독 이벤트를 가장 먼저 받는다")
    void userRegistryRunsFirst() {
        assertThat(userRegistry).isInstanceOf(Ordered.class);
        assertThat(((Ordered) userRegistry).getOrder()).isEqualTo(Ordered.HIGHEST_PRECEDENCE);
    }
}
