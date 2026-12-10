package com.haruisland.auth.repository;

import com.haruisland.common.security.JwtProperties;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Repository;

/**
 * 지금 유효한 Refresh Token을 Redis에 저장한다. 키는 {@code refresh:{userId}} 하나라서 회원당 로그인은 한 기기뿐이다.
 *
 * <p>값은 해시다: {@code familyId}(로그인 한 번에 하나), {@code jti}(지금 유효한 토큰 번호), 재발급한 뒤에는 {@code prevJti}(직전 토큰
 * 번호)와 {@code rotatedAt}(바꾼 시각, epoch ms). 토큰 자체는 저장하지 않는다.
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

    /**
     * 재발급(specs/auth.md "재발급"). 비교와 바꾸기 사이에 다른 요청이 끼지 않게 한 번에 한다.
     *
     * <ul>
     *   <li>키가 없거나 familyId가 다름: 로그아웃했거나 다른 기기에서 새로 로그인함 → INVALID (키는 그대로. 지우면 새 기기가 로그아웃된다)
     *   <li>jti가 지금 것: 새 jti로 바꾸고 직전 jti·바꾼 시각을 남기고, 남은 기간을 다시 늘린다 → ROTATED
     *   <li>jti가 직전 것이고 유예 시간 안: 여러 탭이 거의 동시에 재발급했거나, 바꾼 응답을 받지 못하고 다시 보냄 → GRACE (바꾸지 않고, 지금
     *       유효한 jti를 함께 돌려준다. 그 jti로 쿠키를 다시 줘서, 응답을 잃은 브라우저가 예전 토큰을 계속 들고 있다가 나중에 재사용으로 몰리지
     *       않게 한다)
     *   <li>그 밖의 jti: 이미 바뀐 예전 토큰이 다시 쓰임 → 키를 지우고 REUSED
     * </ul>
     *
     * <p>KEYS[1] 키. ARGV[1] familyId, ARGV[2] 받은 jti, ARGV[3] 새 jti, ARGV[4] 지금(epoch ms), ARGV[5] 유예(ms), ARGV[6] TTL(ms).
     *
     * <p>지금 시각은 앱의 시계로 넘긴다 (테스트에서 고정할 수 있게). 서버가 1대라 서버 사이 시계 차이는 없다. 여러 대로 늘리면 그 차이만큼 유예
     * 시간이 늘거나 줄어든다.
     */
    private static final RedisScript<String> ROTATE_SCRIPT = RedisScript.of("""
            local family = redis.call('HGET', KEYS[1], 'familyId')
            if not family or family ~= ARGV[1] then
              return 'INVALID'
            end
            if redis.call('HGET', KEYS[1], 'jti') == ARGV[2] then
              redis.call('HSET', KEYS[1], 'jti', ARGV[3], 'prevJti', ARGV[2], 'rotatedAt', ARGV[4])
              redis.call('PEXPIRE', KEYS[1], ARGV[6])
              return 'ROTATED'
            end
            local rotatedAt = tonumber(redis.call('HGET', KEYS[1], 'rotatedAt') or '')
            if redis.call('HGET', KEYS[1], 'prevJti') == ARGV[2] and rotatedAt
                and tonumber(ARGV[4]) - rotatedAt <= tonumber(ARGV[5]) then
              return 'GRACE ' .. redis.call('HGET', KEYS[1], 'jti')
            end
            redis.call('DEL', KEYS[1])
            return 'REUSED'
            """, String.class);

    /** 로그아웃: 지금 로그인(familyId)의 기록일 때만 지운다. 지웠으면 1. KEYS[1] 키, ARGV[1] familyId. */
    private static final RedisScript<Long> DELETE_IF_FAMILY_SCRIPT = RedisScript.of("""
            if redis.call('HGET', KEYS[1], 'familyId') == ARGV[1] then
              return redis.call('DEL', KEYS[1])
            end
            return 0
            """, Long.class);

    /**
     * 여러 탭이 거의 동시에 재발급할 때, 먼저 바꾼 요청 뒤에 직전 토큰으로 온 요청을 재사용으로 보지 않는 시간. 길면 탈취한 토큰을 정상 재발급 직후
     * 이 시간 안에 쓸 때 감지하지 못하므로 짧게 둔다 (specs/auth.md "재발급").
     */
    public static final Duration ROTATION_GRACE = Duration.ofSeconds(10);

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

    /**
     * 재발급에서 받은 Refresh Token을 Redis 기록과 비교한 결과.
     *
     * @param jti 새로 줄 Refresh Token의 jti. ROTATED면 새로 바꾼 것, GRACE면 지금 유효한 것. 그 밖에는 null
     */
    public record Rotation(Result result, String jti) {}

    public enum Result {
        /** 정상: 새 jti로 바꿨다. */
        ROTATED,
        /** 직전 토큰이 유예 시간 안에 왔다: 바꾸지 않았다. 지금 유효한 jti로 쿠키를 다시 준다. */
        GRACE,
        /** 기록이 없거나 다른 로그인의 토큰이다. */
        INVALID,
        /** 같은 로그인의 예전 토큰이 다시 쓰였다: 기록을 지웠다. */
        REUSED
    }

    /**
     * 받은 토큰을 비교하고, 지금 토큰이면 새 jti로 바꾼다 ({@link Rotation}). Redis에 문제가 생기면 예외를 그대로 던진다.
     *
     * @param now 바꾼 시각으로 남기고 유예 시간을 재는 기준
     */
    public Rotation rotate(long userId, String familyId, String jti, String newJti, Instant now) {
        String result = redisTemplate.execute(
                ROTATE_SCRIPT,
                List.of(key(userId)),
                familyId,
                jti,
                newJti,
                String.valueOf(now.toEpochMilli()),
                String.valueOf(ROTATION_GRACE.toMillis()),
                String.valueOf(jwtProperties.refreshTokenTtl().toMillis()));
        if (result.startsWith("GRACE ")) {
            return new Rotation(Result.GRACE, result.substring("GRACE ".length()));
        }
        Result parsed = Result.valueOf(result);
        return new Rotation(parsed, parsed == Result.ROTATED ? newJti : null);
    }

    /** 지금 로그인(familyId)의 기록이면 지우고 true. 다른 기기의 새 로그인이면 지우지 않는다 (지우면 그 기기가 로그아웃된다). */
    public boolean deleteIfCurrent(long userId, String familyId) {
        Long deleted = redisTemplate.execute(DELETE_IF_FAMILY_SCRIPT, List.of(key(userId)), familyId);
        return deleted != null && deleted > 0;
    }

    /** 어느 기기의 로그인이든 기록을 지운다 (관리자 정지). 그 뒤로 그 회원의 Refresh Token은 모두 재발급에 쓸 수 없다. */
    public void delete(long userId) {
        redisTemplate.delete(key(userId));
    }

    /** 새 로그인으로 바꾼다. 이 순간 다른 기기의 Refresh Token은 무효가 된다. 수명은 Refresh Token과 같다. */
    public void replace(long userId, String familyId, String jti) {
        long ttlMillis = jwtProperties.refreshTokenTtl().toMillis();
        redisTemplate.execute(REPLACE_SCRIPT, List.of(key(userId)), familyId, jti, String.valueOf(ttlMillis));
    }
}
