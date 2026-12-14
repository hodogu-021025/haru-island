package com.haruisland.ai.dto;

import com.haruisland.ai.domain.AiCallResult;
import java.time.LocalDate;
import java.util.List;

/**
 * 관리자 화면의 AI 사용량. 입력 텍스트는 저장하지 않으므로 숫자만 있다.
 *
 * @param dailyLimit 서버 전체 하루 한도 ({@code app.ai.daily-limit}, Gemini 요청 수)
 * @param todayProviderRequests 오늘 Gemini에 보낸 요청 수. 조회는 2번으로 세고, 호출 제한·하루 한도에 막힌 호출은 세지 않는다
 * @param todayUsagePercent {@code todayProviderRequests ÷ dailyLimit × 100}, 소수 첫째 자리까지
 * @param days 오래된 날부터 오늘까지. 호출이 없는 날도 0으로 들어 있다
 * @param results 기간 전체의 결과별 호출 수. 모든 결과가 0이라도 들어 있다
 */
public record AiUsageResponse(
        int dailyLimit,
        long todayProviderRequests,
        double todayUsagePercent,
        List<Day> days,
        List<ResultCount> results) {

    /**
     * 하루(한국 날짜) 동안의 호출.
     *
     * @param calls AI 창에서 요청한 횟수 (막힌 호출 포함)
     * @param providerRequests Gemini에 보낸 요청 수
     * @param successes 성공
     * @param failures 실패 (422·429·503 모두)
     */
    public record Day(LocalDate date, long calls, long providerRequests, long successes, long failures) {}

    public record ResultCount(AiCallResult result, long count) {}
}
