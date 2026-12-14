package com.haruisland.chat.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 경고를 받은 사람이 접속 중이면 {@code /user/queue/notifications}로 알린다 (specs/admin.md "경고").
 *
 * <p>경고가 <b>커밋된 뒤에만</b> 보낸다 (CONVENTIONS.md "커밋 뒤에 실행할 일"). 조치 이력 저장이 실패해 롤백됐는데 화면에만
 * "경고를 받았습니다"가 뜨는 일을 막는다.
 *
 * <p>접속 중이 아니면 아무 일도 일어나지 않고, 로그인 후 첫 화면 배너({@code GET /api/me/warnings?unconfirmed=true})가
 * 대신 보여 준다. 보내기에 실패해도 경고는 이미 저장됐으므로 로그만 남긴다 ({@code InviteNotifier}와 같은 방식).
 */
@Slf4j
@Component
@RequiredArgsConstructor
class WarningNotifier {

    static final String DESTINATION = "/queue/notifications";

    private final SimpMessagingTemplate messagingTemplate;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void notifyWarned(WarningGivenEvent event) {
        try {
            messagingTemplate.convertAndSendToUser(
                    String.valueOf(event.userId()), DESTINATION, WarningNotification.from(event));
        } catch (MessagingException e) {
            log.warn(
                    "경고 알림 전송 실패: userId={}, warningId={}",
                    event.userId(),
                    event.warning().id(),
                    e);
        }
    }

    /** 알림 내용. {@code type}으로 알림 종류를 구분한다 ({@code InviteNotifier}의 {@code ISLAND_INVITE}와 같은 자리). */
    record WarningNotification(String type, Long warningId, String reason) {

        static WarningNotification from(WarningGivenEvent event) {
            return new WarningNotification(
                    "WARNING", event.warning().id(), event.warning().reason());
        }
    }
}
