package com.haruisland.island.service;

import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 초대를 받은 사람이 접속 중이면 {@code /user/queue/notifications}로 알린다 (specs/island.md).
 *
 * <p>초대가 <b>커밋된 뒤에만</b> 보낸다 (CONVENTIONS.md "커밋 뒤에 실행할 일"). 접속 중이 아니면 아무 일도 일어나지 않고, 받는 사람은 받은
 * 초대 목록에서 본다. 보내기에 실패해도 초대는 이미 저장됐으므로 로그만 남긴다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class InviteNotifier {

    static final String DESTINATION = "/queue/notifications";

    private final SimpMessagingTemplate messagingTemplate;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void notifyInvitee(InviteSentEvent event) {
        try {
            messagingTemplate.convertAndSendToUser(
                    String.valueOf(event.inviteeId()), DESTINATION, InviteNotification.from(event));
        } catch (MessagingException e) {
            log.warn("초대 알림 전송 실패: inviteId={}", event.inviteId(), e);
        }
    }

    /** 알림 내용. {@code type}으로 알림 종류를 구분한다. */
    record InviteNotification(
            String type, Long inviteId, Long islandId, String islandName, String inviterNickname, Instant expiresAt) {

        static InviteNotification from(InviteSentEvent event) {
            return new InviteNotification(
                    "ISLAND_INVITE",
                    event.inviteId(),
                    event.islandId(),
                    event.islandName(),
                    event.inviterNickname(),
                    event.expiresAt());
        }
    }
}
