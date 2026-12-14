package com.haruisland.ai.service;

import com.haruisland.ai.dto.ScheduleDraftResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * LLM이 준 초안을 검사해 응답으로 바꾼다. LLM은 날짜를 잘못 계산하거나 형식을 어길 수 있으므로 그대로 믿지 않는다.
 *
 * <p>날짜를 정할 수 없으면 {@link AiCallException#parseFailed}를 던지고, 서비스가 {@code 422 AI_PARSE_FAILED}로 바꾼다.
 */
@Component
public class ScheduleDraftParser {

    /** 일정 제목 최대 글자 수. 일정 API의 {@code Schedule.TITLE_MAX_LENGTH}({@code @ScheduleTitle}, VARCHAR(50))와 같게 둔다. */
    static final int TITLE_MAX = 50;

    /** 끝 시각을 말하지 않은 시간 일정의 길이. */
    static final Duration DEFAULT_DURATION = Duration.ofHours(1);

    /** 오늘에서 이만큼 넘게 떨어진 날짜는 LLM이 연도를 잘못 계산한 것으로 본다. */
    static final int MAX_YEARS_FROM_TODAY = 2;

    /** 줄바꿈과 그 앞뒤 공백. 일정 API의 {@code @ScheduleTitle}이 막는 줄바꿈({@code \R})과 같은 기준이다. */
    private static final Pattern LINE_BREAK = Pattern.compile("\\s*\\R\\s*");

    public ScheduleDraftResponse parse(LlmScheduleDraft draft, String inputText, LocalDate today) {
        if (draft == null || !draft.understood()) {
            throw AiCallException.parseFailed("날짜를 정할 수 없다는 답");
        }
        String title = titleOf(draft.title(), inputText);
        return draft.allDay() ? allDay(draft, title, today) : timed(draft, title, today);
    }

    private ScheduleDraftResponse allDay(LlmScheduleDraft draft, String title, LocalDate today) {
        LocalDate start = parseDate(draft.startDate(), "startDate");
        LocalDate lastDay = isBlank(draft.endDate()) ? start : parseDate(draft.endDate(), "endDate");
        if (lastDay.isBefore(start)) {
            throw AiCallException.parseFailed("마지막 날이 첫날보다 앞섬");
        }
        requireNear(start, today);
        requireNear(lastDay, today);
        // schedules 테이블처럼 끝 날짜는 포함하지 않는 다음 날로 준다.
        return ScheduleDraftResponse.allDay(title, start, lastDay.plusDays(1));
    }

    private ScheduleDraftResponse timed(LlmScheduleDraft draft, String title, LocalDate today) {
        OffsetDateTime start = parseDateTime(draft.startAt(), "startAt");
        OffsetDateTime end =
                isBlank(draft.endAt()) ? start.plus(DEFAULT_DURATION) : parseDateTime(draft.endAt(), "endAt");
        if (!end.isAfter(start)) {
            throw AiCallException.parseFailed("끝 시각이 시작 시각보다 뒤가 아님");
        }
        requireNear(start.toLocalDate(), today);
        requireNear(end.toLocalDate(), today);
        Instant startAt = start.toInstant();
        Instant endAt = end.toInstant();
        return ScheduleDraftResponse.timed(title, startAt, endAt);
    }

    /**
     * LLM이 제목을 비우면 사용자가 말한 문장을 그대로 제목으로 쓴다 (사용자가 확인 화면에서 고칠 수 있음).
     *
     * <p>가운데 든 줄바꿈은 공백 하나로 바꾼다. 일정 API가 줄바꿈 든 제목을 400으로 막아서, 그대로 두면 초안을 저장할 때 실패한다.
     */
    private static String titleOf(String llmTitle, String inputText) {
        String title = isBlank(llmTitle) ? inputText : llmTitle;
        // 줄바꿈을 먼저 바꾸고 다듬는다. strip()은 U+0085를 공백으로 보지 않아서, 순서가 반대면 앞뒤 끝의 U+0085가 공백으로 남는다.
        title = title == null ? "" : LINE_BREAK.matcher(title).replaceAll(" ").strip();
        if (title.isEmpty()) {
            throw AiCallException.parseFailed("제목이 비어 있음");
        }
        if (title.codePointCount(0, title.length()) <= TITLE_MAX) {
            return title;
        }
        // 일정 API의 @ScheduleTitle과 같은 기준(글자 = 코드 포인트)으로 자른다. 이모지도 한 글자로 세고, 반쪽 글자가 남지 않는다.
        int end = title.offsetByCodePoints(0, TITLE_MAX);
        // 잘린 끝에 공백이 남으면 일정 테이블 제약(앞뒤 공백 없음)에 걸리므로 다시 다듬는다.
        return title.substring(0, end).strip();
    }

    private static void requireNear(LocalDate date, LocalDate today) {
        if (date.isBefore(today.minusYears(MAX_YEARS_FROM_TODAY))
                || date.isAfter(today.plusYears(MAX_YEARS_FROM_TODAY))) {
            throw AiCallException.parseFailed("날짜가 오늘에서 너무 멂");
        }
    }

    private static LocalDate parseDate(String value, String field) {
        if (isBlank(value)) {
            throw AiCallException.parseFailed(field + " 없음");
        }
        try {
            return LocalDate.parse(value.strip());
        } catch (DateTimeParseException e) {
            throw AiCallException.parseFailed(field + " 형식 오류");
        }
    }

    /** 오프셋이 붙은 시각만 받는다. 오프셋이 없으면 어느 시간대인지 알 수 없다. */
    private static OffsetDateTime parseDateTime(String value, String field) {
        if (isBlank(value)) {
            throw AiCallException.parseFailed(field + " 없음");
        }
        try {
            return OffsetDateTime.parse(value.strip());
        } catch (DateTimeParseException e) {
            throw AiCallException.parseFailed(field + " 형식 오류");
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
