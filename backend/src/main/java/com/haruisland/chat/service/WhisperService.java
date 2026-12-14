package com.haruisland.chat.service;

import com.haruisland.auth.domain.User;
import com.haruisland.chat.dto.WhisperEvent;
import com.haruisland.chat.dto.WhisperSendRequest;
import com.haruisland.chat.repository.ChatUserRepository;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.ratelimit.RateLimitProperties;
import com.haruisland.common.ratelimit.RateLimiter;
import com.haruisland.common.time.AppTime;
import com.haruisland.island.domain.IslandErrorCode;
import com.haruisland.world.WorldFacade;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 귓속말 (specs/chat.md). 받는 사람의 {@code /user/queue/whisper} 로만 보내고 <b>저장하지 않는다.</b>
 *
 * <p>같은 섬에 접속 중인 사람에게만 보낼 수 있다. {@code toUserId}만 알면 아무에게나 보낼 수 있게 두면 폐쇄형이 깨진다.
 */
@Service
@RequiredArgsConstructor
public class WhisperService {

    /** 전체 채팅과 같은 통을 쓴다. 따로 두면 두 가지를 번갈아 보내 도배할 수 있다 (specs/rate-limit.md "채팅 연속 전송"). */
    private static final String RATE_LIMIT_NAME = "chat";

    static final String DESTINATION = "/queue/whisper";

    private final WorldFacade worldFacade;
    private final ChatUserRepository chatUserRepository;
    private final BannedWordFilter bannedWordFilter;
    private final RateLimiter rateLimiter;
    private final RateLimitProperties rateLimits;
    private final AppTime appTime;
    private final SimpMessagingTemplate messagingTemplate;

    /**
     * 같은 섬에 있는 사람에게 귓속말을 보낸다.
     *
     * <p>저장하는 것이 없어 보내기에 실패하면 그대로 올려 보낸다. 보낸 사람은 {@code /user/queue/errors}로 알게 된다
     * (경고 알림은 이미 저장된 뒤라 로그만 남기는 것과 다르다).
     */
    @Transactional(readOnly = true)
    public void send(Long fromUserId, WhisperSendRequest request) {
        Long toUserId = request.toUserId();
        Long islandId = request.islandId();

        if (fromUserId.equals(toUserId)) {
            throw new BusinessException(CommonErrorCode.INVALID_INPUT, "자기 자신에게는 귓속말을 보낼 수 없습니다");
        }
        // 섬 번호는 본문으로 받지만, 둘 다 그 섬에 있는지 보므로 거짓으로 보내도 얻는 것이 없다 (WhisperSendRequest 설명).
        if (!worldFacade.isIn(fromUserId, islandId)) {
            throw new BusinessException(IslandErrorCode.NOT_ISLAND_MEMBER);
        }
        // 받는 사람이 그 섬에 없는 것과 아예 없는 회원인 것을 같은 코드로 답한다.
        // 나눠서 답하면 toUserId를 하나씩 넣어 보며 누가 어느 섬에 있는지 알아낼 수 있다.
        if (!worldFacade.isIn(toUserId, islandId)) {
            throw new BusinessException(CommonErrorCode.NOT_FOUND, "받는 사람이 이 섬에 없습니다");
        }

        rateLimiter.checkUser(RATE_LIMIT_NAME, fromUserId, rateLimits.chat());

        User sender = chatUserRepository
                .findById(fromUserId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "보낸 사람을 찾을 수 없습니다"));

        WhisperEvent event = new WhisperEvent(
                fromUserId,
                sender.displayName(),
                bannedWordFilter.mask(request.content().strip()),
                appTime.now());

        messagingTemplate.convertAndSendToUser(String.valueOf(toUserId), DESTINATION, event);
    }
}
