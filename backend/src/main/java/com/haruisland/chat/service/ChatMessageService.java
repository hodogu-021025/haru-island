package com.haruisland.chat.service;

import com.haruisland.chat.domain.ChatMessage;
import com.haruisland.chat.dto.ChatMessageListResponse;
import com.haruisland.chat.dto.ChatMessageResponse;
import com.haruisland.chat.repository.ChatMessageRepository;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.island.IslandFacade;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 전체 채팅 기록 조회 (specs/chat.md). */
@Service
@RequiredArgsConstructor
public class ChatMessageService {

    /** 한 번에 읽을 수 있는 최대 개수 (specs/chat.md의 size=50). 주소창으로 더 큰 수를 보낼 수 있어 서버에서 막는다. */
    public static final int MAX_SIZE = 50;

    private final ChatMessageRepository chatMessageRepository;
    private final IslandFacade islandFacade;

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
}
