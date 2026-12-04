package com.haruisland.ai.config;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * AI 섬지기 설정 ({@code app.ai.*}). 사용자별 호출 제한은 {@code app.rate-limit.ai-*}에 있다.
 *
 * @param dailyLimit 서버 전체 하루 LLM 요청 한도. 닿으면 Gemini를 부르지 않고 503 (specs/ai.md#ai-usage)
 * @param timeout LLM 응답을 기다리는 최대 시간
 */
@Validated
@ConfigurationProperties(prefix = "app.ai")
public record AiProperties(
        @Positive int dailyLimit, @NotNull Duration timeout) {}
