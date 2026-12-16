package com.haruisland.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.ai.domain.AiCallResult;
import com.haruisland.ai.domain.AiFailure;
import com.haruisland.ai.service.AiCallException;
import com.haruisland.ai.service.LlmScheduleDraft;
import com.haruisland.ai.service.ScheduleDraftLlm;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.ratelimit.RateLimitProperties;
import com.haruisland.common.security.WithAuthUser;
import com.haruisland.island.IslandFacade;
import com.haruisland.island.domain.IslandErrorCode;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.MutableClock;
import java.time.Instant;
import java.util.Map;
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

/** 일정 초안 API (specs/ai.md 4번). Gemini는 부르지 않고 {@link ScheduleDraftLlm}을 가짜로 바꾼다. */
@IntegrationTest
class ScheduleDraftApiTest {

    /** 한국 시각 2026-12-04(금) 10:00. */
    private static final Instant NOW = Instant.parse("2026-12-04T01:00:00Z");

    private static final long USER_ID = 10201;
    private static final long ISLAND_ID = 1;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    MutableClock clock;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    StringRedisTemplate redisTemplate;

    @Autowired
    RateLimitProperties rateLimits;

    @MockitoBean
    ScheduleDraftLlm llm;

    @MockitoBean
    IslandFacade islandFacade;

    @BeforeEach
    void setUp() {
        clock.fixAt(NOW);
        // 호출 기록의 user_id가 users를 가리키므로, @WithAuthUser와 같은 id의 회원을 넣어 둔다.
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
    @DisplayName("말한 문장으로 초안을 만들어 200으로 돌려주고, 성공 기록을 남긴다")
    void createsDraft() throws Exception {
        when(llm.draft(eq("다음 주 금요일 저녁 7시에 민수랑 저녁 약속"), eq(NOW)))
                .thenReturn(
                        new LlmScheduleDraft(true, "민수랑 저녁 약속", false, "2026-12-11T19:00:00+09:00", null, null, null));

        requestDraft("다음 주 금요일 저녁 7시에 민수랑 저녁 약속")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("민수랑 저녁 약속"))
                .andExpect(jsonPath("$.allDay").value(false))
                .andExpect(jsonPath("$.startAt").value("2026-12-11T10:00:00Z"))
                .andExpect(jsonPath("$.endAt").value("2026-12-11T11:00:00Z"))
                .andExpect(jsonPath("$.startDate").doesNotExist())
                .andExpect(jsonPath("$.endDate").doesNotExist());

        assertThat(lastCall())
                .containsEntry("island_id", ISLAND_ID)
                .containsEntry("kind", "DRAFT")
                .containsEntry("result", "SUCCESS")
                .containsEntry("failure_type", null);
        assertThat(redisTemplate.opsForValue().get("ai:calls:20261204")).isEqualTo("1");
    }

    @Test
    @WithAuthUser(userId = USER_ID)
    @DisplayName("빈 문장이나 200자가 넘는 문장은 400이고 한국어로 안내하며, LLM을 부르지 않는다")
    void rejectsInvalidText() throws Exception {
        requestDraft(" ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("일정 내용을 입력해 주세요"));
        requestDraft("가".repeat(201))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("text"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("일정 내용은 200자 이하여야 합니다"));

        verify(llm, never()).draft(anyString(), any());
    }

    @Test
    @WithAuthUser(userId = USER_ID)
    @DisplayName("섬 멤버가 아니면 403이고, LLM을 부르지 않는다")
    void rejectsNonMember() throws Exception {
        doThrow(new BusinessException(IslandErrorCode.NOT_ISLAND_MEMBER))
                .when(islandFacade)
                .requireMember(ISLAND_ID, USER_ID);

        requestDraft("내일 치과")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_ISLAND_MEMBER"));

        verify(llm, never()).draft(anyString(), any());
    }

    @Test
    @WithAuthUser(userId = USER_ID)
    @DisplayName("날짜를 정할 수 없으면 422 AI_PARSE_FAILED이고, 실패 기록을 남긴다")
    void parseFailed() throws Exception {
        when(llm.draft(anyString(), any()))
                .thenReturn(new LlmScheduleDraft(false, null, false, null, null, null, null));

        requestDraft("언젠가 밥 먹자")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("AI_PARSE_FAILED"));

        assertThat(lastCall()).containsEntry("result", "PARSE_FAILED");
    }

    @Test
    @WithAuthUser(userId = USER_ID)
    @DisplayName("제공자 오류와 시간 초과는 503 AI_UNAVAILABLE이고, 원인을 기록한다 (말한 내용은 넣지 않음)")
    void providerErrorAndTimeout() throws Exception {
        when(llm.draft(anyString(), any()))
                .thenThrow(new AiCallException(
                        AiCallResult.PROVIDER_ERROR, new AiFailure(503, "ApiException", "503 Service Unavailable")))
                .thenThrow(new AiCallException(AiCallResult.TIMEOUT, AiFailure.of("TimeoutException", "20초")));

        requestDraft("비밀 약속 내일 3시")
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AI_UNAVAILABLE"));
        assertThat(lastCall())
                .containsEntry("result", "PROVIDER_ERROR")
                .containsEntry("failure_status", 503)
                .containsEntry("failure_type", "ApiException");

        requestDraft("비밀 약속 내일 3시").andExpect(status().isServiceUnavailable());
        assertThat(lastCall()).containsEntry("result", "TIMEOUT");

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM ai_calls WHERE user_id = ? AND failure_message LIKE '%비밀%'",
                        Integer.class, USER_ID))
                .isZero();
    }

    @Test
    @WithAuthUser(userId = USER_ID)
    @DisplayName("사용자별로 1분에 5번까지이고, 6번째는 429로 LLM을 부르지 않고 기록한다")
    void rateLimitedPerUser() throws Exception {
        when(llm.draft(anyString(), any()))
                .thenReturn(new LlmScheduleDraft(true, "치과", false, "2026-12-05T15:00:00+09:00", null, null, null));
        for (int i = 0; i < 5; i++) {
            requestDraft("내일 오후 3시 치과").andExpect(status().isOk());
        }

        requestDraft("내일 오후 3시 치과")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"))
                .andExpect(jsonPath("$.message").value("AI 섬지기에게 너무 자주 물어봤어요. 1분 뒤에 다시 해 주세요."));

        verify(llm, times(5)).draft(anyString(), any());
        assertThat(lastCall())
                .containsEntry("result", "RATE_LIMITED")
                .containsEntry("failure_type", "TOO_MANY_REQUESTS")
                .containsEntry("failure_message", "사용자별 1분 제한");
    }

    @Test
    @WithAuthUser(userId = USER_ID)
    @DisplayName("사용자별 하루 횟수를 다 쓰면 429이고, 내일 다시 쓰라고 안내하며 LLM을 부르지 않는다")
    void rateLimitedPerDay() throws Exception {
        int perDay = rateLimits.aiPerDay();
        // 오늘(한국 날짜 2026-12-04) 이미 하루 횟수를 다 썼다고 둔다.
        redisTemplate.opsForValue().set("rate:ai-day:user:" + USER_ID + ":20261204", String.valueOf(perDay));

        requestDraft("내일 치과")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"))
                .andExpect(jsonPath("$.message").value("오늘 AI 섬지기를 " + perDay + "번 모두 썼어요. 내일 다시 이용해 주세요."));

        verify(llm, never()).draft(anyString(), any());
        assertThat(lastCall())
                .containsEntry("result", "RATE_LIMITED")
                .containsEntry("failure_type", "TOO_MANY_REQUESTS")
                .containsEntry("failure_message", "사용자별 하루 제한");
    }

    @Test
    @WithAuthUser(userId = USER_ID)
    @DisplayName("서버 전체 하루 한도에 닿으면 Gemini를 부르지 않고 503이고, 막힌 호출은 하루 카운터를 올리지 않는다")
    void dailyQuotaExceeded() throws Exception {
        // 한도(application.yml의 app.ai.daily-limit = 200)를 이미 다 썼다고 둔다.
        redisTemplate.opsForValue().set("ai:calls:20261204", "200");

        requestDraft("내일 치과")
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AI_UNAVAILABLE"));

        verify(llm, never()).draft(anyString(), any());
        assertThat(lastCall()).containsEntry("result", "QUOTA_EXCEEDED").containsEntry("failure_type", "DAILY_LIMIT");
        assertThat(redisTemplate.opsForValue().get("ai:calls:20261204")).isEqualTo("200");
    }

    @Test
    @DisplayName("로그인하지 않으면 401")
    void requiresLogin() throws Exception {
        requestDraft("내일 치과").andExpect(status().isUnauthorized());
    }

    private ResultActions requestDraft(String text) throws Exception {
        String body = "{\"text\": \"" + text + "\"}";
        return mockMvc.perform(post("/api/islands/{islandId}/ai/schedule-draft", ISLAND_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private Map<String, Object> lastCall() {
        return jdbcTemplate.queryForMap(
                "SELECT island_id, kind, result, failure_status, failure_type, failure_message"
                        + " FROM ai_calls WHERE user_id = ? ORDER BY id DESC LIMIT 1",
                USER_ID);
    }

    private void deleteRedisKeys(String pattern) {
        var keys = redisTemplate.keys(pattern);
        if (keys != null && !keys.isEmpty()) {
            redisTemplate.delete(keys);
        }
    }
}
