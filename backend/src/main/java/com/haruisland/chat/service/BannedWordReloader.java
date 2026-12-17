package com.haruisland.chat.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 금칙어가 바뀌면 {@link BannedWordFilter}가 메모리에 든 목록을 다시 읽게 한다 (specs/admin.md "바꿀 때 다시 읽습니다").
 *
 * <p>등록·삭제가 <b>커밋된 뒤에만</b> 읽는다 (CONVENTIONS "커밋 뒤에 실행할 일"). 커밋 전에 읽으면 아직 반영되지 않은 목록을 읽거나, 롤백된 말이
 * 메모리에만 남는다.
 *
 * <p>다시 읽기에 실패해도 등록·삭제는 이미 저장됐으므로 로그만 남긴다 ({@link ChatMessagePublisher}와 같은 방식). 그동안은 이전 목록으로 가린다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class BannedWordReloader {

    private final BannedWordFilter bannedWordFilter;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void reload(BannedWordsChangedEvent event) {
        try {
            bannedWordFilter.reload();
        } catch (RuntimeException e) {
            log.warn("금칙어 목록을 다시 읽지 못했습니다. 다음에 금칙어가 바뀌거나 서버가 다시 뜰 때까지 이전 목록으로 가립니다", e);
        }
    }
}
