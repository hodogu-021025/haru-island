package com.haruisland.world.service;

import com.haruisland.island.IslandThemeChangedEvent;
import com.haruisland.world.dto.ThemeEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 섬장이 섬 테마를 바꾸면({@code PUT /api/islands/{islandId}/theme}) 그 섬 presence 채널로 {@code THEME}을 보낸다 (specs/world.md
 * "접속자 알림", specs/shop.md "섬 테마 적용"). 그 섬에 있는 사람의 하늘·바다·조명이 새로고침 없이 바뀐다.
 *
 * <p>바뀐 것이 커밋된 뒤에만 보낸다 (CONVENTIONS.md "커밋 뒤에 실행할 일"). 이벤트에 담긴 이름을 그대로 쓴다: 커밋 뒤에 DB를 다시 읽지
 * 않는다. 섬에 아무도 없어도 보낸다 (구독자가 없으면 브로커가 버린다). 다음에 들어오는 사람은 입장 스냅샷의 {@code theme}으로 받는다.
 */
@Component
@RequiredArgsConstructor
class IslandThemeListener {

    private final SimpMessageSendingOperations messaging;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onThemeChanged(IslandThemeChangedEvent event) {
        messaging.convertAndSend(IslandPresence.presenceTopic(event.islandId()), ThemeEvent.of(event.themeName()));
    }
}
