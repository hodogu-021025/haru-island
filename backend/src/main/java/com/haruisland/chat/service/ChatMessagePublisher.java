package com.haruisland.chat.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 저장된 전체 채팅을 그 섬의 {@code /topic/island/{islandId}/chat} 으로 뿌린다 (specs/chat.md).
 *
 * <p>메시지가 <b>커밋된 뒤에만</b> 보낸다 (CONVENTIONS "커밋 뒤에 실행할 일"). 롤백됐는데 화면에만 뜨는 일을 막는다.
 *
 * <p>보내기에 실패해도 메시지는 이미 저장됐으므로 로그만 남긴다. 받는 사람은 기록 조회에서 본다
 * ({@code InviteNotifier}와 같은 방식).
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

    private static String topic(Long islandId) {
        return "/topic/island/" + islandId + "/chat";
    }
}
