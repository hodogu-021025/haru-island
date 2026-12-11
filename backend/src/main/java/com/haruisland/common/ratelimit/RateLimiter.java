package com.haruisland.common.ratelimit;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.time.AppTime;
import com.haruisland.common.web.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * 여러 기능이 같이 쓰는 호출 횟수 제한 (specs/rate-limit.md). 한도는 {@link RateLimitProperties}에서 꺼내 넘깁니다.
 *
 * <p><b>호출 제한</b> — 넘으면 {@code 429 TOO_MANY_REQUESTS}:
 *
 * <pre>{@code
 * rateLimiter.checkIp("signup", request, limits.publicApi());          // 로그인 전 API: IP 기준
 * rateLimiter.checkUser("report", user.userId(), limits.report());     // 로그인 후 API: 사용자 기준
 * rateLimiter.checkUserDaily("ai", user.userId(), limits.aiPerDay());  // 하루 N번 (한국 날짜)
 * }</pre>
 *
 * <p><b>실패 횟수 제한</b> — 한도만큼 실패하면 차단하고, 성공하면 지움 (로그인 실패 5회 → 15분 차단):
 *
 * <pre>{@code
 * String subject = email + ":" + clientIp;
 * if (!rateLimiter.tryAttempt("login-fail", subject, limits.loginFailure())) throw ...TOO_MANY_REQUESTS;
 * ... 비밀번호 틀림 → rateLimiter.recordFailure("login-fail", subject, limits.loginFailure());
 * ... 성공         → rateLimiter.clearFailures("login-fail", subject);
 * }</pre>
 *
 * <p>시도는 <b>비교하기 전에</b> 셉니다. 차단 여부만 먼저 보고 틀렸을 때 세면, 확인과 기록 사이(비밀번호 비교 약 100ms)에 동시에 온 요청이 모두
 * 차단 전이라고 보고 비교까지 갑니다.
 *
 * <p>Redis 키는 {@code rate:{이름}:{기준}}(차단 표시는 뒤에 {@code :blocked})이고 모두 TTL이 있습니다 (운영 Redis가 {@code noeviction}이라 TTL 없는 키는 쌓이기만 함).
 * 이름은 API마다 다르게 지어 서로 횟수를 나눠 쓰지 않게 합니다.
 *
 * <p>Redis에 문제가 생기면 <b>막지 않고 통과</b>시킵니다. 호출 제한은 보조 방어선이라, Redis 장애로 가입·로그인까지 막히지 않게 합니다.
 *
 * <p>그래서 <b>Redis 장애 때 막아야 하는 한도에는 쓰지 않습니다.</b> AI 서버 전체 하루 한도({@code ai:calls:{yyyyMMdd}})는
 * 비용 보호용이라 AI 기능에서 따로 셉니다 (specs/ai.md#ai-usage).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RateLimiter {

    private static final Pattern NAME = Pattern.compile("[a-z0-9-]+");
    private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE; // yyyyMMdd

    /** 하루 키는 날짜가 키에 들어가므로, 날짜가 바뀐 뒤 확실히 사라지도록 이틀 동안만 둔다. */
    private static final Duration DAILY_KEY_TTL = Duration.ofDays(2);

    /** 세는 것과 만료를 거는 것을 한 번에 처리한다. 따로 하면 그 사이에 서버가 죽었을 때 키가 만료 없이 남는다. */
    private static final RedisScript<Long> INCREMENT_SCRIPT = RedisScript.of("""
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then
              redis.call('PEXPIRE', KEYS[1], ARGV[1])
            end
            return count
            """, Long.class);

    /**
     * 차단 중이 아니면 시도를 1번 세고, 센 값이 {@code limit} 이하면 1(시도해도 됨). 차단 중이거나 {@code limit}을 넘으면 0.
     *
     * <p>한도를 넘은 시도는 막기만 하고 차단 표시를 걸지 않는다. 차단은 실제로 틀렸을 때만 건다 ({@link #RECORD_FAILURE_SCRIPT}). 그래서
     * 동시에 온 요청 중 하나가 맞는 비밀번호면 횟수를 지우고 그대로 쓸 수 있다.
     *
     * <p>한도에 닿는 시도({@code count == limit})에서 시도 횟수의 TTL을 다시 건다. 첫 시도에 건 TTL이 거의 끝났을 때 마지막 시도가 오면, 비밀번호를
     * 확인하는 사이 키가 만료돼 {@link #RECORD_FAILURE_SCRIPT}가 0을 읽고 차단을 걸지 못하기 때문이다. 한도를 넘은 시도에서는 다시 걸지 않는다 (막힌
     * 요청을 계속 보내 남의 계정 잠금을 늘리지 못하게).
     *
     * <p>KEYS[1] 시도 횟수, KEYS[2] 차단 표시. ARGV[1] window(ms), ARGV[2] limit.
     */
    private static final RedisScript<Long> TRY_ATTEMPT_SCRIPT = RedisScript.of("""
            if redis.call('EXISTS', KEYS[2]) == 1 then
              return 0
            end
            local count = redis.call('INCR', KEYS[1])
            if count == 1 or count == tonumber(ARGV[2]) then
              redis.call('PEXPIRE', KEYS[1], ARGV[1])
            end
            if count > tonumber(ARGV[2]) then
              return 0
            end
            return 1
            """, Long.class);

    /**
     * 틀렸을 때 부른다. 시도 횟수가 {@code limit}에 닿았으면 차단 표시 키를 {@code window} TTL로 건다. 그래서 차단은 한도에 닿은 실패부터
     * {@code window} 동안이다 (시도 횟수의 TTL만 쓰면 첫 시도 기준이라, 천천히 틀리면 차단이 거의 걸리지 않는다). 차단을 걸면 시도
     * 횟수는 지워서, 차단이 풀린 뒤 다시 0부터 센다.
     *
     * <p>KEYS[1] 시도 횟수, KEYS[2] 차단 표시. ARGV[1] window(ms), ARGV[2] limit.
     */
    private static final RedisScript<Long> RECORD_FAILURE_SCRIPT = RedisScript.of("""
            local count = tonumber(redis.call('GET', KEYS[1]) or '0')
            if count >= tonumber(ARGV[2]) then
              redis.call('SET', KEYS[2], '1', 'PX', ARGV[1])
              redis.call('DEL', KEYS[1])
            end
            return count
            """, Long.class);

    private final StringRedisTemplate redisTemplate;
    private final ClientIpResolver clientIpResolver;
    private final AppTime appTime;

    // ---------------------------------------------------------------- 호출 제한

    public void checkIp(String name, HttpServletRequest request, RateLimit limit) {
        check(name, "ip:" + clientIpResolver.resolve(request), limit);
    }

    public void checkUser(String name, long userId, RateLimit limit) {
        check(name, "user:" + userId, limit);
    }

    /** 하루 {@code dailyLimit}번까지. 날짜는 한국 날짜라 한국 자정에 다시 0부터 센다. */
    public void checkUserDaily(String name, long userId, int dailyLimit) {
        String subject = "user:" + userId + ":" + appTime.today().format(DAY);
        check(name, subject, new RateLimit(dailyLimit, DAILY_KEY_TTL));
    }

    /** 이번 호출을 세고, 한도를 넘었으면 429. */
    public void check(String name, String subject, RateLimit limit) {
        if (!tryAcquire(name, subject, limit)) {
            throw new BusinessException(CommonErrorCode.TOO_MANY_REQUESTS);
        }
    }

    /** 이번 호출을 세고, 아직 한도 안이면 true. 예외 대신 직접 처리할 때 쓴다 (예: WebSocket 채팅은 연결을 끊지 않고 오류 큐로 알림). */
    public boolean tryAcquire(String name, String subject, RateLimit limit) {
        Long count = increment(name, key(name, subject), limit.window());
        return count == null || count <= limit.limit();
    }

    // ---------------------------------------------------------------- 실패 횟수 제한

    /**
     * 비교(비밀번호 확인 등)하기 <b>전에</b> 부른다. 시도를 1번 세고, 해도 되면 true. {@code limit}번째 실패로부터 {@code window}가
     * 지나지 않았거나, 아직 결과가 나지 않은 시도까지 합쳐 {@code limit}번을 넘으면 false.
     *
     * <p>동시에 여러 요청이 와도 true는 {@code limit}번까지만 나온다. 한도에 닿기 전이면 첫 시도부터 {@code window}가 지났을 때 횟수가
     * 사라진다.
     */
    public boolean tryAttempt(String name, String subject, RateLimit limit) {
        try {
            Long allowed = redisTemplate.execute(
                    TRY_ATTEMPT_SCRIPT,
                    List.of(key(name, subject), blockedKey(name, subject)),
                    String.valueOf(limit.window().toMillis()),
                    String.valueOf(limit.limit()));
            return allowed == null || allowed == 1L;
        } catch (DataAccessException e) {
            log.warn("실패 횟수 확인 실패, 통과시킴: name={}, cause={}", name, e.toString());
            return true;
        }
    }

    /** {@link #tryAttempt}로 시도한 것이 틀렸을 때 부른다. 시도 횟수가 {@code limit}에 닿았으면 {@code window} 동안 막는다. */
    public void recordFailure(String name, String subject, RateLimit limit) {
        try {
            redisTemplate.execute(
                    RECORD_FAILURE_SCRIPT,
                    List.of(key(name, subject), blockedKey(name, subject)),
                    String.valueOf(limit.window().toMillis()),
                    String.valueOf(limit.limit()));
        } catch (DataAccessException e) {
            log.warn("실패 횟수 증가 실패, 통과시킴: name={}, cause={}", name, e.toString());
        }
    }

    /** 성공하면 시도 횟수를 지운다. 차단 중에는 시도 자체가 막혀 성공할 일이 없으므로 차단 표시는 건드리지 않는다. */
    public void clearFailures(String name, String subject) {
        try {
            redisTemplate.delete(key(name, subject));
        } catch (DataAccessException e) {
            log.warn("실패 횟수 삭제 실패: name={}, cause={}", name, e.toString());
        }
    }

    // ---------------------------------------------------------------- 내부

    private static String key(String name, String subject) {
        if (name == null || !NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("이름은 소문자·숫자·'-'만 씁니다: " + name);
        }
        return "rate:" + name + ":" + subject;
    }

    private static String blockedKey(String name, String subject) {
        return key(name, subject) + ":blocked";
    }

    /** Redis 장애면 null (통과). 로그에는 이메일·IP가 든 키 대신 이름만 남긴다. */
    private Long increment(String name, String key, Duration window) {
        try {
            return redisTemplate.execute(INCREMENT_SCRIPT, List.of(key), String.valueOf(window.toMillis()));
        } catch (DataAccessException e) {
            log.warn("호출 횟수 증가 실패, 통과시킴: name={}, cause={}", name, e.toString());
            return null;
        }
    }
}
