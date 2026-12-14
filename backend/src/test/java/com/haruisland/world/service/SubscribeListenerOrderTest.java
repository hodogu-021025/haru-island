package com.haruisland.world.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.haruisland.support.IntegrationTest;
import java.lang.reflect.Method;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.ApplicationListenerMethodAdapter;
import org.springframework.core.Ordered;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.web.socket.messaging.SessionSubscribeEvent;

/**
 * 구독 이벤트를 받는 쪽의 순서를 확인한다 ({@link IslandSubscribeRecheck}).
 *
 * <p>구독 기록(SimpUserRegistry)이 구독 직후 멤버 재확인보다 먼저 돌아야, 그 사이 커밋된 내보내기를 둘 중 하나가 반드시 잡는다. 기록 쪽 순서만
 * 보면 나중에 재확인 쪽에 {@code @Order}를 붙여 앞당겨도 통과하므로, 두 순서를 함께 비교한다.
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

    @Test
    @DisplayName("구독 직후 멤버 재확인은 구독 기록보다 뒤에 돈다")
    void recheckRunsAfterUserRegistry() throws NoSuchMethodException {
        assertThat(((Ordered) userRegistry).getOrder()).isLessThan(recheckOrder());
    }

    /**
     * 재확인 리스너가 실제로 받는 순서. {@code @EventListener} 메서드는 Spring이 이 어댑터로 감싸 등록하고 순서도 여기서 정하므로, 같은 방법으로
     * 구한다 (메서드에 {@code @Order}가 붙으면 그 값, 없으면 LOWEST_PRECEDENCE). 메서드는 {@code getDeclaredMethod}로 찾아, 다른
     * 리스너처럼 패키지 전용으로 좁혀도 "메서드가 없다"로 깨지지 않게 한다.
     */
    private static int recheckOrder() throws NoSuchMethodException {
        Method listener =
                IslandSubscribeRecheck.class.getDeclaredMethod("recheckAfterSubscribe", SessionSubscribeEvent.class);
        return new ApplicationListenerMethodAdapter("islandSubscribeRecheck", IslandSubscribeRecheck.class, listener)
                .getOrder();
    }
}
