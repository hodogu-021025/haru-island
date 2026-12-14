package com.haruisland.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/**
 * 정해진 시각에 도는 작업({@code @Scheduled})을 켠다. cron에는 시간대를 꼭 적는다 ({@code zone = "Asia/Seoul"}, CONVENTIONS.md "시간").
 *
 * <p>서버가 1대라서 같은 작업이 두 번 돌지 않는다. 서버를 여러 대로 늘리면 작업마다 한 대에서만 돌게 하는 잠금(예: ShedLock)이 필요하다.
 *
 * <p>작업은 따로 만든 스케줄러({@code taskScheduler})에서 돈다. 만들지 않으면 Boot가 기본 스케줄러를 만들지 않고(STOMP용
 * {@code messageBrokerTaskScheduler}가 이미 있어서) 그 스케줄러를 같이 쓰게 되어, 오래 걸리는 작업(AI 호출 기록 정리 같은 대량
 * DELETE)이 STOMP heartbeat·5초 퇴장 대기·연결 만료 확인을 밀어낸다.
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {

    /** {@code @Scheduled} 작업용. 이름이 {@code taskScheduler}라서 스케줄러가 여럿이어도 {@code @Scheduled}가 이것을 고른다. */
    @Bean(name = "taskScheduler", destroyMethod = "shutdown")
    public ThreadPoolTaskScheduler taskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("scheduled-");
        return scheduler;
    }
}
