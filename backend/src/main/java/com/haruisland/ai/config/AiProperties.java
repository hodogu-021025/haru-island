package com.haruisland.ai.config;

import jakarta.validation.constraints.Min;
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
 * @param retentionDays 호출 기록(ai_calls)을 남겨 두는 날 수 (한국 날짜). 이보다 오래된 기록은 매일 새벽에 지운다. 관리자 AI 사용량이 최근 30일을 보므로 30보다 작으면 앱이 뜨지 않는다
 */
@Validated
@ConfigurationProperties(prefix = "app.ai")
public record AiProperties(
        @Positive int dailyLimit,
        @NotNull Duration timeout,
        @Min(30) int retentionDays) {}
