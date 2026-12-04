package com.haruisland.ai.domain;

/** AI 호출 종류. 조회(QUERY)는 Gemini 요청이 2번이라 하루 카운터를 2 올린다. */
public enum AiCallKind {
    DRAFT(1),
    QUERY(2);

    private final int providerRequests;

    AiCallKind(int providerRequests) {
        this.providerRequests = providerRequests;
    }

    /** 이 호출 한 번에 LLM 제공자에게 보내는 요청 수. 서버 전체 하루 한도를 이만큼 쓴다. */
    public int providerRequests() {
        return providerRequests;
    }
}
