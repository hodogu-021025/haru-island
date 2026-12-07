package com.haruisland.common.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 정해진 시각에 도는 작업({@code @Scheduled})을 켠다. cron에는 시간대를 꼭 적는다 ({@code zone = "Asia/Seoul"}, CONVENTIONS.md "시간").
 *
 * <p>서버가 1대라서 같은 작업이 두 번 돌지 않는다. 서버를 여러 대로 늘리면 작업마다 한 대에서만 돌게 하는 잠금(예: ShedLock)이 필요하다.
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {}
