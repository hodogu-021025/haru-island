package com.haruisland.chat.service;

import com.haruisland.auth.domain.User;
import com.haruisland.chat.domain.ChatMessage;
import com.haruisland.chat.dto.ChatMessageEvent;
import com.haruisland.chat.dto.ChatMessageListResponse;
import com.haruisland.chat.dto.ChatMessageResponse;
import com.haruisland.chat.dto.ChatSendRequest;
import com.haruisland.chat.repository.ChatMessageRepository;
import com.haruisland.chat.repository.ChatUserRepository;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.ratelimit.RateLimitProperties;
import com.haruisland.common.ratelimit.RateLimiter;
import com.haruisland.common.time.AppTime;
import com.haruisland.island.IslandFacade;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 전체 채팅: 보내기와 기록 조회 (specs/chat.md). */
@Service
@RequiredArgsConstructor
public class ChatMessageService {

    /** 한 번에 읽을 수 있는 최대 개수 (specs/chat.md의 size=50). 주소창으로 더 큰 수를 보낼 수 있어 서버에서 막는다. */
    public static final int MAX_SIZE = 50;

    /** 호출 제한 이름. 기능마다 다르게 지어 횟수를 나눠 쓰지 않는다 (specs/rate-limit.md). */
    private static final String RATE_LIMIT_NAME = "chat";

    private final ChatMessageRepository chatMessageRepository;
    private final ChatUserRepository chatUserRepository;
    private final IslandFacade islandFacade;
    private final RateLimiter rateLimiter;
    private final RateLimitProperties rateLimits;
    private final AppTime appTime;
    private final ApplicationEventPublisher events;

    @Transactional(readOnly = true)
    public ChatMessageListResponse list(Long islandId, Long userId, Long before, int size) {
        islandFacade.requireMember(islandId, userId);

        if (size < 1 || size > MAX_SIZE) {
            throw new BusinessException(CommonErrorCode.INVALID_INPUT, "한 번에 1개부터 " + MAX_SIZE + "개까지 조회할 수 있습니다");
        }

        Limit limit = Limit.of(size);
        List<ChatMessage> messages = before == null
                ? chatMessageRepository.findByIslandIdOrderByIdDesc(islandId, limit)
                : chatMessageRepository.findByIslandIdAndIdLessThanOrderByIdDesc(islandId, before, limit);

        // DB는 인덱스 방향대로 최신부터 주지만, 화면은 위가 오래된 것이다. 화면이 그대로 그릴 수 있게 서버가 뒤집어 준다.
        return new ChatMessageListResponse(
                messages.stream().map(ChatMessageResponse::from).toList().reversed());
    }

    /** 전체 채팅 보내기. 저장한 뒤 커밋되면 {@link ChatMessageSentEvent}로 섬에 뿌린다 (specs/chat.md). */
    @Transactional
    public void send(Long islandId, Long userId, ChatSendRequest request) {
        // 임시: 멤버인지만 본다. kpj9218 님의 worldFacade.isIn 이 오면 "지금 들어가 있는 섬인지"로 바꾼다 (specs/chat.md 41줄)
        islandFacade.requireMember(islandId, userId);

        rateLimiter.checkUser(RATE_LIMIT_NAME, userId, rateLimits.chat());

        User sender = chatUserRepository
                .findById(userId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "보낸 사람을 찾을 수 없습니다"));

        ChatMessage saved =
                chatMessageRepository.save(new ChatMessage(islandId, sender, request.content(), appTime.now()));

        events.publishEvent(new ChatMessageSentEvent(islandId, ChatMessageEvent.from(saved)));
    }
}
