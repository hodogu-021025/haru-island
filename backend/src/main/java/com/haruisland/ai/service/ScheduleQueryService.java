package com.haruisland.ai.service;

import com.haruisland.ai.domain.AiCallKind;
import com.haruisland.ai.dto.ScheduleQueryResponse;
import com.haruisland.calendar.CalendarFacade;
import com.haruisland.calendar.ScheduleSummary;
import com.haruisland.common.time.AppTime;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * "이번 주 일정 뭐 있어?" 같은 질문에 답한다 (specs/ai.md "일정 조회"). 읽기만 하고 아무것도 저장하지 않는다.
 *
 * <p>순서: LLM이 기간을 정함 → 서버가 그 기간으로 요청 경로의 섬 일정을 한 번 조회 → LLM이 그 목록으로 답을 씀. 섬은 {@link AiCallGuard}가
 * 멤버 확인을 끝낸 요청 경로의 값만 쓴다. 기간 안에 일정이 없으면 두 번째 요청을 보내지 않고 정해진 문장으로 답한다.
 */
@Service
@RequiredArgsConstructor
public class ScheduleQueryService {

    /** 한 번에 조회하는 최대 기간(일). LLM이 더 길게 정하면 첫날부터 이만큼으로 자른다. */
    static final int MAX_DAYS = 31;

    /** LLM에 보내고 응답에 담는 최대 일정 수. */
    static final int MAX_SCHEDULES = 50;

    /** 답의 최대 글자 수(코드 포인트). 제목에 넣은 지시문으로 답이 길어져도 화면을 덮지 않게 자른다. */
    static final int ANSWER_MAX = 300;

    /** 오늘에서 이만큼 넘게 떨어진 날짜는 LLM이 연도를 잘못 계산한 것으로 본다. */
    static final int MAX_YEARS_FROM_TODAY = 2;

    private final AiCallGuard guard;
    private final ScheduleQueryLlm llm;
    private final CalendarFacade calendarFacade;
    private final AppTime appTime;

    public ScheduleQueryResponse query(Long islandId, Long userId, String question) {
        return guard.run(islandId, userId, AiCallKind.QUERY, () -> {
            Instant now = appTime.now();
            Range range = toRange(llm.range(question, now), appTime.today());

            List<ScheduleSummary> found = calendarFacade.findSchedules(islandId, range.from(), range.toExclusive());
            List<ScheduleSummary> shown = found.size() > MAX_SCHEDULES ? found.subList(0, MAX_SCHEDULES) : found;

            String answer = found.isEmpty()
                    ? "그 기간에는 섬 일정이 없어요."
                    : answerOrDefault(
                            llm.answer(question, range.from(), range.lastDay(), shown, found.size(), now),
                            found.size());
            return new ScheduleQueryResponse(
                    answer,
                    range.from(),
                    range.toExclusive(),
                    shown.stream().map(ScheduleQueryResponse.Item::from).toList(),
                    found.size());
        });
    }

    /** 조회할 기간. {@code toExclusive}는 포함하지 않는 다음 날이다 (일정 조회 API와 같음). */
    record Range(LocalDate from, LocalDate toExclusive) {
        LocalDate lastDay() {
            return toExclusive.minusDays(1);
        }
    }

    /**
     * LLM이 정한 기간을 검사한다. 정할 수 없다고 했거나, 형식이 틀리거나, 끝이 시작보다 앞이거나, 오늘에서 너무 멀면 PARSE_FAILED. 31일보다
     * 길면 첫날부터 31일로 자른다.
     */
    static Range toRange(LlmQueryRange range, LocalDate today) {
        if (range == null || !range.understood()) {
            throw AiCallException.parseFailed("기간을 정할 수 없다는 답");
        }
        LocalDate from = parseDate(range.from());
        LocalDate lastDay = parseDate(range.to());
        if (lastDay.isBefore(from)) {
            throw AiCallException.parseFailed("끝이 시작보다 앞");
        }
        if (from.isBefore(today.minusYears(MAX_YEARS_FROM_TODAY))
                || lastDay.isAfter(today.plusYears(MAX_YEARS_FROM_TODAY))) {
            throw AiCallException.parseFailed("오늘에서 너무 먼 날짜");
        }
        LocalDate maxLastDay = from.plusDays(MAX_DAYS - 1L);
        if (lastDay.isAfter(maxLastDay)) {
            lastDay = maxLastDay;
        }
        return new Range(from, lastDay.plusDays(1));
    }

    private static LocalDate parseDate(String value) {
        if (value == null || value.isBlank()) {
            throw AiCallException.parseFailed("날짜가 비어 있음");
        }
        try {
            return LocalDate.parse(value.strip());
        } catch (DateTimeParseException e) {
            throw AiCallException.parseFailed("날짜 형식이 아님");
        }
    }

    /** LLM 답을 다듬고 300글자로 자른다. 비어 있으면 개수만 알려 준다 (아래 목록은 서버가 조회한 그대로라 그것만으로도 답이 된다). */
    static String answerOrDefault(String answer, int total) {
        String text = answer == null ? "" : answer.strip();
        if (text.isEmpty()) {
            return "일정이 " + total + "개 있어요. 아래 목록에서 볼 수 있어요.";
        }
        if (text.codePointCount(0, text.length()) <= ANSWER_MAX) {
            return text;
        }
        return text.substring(0, text.offsetByCodePoints(0, ANSWER_MAX - 1)).strip() + "…";
    }
}
