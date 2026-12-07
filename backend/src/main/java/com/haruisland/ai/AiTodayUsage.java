package com.haruisland.ai;

/**
 * 대시보드에 보여 줄 오늘의 AI 사용량.
 *
 * @param calls 오늘 AI 창에서 요청한 횟수 (막힌 호출 포함)
 * @param providerRequests 오늘 Gemini에 보낸 요청 수
 * @param dailyLimit 서버 전체 하루 한도
 * @param usagePercent {@code providerRequests ÷ dailyLimit × 100}, 소수 첫째 자리까지
 */
public record AiTodayUsage(long calls, long providerRequests, int dailyLimit, double usagePercent) {}
