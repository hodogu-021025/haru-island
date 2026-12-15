package com.haruisland.chat.service;

import com.haruisland.auth.domain.User;
import com.haruisland.chat.dto.ChatSendRequest;
import com.haruisland.chat.dto.LocalChatEvent;
import com.haruisland.chat.repository.ChatUserRepository;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.ratelimit.RateLimitProperties;
import com.haruisland.common.ratelimit.RateLimiter;
import com.haruisland.common.time.AppTime;
import com.haruisland.island.domain.IslandErrorCode;
import com.haruisland.world.WorldFacade;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 근접 말풍선 (specs/chat.md "근접 말풍선은 서버가 대상을 고릅니다"). 가까이 있는 사람 각자의 {@code /user/queue/chat/local} 로만 보내고
 * <b>저장하지 않는다.</b>
 *
 * <p>섬 채널({@code /topic/...})로 뿌리고 화면에서 거리로 걸러내면 실제로는 모두가 받는다. 개발자 도구만 열어도 남의 근접 대화가 보인다.
 * 그래서 서버가 {@link WorldFacade#nearbyUsers}로 받을 사람을 고른다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LocalChatService {

    /** 전체 채팅·귓속말과 같은 통을 쓴다. 따로 두면 번갈아 보내 도배할 수 있다 (specs/rate-limit.md "채팅 연속 전송"). */
    private static final String RATE_LIMIT_NAME = "chat";

    static final String DESTINATION = "/queue/chat/local";

    private final WorldFacade worldFacade;
    private final ChatUserRepository chatUserRepository;
    private final BannedWordFilter bannedWordFilter;
    private final RateLimiter rateLimiter;
    private final RateLimitProperties rateLimits;
    private final AppTime appTime;
    private final SimpMessagingTemplate messagingTemplate;

    /**
     * 가까이 있는 사람들에게 말풍선을 보낸다. 가까이에 아무도 없으면 아무 일도 하지 않는다 (오류가 아니다).
     *
     * <p>보낸 사람에게는 돌려주지 않는다. {@link WorldFacade#nearbyUsers}가 보낸 사람을 빼고 주고, 저장하지 않으므로 화면이 자기가 친 글을
     * 그대로 띄우면 된다 (귓속말과 같은 방식).
     */
    @Transactional(readOnly = true)
    public void send(Long islandId, Long fromUserId, ChatSendRequest request) {
        if (!worldFacade.isIn(fromUserId, islandId)) {
            throw new BusinessException(IslandErrorCode.NOT_ISLAND_MEMBER);
        }
        // 보낸 사람을 확인한 바로 뒤에 센다 (전체 채팅·귓속말과 같은 순서).
        rateLimiter.checkUser(RATE_LIMIT_NAME, fromUserId, rateLimits.chat());

        List<Long> nearby = worldFacade.nearbyUsers(fromUserId, islandId);
        if (nearby.isEmpty()) {
            return;
        }

        User sender = chatUserRepository
                .findById(fromUserId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "보낸 사람을 찾을 수 없습니다"));

        LocalChatEvent event = new LocalChatEvent(
                fromUserId,
                sender.displayName(),
                bannedWordFilter.mask(request.content().strip()),
                appTime.now());

        for (Long toUserId : nearby) {
            // 한 사람에게 실패해도 나머지에게는 보낸다. 귓속말은 받는 사람이 하나라 실패를 올려 보내지만,
            // 여기서 올려 보내면 반복이 끊겨 뒤에 있는 사람들이 못 받는다.
            try {
                messagingTemplate.convertAndSendToUser(String.valueOf(toUserId), DESTINATION, event);
            } catch (MessagingException e) {
                log.warn("근접 말풍선 전송 실패: fromUserId={}, toUserId={}, islandId={}", fromUserId, toUserId, islandId, e);
            }
        }
    }
}
