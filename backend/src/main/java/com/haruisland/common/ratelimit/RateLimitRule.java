package com.haruisland.common.ratelimit;

import java.time.Duration;

/**
 * 호출 제한 규칙: {@code window} 동안 {@code limit}회까지 허용.
 *
 * @param name Redis 키에 들어가는 이름. API마다 다르게 지어서 서로 횟수를 나눠 쓰지 않게 함 (예: {@code signup}, {@code
 *     invite-link})
 */
public record RateLimitRule(String name, int limit, Duration window) {

    public RateLimitRule {
        if (name == null || !name.matches("[a-z0-9-]+")) {
            throw new IllegalArgumentException("규칙 이름은 소문자·숫자·'-'만 씁니다: " + name);
        }
        if (limit <= 0 || window == null || window.isZero() || window.isNegative()) {
            throw new IllegalArgumentException("limit과 window는 0보다 커야 합니다");
        }
    }

    public static RateLimitRule perMinute(String name, int limit) {
        return new RateLimitRule(name, limit, Duration.ofMinutes(1));
    }

    public static RateLimitRule perHour(String name, int limit) {
        return new RateLimitRule(name, limit, Duration.ofHours(1));
    }
}
