package com.haruisland.island.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;

import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

/** Redis에 문제가 생겨도 초대 보내기·거절이 실패하지 않는지 (specs/island.md "초대 차단"). */
class InviteBlockStoreTest {

    private final StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
    private final InviteBlockStore store = new InviteBlockStore(redisTemplate);

    @Test
    @DisplayName("Redis를 읽지 못하면 차단하지 않은 것으로 본다")
    void notBlockedWhenRedisFails() {
        given(redisTemplate.hasKey(anyString())).willThrow(new RedisConnectionFailureException("down"));

        assertThat(store.isBlocked(1, 2)).isFalse();
    }

    @Test
    @SuppressWarnings("unchecked")
    @DisplayName("Redis에 쓰지 못해도 예외를 던지지 않는다 (거절은 그대로 된다)")
    void blockDoesNotThrowWhenRedisFails() {
        ValueOperations<String, String> values = mock(ValueOperations.class);
        given(redisTemplate.opsForValue()).willReturn(values);
        willThrow(new RedisConnectionFailureException("down"))
                .given(values)
                .set(anyString(), anyString(), any(Duration.class));

        assertThatCode(() -> store.block(1, 2)).doesNotThrowAnyException();
    }
}
