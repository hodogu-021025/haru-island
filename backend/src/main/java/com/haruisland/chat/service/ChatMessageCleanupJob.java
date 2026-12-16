package com.haruisland.chat.service;

import com.haruisland.chat.config.ChatProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 오래된 전체 채팅 메시지를 매일 새벽에 지운다 (specs/chat.md). 지우는 일은 {@link ChatMessageCleanup}이 한다.
 *
 * <p>지우지 않으면 메시지가 끝없이 쌓인다: 한 사람이 보내기 제한(10초에 10개)만 지켜도 하루 8만 건까지 남길 수 있다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChatMessageCleanupJob {

    private final ChatMessageCleanup cleanup;
    private final ChatProperties properties;

    /** 실패해도 다음 날 다시 지우므로 따로 재시도하지 않는다 (예외는 스케줄러가 로그로 남김). */
    @Scheduled(cron = "${app.chat.cleanup-cron}", zone = "Asia/Seoul")
    public void runDaily() {
        int deleted = cleanup.deleteExpired();
        log.info("오래된 채팅 메시지 {}건을 지웠습니다 (남기는 기간 {}개월)", deleted, properties.retentionMonths());
    }
}
