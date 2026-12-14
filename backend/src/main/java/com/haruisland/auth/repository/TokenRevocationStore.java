package com.haruisland.auth.repository;

import com.haruisland.common.security.JwtProperties;
import com.haruisland.common.security.SecurityRedisKeys;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

/**
 * 이미 발급된 Access Token을 막는 Redis 표시 {@code token-revoked-before:{userId}} (specs/auth.md "다른 기능이 쓰는 Redis 키"). 읽는
 * 쪽은 JWT 필터와 STOMP CONNECT 검사({@code AccessBlockChecker})다.
 *
 * <p>Redis에 문제가 생기면 예외를 그대로 던진다. 다시 시도할지는 부르는 쪽이 정한다.
 */
@Repository
@RequiredArgsConstructor
public class TokenRevocationStore {

    private final StringRedisTemplate redisTemplate;
    private final JwtProperties jwtProperties;

    /**
     * 다시 로그인할 일이 없는 회원(탈퇴)의 Access Token을 모두 막는다.
     *
     * <p>값을 지금이 아니라 <b>Access Token 수명만큼 뒤</b>로 쓴다. 탈퇴와 겹친 로그인·재발급은 탈퇴가 커밋되기 전의 회원을 읽고 커밋 직후에
     * 토큰을 발급할 수 있는데, 값이 지금이면 그 토큰은 발급 시각이 더 늦어 통과한다. 표시는 그런 토큰까지 만료되는 수명의 두 배 뒤에 사라진다.
     */
    public void revokeAll(long userId, Instant now) {
        Duration ttl = jwtProperties.accessTokenTtl();
        redisTemplate
                .opsForValue()
                .set(
                        SecurityRedisKeys.tokenRevokedBefore(userId),
                        String.valueOf(now.plus(ttl).getEpochSecond()),
                        ttl.multipliedBy(2));
    }
}
