package com.haruisland.common.ratelimit;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;

/**
 * 한도 하나: {@code window} 동안 {@code limit}회까지.
 *
 * <p>설정 파일에서는 {@code { limit: 20, window: 1m }}처럼 씁니다 ({@code 1m}, {@code 1h}, {@code 15m}).
 */
public record RateLimit(@Positive int limit, @NotNull Duration window) {}
