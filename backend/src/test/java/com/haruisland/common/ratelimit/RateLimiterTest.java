package com.haruisland.common.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.support.IntegrationTest;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.web.MockHttpServletRequest;

/** 실제 Redis(Testcontainers)로 확인한다. Lua 스크립트는 가짜 객체로는 확인할 수 없다. */
@IntegrationTest
class RateLimiterTest {

    @Autowired
    RateLimiter rateLimiter;

    @Autowired
    StringRedisTemplate redisTemplate;

    @Test
    void 한도까지는_통과하고_넘으면_429() {
        RateLimitRule rule = RateLimitRule.perMinute(uniqueName(), 3);

        for (int i = 0; i < 3; i++) {
            rateLimiter.checkUser(rule, 7L);
        }

        assertThatThrownBy(() -> rateLimiter.checkUser(rule, 7L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(CommonErrorCode.TOO_MANY_REQUESTS);
    }

    @Test
    void 사용자마다_따로_센다() {
        RateLimitRule rule = RateLimitRule.perMinute(uniqueName(), 1);

        rateLimiter.checkUser(rule, 1L);
        rateLimiter.checkUser(rule, 2L);

        assertThatThrownBy(() -> rateLimiter.checkUser(rule, 1L)).isInstanceOf(BusinessException.class);
    }

    @Test
    void 규칙마다_따로_센다() {
        RateLimitRule signup = RateLimitRule.perMinute(uniqueName(), 1);
        RateLimitRule login = RateLimitRule.perMinute(uniqueName(), 1);

        rateLimiter.checkUser(signup, 1L);
        rateLimiter.checkUser(login, 1L);
    }

    @Test
    void IP_기준으로_센다() {
        RateLimitRule rule = RateLimitRule.perMinute(uniqueName(), 1);
        MockHttpServletRequest a = new MockHttpServletRequest();
        a.setRemoteAddr("10.0.0.1");
        MockHttpServletRequest b = new MockHttpServletRequest();
        b.setRemoteAddr("10.0.0.2");

        rateLimiter.checkIp(rule, a);
        rateLimiter.checkIp(rule, b);

        assertThatThrownBy(() -> rateLimiter.checkIp(rule, a)).isInstanceOf(BusinessException.class);
    }

    @Test
    void 키에는_만료가_걸려_있다() {
        RateLimitRule rule = new RateLimitRule(uniqueName(), 5, Duration.ofSeconds(30));

        rateLimiter.checkUser(rule, 9L);

        Long ttl = redisTemplate.getExpire("rate:" + rule.name() + ":user:9");
        assertThat(ttl).isBetween(1L, 30L);
    }

    @Test
    void 창이_지나면_다시_0부터_센다() throws InterruptedException {
        RateLimitRule rule = new RateLimitRule(uniqueName(), 1, Duration.ofMillis(300));

        rateLimiter.checkUser(rule, 3L);
        Thread.sleep(500);

        rateLimiter.checkUser(rule, 3L);
    }

    private static String uniqueName() {
        return "test-" + UUID.randomUUID().toString().substring(0, 8);
    }
}
