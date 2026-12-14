package com.haruisland.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.haruisland.ai.domain.AiCallResult;
import com.haruisland.ai.dto.ScheduleDraftResponse;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ScheduleDraftParserTest {

    private static final LocalDate TODAY = LocalDate.parse("2026-12-04");

    private final ScheduleDraftParser parser = new ScheduleDraftParser();

    @Test
    @DisplayName("한국 시각(+09:00)으로 받은 시간 일정을 UTC 시각으로 바꾼다")
    void timed() {
        ScheduleDraftResponse response =
                parser.parse(timed("민수랑 저녁 약속", "2026-12-11T19:00:00+09:00", "2026-12-11T21:00:00+09:00"), "입력", TODAY);

        assertThat(response.allDay()).isFalse();
        assertThat(response.title()).isEqualTo("민수랑 저녁 약속");
        assertThat(response.startAt()).isEqualTo(Instant.parse("2026-12-11T10:00:00Z"));
        assertThat(response.endAt()).isEqualTo(Instant.parse("2026-12-11T12:00:00Z"));
        assertThat(response.startDate()).isNull();
        assertThat(response.endDate()).isNull();
    }

    @Test
    @DisplayName("끝 시각을 말하지 않았으면 1시간짜리 일정으로 만든다")
    void timedWithoutEnd() {
        ScheduleDraftResponse response = parser.parse(timed("치과", "2026-12-05T15:00:00+09:00", null), "입력", TODAY);

        assertThat(response.endAt()).isEqualTo(Instant.parse("2026-12-05T07:00:00Z"));
    }

    @Test
    @DisplayName("종일 일정의 끝 날짜는 포함하지 않는 다음 날로 바꾼다")
    void allDay() {
        ScheduleDraftResponse oneDay = parser.parse(allDay("가족 여행", "2026-12-12", "2026-12-12"), "입력", TODAY);
        ScheduleDraftResponse threeDays = parser.parse(allDay("가족 여행", "2026-12-12", "2026-12-14"), "입력", TODAY);
        ScheduleDraftResponse noEnd = parser.parse(allDay("가족 여행", "2026-12-12", null), "입력", TODAY);

        assertThat(oneDay.allDay()).isTrue();
        assertThat(oneDay.startDate()).isEqualTo(LocalDate.parse("2026-12-12"));
        assertThat(oneDay.endDate()).isEqualTo(LocalDate.parse("2026-12-13"));
        assertThat(oneDay.startAt()).isNull();
        assertThat(threeDays.endDate()).isEqualTo(LocalDate.parse("2026-12-15"));
        assertThat(noEnd.endDate()).isEqualTo(LocalDate.parse("2026-12-13"));
    }

    @Test
    @DisplayName("LLM이 제목을 비우면 말한 문장을 제목으로 쓰고, 일정 제목 최대 길이(50자)로 자른다")
    void titleFallback() {
        ScheduleDraftResponse blank =
                parser.parse(timed(" ", "2026-12-05T15:00:00+09:00", null), " 내일 오후 3시 치과 ", TODAY);
        ScheduleDraftResponse longTitle =
                parser.parse(timed("가".repeat(150), "2026-12-05T15:00:00+09:00", null), "입력", TODAY);

        assertThat(blank.title()).isEqualTo("내일 오후 3시 치과");
        assertThat(longTitle.title()).hasSize(50);
    }

    @Test
    @DisplayName("일정 API와 같이 글자(코드 포인트) 50개로 자르고, 이모지도 한 글자로 세며, 잘린 끝의 공백은 지운다")
    void titleTruncationKeepsCharactersWhole() {
        String emojiTitle = "🎉".repeat(60); // 이모지도 한 글자로 센다 → 50개까지
        String emojiAtCut = "가".repeat(49) + "🎉🎉"; // 50번째 글자가 이모지
        String exactEmoji = "🎉".repeat(50); // 자바 문자열 길이로는 100이지만 50글자라 그대로
        String spaceAtCut = "가".repeat(49) + " 나머지";

        assertThat(titleOf(emojiTitle)).isEqualTo("🎉".repeat(50));
        assertThat(titleOf(emojiAtCut)).isEqualTo("가".repeat(49) + "🎉");
        assertThat(titleOf(exactEmoji)).isEqualTo(exactEmoji);
        assertThat(titleOf(spaceAtCut)).isEqualTo("가".repeat(49));
    }

    @Test
    @DisplayName("제목 가운데의 줄바꿈은 앞뒤 공백까지 합쳐 공백 하나로 바꾼다. 일정 API가 줄바꿈 든 제목을 막기 때문")
    void titleLineBreaksBecomeSpaces() {
        assertThat(titleOf("점심\n회의")).isEqualTo("점심 회의");
        assertThat(titleOf("점심 \r\n  회의")).isEqualTo("점심 회의");
        assertThat(titleOf("가\u0085나 다 라")).isEqualTo("가 나 다 라");
        assertThat(titleOf("\n 회의 \n")).isEqualTo("회의");

        ScheduleDraftResponse fromInput =
                parser.parse(timed(null, "2026-12-05T15:00:00+09:00", null), "내일 3시\n치과", TODAY);
        assertThat(fromInput.title()).isEqualTo("내일 3시 치과");
    }

    private String titleOf(String llmTitle) {
        return parser.parse(timed(llmTitle, "2026-12-05T15:00:00+09:00", null), "입력", TODAY)
                .title();
    }

    @Test
    @DisplayName("날짜를 정할 수 없다는 답, 형식이 틀린 시각, 오프셋 없는 시각은 PARSE_FAILED")
    void rejectsUnusable() {
        assertParseFailed(new LlmScheduleDraft(false, "약속", false, null, null, null, null));
        assertParseFailed(null);
        assertParseFailed(timed("약속", "다음 주 금요일", null));
        assertParseFailed(timed("약속", "2026-12-11T19:00:00", null));
        assertParseFailed(timed("약속", null, null));
        assertParseFailed(allDay("약속", "2026-13-01", null));
    }

    @Test
    @DisplayName("끝이 시작보다 앞서거나 같으면 PARSE_FAILED")
    void rejectsReversedRange() {
        assertParseFailed(timed("약속", "2026-12-11T19:00:00+09:00", "2026-12-11T18:00:00+09:00"));
        assertParseFailed(timed("약속", "2026-12-11T19:00:00+09:00", "2026-12-11T19:00:00+09:00"));
        assertParseFailed(allDay("약속", "2026-12-12", "2026-12-11"));
    }

    @Test
    @DisplayName("오늘에서 2년 넘게 떨어진 날짜는 연도를 잘못 계산한 것으로 보고 PARSE_FAILED")
    void rejectsFarDates() {
        assertParseFailed(timed("약속", "2029-12-11T19:00:00+09:00", null));
        assertParseFailed(allDay("약속", "2024-11-30", null));
    }

    private void assertParseFailed(LlmScheduleDraft draft) {
        assertThatThrownBy(() -> parser.parse(draft, "입력", TODAY))
                .isInstanceOfSatisfying(
                        AiCallException.class, e -> assertThat(e.getResult()).isEqualTo(AiCallResult.PARSE_FAILED));
    }

    private static LlmScheduleDraft timed(String title, String startAt, String endAt) {
        return new LlmScheduleDraft(true, title, false, startAt, endAt, null, null);
    }

    private static LlmScheduleDraft allDay(String title, String startDate, String endDate) {
        return new LlmScheduleDraft(true, title, true, null, null, startDate, endDate);
    }
}
