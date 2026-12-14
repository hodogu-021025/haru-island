package com.haruisland.auth.repository;

import com.haruisland.common.security.SecurityRedisKeys;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

/**
 * 정지된 회원의 남은 Access Token을 막는 Redis 표시 {@code suspended:{userId}} (specs/auth.md "다른 기능이 쓰는 Redis 키"). 읽는 쪽은
 * JWT 필터와 STOMP CONNECT 검사({@code AccessBlockChecker})다.
 *
 * <p>Redis에 문제가 생기면 예외를 그대로 던진다. 다시 시도할지는 부르는 쪽이 정한다.
 */
@Repository
@RequiredArgsConstructor
public class SuspensionMarkStore {

    private final StringRedisTemplate redisTemplate;

    /**
     * 정지 표시를 쓴다. 값은 기한(UTC ISO-8601)이고 남은 기간이 지나면 사라진다. 기한 없는 정지는 {@code permanent}로 쓰고 사라지지 않는다.
     * 이미 지난 기한이면 표시를 지운다 (필터도 지난 기한은 무시한다).
     *
     * @param until 정지 기한. 기한 없는 정지면 null
     * @param now 남은 기간을 재는 기준
     */
    public void mark(long userId, Instant until, Instant now) {
        String key = SecurityRedisKeys.suspended(userId);
        if (until == null) {
            redisTemplate.opsForValue().set(key, SecurityRedisKeys.PERMANENT_SUSPENSION);
            return;
        }
        Duration remaining = Duration.between(now, until);
        if (remaining.isZero() || remaining.isNegative()) {
            redisTemplate.delete(key);
            return;
        }
        redisTemplate.opsForValue().set(key, until.toString(), remaining);
    }

    /** 정지 표시를 지운다. 없으면 아무것도 하지 않는다. */
    public void clear(long userId) {
        redisTemplate.delete(SecurityRedisKeys.suspended(userId));
    }
}
