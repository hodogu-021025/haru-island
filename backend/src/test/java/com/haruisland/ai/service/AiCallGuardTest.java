package com.haruisland.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AiCallGuardTest {

    @DisplayName("제한 시간을 한국어로 읽는다")
    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({"PT1M, 1분", "PT30S, 30초", "PT1M30S, 1분 30초", "PT1H, 1시간", "PT2H15M, 2시간 15분", "PT0S, 0초"})
    void koreanDuration(Duration duration, String expected) {
        assertThat(AiCallGuard.koreanDuration(duration)).isEqualTo(expected);
    }
}
