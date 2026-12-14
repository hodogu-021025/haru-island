package com.haruisland.common.security;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.haruisland.common.time.AppTime;
import java.time.Clock;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

/** Redis 장애는 실제 컨테이너로 만들기 어려워서, 읽기가 실패한 상황을 만들어 확인한다. 정상 동작은 JwtAuthenticationFilterTest가 확인한다. */
class AccessBlockCheckerTest {

    @Test
    @DisplayName("Redis에서 정지·강제 로그아웃 표시를 읽지 못하면 막지 않고 통과시킨다")
    @SuppressWarnings("unchecked")
    void passesWhenRedisIsDown() {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(values);
        when(values.multiGet(anyList())).thenThrow(new RedisConnectionFailureException("연결 실패 (테스트)"));

        AccessBlockChecker checker = new AccessBlockChecker(redisTemplate, new AppTime(Clock.systemUTC()));

        assertThatCode(() -> checker.check(new AccessToken(1L, Role.USER, "family", Instant.EPOCH, Instant.EPOCH)))
                .doesNotThrowAnyException();
    }
}
