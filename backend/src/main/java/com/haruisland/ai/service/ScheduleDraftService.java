package com.haruisland.ai.service;

import com.haruisland.ai.domain.AiCall;
import com.haruisland.ai.domain.AiCallKind;
import com.haruisland.ai.domain.AiCallResult;
import com.haruisland.ai.domain.AiErrorCode;
import com.haruisland.ai.domain.AiFailure;
import com.haruisland.ai.dto.ScheduleDraftResponse;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.ratelimit.RateLimitProperties;
import com.haruisland.common.ratelimit.RateLimiter;
import com.haruisland.common.time.AppTime;
import com.haruisland.island.IslandFacade;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

/**
 * 말한 문장으로 일정 초안을 만든다 (specs/ai.md 4번). 초안은 저장하지 않고, 사용자가 확인한 뒤 일반 일정 생성 API로 등록한다.
 *
 * <p>LLM 호출은 오래 걸리므로 트랜잭션을 걸지 않는다. 호출 기록만 끝난 뒤 짧은 트랜잭션으로 남긴다. 사용자가 말한 내용은 로그·DB에
 * 남기지 않는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScheduleDraftService {

    /** 사용자별 호출 제한 이름. 일정 조회도 같은 이름을 써서 한도를 나눠 쓴다. */
    static final String RATE_LIMIT_PER_MINUTE = "ai-minute";

    static final String RATE_LIMIT_PER_DAY = "ai-day";

    private final IslandFacade islandFacade;
    private final RateLimiter rateLimiter;
    private final RateLimitProperties rateLimits;
    private final AiDailyQuota dailyQuota;
    private final ScheduleDraftLlm llm;
    private final ScheduleDraftParser parser;
    private final AiCallRecorder recorder;
    private final AppTime appTime;

    public ScheduleDraftResponse createDraft(Long islandId, Long userId, String text) {
        islandFacade.requireMember(islandId, userId);
        long startedAt = System.nanoTime();

        try {
            rateLimiter.checkUser(RATE_LIMIT_PER_MINUTE, userId, rateLimits.aiPerMinute());
            rateLimiter.checkUserDaily(RATE_LIMIT_PER_DAY, userId, rateLimits.aiPerDay());
        } catch (BusinessException e) {
            record(AiCall.failure(
                    userId,
                    islandId,
                    AiCallKind.DRAFT,
                    AiCallResult.RATE_LIMITED,
                    AiFailure.of(e.getErrorCode().code(), "사용자별 호출 제한"),
                    elapsedMs(startedAt)));
            throw e;
        }

        acquireDailyQuota(islandId, userId, startedAt);

        try {
            LlmScheduleDraft llmDraft = llm.draft(text, appTime.now());
            ScheduleDraftResponse response = parser.parse(llmDraft, text, appTime.today());
            record(AiCall.success(userId, islandId, AiCallKind.DRAFT, elapsedMs(startedAt)));
            return response;
        } catch (AiCallException e) {
            record(AiCall.failure(
                    userId, islandId, AiCallKind.DRAFT, e.getResult(), e.getFailure(), elapsedMs(startedAt)));
            if (e.getResult() == AiCallResult.PARSE_FAILED) {
                throw new BusinessException(AiErrorCode.AI_PARSE_FAILED);
            }
            log.warn(
                    "AI 일정 초안 실패: result={}, type={}, status={}",
                    e.getResult(),
                    e.getFailure().type(),
                    e.getFailure().status());
            throw new BusinessException(AiErrorCode.AI_UNAVAILABLE);
        }
    }

    /** 서버 전체 하루 한도. 넘었거나 Redis에 문제가 있으면 Gemini를 부르지 않고 503. */
    private void acquireDailyQuota(Long islandId, Long userId, long startedAt) {
        AiFailure failure;
        try {
            if (dailyQuota.tryAcquire(AiCallKind.DRAFT.providerRequests())) {
                return;
            }
            failure = AiFailure.of("DAILY_LIMIT", "서버 전체 하루 한도에 닿음");
        } catch (DataAccessException e) {
            log.warn("AI 하루 사용량을 셀 수 없어 막음: {}", e.getClass().getSimpleName());
            failure = AiFailure.of(e.getClass().getSimpleName(), "하루 사용량을 셀 Redis에 접근하지 못함");
        }
        record(AiCall.failure(
                userId, islandId, AiCallKind.DRAFT, AiCallResult.QUOTA_EXCEEDED, failure, elapsedMs(startedAt)));
        throw new BusinessException(AiErrorCode.AI_UNAVAILABLE);
    }

    /** 기록을 남기지 못해도 사용자 응답은 그대로 준다. 기록은 통계용이다. */
    private void record(AiCall call) {
        try {
            recorder.record(call);
        } catch (RuntimeException e) {
            log.warn("AI 호출 기록 저장 실패: result={}", call.getResult(), e);
        }
    }

    private static int elapsedMs(long startedAt) {
        return (int) Math.min(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt), Integer.MAX_VALUE);
    }
}
