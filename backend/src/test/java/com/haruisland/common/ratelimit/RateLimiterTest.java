package com.haruisland.common.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.web.MockHttpServletRequest;

/** 실제 Redis(Testcontainers)로 확인한다. Lua 스크립트와 TTL은 가짜 객체로는 확인할 수 없다. */
@IntegrationTest
class RateLimiterTest {

    private static final RateLimit THREE_PER_MINUTE = new RateLimit(3, Duration.ofMinutes(1));
    private static final RateLimit ONE_PER_MINUTE = new RateLimit(1, Duration.ofMinutes(1));

    @Autowired
    RateLimiter rateLimiter;

    @Autowired
    RateLimitProperties limits;

    @Autowired
    StringRedisTemplate redisTemplate;

    @Autowired
    MutableClock clock;

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    void 한도까지는_통과하고_다음_요청은_429() {
        String name = uniqueName();

        for (int i = 0; i < 3; i++) {
            rateLimiter.checkUser(name, 7L, THREE_PER_MINUTE);
        }

        assertThatThrownBy(() -> rateLimiter.checkUser(name, 7L, THREE_PER_MINUTE))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(CommonErrorCode.TOO_MANY_REQUESTS);
    }

    @Test
    void 사용자마다_이름마다_따로_센다() {
        String signup = uniqueName();
        String login = uniqueName();

        rateLimiter.checkUser(signup, 1L, ONE_PER_MINUTE);
        rateLimiter.checkUser(signup, 2L, ONE_PER_MINUTE);
        rateLimiter.checkUser(login, 1L, ONE_PER_MINUTE);

        assertThatThrownBy(() -> rateLimiter.checkUser(signup, 1L, ONE_PER_MINUTE))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void IP_기준으로_센다() {
        String name = uniqueName();
        MockHttpServletRequest a = requestFrom("10.0.0.1");
        MockHttpServletRequest b = requestFrom("10.0.0.2");

        rateLimiter.checkIp(name, a, ONE_PER_MINUTE);
        rateLimiter.checkIp(name, b, ONE_PER_MINUTE);

        assertThatThrownBy(() -> rateLimiter.checkIp(name, a, ONE_PER_MINUTE)).isInstanceOf(BusinessException.class);
    }

    @Test
    void 모든_키에_만료가_걸린다() {
        String name = uniqueName();

        rateLimiter.checkUser(name, 9L, new RateLimit(5, Duration.ofSeconds(30)));

        assertThat(redisTemplate.getExpire("rate:" + name + ":user:9")).isBetween(1L, 30L);
    }

    @Test
    void 기간이_지나면_다시_된다() throws InterruptedException {
        String name = uniqueName();
        RateLimit shortWindow = new RateLimit(1, Duration.ofMillis(300));

        rateLimiter.checkUser(name, 3L, shortWindow);
        assertThat(rateLimiter.tryAcquire(name, "user:3", shortWindow)).isFalse();

        Thread.sleep(500); // Redis TTL이라 MutableClock으로 앞당길 수 없다

        assertThat(rateLimiter.tryAcquire(name, "user:3", shortWindow)).isTrue();
    }

    @Test
    void 동시에_여러_요청이_와도_한도를_넘지_않는다() throws Exception {
        String name = uniqueName();
        RateLimit fivePerMinute = new RateLimit(5, Duration.ofMinutes(1));
        int threads = 20;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Callable<Boolean>> tasks = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            tasks.add(() -> {
                start.await();
                return rateLimiter.tryAcquire(name, "user:1", fivePerMinute);
            });
        }

        List<Future<Boolean>> futures = new ArrayList<>();
        for (Callable<Boolean> task : tasks) {
            futures.add(pool.submit(task));
        }
        start.countDown();
        int allowed = 0;
        for (Future<Boolean> future : futures) {
            if (future.get()) {
                allowed++;
            }
        }
        pool.shutdown();

        assertThat(allowed).isEqualTo(5);
    }

    @Test
    void 하루_한도는_한국_날짜가_바뀌면_다시_센다() {
        String name = uniqueName();
        clock.fixAt(Instant.parse("2026-12-03T14:59:00Z")); // 한국 12월 3일 23:59

        rateLimiter.checkUserDaily(name, 5L, 1);
        assertThatThrownBy(() -> rateLimiter.checkUserDaily(name, 5L, 1)).isInstanceOf(BusinessException.class);

        clock.fixAt(Instant.parse("2026-12-03T15:00:00Z")); // 한국 12월 4일 00:00

        rateLimiter.checkUserDaily(name, 5L, 1);
        assertThat(redisTemplate.hasKey("rate:" + name + ":user:5:20261204")).isTrue();
    }

    /** 로그인처럼 시도하고 틀렸다고 기록한다. 시도가 막혔으면 기록하지 않고 false. */
    private boolean failOnce(String name, String subject, RateLimit limit) {
        if (!rateLimiter.tryAttempt(name, subject, limit)) {
            return false;
        }
        rateLimiter.recordFailure(name, subject, limit);
        return true;
    }

    @Test
    void 실패가_한도만큼_쌓이면_막힌다() {
        String name = uniqueName();
        String subject = "a@b.com:10.0.0.1";
        RateLimit fiveFailures = new RateLimit(5, Duration.ofMinutes(15));

        for (int i = 0; i < 5; i++) {
            assertThat(failOnce(name, subject, fiveFailures))
                    .as("%d번째 시도", i + 1)
                    .isTrue();
        }

        assertThat(rateLimiter.tryAttempt(name, subject, fiveFailures)).isFalse();
        assertThat(rateLimiter.tryAttempt(name, "a@b.com:10.0.0.2", fiveFailures))
                .as("다른 IP는 막히지 않는다")
                .isTrue();
    }

    @Test
    void 성공하면_실패_횟수를_다시_센다() {
        String name = uniqueName();
        String subject = "a@b.com:10.0.0.1";
        RateLimit fiveFailures = new RateLimit(5, Duration.ofMinutes(15));

        for (int i = 0; i < 4; i++) {
            failOnce(name, subject, fiveFailures);
        }
        assertThat(rateLimiter.tryAttempt(name, subject, fiveFailures)).isTrue();
        rateLimiter.clearFailures(name, subject); // 5번째 시도는 성공
        for (int i = 0; i < 4; i++) {
            failOnce(name, subject, fiveFailures);
        }

        assertThat(rateLimiter.tryAttempt(name, subject, fiveFailures)).isTrue();
    }

    /**
     * 비밀번호 비교는 시도를 센 뒤에 한다. 확인과 기록 사이에 비교 시간(BCrypt 약 100ms)이 끼어 있어, 확인만 먼저 하면 동시에 온 요청이 모두
     * 차단 전이라고 보고 비교까지 간다 (같은 이메일·IP로 15건을 동시에 보내면 15번 대입).
     */
    @Test
    void 동시에_시도해도_한도만큼만_통과한다() throws Exception {
        String name = uniqueName();
        String subject = "a@b.com:10.0.0.1";
        RateLimit fiveFailures = new RateLimit(5, Duration.ofMinutes(15));
        int threads = 20;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                return rateLimiter.tryAttempt(name, subject, fiveFailures);
            }));
        }
        start.countDown();
        int allowed = 0;
        for (Future<Boolean> future : futures) {
            if (future.get()) {
                allowed++;
            }
        }
        pool.shutdown();

        assertThat(allowed).isEqualTo(5);
    }

    @Test
    void 한도를_넘은_시도는_차단을_걸지_않고_실패만_차단을_건다() {
        String name = uniqueName();
        String subject = "a@b.com:10.0.0.1";
        RateLimit twoFailures = new RateLimit(2, Duration.ofMinutes(15));

        // 동시에 세 번 시도: 두 번은 비교하러 가고 한 번은 막힌다.
        assertThat(rateLimiter.tryAttempt(name, subject, twoFailures)).isTrue();
        assertThat(rateLimiter.tryAttempt(name, subject, twoFailures)).isTrue();
        assertThat(rateLimiter.tryAttempt(name, subject, twoFailures)).isFalse();
        assertThat(redisTemplate.hasKey("rate:" + name + ":" + subject + ":blocked"))
                .as("막힌 시도만으로는 차단하지 않는다")
                .isFalse();

        // 비교하러 간 둘 중 하나가 맞았으면, 진짜 주인이 로그인한 것이라 횟수를 지우고 다시 받는다.
        rateLimiter.clearFailures(name, subject);
        assertThat(rateLimiter.tryAttempt(name, subject, twoFailures)).isTrue();
    }

    @Test
    void 천천히_실패해도_한도에_닿은_때부터_window_동안_막힌다() throws InterruptedException {
        String name = uniqueName();
        String subject = "a@b.com:10.0.0.1";
        RateLimit threeFailures = new RateLimit(3, Duration.ofSeconds(2));

        failOnce(name, subject, threeFailures);
        Thread.sleep(1500); // 첫 실패의 window가 거의 끝날 때까지 기다린다 (Redis TTL이라 MutableClock으로 앞당길 수 없다)
        failOnce(name, subject, threeFailures);
        failOnce(name, subject, threeFailures);
        assertThat(rateLimiter.tryAttempt(name, subject, threeFailures)).isFalse();

        Thread.sleep(700); // 첫 실패로부터는 window가 지났다
        assertThat(rateLimiter.tryAttempt(name, subject, threeFailures))
                .as("마지막 실패로부터 window가 지나기 전에는 막혀 있다")
                .isFalse();

        Thread.sleep(1600); // 마지막 실패로부터 window가 지났다
        assertThat(rateLimiter.tryAttempt(name, subject, threeFailures)).isTrue();
    }

    @Test
    void 차단_표시에도_만료가_걸린다() {
        String name = uniqueName();
        String subject = "a@b.com:10.0.0.1";

        failOnce(name, subject, new RateLimit(1, Duration.ofSeconds(30)));

        assertThat(redisTemplate.getExpire("rate:" + name + ":" + subject + ":blocked"))
                .isBetween(1L, 30L);
    }

    @Test
    void 이름에는_소문자_숫자_하이픈만_쓴다() {
        assertThatThrownBy(() -> rateLimiter.checkUser("Sign Up", 1L, ONE_PER_MINUTE))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 설정의_시작값이_specs와_같다() {
        assertThat(limits.publicApi()).isEqualTo(new RateLimit(20, Duration.ofMinutes(1)));
        assertThat(limits.loginFailure()).isEqualTo(new RateLimit(5, Duration.ofMinutes(15)));
        assertThat(limits.inviteLink()).isEqualTo(new RateLimit(20, Duration.ofMinutes(1)));
        assertThat(limits.invite()).isEqualTo(new RateLimit(10, Duration.ofMinutes(1)));
        assertThat(limits.aiPerMinute()).isEqualTo(new RateLimit(5, Duration.ofMinutes(1)));
        assertThat(limits.aiPerDay()).isEqualTo(50);
        assertThat(limits.report()).isEqualTo(new RateLimit(10, Duration.ofHours(1)));
        assertThat(limits.inquiry()).isEqualTo(new RateLimit(10, Duration.ofHours(1)));
        assertThat(limits.paymentOrder()).isEqualTo(new RateLimit(10, Duration.ofMinutes(1)));
        assertThat(limits.chat()).isEqualTo(new RateLimit(10, Duration.ofSeconds(10)));
    }

    private static MockHttpServletRequest requestFrom(String ip) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(ip);
        return request;
    }

    private static String uniqueName() {
        return "test-" + UUID.randomUUID().toString().substring(0, 8);
    }
}
