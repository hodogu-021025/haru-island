package com.haruisland.ai.service;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/**
 * LLM이 돌려주는 일정 초안 (구조화 출력). 서버가 {@link ScheduleDraftParser}로 검사한 뒤 응답으로 바꾼다.
 *
 * <p>시각은 LLM이 한국 시간대 오프셋(+09:00)을 붙인 문자열로 주고, 서버가 Instant로 바꾼다.
 */
public record LlmScheduleDraft(
        @JsonPropertyDescription("문장에서 일정의 날짜를 정할 수 있으면 true, 정할 수 없으면 false")
        boolean understood,

        @JsonPropertyDescription("일정 이름만 짧게. 날짜·시각 표현은 뺀다. 예: 민수랑 저녁 약속")
        String title,

        @JsonPropertyDescription("시각이 없는 하루 종일 일정이면 true") boolean allDay,

        @JsonPropertyDescription("시간 일정의 시작. +09:00 오프셋을 붙인 ISO-8601. 예: 2026-12-11T19:00:00+09:00. 종일이면 null")
        String startAt,

        @JsonPropertyDescription("시간 일정의 끝. 같은 형식. 끝 시각을 말하지 않았으면 null")
        String endAt,

        @JsonPropertyDescription("종일 일정의 첫날. YYYY-MM-DD. 시간 일정이면 null")
        String startDate,

        @JsonPropertyDescription("종일 일정의 마지막 날(포함). YYYY-MM-DD. 하루짜리면 startDate와 같게. 시간 일정이면 null")
        String endDate) {}
