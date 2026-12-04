package com.haruisland.auth.repository;

import com.haruisland.common.security.JwtProperties;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Repository;

/**
 * 지금 유효한 Refresh Token을 Redis에 저장한다. 키는 {@code refresh:{userId}} 하나라서 회원당 로그인은 한 기기뿐이다.
 *
 * <p>값은 해시다: {@code familyId}(로그인 한 번에 하나), {@code jti}(지금 유효한 토큰 번호). 재발급 기능이 여기에
 * {@code prevJti}, {@code rotatedAt}을 더한다. 토큰 자체는 저장하지 않는다.
 *
 * <p>Redis에 문제가 생기면 예외를 그대로 던진다. 저장하지 못한 Refresh Token은 재발급에 쓸 수 없으므로, 로그인이 성공한 것처럼 답하면 안
 * 된다.
 */
@Repository
@RequiredArgsConstructor
public class RefreshTokenStore {

    /**
     * 예전 값을 지우고 새로 쓴다. 덮어쓰기만 하면 예전 로그인의 {@code prevJti}가 남아, 밀려난 기기의 토큰이 "방금 바뀐 직전 토큰"으로
     * 통과할 수 있다. 지우기·쓰기·만료를 한 번에 해서 중간 상태가 보이지 않게 한다.
     *
     * <p>KEYS[1] 키. ARGV[1] familyId, ARGV[2] jti, ARGV[3] TTL(ms).
     */
    private static final RedisScript<Void> REPLACE_SCRIPT = RedisScript.of("""
            redis.call('DEL', KEYS[1])
            redis.call('HSET', KEYS[1], 'familyId', ARGV[1], 'jti', ARGV[2])
            redis.call('PEXPIRE', KEYS[1], ARGV[3])
            """);

    private static final String FAMILY_ID = "familyId";

    private final StringRedisTemplate redisTemplate;
    private final JwtProperties jwtProperties;

    public static String key(long userId) {
        return "refresh:" + userId;
    }

    /**
     * 지금 로그인의 familyId. 로그인한 적이 없거나, 로그아웃했거나, Refresh Token이 만료됐으면 null.
     *
     * <p>WebSocket CONNECT가 예전 로그인의 Access Token을 걸러 낼 때 쓴다 (specs/world.md의 연결 인증).
     */
    public String currentFamilyId(long userId) {
        return (String) redisTemplate.opsForHash().get(key(userId), FAMILY_ID);
    }

    /** 새 로그인으로 바꾼다. 이 순간 다른 기기의 Refresh Token은 무효가 된다. 수명은 Refresh Token과 같다. */
    public void replace(long userId, String familyId, String jti) {
        long ttlMillis = jwtProperties.refreshTokenTtl().toMillis();
        redisTemplate.execute(REPLACE_SCRIPT, List.of(key(userId)), familyId, jti, String.valueOf(ttlMillis));
    }
}
