package com.haruisland.ai.domain;

/** AI 호출 결과 (ai_calls.result). */
public enum AiCallResult {
    SUCCESS,
    /** LLM 답에서 날짜·시간을 정할 수 없음 → 422 */
    PARSE_FAILED,
    /** 사용자별 호출 제한 → 429 */
    RATE_LIMITED,
    /** 서버 전체 하루 한도에 닿았거나, 한도를 셀 Redis에 문제가 생김 → 503 (Gemini를 부르지 않음) */
    QUOTA_EXCEEDED,
    /** LLM 제공자 오류 → 503 */
    PROVIDER_ERROR,
    /** 제한 시간 안에 답이 오지 않음 → 503 */
    TIMEOUT;

    /** LLM 제공자에게 요청을 보낸 결과인지. 호출 제한·하루 한도에 막힌 호출은 Gemini를 부르지 않아 무료 한도를 쓰지 않는다. */
    public boolean calledProvider() {
        return this != RATE_LIMITED && this != QUOTA_EXCEEDED;
    }
}
