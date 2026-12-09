package com.haruisland.ai.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;

/**
 * 프롬프트에 넣는 지금 시각과 날짜표. LLM이 "다음 주 금요일" 같은 날짜를 직접 계산하다 틀리지 않게, 주 단위 날짜와 요일을 적어 준다.
 * 한 주는 월요일에 시작한다.
 */
final class PromptCalendar {

    private static final DateTimeFormatter NOW_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private PromptCalendar() {}

    /** 예: {@code 2026-12-04 01:30 금요일} (한국 시각). */
    static String now(ZonedDateTime now) {
        return NOW_FORMAT.format(now) + " " + dayOfWeek(now.toLocalDate());
    }

    /**
     * 이번 주 월요일에서 {@code firstWeek}주 떨어진 주부터 {@code weeks}주의 날짜표.
     *
     * @param firstWeek 0이면 이번 주부터, -1이면 지난주부터
     */
    static String table(LocalDate today, int firstWeek, int weeks) {
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        StringBuilder table = new StringBuilder();
        for (int week = firstWeek; week < firstWeek + weeks; week++) {
            for (int i = 0; i < 7; i++) {
                LocalDate day = monday.plusWeeks(week).plusDays(i);
                table.append("- ")
                        .append(day)
                        .append(' ')
                        .append(dayOfWeek(day))
                        .append(" (")
                        .append(weekName(week))
                        .append(day.equals(today) ? ", 오늘" : "")
                        .append(")\n");
            }
        }
        return table.toString();
    }

    /**
     * 이번 달과 다음 달의 첫날·말일. 날짜표(몇 주)보다 먼 "다음 달 15일", "이번 달 말"을 LLM이 달력 없이 계산하다 틀리지 않게 한다.
     *
     * <p>예: {@code 이번 달: 2026년 12월 (2026-12-01 ~ 2026-12-31), 다음 달: 2027년 1월 (2027-01-01 ~ 2027-01-31)}
     */
    static String months(LocalDate today) {
        return "이번 달: " + month(today) + ", 다음 달: " + month(today.plusMonths(1));
    }

    private static String month(LocalDate day) {
        LocalDate first = day.withDayOfMonth(1);
        LocalDate last = day.with(TemporalAdjusters.lastDayOfMonth());
        return first.getYear() + "년 " + first.getMonthValue() + "월 (" + first + " ~ " + last + ")";
    }

    static String dayOfWeek(LocalDate day) {
        return day.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.KOREAN);
    }

    private static String weekName(int week) {
        return switch (week) {
            case -1 -> "지난주";
            case 0 -> "이번 주";
            case 1 -> "다음 주";
            case 2 -> "다다음 주";
            default -> week < 0 ? (-week) + "주 전" : week + "주 뒤";
        };
    }
}
