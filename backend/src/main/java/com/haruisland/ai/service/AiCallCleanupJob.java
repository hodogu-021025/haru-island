package com.haruisland.ai.service;

import com.haruisland.ai.config.AiProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 매일 새벽 오래된 AI 호출 기록을 지운다.
 *
 * <p>지우는 일({@link AiCallCleanup#deleteExpired()})과 빈을 나눈 이유: 같은 클래스 안에서 부르면 {@code @Transactional}이 걸리지 않아
 * 삭제 쿼리가 "No active transaction"으로 실패한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiCallCleanupJob {

    private final AiCallCleanup cleanup;
    private final AiProperties properties;

    /** 실패해도 다음 날 다시 지우므로 따로 재시도하지 않는다 (예외는 스케줄러가 로그로 남김). */
    @Scheduled(cron = "${app.ai.cleanup-cron}", zone = "Asia/Seoul")
    public void runDaily() {
        int deleted = cleanup.deleteExpired();
        log.info("오래된 AI 호출 기록 {}건을 지웠습니다 (남기는 날 수 {}일)", deleted, properties.retentionDays());
    }
}
