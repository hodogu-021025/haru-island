package com.haruisland.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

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
    @DisplayName("날짜표 밖의 날짜를 계산하도록 이번 달·다음 달의 첫날과 말일을 넣는다")
    void systemPromptHasThisAndNextMonth() {
        String prompt = ScheduleDraftLlm.systemPrompt(
                Instant.parse("2026-12-03T16:30:00Z").atZone(AppTime.ZONE));

        assertThat(prompt)
                .contains("이번 달: 2026년 12월 (2026-12-01 ~ 2026-12-31)")
                .contains("다음 달: 2027년 1월 (2027-01-01 ~ 2027-01-31)")
                .contains("\"다음 달 15일\"은 다음 달의 15일");
    }
}
