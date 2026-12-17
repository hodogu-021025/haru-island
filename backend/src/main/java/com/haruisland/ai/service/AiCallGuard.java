package com.haruisland.ai.service;

import com.haruisland.ai.domain.AiCall;
import com.haruisland.ai.domain.AiCallKind;
import com.haruisland.ai.domain.AiCallResult;
import com.haruisland.ai.domain.AiErrorCode;
import com.haruisland.ai.domain.AiFailure;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.ratelimit.RateLimitProperties;
import com.haruisland.common.ratelimit.RateLimiter;
import com.haruisland.island.IslandFacade;
import java.time.Duration;
import java.util.StringJoiner;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

/**
 * AI 호출(초안·조회)이 모두 거치는 앞뒤 처리: 섬 멤버 확인 → 사용자별 호출 제한 → 서버 전체 하루 한도 → LLM 호출 → 결과 기록.
 *
 * <p>LLM 호출은 오래 걸리므로 트랜잭션을 걸지 않는다. 호출 기록만 끝난 뒤 짧은 트랜잭션으로 남긴다. 사용자가 말한 내용은 로그·DB에
 * 남기지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiCallGuard {

    /** 사용자별 호출 제한 이름. 초안과 조회가 같은 이름을 써서 한도를 나눠 쓴다. */
    static final String RATE_LIMIT_PER_MINUTE = "ai-minute";

    static final String RATE_LIMIT_PER_DAY = "ai-day";

    private final IslandFacade islandFacade;
    private final RateLimiter rateLimiter;
    private final RateLimitProperties rateLimits;
    private final AiDailyQuota dailyQuota;
    private final AiCallRecorder recorder;

    /**
     * 확인과 한도를 통과하면 {@code call}을 실행하고 결과를 기록한다.
     *
     * @param call LLM을 부르는 일. 실패는 {@link AiCallException}으로 던진다
     * @throws BusinessException 섬 멤버가 아니면 403, 호출 제한이면 429, 날짜를 정할 수 없으면 422 {@code AI_PARSE_FAILED}, 하루
     *     한도·제공자 오류·시간 초과면 503 {@code AI_UNAVAILABLE}
     */
    public <T> T run(Long islandId, Long userId, AiCallKind kind, Supplier<T> call) {
        islandFacade.requireMember(islandId, userId);
        long startedAt = System.nanoTime();

        try {
            rateLimiter.checkUser(RATE_LIMIT_PER_MINUTE, userId, rateLimits.aiPerMinute());
        } catch (BusinessException e) {
            String window = koreanDuration(rateLimits.aiPerMinute().window());
            throw rateLimited(islandId, userId, kind, startedAt, e, "사용자별 " + window + " 제한", perMinuteMessage(window));
        }
        try {
            rateLimiter.checkUserDaily(RATE_LIMIT_PER_DAY, userId, rateLimits.aiPerDay());
        } catch (BusinessException e) {
            throw rateLimited(islandId, userId, kind, startedAt, e, "사용자별 하루 제한", perDayMessage());
        }

        acquireDailyQuota(islandId, userId, kind, startedAt);

        try {
            T result = call.get();
            record(AiCall.success(userId, islandId, kind, elapsedMs(startedAt)));
            return result;
        } catch (AiCallException e) {
            record(AiCall.failure(userId, islandId, kind, e.getResult(), e.getFailure(), elapsedMs(startedAt)));
            if (e.getResult() == AiCallResult.PARSE_FAILED) {
                throw new BusinessException(AiErrorCode.AI_PARSE_FAILED);
            }
            log.warn(
                    "AI 호출 실패: kind={}, result={}, type={}, status={}",
                    kind,
                    e.getResult(),
                    e.getFailure().type(),
                    e.getFailure().status());
            throw new BusinessException(AiErrorCode.AI_UNAVAILABLE);
        }
    }

    /** 서버 전체 하루 한도. 넘었거나 Redis에 문제가 있으면 Gemini를 부르지 않고 503. */
    private void acquireDailyQuota(Long islandId, Long userId, AiCallKind kind, long startedAt) {
        AiFailure failure;
        try {
            if (dailyQuota.tryAcquire(kind.providerRequests())) {
                return;
            }
            failure = AiFailure.of("DAILY_LIMIT", "서버 전체 하루 한도에 닿음");
        } catch (DataAccessException e) {
            log.warn("AI 하루 사용량을 셀 수 없어 막음: {}", e.getClass().getSimpleName());
            failure = AiFailure.of(e.getClass().getSimpleName(), "하루 사용량을 셀 Redis에 접근하지 못함");
        }
        record(AiCall.failure(userId, islandId, kind, AiCallResult.QUOTA_EXCEEDED, failure, elapsedMs(startedAt)));
        throw new BusinessException(AiErrorCode.AI_UNAVAILABLE);
    }

    /**
     * 사용자별 호출 제한에 걸린 호출을 기록하고, 사용자에게 보일 문구로 바꾼 예외를 돌려준다. 코드는 그대로
     * {@code 429 TOO_MANY_REQUESTS}다. 하루 제한은 "잠시 후"가 아니라 내일까지 기다려야 해서 문구를 나눈다.
     */
    private BusinessException rateLimited(
            Long islandId,
            Long userId,
            AiCallKind kind,
            long startedAt,
            BusinessException cause,
            String failureMessage,
            String userMessage) {
        record(AiCall.failure(
                userId,
                islandId,
                kind,
                AiCallResult.RATE_LIMITED,
                AiFailure.of(cause.getErrorCode().code(), failureMessage),
                elapsedMs(startedAt)));
        if (cause.getErrorCode() != CommonErrorCode.TOO_MANY_REQUESTS) {
            return cause;
        }
        return new BusinessException(CommonErrorCode.TOO_MANY_REQUESTS, userMessage);
    }

    /**
     * 짧은 제한(설정 {@code ai-per-minute})에 걸렸을 때 문구. 공통 문구("잠시 후 다시 시도해 주세요")를 그대로 써도 되지만, 하루 제한과 구분되게
     * 기다릴 시간을 알려 준다. 시간은 설정의 {@code window}를 읽어서, 설정을 바꿔도 문구가 실제 동작과 맞는다.
     */
    private static String perMinuteMessage(String window) {
        return "AI 섬지기에게 너무 자주 물어봤어요. " + window + " 뒤에 다시 해 주세요.";
    }

    /** {@code 1m} → "1분", {@code 90s} → "1분 30초", {@code 1h} → "1시간". 1초보다 짧은 부분은 버린다 (설정은 초 단위 이상으로 쓴다). */
    static String koreanDuration(Duration duration) {
        StringJoiner parts = new StringJoiner(" ");
        if (duration.toHours() > 0) {
            parts.add(duration.toHours() + "시간");
        }
        if (duration.toMinutesPart() > 0) {
            parts.add(duration.toMinutesPart() + "분");
        }
        if (duration.toSecondsPart() > 0 || parts.length() == 0) {
            parts.add(duration.toSecondsPart() + "초");
        }
        return parts.toString();
    }

    private String perDayMessage() {
        return "오늘 AI 섬지기를 " + rateLimits.aiPerDay() + "번 모두 썼어요. 내일 다시 이용해 주세요.";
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
