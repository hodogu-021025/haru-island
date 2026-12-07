package com.haruisland.ai.service;

import com.haruisland.ai.AiTodayUsage;
import com.haruisland.ai.config.AiProperties;
import com.haruisland.ai.domain.AiCallKind;
import com.haruisland.ai.domain.AiCallResult;
import com.haruisland.ai.dto.AiFailureListResponse;
import com.haruisland.ai.dto.AiFailureResponse;
import com.haruisland.ai.dto.AiUsageResponse;
import com.haruisland.ai.repository.AiCallRepository;
import com.haruisland.ai.repository.AiCallRepository.DailyCount;
import com.haruisland.common.time.AppTime;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 관리자 화면의 AI 사용량과 실패 기록. {@code ai_calls}를 읽기만 한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AiUsageService {

    private final AiCallRepository aiCallRepository;
    private final AiProperties properties;
    private final AppTime appTime;

    /** 오늘을 포함한 최근 {@code days}일(한국 날짜)의 사용량. */
    public AiUsageResponse usage(int days) {
        LocalDate today = appTime.today();
        LocalDate first = today.minusDays(days - 1L);
        List<DailyCount> counts = countDaily(first, today);

        Map<LocalDate, long[]> byDay = new HashMap<>();
        Map<AiCallResult, Long> byResult = new EnumMap<>(AiCallResult.class);
        for (DailyCount count : counts) {
            AiCallKind kind = AiCallKind.valueOf(count.getKind());
            AiCallResult result = AiCallResult.valueOf(count.getResult());
            long[] day = byDay.computeIfAbsent(count.getDay(), d -> new long[4]);
            day[0] += count.getCalls();
            day[1] += providerRequests(kind, result, count.getCalls());
            day[result == AiCallResult.SUCCESS ? 2 : 3] += count.getCalls();
            byResult.merge(result, count.getCalls(), Long::sum);
        }

        List<AiUsageResponse.Day> dayList = new ArrayList<>(days);
        for (LocalDate date = first; !date.isAfter(today); date = date.plusDays(1)) {
            long[] day = byDay.getOrDefault(date, new long[4]);
            dayList.add(new AiUsageResponse.Day(date, day[0], day[1], day[2], day[3]));
        }
        List<AiUsageResponse.ResultCount> results = Arrays.stream(AiCallResult.values())
                .map(result -> new AiUsageResponse.ResultCount(result, byResult.getOrDefault(result, 0L)))
                .toList();

        long todayRequests = dayList.getLast().providerRequests();
        return new AiUsageResponse(properties.dailyLimit(), todayRequests, percent(todayRequests), dayList, results);
    }

    /** 대시보드용 오늘 사용량. */
    public AiTodayUsage todayUsage() {
        LocalDate today = appTime.today();
        long calls = 0;
        long requests = 0;
        for (DailyCount count : countDaily(today, today)) {
            calls += count.getCalls();
            requests += providerRequests(
                    AiCallKind.valueOf(count.getKind()), AiCallResult.valueOf(count.getResult()), count.getCalls());
        }
        return new AiTodayUsage(calls, requests, properties.dailyLimit(), percent(requests));
    }

    /** 실패한 호출을 최근 것부터 {@code size}개. {@code before}가 있으면 그 id보다 오래된 것부터. */
    public AiFailureListResponse failures(Long before, int size) {
        Limit limit = Limit.of(size + 1);
        var calls = before == null
                ? aiCallRepository.findFailures(AiCallResult.SUCCESS, limit)
                : aiCallRepository.findFailuresBefore(AiCallResult.SUCCESS, before, limit);
        boolean hasMore = calls.size() > size;
        List<AiFailureResponse> items =
                calls.stream().limit(size).map(AiFailureResponse::from).toList();
        return new AiFailureListResponse(items, hasMore);
    }

    /** {@code first}부터 {@code last}까지(둘 다 포함, 한국 날짜). 오늘은 지금 시각까지만 있다. */
    private List<DailyCount> countDaily(LocalDate first, LocalDate last) {
        Instant from = appTime.startOfDay(first);
        Instant to = appTime.startOfDay(last.plusDays(1));
        return aiCallRepository.countDaily(from, to, AppTime.ZONE.getId());
    }

    private static long providerRequests(AiCallKind kind, AiCallResult result, long calls) {
        return result.calledProvider() ? kind.providerRequests() * calls : 0;
    }

    private double percent(long requests) {
        return Math.round(requests * 1000.0 / properties.dailyLimit()) / 10.0;
    }
}
