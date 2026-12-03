package com.haruisland.common.ratelimit;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.web.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * Redis로 호출 횟수를 세고, 넘으면 {@code 429 TOO_MANY_REQUESTS}를 던집니다.
 *
 * <p>사용 예 (컨트롤러나 서비스 맨 앞에서):
 *
 * <pre>{@code
 * rateLimiter.checkIp(RateLimitRules.SIGNUP, request);        // 로그인 전 API: IP 기준
 * rateLimiter.checkUser(RateLimitRules.REPORT, user.userId()); // 로그인 후 API: 사용자 기준
 * }</pre>
 *
 * <p>방식은 고정 창(fixed window)입니다. 첫 호출 때 키를 만들고 {@code window} 뒤에 키가 사라지면 다시 0부터 셉니다. Redis 키:
 * {@code rate:{규칙 이름}:ip:{IP}} 또는 {@code rate:{규칙 이름}:user:{userId}}. 모든 키에 TTL이 있어서 Redis
 * {@code noeviction} 설정에서도 메모리가 쌓이지 않습니다.
 *
 * <p>Redis에 문제가 생기면 <b>막지 않고 통과</b>시킵니다 (호출 제한은 보조 방어선이라, Redis 장애 때문에 가입·로그인까지 막히지 않게).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RateLimiter {

    /** INCR과 만료 설정을 한 번에 처리해서, 키가 만료 없이 남는 일이 없게 함 */
    private static final RedisScript<Long> INCREMENT_SCRIPT = RedisScript.of("""
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then
              redis.call('PEXPIRE', KEYS[1], ARGV[1])
            end
            return count
            """, Long.class);

    private final StringRedisTemplate redisTemplate;
    private final ClientIpResolver clientIpResolver;

    public void checkIp(RateLimitRule rule, HttpServletRequest request) {
        check(rule, "ip:" + clientIpResolver.resolve(request));
    }

    public void checkUser(RateLimitRule rule, long userId) {
        check(rule, "user:" + userId);
    }

    private void check(RateLimitRule rule, String subject) {
        if (!tryAcquire(rule, subject)) {
            throw new BusinessException(CommonErrorCode.TOO_MANY_REQUESTS);
        }
    }

    /** 이번 호출을 세고, 아직 한도 안이면 true */
    boolean tryAcquire(RateLimitRule rule, String subject) {
        String key = "rate:" + rule.name() + ":" + subject;
        try {
            Long count = redisTemplate.execute(
                    INCREMENT_SCRIPT, List.of(key), String.valueOf(rule.window().toMillis()));
            return count == null || count <= rule.limit();
        } catch (DataAccessException e) {
            log.warn("호출 제한 확인 실패, 통과시킴: rule={}", rule.name(), e);
            return true;
        }
    }
}
