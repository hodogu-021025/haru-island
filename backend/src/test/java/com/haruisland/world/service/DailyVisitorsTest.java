package com.haruisland.world.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.haruisland.common.time.AppTime;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.MutableClock;
import com.haruisland.world.WorldFacade;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.HyperLogLogOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

/** 오늘 접속자 수를 실제 Redis로 확인한다 (specs/admin.md "대시보드 오늘 접속자"). */
@IntegrationTest
class DailyVisitorsTest {

    /** UTC 12-31 15:30 = 한국 2027-01-01 00:30. 키 날짜는 한국 날짜여야 한다. 다른 테스트의 날짜와 겹치지 않게 먼 날로 둔다. */
    private static final Instant NOW = Instant.parse("2026-12-31T15:30:00Z");

    /** 이 클래스 전용 회원 번호 대역(77xx, CONVENTIONS.md 백엔드 테스트). 세기만 하고 DB에는 넣지 않는다. */
    static final long VISITOR_A = 7701;

    static final long VISITOR_B = 7702;

    private static final String TODAY_KEY = "dau:20270101";
    private static final String YESTERDAY_KEY = "dau:20261231";

    @Autowired
    DailyVisitors dailyVisitors;

    @Autowired
    WorldFacade worldFacade;

    @Autowired
    StringRedisTemplate redisTemplate;

    @Autowired
    MutableClock clock;

    @BeforeEach
    void setUp() {
        clock.fixAt(NOW);
        redisTemplate.delete(TODAY_KEY);
        redisTemplate.delete(YESTERDAY_KEY);
    }

    @AfterEach
    void tearDown() {
        redisTemplate.delete(TODAY_KEY);
        redisTemplate.delete(YESTERDAY_KEY);
        clock.reset();
    }

    @Test
    @DisplayName("한국 날짜 키에 사람마다 한 번만 세고, 8일짜리 만료를 건다")
    void countsEachPersonOnceWithKoreanDateKeyAndTtl() {
        assertThat(dailyVisitors.todayKey()).isEqualTo(TODAY_KEY);

        dailyVisitors.record(VISITOR_A);
        dailyVisitors.record(VISITOR_B);
        dailyVisitors.record(VISITOR_A); // 다시 들어와도 한 번

        assertThat(worldFacade.countTodayVisitors()).isEqualTo(2L);
        Long ttl = redisTemplate.getExpire(TODAY_KEY, TimeUnit.SECONDS);
        assertThat(ttl)
                .isBetween(
                        Duration.ofDays(8).minusMinutes(1).toSeconds(),
                        Duration.ofDays(8).toSeconds());
    }

    @Test
    @DisplayName("날짜가 바뀌면 새 키에서 0부터 센다")
    void startsFromZeroOnNewDay() {
        clock.fixAt(Instant.parse("2026-12-31T14:59:59Z")); // 한국 12-31 23:59:59
        dailyVisitors.record(VISITOR_A);

        clock.fixAt(NOW);

        assertThat(worldFacade.countTodayVisitors()).isZero();
        assertThat(redisTemplate.opsForHyperLogLog().size(YESTERDAY_KEY)).isEqualTo(1L);
    }

    @Test
    @DisplayName("이미 만료가 걸린 키에 다시 넣어도 만료를 늘리지 않는다")
    void keepsExistingTtl() {
        dailyVisitors.record(VISITOR_A);
        redisTemplate.expire(TODAY_KEY, Duration.ofDays(1));

        dailyVisitors.record(VISITOR_B);

        assertThat(redisTemplate.getExpire(TODAY_KEY, TimeUnit.SECONDS))
                .isLessThanOrEqualTo(Duration.ofDays(1).toSeconds());
    }

    @Test
    @DisplayName("Redis에 문제가 생겨도 세기는 예외를 던지지 않는다 (섬 입장을 막지 않음)")
    @SuppressWarnings("unchecked")
    void recordSwallowsRedisFailure() {
        StringRedisTemplate broken = mock(StringRedisTemplate.class);
        given(broken.execute(any(RedisScript.class), anyList(), any(Object[].class)))
                .willThrow(new RedisConnectionFailureException("down"));
        AppTime appTime = mock(AppTime.class);
        given(appTime.today()).willReturn(LocalDate.of(2027, 1, 1));

        assertThatCode(() -> new DailyVisitors(broken, appTime).record(VISITOR_A))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Redis를 읽지 못하면 오늘 접속자 수는 null이다 (대시보드에서 이 칸만 준비 중)")
    void countIsNullWhenRedisReadFails() {
        StringRedisTemplate broken = mock(StringRedisTemplate.class);
        HyperLogLogOperations<String, String> hyperLogLog = mock();
        given(broken.opsForHyperLogLog()).willReturn(hyperLogLog);
        given(hyperLogLog.size(any(String[].class))).willThrow(new RedisConnectionFailureException("down"));
        AppTime appTime = mock(AppTime.class);
        given(appTime.today()).willReturn(LocalDate.of(2027, 1, 1));
        WorldFacade facade = new WorldFacade(
                mock(StompSessionRegistry.class), mock(IslandPresence.class), new DailyVisitors(broken, appTime));

        assertThat(facade.countTodayVisitors()).isNull();
    }
}
