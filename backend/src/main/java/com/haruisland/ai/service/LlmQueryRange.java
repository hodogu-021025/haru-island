package com.haruisland.ai.service;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/**
 * 일정 조회 첫 요청에서 LLM이 정하는 기간 (구조화 출력). LLM이 정하는 것은 날짜 두 개뿐이고, 섬은 서버가 요청 경로에서 정한다.
 *
 * <p>{@code to}는 기간의 마지막 날(포함)이다. 사람 말("이번 주")과 맞추기 쉬워서 LLM에게는 포함으로 받고, 서버가 포함하지 않는 다음 날로 바꾼다.
 */
public record LlmQueryRange(
        @JsonPropertyDescription("질문에서 조회할 기간을 정할 수 있으면 true, 정할 수 없으면 false")
        boolean understood,

        @JsonPropertyDescription("기간의 첫날. YYYY-MM-DD") String from,

        @JsonPropertyDescription("기간의 마지막 날(포함). YYYY-MM-DD. 하루면 from과 같게")
        String to) {}
