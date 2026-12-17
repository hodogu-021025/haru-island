package com.haruisland.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.haruisland.chat.dto.TypingEvent;
import com.haruisland.chat.service.TypingService;
import com.haruisland.common.ratelimit.RateLimitProperties;
import com.haruisland.common.ratelimit.RateLimiter;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.RateLimitReset;
import com.haruisland.world.WorldFacade;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * "쓰는 중" 알림을 확인한다 (specs/chat.md "쓰는 중 표시").
 *
 * <p>누가 섬에 있고 누가 가까이 있는지는 {@link WorldFacade}가 서버 메모리의 위치로 답한다. 위치를 넣으려면 STOMP 세션이 있어야 해서
 * 여기서는 가짜로 두고 답만 정해 준다 ({@link LocalChatSendTest}와 같은 방식). DB는 쓰지 않는 기능이라 회원과 섬을 만들지 않고 번호만
 * 쓴다. 번호는 이 클래스 전용 대역(77xx)이다.
 *
 * <p>호출 횟수는 Redis에 사용자별로 남는다. 테스트마다 지운다.
 */
@IntegrationTest
class TypingAnnounceTest {

    static final long ISLAND = 7700;

    static final long TYPER = 7701;
    /** 가까이 있는 두 사람. */
    static final long NEAR_A = 7702;

    static final long NEAR_B = 7703;
    /** 같은 섬에 있지만 멀리 있다 (nearbyUsers가 돌려주지 않는다). */
    static final long FAR = 7704;
    /** 이 섬에 들어가 있지 않다 (isIn이 false). */
    static final long ELSEWHERE = 7705;
    /** 가까이에 아무도 없다. */
    static final long LONER = 7706;

    private static final String QUEUE = "/queue/chat/typing";

    @Autowired
    TypingService typingService;

    @Autowired
    RateLimiter rateLimiter;

    @Autowired
    RateLimitProperties rateLimits;

    @Autowired
    StringRedisTemplate redisTemplate;

    @MockitoSpyBean
    SimpMessagingTemplate messagingTemplate;

    @MockitoBean
    WorldFacade worldFacade;

    @BeforeEach
    void placePeople() {
        clearCounts();
        for (long id : List.of(TYPER, NEAR_A, NEAR_B, FAR, LONER)) {
            given(worldFacade.isIn(id, ISLAND)).willReturn(true);
        }
        // ELSEWHERE의 isIn은 정하지 않아 Mockito가 false로 답한다. LONER의 nearbyUsers는 정하지 않아 빈 목록으로 답한다.
        given(worldFacade.nearbyUsers(TYPER, ISLAND)).willReturn(List.of(NEAR_A, NEAR_B));
    }

    @AfterEach
    void clearCounts() {
        RateLimitReset.clear(redisTemplate, TypingService.RATE_LIMIT_NAME);
        // 채팅 횟수는 다른 테스트의 것까지 지우지 않게 이 테스트가 쓴 회원 것만 지운다.
        redisTemplate.delete("rate:chat:user:" + TYPER);
    }

    @Test
    @DisplayName("가까이 있는 사람 각자의 개인 큐로만 가고, 멀리 있는 사람·쓰는 사람에게는 안 간다")
    void announcesToNearbyOnly() {
        typingService.announce(ISLAND, TYPER, true);

        ArgumentCaptor<TypingEvent> captor = ArgumentCaptor.forClass(TypingEvent.class);
        verify(messagingTemplate).convertAndSendToUser(eq(String.valueOf(NEAR_A)), eq(QUEUE), captor.capture());
        verify(messagingTemplate).convertAndSendToUser(eq(String.valueOf(NEAR_B)), eq(QUEUE), any(Object.class));
        assertThat(captor.getValue()).isEqualTo(new TypingEvent(TYPER, true));

        verify(messagingTemplate, never())
                .convertAndSendToUser(eq(String.valueOf(FAR)), any(String.class), any(Object.class));
        verify(messagingTemplate, never())
                .convertAndSendToUser(eq(String.valueOf(TYPER)), any(String.class), any(Object.class));
        // 섬 채널로는 나가지 않는다. 나가면 화면에서 걸러도 모두가 받는다 (specs/chat.md).
        verify(messagingTemplate, never()).convertAndSend(any(String.class), any(Object.class));
    }

    @Test
    @DisplayName("그만 썼다는 것도 같은 사람들에게 알린다")
    void announcesStop() {
        typingService.announce(ISLAND, TYPER, false);

        ArgumentCaptor<TypingEvent> captor = ArgumentCaptor.forClass(TypingEvent.class);
        verify(messagingTemplate).convertAndSendToUser(eq(String.valueOf(NEAR_A)), eq(QUEUE), captor.capture());
        assertThat(captor.getValue()).isEqualTo(new TypingEvent(TYPER, false));
    }

    @Test
    @DisplayName("가까이에 아무도 없으면 아무에게도 보내지 않는다")
    void noOneNearby() {
        typingService.announce(ISLAND, LONER, true);

        verifyNothingSent();
    }

    @Test
    @DisplayName("그 섬에 들어가 있지 않으면 에러 없이 버리고, 누가 가까이 있는지 찾지도 않는다")
    void dropsWhenNotInIsland() {
        assertThatCode(() -> typingService.announce(ISLAND, ELSEWHERE, true)).doesNotThrowAnyException();

        verify(worldFacade, never()).nearbyUsers(anyLong(), anyLong());
        verifyNothingSent();
    }

    @Test
    @DisplayName("한도를 넘긴 알림은 에러 없이 버리고, 받을 사람을 찾지도 않는다")
    void dropsOverLimit() {
        int limit = TypingService.RATE_LIMIT.limit();
        for (int i = 0; i < limit; i++) {
            typingService.announce(ISLAND, TYPER, true);
        }

        assertThatCode(() -> typingService.announce(ISLAND, TYPER, true)).doesNotThrowAnyException();

        verify(worldFacade, times(limit)).nearbyUsers(TYPER, ISLAND);
        verify(messagingTemplate, times(limit))
                .convertAndSendToUser(eq(String.valueOf(NEAR_A)), eq(QUEUE), any(Object.class));
    }

    @Test
    @DisplayName("쓰는 중 알림은 채팅 보내기 횟수를 깎지 않는다")
    void doesNotSpendChatLimit() {
        for (int i = 0; i < TypingService.RATE_LIMIT.limit(); i++) {
            typingService.announce(ISLAND, TYPER, true);
        }

        // 쓰는 중 알림을 한도까지 보낸 뒤에도 채팅 보내기는 처음부터 한도만큼 된다.
        int chatLimit = rateLimits.chat().limit();
        for (int i = 0; i < chatLimit; i++) {
            assertThat(rateLimiter.tryAcquire("chat", "user:" + TYPER, rateLimits.chat()))
                    .isTrue();
        }
    }

    @Test
    @DisplayName("한 사람에게 보내기가 실패해도 나머지에게는 보낸다")
    void keepsSendingWhenOneFails() {
        doThrow(new MessagingException("끊긴 연결"))
                .when(messagingTemplate)
                .convertAndSendToUser(eq(String.valueOf(NEAR_A)), eq(QUEUE), any(Object.class));

        assertThatCode(() -> typingService.announce(ISLAND, TYPER, true)).doesNotThrowAnyException();

        verify(messagingTemplate).convertAndSendToUser(eq(String.valueOf(NEAR_B)), eq(QUEUE), any(Object.class));
    }

    private void verifyNothingSent() {
        verify(messagingTemplate, never())
                .convertAndSendToUser(any(String.class), any(String.class), any(Object.class));
    }
}
