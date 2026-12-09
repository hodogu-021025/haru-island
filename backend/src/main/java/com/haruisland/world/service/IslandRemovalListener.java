package com.haruisland.world.service;

import com.haruisland.island.IslandMemberRemovedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 누군가 섬에서 빠지면(나가기·내보내기·섬장 탈퇴로 섬 삭제) 그 섬에 대한 실시간 접근을 끊는다 (specs/island.md "나가기 · 내보내기",
 * specs/world.md).
 *
 * <ul>
 *   <li>그 섬에 들어가 있거나 그 섬 채널을 구독 중이면 연결을 4006 {@code ISLAND_ACCESS_REVOKED}로 닫는다. 프론트는 4006을 보고 내 섬으로
 *       옮긴다.
 *   <li>아니면(다른 섬에 있거나 접속하지 않음) 연결은 두고 {@code /user/queue/notifications}로 {@code ISLAND_REMOVED}를 보낸다. 섬 목록을
 *       다시 불러오라는 뜻이다. 접속 중이 아니면 아무 일도 일어나지 않고, 다음에 섬 목록을 불러올 때 반영된다.
 * </ul>
 *
 * <p>소속이 <b>커밋된 뒤에만</b> 처리한다 (CONVENTIONS.md "커밋 뒤에 실행할 일"). 롤백됐는데 끊으면 멤버인데 쫓겨난다. 알림 보내기에
 * 실패해도 소속은 이미 바뀌었으므로 로그만 남긴다. 섬장 탈퇴 때는 남은 섬원마다 이벤트가 오므로, 한 사람의 실패가 나머지를 막지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class IslandRemovalListener {

    static final String DESTINATION = "/queue/notifications";

    private final StompSessionRegistry sessionRegistry;
    private final SimpMessageSendingOperations messaging;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onMemberRemoved(IslandMemberRemovedEvent event) {
        if (sessionRegistry.revokeIslandAccess(event.userId(), event.islandId())) {
            return;
        }
        try {
            messaging.convertAndSendToUser(
                    String.valueOf(event.userId()), DESTINATION, IslandRemovedNotification.from(event));
        } catch (MessagingException e) {
            log.warn("섬 빠짐 알림 전송 실패: userId={}, islandId={}", event.userId(), event.islandId(), e);
        }
    }

    /**
     * 알림 내용. {@code type}으로 초대 알림({@code ISLAND_INVITE})과 구분한다. 섬이 지워진 경우({@code ISLAND_DELETED})에는 커밋 뒤에
     * 섬 이름을 읽을 수 없어서 이름은 넣지 않는다.
     */
    record IslandRemovedNotification(String type, Long islandId, IslandMemberRemovedEvent.Reason reason) {

        static IslandRemovedNotification from(IslandMemberRemovedEvent event) {
            return new IslandRemovedNotification("ISLAND_REMOVED", event.islandId(), event.reason());
        }
    }
}
