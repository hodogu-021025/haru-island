package com.haruisland.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.haruisland.support.IntegrationTest;
import com.haruisland.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

/** 서버 전체 하루 한도를 실제 Redis로 확인한다. 한도는 application.yml의 app.ai.daily-limit(200). */
@IntegrationTest
class AiDailyQuotaTest {

    @Autowired
    AiDailyQuota quota;

    @Autowired
    StringRedisTemplate redisTemplate;

    @Autowired
    MutableClock clock;

    @BeforeEach
    void setUp() {
        // UTC 12-04 15:30 = 한국 12-05 00:30. 키 날짜는 한국 날짜여야 한다.
        clock.fixAt(Instant.parse("2026-12-04T15:30:00Z"));
        redisTemplate.delete("ai:calls:20261205");
    }

    @AfterEach
    void tearDown() {
        redisTemplate.delete("ai:calls:20261205");
        clock.reset();
    }

    @Test
    @DisplayName("한국 날짜 키에 요청 수를 더하고, 이틀짜리 만료를 건다")
    void countsWithKoreanDateKeyAndTtl() {
        assertThat(quota.key()).isEqualTo("ai:calls:20261205");

        assertThat(quota.tryAcquire(1)).isTrue();
        assertThat(quota.tryAcquire(2)).isTrue();

        assertThat(redisTemplate.opsForValue().get("ai:calls:20261205")).isEqualTo("3");
        Long ttl = redisTemplate.getExpire("ai:calls:20261205", TimeUnit.SECONDS);
        assertThat(ttl)
                .isBetween(
                        Duration.ofDays(2).minusMinutes(1).toSeconds(),
                        Duration.ofDays(2).toSeconds());
    }

    @Test
    @DisplayName("한도까지는 통과하고, 넘는 순간부터 false")
    void blocksOverDailyLimit() {
        redisTemplate.opsForValue().set("ai:calls:20261205", "198");

        assertThat(quota.tryAcquire(2)).isTrue(); // 200
        assertThat(quota.tryAcquire(1)).isFalse(); // 201
        // 조회처럼 2를 쓰는 호출도 한도를 넘으면 막힌다.
        assertThat(quota.tryAcquire(2)).isFalse();
    }

    @Test
    @DisplayName("만료 없이 남아 있던 키에도 만료를 건다")
    void addsTtlToKeyWithoutExpiry() {
        redisTemplate.opsForValue().set("ai:calls:20261205", "5");

        quota.tryAcquire(1);

        assertThat(redisTemplate.getExpire("ai:calls:20261205", TimeUnit.SECONDS))
                .isPositive();
    }
}
