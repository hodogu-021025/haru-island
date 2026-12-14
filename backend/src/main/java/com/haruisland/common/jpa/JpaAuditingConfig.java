package com.haruisland.common.jpa;

import com.haruisland.common.time.AppTime;
import java.util.Optional;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.auditing.DateTimeProvider;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

@Configuration
@EnableJpaAuditing(dateTimeProviderRef = "appDateTimeProvider")
public class JpaAuditingConfig {

    /** 만든·고친 시각도 {@link AppTime}에서 오게 해서, 테스트에서 시계만 바꾸면 함께 바뀌게 한다. */
    @Bean
    public DateTimeProvider appDateTimeProvider(AppTime appTime) {
        return () -> Optional.of(appTime.now());
    }
}
