package com.haruisland.chat.service;

import com.haruisland.chat.dto.ChatBlindedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 전체 채팅에서 생긴 일을 그 섬의 {@code /topic/island/{islandId}/chat} 으로 뿌린다 (specs/chat.md). 새 메시지와, 관리자가 메시지를 가린 것
 * 두 가지다.
 *
 * <p><b>커밋된 뒤에만</b> 보낸다 (CONVENTIONS "커밋 뒤에 실행할 일"). 롤백됐는데 화면에만 뜨거나 화면에서만 가려지는 일을 막는다.
 *
 * <p>보내기에 실패해도 이미 저장됐으므로 로그만 남긴다. 받는 사람은 기록 조회에서 본다 ({@code InviteNotifier}와 같은 방식).
 */
@Slf4j
@Component
@RequiredArgsConstructor
class ChatMessagePublisher {

    private final SimpMessagingTemplate messagingTemplate;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void publish(ChatMessageSentEvent event) {
        try {
            messagingTemplate.convertAndSend(topic(event.islandId()), event.message());
        } catch (MessagingException e) {
            log.warn(
                    "전체 채팅 전송 실패: islandId={}, messageId={}",
                    event.islandId(),
                    event.message().id(),
                    e);
        }
    }

    /** 가린 메시지를 접속 중인 섬원의 화면에서도 바로 가린다. 놓친 사람은 기록 조회에서 안내 문구로 본다. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void publishBlinded(ChatMessageBlindedEvent event) {
        try {
            messagingTemplate.convertAndSend(topic(event.islandId()), ChatBlindedEvent.of(event.messageId()));
        } catch (MessagingException e) {
            log.warn("메시지 가림 알림 전송 실패: islandId={}, messageId={}", event.islandId(), event.messageId(), e);
        }
    }

    private static String topic(Long islandId) {
        return "/topic/island/" + islandId + "/chat";
    }
}
