package com.haruisland.chat.config;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 경고 설정 ({@code app.warning.*}). 숫자를 바꿀 때는 application.yml만 고친다 (specs/admin.md "경고").
 *
 * <p>값이 빠지면 서버가 뜰 때 바로 실패한다.
 *
 * @param suspendAfter 자동 정지까지 쌓여야 하는 경고 수. 경고를 준 뒤 이 수에 닿으면 바로 정지한다 (명세의 "3회")
 * @param suspendFor 자동 정지 기간 (명세의 "7일")
 */
@Validated
@ConfigurationProperties(prefix = "app.warning")
public record WarningProperties(
        @Positive int suspendAfter, @NotNull Duration suspendFor) {}
