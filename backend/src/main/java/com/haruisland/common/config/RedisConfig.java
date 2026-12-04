package com.haruisland.common.config;

import io.lettuce.core.ClientOptions;
import io.lettuce.core.ClientOptions.DisconnectedBehavior;
import org.springframework.boot.data.redis.autoconfigure.LettuceClientConfigurationBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Redis 연결 설정 중 application.yml로 정할 수 없는 것. */
@Configuration
class RedisConfig {

    /**
     * Redis와 연결이 끊긴 동안에는 명령을 쌓아 두지 않고 바로 실패시킨다.
     *
     * <p>기본 동작은 다시 연결될 때까지 명령을 쌓아 두는 것이라, Redis가 내려가면 명령마다 타임아웃까지 기다린다. 호출 횟수 제한과 로그인 필터는
     * Redis 장애 때 "막지 않고 통과"시키기로 했는데, 기다린 뒤에 통과하면 모든 요청이 그만큼 느려진다. 다시 연결하는 일은 뒤에서 계속한다.
     *
     * <p>Spring Boot가 만든 옵션(타임아웃 등)은 그대로 두고 이 값만 바꾼다.
     */
    @Bean
    LettuceClientConfigurationBuilderCustomizer rejectCommandsWhileDisconnected() {
        return builder -> {
            ClientOptions options = builder.build().getClientOptions().orElseGet(ClientOptions::create);
            builder.clientOptions(options.mutate()
                    .disconnectedBehavior(DisconnectedBehavior.REJECT_COMMANDS)
                    .build());
        };
    }
}
