package com.haruisland.common.time;

import static org.assertj.core.api.Assertions.assertThat;

import com.haruisland.common.jpa.JpaAuditingConfig;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.auditing.DateTimeProvider;

class AppTimeTest {

    private static AppTime appTimeAt(String utc) {
        return new AppTime(Clock.fixed(Instant.parse(utc), ZoneOffset.UTC));
    }

    @Test
    @DisplayName("현재 시각은 마이크로초까지만 남긴다")
    void nowIsTruncatedToMicros() {
        AppTime appTime = appTimeAt("2026-12-03T10:00:00.123456789Z");

        assertThat(appTime.now()).isEqualTo(Instant.parse("2026-12-03T10:00:00.123456Z"));
    }

    @Test
    @DisplayName("UTC로는 전날이어도 한국 시간 자정이 지났으면 오늘은 다음 날이다")
    void todayIsKoreanDate() {
        // UTC 12월 3일 15:30 = 한국 12월 4일 00:30
        AppTime appTime = appTimeAt("2026-12-03T15:30:00Z");

        assertThat(appTime.today()).isEqualTo(LocalDate.of(2026, 12, 4));
    }

    @Test
    @DisplayName("한국 시간 자정 직전에는 아직 오늘이다")
    void todayJustBeforeKoreanMidnight() {
        // UTC 12월 3일 14:59:59 = 한국 12월 3일 23:59:59
        AppTime appTime = appTimeAt("2026-12-03T14:59:59Z");

        assertThat(appTime.today()).isEqualTo(LocalDate.of(2026, 12, 3));
    }

    @Test
    @DisplayName("한국 날짜의 0시는 UTC로 전날 15시다")
    void startOfDayIsKoreanMidnight() {
        AppTime appTime = appTimeAt("2026-12-03T10:00:00Z");

        assertThat(appTime.startOfDay(LocalDate.of(2026, 12, 4))).isEqualTo(Instant.parse("2026-12-03T15:00:00Z"));
    }

    @Test
    @DisplayName("만든·고친 시각을 주는 곳은 AppTime의 현재 시각을 그대로 돌려준다")
    void dateTimeProviderUsesAppTime() {
        AppTime appTime = appTimeAt("2026-12-03T10:00:00.123456789Z");
        DateTimeProvider provider = new JpaAuditingConfig().appDateTimeProvider(appTime);

        assertThat(provider.getNow()).contains(Instant.parse("2026-12-03T10:00:00.123456Z"));
    }
}
