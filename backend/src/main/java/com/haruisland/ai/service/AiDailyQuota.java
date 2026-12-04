package com.haruisland.ai.service;

import com.haruisland.ai.config.AiProperties;
import com.haruisland.common.time.AppTime;
import java.time.Duration;
import java.time.format.DateTimeFormatter;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * 서버 전체 하루 LLM 요청 수 ({@code ai:calls:{yyyyMMdd}}, specs/ai.md#ai-usage).
 *
 * <p>공통 {@code RateLimiter}와 달리 <b>Redis에 문제가 생기면 막는다</b>: 예외({@code DataAccessException})를 그대로 던지고, 부르는
 * 쪽이 Gemini를 부르지 않고 503으로 바꾼다. 한도를 셀 수 없을 때 통과시키면 비용을 막지 못하기 때문이다.
 */
@Component
@RequiredArgsConstructor
public class AiDailyQuota {

    private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE; // yyyyMMdd

    /** 날짜가 키에 들어가므로 날짜가 바뀐 뒤 확실히 사라지도록 이틀 동안만 둔다. */
    private static final Duration KEY_TTL = Duration.ofDays(2);

    /** 더하는 것과 만료를 거는 것을 한 번에 한다. 따로 하면 그 사이에 서버가 죽었을 때 키가 만료 없이 남는다. */
    private static final RedisScript<Long> INCREMENT_SCRIPT = RedisScript.of("""
            local count = redis.call('INCRBY', KEYS[1], ARGV[1])
            if redis.call('PTTL', KEYS[1]) < 0 then
              redis.call('PEXPIRE', KEYS[1], ARGV[2])
            end
            return count
            """, Long.class);

    private final StringRedisTemplate redisTemplate;
    private final AppTime appTime;
    private final AiProperties properties;

    /**
     * 오늘 카운터에 {@code requests}를 더하고, 더한 값이 하루 한도 안이면 true. 한도를 넘었으면 false이고 Gemini를 부르지 않는다.
     *
     * @throws org.springframework.dao.DataAccessException Redis를 읽거나 쓰지 못함 (부르는 쪽이 503으로 바꿈)
     */
    public boolean tryAcquire(int requests) {
        Long count = redisTemplate.execute(
                INCREMENT_SCRIPT, List.of(key()), String.valueOf(requests), String.valueOf(KEY_TTL.toMillis()));
        if (count == null) {
            throw new IllegalStateException("Redis가 하루 카운터 값을 돌려주지 않았습니다");
        }
        return count <= properties.dailyLimit();
    }

    String key() {
        return "ai:calls:" + appTime.today().format(DAY);
    }
}
