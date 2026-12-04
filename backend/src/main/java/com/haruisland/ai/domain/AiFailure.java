package com.haruisland.ai.domain;

/**
 * 실패 원인: 제공자 HTTP 상태(모르면 null), 예외 종류, 짧은 메시지.
 *
 * <p>사용자가 말한 내용이나 LLM 응답 원문을 넣지 않는다. 길이는 컬럼에 맞춰 자른다.
 */
public record AiFailure(Integer status, String type, String message) {

    private static final int TYPE_MAX = 100;
    private static final int MESSAGE_MAX = 200;

    public AiFailure {
        type = truncate(type, TYPE_MAX);
        message = truncate(message, MESSAGE_MAX);
    }

    public static AiFailure of(String type, String message) {
        return new AiFailure(null, type, message);
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        String oneLine = value.replaceAll("\\s+", " ").strip();
        return oneLine.length() <= max ? oneLine : oneLine.substring(0, max);
    }
}
