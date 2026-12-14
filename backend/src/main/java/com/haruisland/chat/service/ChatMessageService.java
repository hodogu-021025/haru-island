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
import com.haruisland.island.domain.IslandErrorCode;
import com.haruisland.world.WorldFacade;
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
    private final WorldFacade worldFacade;
    private final RateLimiter rateLimiter;
    private final RateLimitProperties rateLimits;
    private final AppTime appTime;
    private final ApplicationEventPublisher events;
    private final BannedWordFilter bannedWordFilter;

    @Transactional(readOnly = true)
    public ChatMessageListResponse list(Long islandId, Long userId, Long before, int size) {
        // 기록 조회는 REST라 접속 중이 아니어도 본다. 그래서 "들어가 있는지"가 아니라 멤버인지를 확인한다.
        islandFacade.requireMember(islandId, userId);

        if (size < 1 || size > MAX_SIZE) {
            throw new BusinessException(CommonErrorCode.INVALID_INPUT, "한 번에 1개부터 " + MAX_SIZE + "개까지 조회할 수 있습니다");
        }

        Limit limit = Limit.of(size);
        List<ChatMessage> messages = before == null
                ? chatMessageRepository.findByIslandIdOrderByIdDesc(islandId, limit)
                : chatMessageRepository.findByIslandIdAndIdLessThanOrderByIdDesc(islandId, before, limit);

        // DB는 인덱스 방향대로 최신부터 주지만, 화면은 위가 오래된 것이다. 화면이 그대로 그릴 수 있게 서버가 뒤집어 준다.
        // 금칙어는 저장할 때가 아니라 내보낼 때 가린다. DB에는 원문이 남아야 신고를 처리하는 관리자가 볼 수 있다 (specs/admin.md).
        return new ChatMessageListResponse(messages.stream()
                .map(message -> ChatMessageResponse.from(message, bannedWordFilter.mask(message.getContent())))
                .toList()
                .reversed());
    }

    /** 전체 채팅 보내기. 저장한 뒤 커밋되면 {@link ChatMessageSentEvent}로 섬에 뿌린다 (specs/chat.md). 금칙어는 가려서 뿌린다. */
    @Transactional
    public void send(Long islandId, Long userId, ChatSendRequest request) {
        // 멤버인지가 아니라 "지금 그 섬에 들어가 있는지"를 본다 (specs/chat.md "보내는 것도 확인합니다").
        // 구독만 막으면 다른 섬에 있는 멤버가 /app/island/{islandId}/chat 으로 남의 섬에 보낼 수 있다.
        // 섬에 들어갈 때 멤버인지는 IslandEnterService가 이미 확인했고, isIn은 메모리만 보므로 메시지마다 불러도 된다.
        // 연결은 끊지 않고 /user/queue/errors로 알린다 (specs/errors.md "정상 사용 중에도 생길 수 있는 오류").
        if (!worldFacade.isIn(userId, islandId)) {
            throw new BusinessException(IslandErrorCode.NOT_ISLAND_MEMBER);
        }

        rateLimiter.checkUser(RATE_LIMIT_NAME, userId, rateLimits.chat());

        User sender = chatUserRepository
                .findById(userId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "보낸 사람을 찾을 수 없습니다"));

        ChatMessage saved =
                chatMessageRepository.save(new ChatMessage(islandId, sender, request.content(), appTime.now()));

        // 저장은 원문으로 하고, 섬에 뿌리는 것만 금칙어를 가린다 (막지 않고 가림).
        String masked = bannedWordFilter.mask(saved.getContent());
        events.publishEvent(new ChatMessageSentEvent(islandId, ChatMessageEvent.from(saved, masked)));
    }
}
