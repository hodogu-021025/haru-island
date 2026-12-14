package com.haruisland.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.ai.domain.AiCall;
import com.haruisland.ai.domain.AiCallKind;
import com.haruisland.ai.domain.AiCallResult;
import com.haruisland.ai.domain.AiFailure;
import com.haruisland.ai.repository.AiCallRepository;
import com.haruisland.common.security.Role;
import com.haruisland.common.security.WithAuthUser;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.MutableClock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class AiUsageApiTest {

    /** 한국 시각 2026-12-04(금) 10:00. 최근 7일은 11-28 ~ 12-04. */
    private static final Instant NOW = Instant.parse("2026-12-04T01:00:00Z");

    private static final long ISLAND_ID = 1;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    MutableClock clock;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    AiCallRepository aiCallRepository;

    @Autowired
    AiFacade aiFacade;

    /** 결과 이름 → 저장한 호출의 id. */
    private final Map<String, Long> ids = new HashMap<>();

    private long userId;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM ai_calls");
        userId = jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, created_at, updated_at)"
                        + " VALUES (?, 'USER', 'ACTIVE', now(), now()) RETURNING id",
                Long.class,
                "사용량" + System.nanoTime() % 1_000_000);

        // 오래된 것부터 저장한다 (id 순서 = 시각 순서).
        save("2026-11-27T10:00:00Z", AiCallKind.DRAFT, AiCallResult.SUCCESS, "OUT_OF_RANGE"); // 한국 11-27: 범위 밖
        save("2026-11-28T00:00:00Z", AiCallKind.DRAFT, AiCallResult.PROVIDER_ERROR, "PROVIDER_ERROR"); // 한국 11-28
        save("2026-12-03T14:59:00Z", AiCallKind.DRAFT, AiCallResult.TIMEOUT, "TIMEOUT"); // 한국 12-03 23:59
        save("2026-12-03T15:30:00Z", AiCallKind.DRAFT, AiCallResult.SUCCESS, "DRAFT_SUCCESS"); // 한국 12-04 00:30
        save("2026-12-04T00:10:00Z", AiCallKind.QUERY, AiCallResult.SUCCESS, "QUERY_SUCCESS"); // Gemini 2번
        save("2026-12-04T00:20:00Z", AiCallKind.DRAFT, AiCallResult.PARSE_FAILED, "PARSE_FAILED");
        save("2026-12-04T00:30:00Z", AiCallKind.DRAFT, AiCallResult.RATE_LIMITED, "RATE_LIMITED"); // Gemini 안 부름
        save("2026-12-04T00:40:00Z", AiCallKind.DRAFT, AiCallResult.QUOTA_EXCEEDED, "QUOTA_EXCEEDED"); // Gemini 안 부름
        clock.fixAt(NOW);
    }

    @AfterEach
    void tearDown() {
        clock.reset();
        // 이 테스트는 실제로 커밋하므로 넣은 행을 직접 지운다.
        jdbcTemplate.update("DELETE FROM ai_calls");
        jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
    }

    @Test
    @WithAuthUser(role = Role.ADMIN)
    @DisplayName("최근 7일을 한국 날짜로 나눠 세고, 호출이 없는 날도 0으로 채운다")
    void usageByKoreanDay() throws Exception {
        mockMvc.perform(get("/api/admin/ai-usage").param("days", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dailyLimit").value(200))
                .andExpect(jsonPath("$.days.length()").value(7))
                // 11-28: Gemini 오류 1건
                .andExpect(jsonPath("$.days[0].date").value("2026-11-28"))
                .andExpect(jsonPath("$.days[0].calls").value(1))
                .andExpect(jsonPath("$.days[0].failures").value(1))
                // 11-29 ~ 12-02: 호출 없음
                .andExpect(jsonPath("$.days[1].date").value("2026-11-29"))
                .andExpect(jsonPath("$.days[1].calls").value(0))
                .andExpect(jsonPath("$.days[4].calls").value(0))
                // 12-03: UTC로는 12-03 14:59인 시간 초과 1건
                .andExpect(jsonPath("$.days[5].date").value("2026-12-03"))
                .andExpect(jsonPath("$.days[5].calls").value(1))
                // 12-04: UTC로는 12-03 15:30인 호출도 한국 날짜로 오늘이다
                .andExpect(jsonPath("$.days[6].date").value("2026-12-04"))
                .andExpect(jsonPath("$.days[6].calls").value(5))
                .andExpect(jsonPath("$.days[6].successes").value(2))
                .andExpect(jsonPath("$.days[6].failures").value(3));
    }

    @Test
    @WithAuthUser(role = Role.ADMIN)
    @DisplayName("한도 대비 사용률은 Gemini에 실제로 보낸 요청으로 센다: 조회는 2번, 막힌 호출은 0번")
    void usagePercentCountsProviderRequests() throws Exception {
        // 오늘: 초안 성공 1 + 조회 성공 2 + 해석 실패 1 = 4. 호출 제한·하루 한도에 막힌 2건은 세지 않는다.
        mockMvc.perform(get("/api/admin/ai-usage"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days.length()").value(7))
                .andExpect(jsonPath("$.days[6].providerRequests").value(4))
                .andExpect(jsonPath("$.todayProviderRequests").value(4))
                .andExpect(jsonPath("$.todayUsagePercent").value(2.0));
    }

    @Test
    @WithAuthUser(role = Role.ADMIN)
    @DisplayName("결과별 건수는 기간 안의 호출만 세고, 없는 결과도 0으로 준다")
    void resultCounts() throws Exception {
        mockMvc.perform(get("/api/admin/ai-usage").param("days", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results.length()").value(AiCallResult.values().length))
                .andExpect(jsonPath("$.results[?(@.result == 'SUCCESS')].count").value(2)) // 11-27 성공은 범위 밖
                .andExpect(jsonPath("$.results[?(@.result == 'TIMEOUT')].count").value(1))
                .andExpect(jsonPath("$.results[?(@.result == 'RATE_LIMITED')].count")
                        .value(1));

        mockMvc.perform(get("/api/admin/ai-usage").param("days", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days.length()").value(1))
                .andExpect(jsonPath("$.results[?(@.result == 'PROVIDER_ERROR')].count")
                        .value(0));
    }

    @Test
    @WithAuthUser(role = Role.ADMIN)
    @DisplayName("실패 기록은 성공을 빼고 최근 것부터 주고, before로 다음 쪽을 받는다")
    void failuresPaging() throws Exception {
        mockMvc.perform(get("/api/admin/ai-usage/failures").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].result").value("QUOTA_EXCEEDED"))
                .andExpect(jsonPath("$.items[1].result").value("RATE_LIMITED"))
                .andExpect(jsonPath("$.hasMore").value(true));

        mockMvc.perform(get("/api/admin/ai-usage/failures")
                        .param("size", "2")
                        .param("before", ids.get("RATE_LIMITED").toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].result").value("PARSE_FAILED"))
                .andExpect(jsonPath("$.items[1].result").value("TIMEOUT"))
                .andExpect(jsonPath("$.hasMore").value(true));

        mockMvc.perform(get("/api/admin/ai-usage/failures")
                        .param("size", "2")
                        .param("before", ids.get("TIMEOUT").toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].result").value("PROVIDER_ERROR"))
                .andExpect(jsonPath("$.items[0].failureStatus").value(503))
                .andExpect(jsonPath("$.items[0].failureType").value("ClientException"))
                .andExpect(jsonPath("$.items[0].userId").value(userId))
                .andExpect(jsonPath("$.items[0].createdAt").value("2026-11-28T00:00:00Z"))
                .andExpect(jsonPath("$.hasMore").value(false));
    }

    @Test
    @WithAuthUser(role = Role.USER)
    @DisplayName("관리자가 아니면 403이다")
    void userIsForbidden() throws Exception {
        mockMvc.perform(get("/api/admin/ai-usage")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/ai-usage/failures")).andExpect(status().isForbidden());
    }

    @Test
    @WithAuthUser(role = Role.ADMIN)
    @DisplayName("기간은 1~30일, 쪽 크기는 1~100개만 받는다")
    void rejectsOutOfRange() throws Exception {
        mockMvc.perform(get("/api/admin/ai-usage").param("days", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        mockMvc.perform(get("/api/admin/ai-usage").param("days", "31")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/admin/ai-usage/failures").param("size", "101"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("대시보드는 AiFacade로 오늘 호출 수와 사용률을 받는다")
    void facadeTodayUsage() {
        AiTodayUsage today = aiFacade.todayUsage();

        assertThat(today).isEqualTo(new AiTodayUsage(5, 4, 200, 2.0));
    }

    private void save(String at, AiCallKind kind, AiCallResult result, String key) {
        clock.fixAt(Instant.parse(at));
        AiCall call = result == AiCallResult.SUCCESS
                ? AiCall.success(userId, ISLAND_ID, kind, 1200)
                : AiCall.failure(userId, ISLAND_ID, kind, result, new AiFailure(503, "ClientException", "실패"), 800);
        ids.put(key, aiCallRepository.save(call).getId());
    }
}
