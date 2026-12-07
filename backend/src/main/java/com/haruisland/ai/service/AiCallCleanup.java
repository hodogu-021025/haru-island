package com.haruisland.ai.service;

import com.haruisland.ai.config.AiProperties;
import com.haruisland.ai.repository.AiCallRepository;
import com.haruisland.common.time.AppTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 오래된 AI 호출 기록 지우기 (specs/ai.md#ai-usage "30일이 지나면 지웁니다"). 매일 부르는 일은 {@link AiCallCleanupJob}이 한다.
 *
 * <p>한국 날짜로 오늘에서 {@code retentionDays}일 전 0시보다 먼저 남긴 기록을 지운다. 30이면 오늘이 2026-12-31일 때 12-01 0시 전(11월까지)
 * 기록이 지워진다. 관리자 AI 사용량이 보는 최근 30일(12-02~12-31)보다 하루를 더 남기는 셈이다.
 */
@Component
@RequiredArgsConstructor
public class AiCallCleanup {

    private final AiCallRepository aiCallRepository;
    private final AiProperties properties;
    private final AppTime appTime;

    /**
     * 남기는 기간보다 오래된 기록을 지우고 지운 행 수를 돌려준다.
     *
     * <p>삭제 쿼리는 트랜잭션이 있어야 해서, 반드시 다른 빈에서 불러 프록시를 거치게 한다 (같은 클래스 안에서 부르면 {@code @Transactional}이 걸리지
     * 않는다).
     */
    @Transactional
    public int deleteExpired() {
        var cutoff = appTime.startOfDay(appTime.today().minusDays(properties.retentionDays()));
        return aiCallRepository.deleteCreatedBefore(cutoff);
    }
}
