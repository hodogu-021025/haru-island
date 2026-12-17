package com.haruisland.chat.service;

import com.haruisland.chat.dto.TypingEvent;
import com.haruisland.common.ratelimit.RateLimit;
import com.haruisland.common.ratelimit.RateLimiter;
import com.haruisland.world.WorldFacade;
import java.time.Duration;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

/**
 * "쓰는 중" 알림 (specs/chat.md "쓰는 중 표시"). 채팅을 쓰는 동안 가까이 있는 사람의 화면에서 내 아바타 머리 위에 표시가 뜨게 한다.
 *
 * <p>근접 말풍선({@link LocalChatService})과 같은 방식으로 보낸다. 받을 사람을 서버가 {@link WorldFacade#nearbyUsers}로 고르고, 각자의
 * {@code /user/queue/chat/typing} 으로만 보내며, <b>저장하지 않는다.</b>
 *
 * <p>근접 말풍선과 다른 점은 <b>받지 못할 요청을 에러로 알리지 않고 버리는 것</b>이다. 에러 큐({@code /user/queue/errors})의 에러에는 무엇이
 * 거부됐는지가 없어서, 채팅창은 방금 보낸 채팅이 거부된 것으로 본다. 쓰는 중 알림이 거부됐다고 에러를 보내면 멀쩡히 보낸 채팅에 "보내지
 * 못했습니다"가 뜨고, 호출 횟수 초과면 입력칸까지 10초 잠긴다. 알림 하나가 빠져도 받는 화면은 스스로 정리한다 (몇 초 동안 소식이 없으면 지운다).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TypingService {

    /** 채팅 보내기({@code chat})와 따로 센다. 같이 세면 쓰는 중 알림이 채팅 보내기 횟수를 깎는다. */
    public static final String RATE_LIMIT_NAME = "chat-typing";

    /**
     * 한 사람이 10초에 20번까지. 화면은 쓰는 동안 3초에 한 번 되풀이하고 쓰기 시작할 때와 그만 쓸 때 한 번씩 보내므로, 평소에는 한참 못
     * 미친다. 썼다 지웠다를 빠르게 되풀이해도 넘지 않을 만큼 넉넉히 두었다.
     */
    public static final RateLimit RATE_LIMIT = new RateLimit(20, Duration.ofSeconds(10));

    static final String DESTINATION = "/queue/chat/typing";

    private final WorldFacade worldFacade;
    private final RateLimiter rateLimiter;
    private final SimpMessagingTemplate messagingTemplate;

    /**
     * 가까이 있는 사람들에게 내가 쓰는 중인지 알린다. 그 섬에 들어가 있지 않거나 호출 횟수를 넘었으면 아무에게도 보내지 않고 끝낸다
     * (에러를 보내지 않는 까닭은 클래스 설명에).
     *
     * <p>쓰는 사람에게는 돌려주지 않는다. {@link WorldFacade#nearbyUsers}가 그 사람을 빼고 준다. 자기 아바타의 표시는 화면이 바로 띄운다.
     *
     * <p>DB를 보지 않는다. 섬에 있는지와 누가 가까이 있는지는 서버 메모리에, 호출 횟수는 Redis에 있다.
     */
    public void announce(Long islandId, Long userId, boolean typing) {
        if (!worldFacade.isIn(userId, islandId)) {
            return;
        }
        // 쓰는 사람을 확인한 바로 뒤에 센다 (근접 말풍선과 같은 순서).
        if (!rateLimiter.tryAcquire(RATE_LIMIT_NAME, "user:" + userId, RATE_LIMIT)) {
            return;
        }

        List<Long> nearby = worldFacade.nearbyUsers(userId, islandId);
        if (nearby.isEmpty()) {
            return;
        }

        TypingEvent event = new TypingEvent(userId, typing);
        for (Long toUserId : nearby) {
            // 한 사람에게 실패해도 나머지에게는 보낸다 (근접 말풍선과 같다).
            try {
                messagingTemplate.convertAndSendToUser(String.valueOf(toUserId), DESTINATION, event);
            } catch (MessagingException e) {
                log.warn("쓰는 중 알림 전송 실패: userId={}, toUserId={}, islandId={}", userId, toUserId, islandId, e);
            }
        }
    }
}
