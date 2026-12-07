package com.haruisland.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.ai.domain.AiCallResult;
import com.haruisland.ai.domain.AiFailure;
import com.haruisland.ai.service.AiCallException;
import com.haruisland.ai.service.LlmQueryRange;
import com.haruisland.ai.service.ScheduleQueryLlm;
import com.haruisland.calendar.CalendarFacade;
import com.haruisland.calendar.ScheduleSummary;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.security.WithAuthUser;
import com.haruisland.island.IslandFacade;
import com.haruisland.island.domain.IslandErrorCode;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.MutableClock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** 일정 조회 API (specs/ai.md "일정 조회"). Gemini는 부르지 않고 {@link ScheduleQueryLlm}을 가짜로 바꾼다. */
@IntegrationTest
class ScheduleQueryApiTest {

    /** 한국 시각 2026-12-04(금) 10:00. */
    private static final Instant NOW = Instant.parse("2026-12-04T01:00:00Z");

    private static final long USER_ID = 10101;
    private static final long ISLAND_ID = 1;

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 30);
    private static final LocalDate NEXT_MONDAY = LocalDate.of(2026, 12, 7);

    @Autowired
    MockMvc mockMvc;

    @Autowired
    MutableClock clock;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    StringRedisTemplate redisTemplate;

    @MockitoBean
    ScheduleQueryLlm llm;

    @MockitoBean
    IslandFacade islandFacade;

    @MockitoBean
    CalendarFacade calendarFacade;

    @BeforeEach
    void setUp() {
        clock.fixAt(NOW);
        jdbcTemplate.update(
                "INSERT INTO users (id, nickname, role, status, created_at, updated_at)"
                        + " OVERRIDING SYSTEM VALUE VALUES (?, ?, 'USER', 'ACTIVE', now(), now())"
                        + " ON CONFLICT (id) DO NOTHING",
                USER_ID,
                "에이아이" + USER_ID);
        jdbcTemplate.update("DELETE FROM ai_calls WHERE user_id = ?", USER_ID);
        deleteRedisKeys("rate:ai-*");
        deleteRedisKeys("ai:calls:*");
    }

    @AfterEach
    void cleanUp() {
        clock.reset();
        // 이 테스트는 실제로 커밋하므로 넣은 행을 직접 지운다.
        jdbcTemplate.update("DELETE FROM ai_calls WHERE user_id = ?", USER_ID);
        jdbcTemplate.update("DELETE FROM users WHERE id = ?", USER_ID);
    }

    @Test
    @WithAuthUser(userId = USER_ID)
    @DisplayName("LLM이 정한 기간으로 요청 경로의 섬 일정을 조회해 답과 실제 목록을 주고, 하루 카운터를 2 올린다")
    void answersWithSchedules() throws Exception {
        when(llm.range(eq("이번 주 일정 뭐 있어?"), eq(NOW))).thenReturn(new LlmQueryRange(true, "2026-11-30", "2026-12-06"));
        List<ScheduleSummary> schedules = List.of(
                timed(42L, "치과", "2026-12-05T06:00:00Z", "2026-12-05T07:00:00Z"),
                new ScheduleSummary(43L, "생일", true, null, null, LocalDate.of(2026, 12, 6), LocalDate.of(2026, 12, 7)));
        when(calendarFacade.findSchedules(ISLAND_ID, MONDAY, NEXT_MONDAY)).thenReturn(schedules);
        when(llm.answer(anyString(), eq(MONDAY), eq(LocalDate.of(2026, 12, 6)), eq(schedules), eq(2), eq(NOW)))
                .thenReturn("  이번 주에는 일정이 2개 있어요. 토요일 오후 3시에 치과가 있어요.  ");

        requestQuery("이번 주 일정 뭐 있어?")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("이번 주에는 일정이 2개 있어요. 토요일 오후 3시에 치과가 있어요."))
                .andExpect(jsonPath("$.from").value("2026-11-30"))
                .andExpect(jsonPath("$.to").value("2026-12-07"))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.schedules[0].id").value(42))
                .andExpect(jsonPath("$.schedules[0].startAt").value("2026-12-05T06:00:00Z"))
                .andExpect(jsonPath("$.schedules[1].allDay").value(true))
                .andExpect(jsonPath("$.schedules[1].endDate").value("2026-12-07"))
                .andExpect(jsonPath("$.schedules[0].authorId").doesNotExist());

        assertThat(lastCall()).containsEntry("kind", "QUERY").containsEntry("result", "SUCCESS");
        assertThat(redisTemplate.opsForValue().get("ai:calls:20261204")).isEqualTo("2");
    }

    @Test
    @WithAuthUser(userId = USER_ID)
    @DisplayName("기간 안에 일정이 없으면 두 번째 요청을 보내지 않고 정해진 문장으로 답한다")
    void noSchedulesSkipsSecondRequest() throws Exception {
        when(llm.range(anyString(), any())).thenReturn(new LlmQueryRange(true, "2026-12-05", "2026-12-05"));
        when(calendarFacade.findSchedules(any(), any(), any())).thenReturn(List.of());

        requestQuery("내일 일정 있어?")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("그 기간에는 섬 일정이 없어요."))
                .andExpect(jsonPath("$.schedules").isEmpty());

        verify(llm, never()).answer(anyString(), any(), any(), anyList(), anyInt(), any());
    }

    @Test
    @WithAuthUser(userId = USER_ID)
    @DisplayName("31일보다 긴 기간은 첫날부터 31일로 자르고, 일정은 50개까지만 담되 전체 개수를 알려 준다")
    void clampsRangeAndSchedules() throws Exception {
        when(llm.range(anyString(), any())).thenReturn(new LlmQueryRange(true, "2026-12-01", "2027-03-31"));
        List<ScheduleSummary> many = IntStream.range(0, 60)
                .mapToObj(i -> timed((long) i, "일정" + i, "2026-12-05T06:00:00Z", "2026-12-05T07:00:00Z"))
                .toList();
        when(calendarFacade.findSchedules(ISLAND_ID, LocalDate.of(2026, 12, 1), LocalDate.of(2027, 1, 1)))
                .thenReturn(many);
        when(llm.answer(anyString(), any(), any(), anyList(), anyInt(), any())).thenReturn("가".repeat(400));

        requestQuery("겨울 일정 다 알려 줘")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.to").value("2027-01-01"))
                .andExpect(jsonPath("$.total").value(60))
                .andExpect(jsonPath("$.schedules.length()").value(50))
                .andExpect(jsonPath("$.answer").value("가".repeat(299) + "…"));

        verify(llm).answer(anyString(), any(), eq(LocalDate.of(2026, 12, 31)), eq(many.subList(0, 50)), eq(60), any());
    }

    @Test
    @WithAuthUser(userId = USER_ID)
    @DisplayName("기간을 정할 수 없거나 끝이 시작보다 앞이면 422 AI_PARSE_FAILED이고, 일정을 조회하지 않는다")
    void parseFailed() throws Exception {
        when(llm.range(anyString(), any()))
                .thenReturn(new LlmQueryRange(false, null, null))
                .thenReturn(new LlmQueryRange(true, "2026-12-10", "2026-12-01"))
                .thenReturn(new LlmQueryRange(true, "다음 주", "2026-12-01"));

        for (int i = 0; i < 3; i++) {
            requestQuery("배고파")
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.code").value("AI_PARSE_FAILED"));
        }

        verify(calendarFacade, never()).findSchedules(any(), any(), any());
        assertThat(lastCall()).containsEntry("kind", "QUERY").containsEntry("result", "PARSE_FAILED");
    }

    @Test
    @WithAuthUser(userId = USER_ID)
    @DisplayName("하루 한도가 1 남았으면 조회(요청 2번)는 503으로 막히고, 막힌 호출은 하루 카운터를 올리지 않는다")
    void dailyQuotaBlockedCallIsNotCounted() throws Exception {
        // 한도(application.yml의 app.ai.daily-limit = 200)에서 1 남았다고 둔다.
        redisTemplate.opsForValue().set("ai:calls:20261204", "199");

        requestQuery("이번 주 일정")
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AI_UNAVAILABLE"));

        verify(llm, never()).range(anyString(), any());
        assertThat(lastCall()).containsEntry("result", "QUOTA_EXCEEDED");
        // 올렸다면 201이 되어, 남은 1번(일정 초안)까지 막힌다.
        assertThat(redisTemplate.opsForValue().get("ai:calls:20261204")).isEqualTo("199");
    }

    @Test
    @WithAuthUser(userId = USER_ID)
    @DisplayName("섬 멤버가 아니면 403이고, LLM도 일정 조회도 부르지 않는다")
    void rejectsNonMember() throws Exception {
        doThrow(new BusinessException(IslandErrorCode.NOT_ISLAND_MEMBER))
                .when(islandFacade)
                .requireMember(ISLAND_ID, USER_ID);

        requestQuery("이번 주 일정")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_ISLAND_MEMBER"));

        verify(llm, never()).range(anyString(), any());
        verify(calendarFacade, never()).findSchedules(any(), any(), any());
    }

    @Test
    @WithAuthUser(userId = USER_ID)
    @DisplayName("답을 만드는 두 번째 요청이 실패해도 503 AI_UNAVAILABLE이고 원인을 기록한다")
    void answerProviderError() throws Exception {
        when(llm.range(anyString(), any())).thenReturn(new LlmQueryRange(true, "2026-12-05", "2026-12-05"));
        when(calendarFacade.findSchedules(any(), any(), any()))
                .thenReturn(List.of(timed(1L, "치과", "2026-12-05T06:00:00Z", "2026-12-05T07:00:00Z")));
        when(llm.answer(anyString(), any(), any(), anyList(), anyInt(), any()))
                .thenThrow(new AiCallException(
                        AiCallResult.PROVIDER_ERROR, new AiFailure(429, "ApiException", "429 Too Many Requests")));

        requestQuery("내일 일정")
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AI_UNAVAILABLE"));

        assertThat(lastCall()).containsEntry("result", "PROVIDER_ERROR").containsEntry("failure_status", 429);
    }

    @Test
    @WithAuthUser(userId = USER_ID)
    @DisplayName("빈 질문이나 200자가 넘는 질문은 400이고 한국어로 안내한다")
    void rejectsInvalidText() throws Exception {
        requestQuery(" ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].message").value("질문을 입력해 주세요"));
        requestQuery("가".repeat(201))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("text"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("질문은 200자 이하여야 합니다"));

        verify(llm, never()).range(anyString(), any());
    }

    @Test
    @DisplayName("로그인하지 않으면 401")
    void requiresLogin() throws Exception {
        requestQuery("이번 주 일정").andExpect(status().isUnauthorized());
    }

    private static ScheduleSummary timed(Long id, String title, String startAt, String endAt) {
        return new ScheduleSummary(id, title, false, Instant.parse(startAt), Instant.parse(endAt), null, null);
    }

    private ResultActions requestQuery(String text) throws Exception {
        String body = "{\"text\": \"" + text + "\"}";
        return mockMvc.perform(post("/api/islands/{islandId}/ai/schedule-query", ISLAND_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private Map<String, Object> lastCall() {
        return jdbcTemplate.queryForMap(
                "SELECT kind, result, failure_status, failure_type FROM ai_calls WHERE user_id = ? ORDER BY id DESC LIMIT 1",
                USER_ID);
    }

    private void deleteRedisKeys(String pattern) {
        var keys = redisTemplate.keys(pattern);
        if (keys != null && !keys.isEmpty()) {
            redisTemplate.delete(keys);
        }
    }
}
