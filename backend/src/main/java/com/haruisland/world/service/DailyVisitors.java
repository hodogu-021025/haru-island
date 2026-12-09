package com.haruisland.world.service;

import com.haruisland.common.time.AppTime;
import java.time.Duration;
import java.time.format.DateTimeFormatter;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * 오늘 섬에 들어온 사람 수 (specs/admin.md "대시보드 오늘 접속자"). Redis HyperLogLog {@code dau:{yyyyMMdd}}에 섬에 들어갈 때마다 회원 번호를
 * 넣고 그 수를 센다. 사람 수만 세고 누가 들어왔는지는 꺼낼 수 없다.
 *
 * <p>날짜는 한국 날짜다 ({@link AppTime#today()}, CONVENTIONS.md "시간"). 같은 사람이 하루에 여러 번 들어와도 한 번만 센다.
 *
 * <p>세지 못해도 섬에는 들어가야 하므로, Redis에 문제가 생기면 막지 않고 WARN 로그만 남긴다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DailyVisitors {

    private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE; // yyyyMMdd

    /** 명세의 보관 기간. 날짜가 키에 들어가므로 지나면 저절로 사라진다. */
    static final Duration KEY_TTL = Duration.ofDays(8);

    /** 넣기와 만료 걸기를 한 번에 한다. 따로 하면 그 사이 서버가 죽었을 때 키가 만료 없이 남는다. 만료는 처음 한 번만 건다. */
    private static final RedisScript<Long> RECORD_SCRIPT = RedisScript.of("""
            redis.call('PFADD', KEYS[1], ARGV[1])
            if redis.call('PTTL', KEYS[1]) < 0 then
              redis.call('PEXPIRE', KEYS[1], ARGV[2])
            end
            return 1
            """, Long.class);

    private final StringRedisTemplate redisTemplate;
    private final AppTime appTime;

    /** 오늘 들어온 사람으로 센다. Redis에 문제가 생기면 세지 않고 넘어간다. */
    public void record(Long userId) {
        try {
            redisTemplate.execute(
                    RECORD_SCRIPT, List.of(todayKey()), String.valueOf(userId), String.valueOf(KEY_TTL.toMillis()));
        } catch (DataAccessException e) {
            log.warn("오늘 접속자를 세지 못했습니다: key={}", todayKey(), e);
        }
    }

    /**
     * 오늘 들어온 사람 수. HyperLogLog라 아주 많아지면 1% 안쪽의 오차가 있다.
     *
     * @throws DataAccessException Redis를 읽지 못함
     */
    public long countToday() {
        Long count = redisTemplate.opsForHyperLogLog().size(todayKey());
        return count == null ? 0 : count;
    }

    String todayKey() {
        return "dau:" + appTime.today().format(DAY);
    }
}
