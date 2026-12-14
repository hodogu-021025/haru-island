package com.haruisland.common.time;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TimeConfig {

    /** 앱 전체가 쓰는 시계. 테스트에서는 이 빈만 바꿔 "자정 직전", "월요일" 같은 경우를 만든다. */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
