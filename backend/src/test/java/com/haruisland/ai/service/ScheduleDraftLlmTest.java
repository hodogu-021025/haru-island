package com.haruisland.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.haruisland.ai.domain.AiFailure;
import com.haruisland.common.time.AppTime;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 실제 LLM은 부르지 않는다. 프롬프트와 실패 원인 정리만 확인한다. */
class ScheduleDraftLlmTest {

    @Test
    @DisplayName("프롬프트에 지금 한국 시각과 이번 주 월요일부터 3주치 날짜표를 넣는다")
    void systemPromptHasKoreanDateTable() {
        // UTC 2026-12-03 16:30 = 한국 2026-12-04(금) 01:30. UTC 날짜를 쓰면 하루 전이 된다.
        String prompt = ScheduleDraftLlm.systemPrompt(
                Instant.parse("2026-12-03T16:30:00Z").atZone(AppTime.ZONE));

        assertThat(prompt)
                .contains("지금: 2026-12-04 01:30 금요일")
                .contains("- 2026-11-30 월요일 (이번 주)")
                .contains("- 2026-12-04 금요일 (이번 주, 오늘)")
                .contains("- 2026-12-11 금요일 (다음 주)")
                .contains("- 2026-12-20 일요일 (다다음 주)")
                .doesNotContain("2026-12-21");
    }

    @Test
    @DisplayName("제공자 오류는 예외 사슬에서 HTTP 상태를 찾고, 맨 안쪽 예외의 종류와 메시지를 남긴다")
    void providerFailure() {
        RuntimeException root = new IllegalStateException("503 Service Unavailable. This model is overloaded");
        RuntimeException wrapped = new RuntimeException("Failed to generate content", root);

        AiFailure failure = ScheduleDraftLlm.providerFailure(wrapped);

        assertThat(failure.status()).isEqualTo(503);
        assertThat(failure.type()).isEqualTo("IllegalStateException");
        assertThat(failure.message()).startsWith("503 Service Unavailable");
    }

    @Test
    @DisplayName("메시지에 상태가 없으면 상태는 비워 둔다")
    void providerFailureWithoutStatus() {
        AiFailure failure = ScheduleDraftLlm.providerFailure(new RuntimeException("connection reset"));

        assertThat(failure.status()).isNull();
        assertThat(failure.type()).isEqualTo("RuntimeException");
    }
}
