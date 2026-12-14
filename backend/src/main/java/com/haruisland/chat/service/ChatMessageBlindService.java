package com.haruisland.chat.service;

import com.haruisland.admin.AdminFacade;
import com.haruisland.admin.domain.AdminActionType;
import com.haruisland.admin.domain.AdminTargetType;
import com.haruisland.chat.domain.ChatMessage;
import com.haruisland.chat.repository.ChatMessageRepository;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 관리자의 메시지 가리기 (specs/admin.md "메시지 가리기"). */
@Service
@RequiredArgsConstructor
public class ChatMessageBlindService {

    private final ChatMessageRepository chatMessageRepository;
    private final AdminFacade adminFacade;
    private final ApplicationEventPublisher events;

    /**
     * 전체 채팅 메시지를 가린다. 원문은 지우지 않는다 (신고 처리 근거). 기록 조회는 내용 대신 안내 문구를 주고, 커밋되면 접속 중인 섬원의 화면에서도 가린다.
     *
     * <p>이미 가린 메시지면 아무 일도 하지 않고 끝낸다. 버튼을 두 번 눌렀거나 다른 관리자가 먼저 가린 것이라 결과가 같고, 조치 이력을 한 번 더 남기면 같은
     * 조치가 두 번 있었던 것처럼 보인다.
     *
     * @throws BusinessException 없는 메시지면 {@code 404 NOT_FOUND}
     */
    @Transactional
    public void blind(Long adminId, Long messageId) {
        ChatMessage message = chatMessageRepository
                .findByIdForUpdate(messageId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND, "메시지를 찾을 수 없습니다"));
        if (message.isBlinded()) {
            return;
        }
        message.blind();

        // 사유는 남기지 않는다. 조치 이력에는 신고된 채팅 원문을 넣지 않는다 (AdminFacade.recordAction).
        adminFacade.recordAction(adminId, AdminActionType.MESSAGE_BLIND, AdminTargetType.CHAT_MESSAGE, messageId, null);
        events.publishEvent(new ChatMessageBlindedEvent(message.getIslandId(), messageId));
    }
}
