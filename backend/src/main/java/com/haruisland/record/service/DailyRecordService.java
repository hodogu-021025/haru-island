package com.haruisland.record.service;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.time.AppTime;
import com.haruisland.record.domain.DailyRecord;
import com.haruisland.record.dto.DailyRecordListResponse;
import com.haruisland.record.dto.DailyRecordRequest;
import com.haruisland.record.dto.DailyRecordResponse;
import com.haruisland.record.repository.DailyRecordRepository;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 하루 기록 (specs/record.md). 언제나 요청한 본인의 기록만 다루므로 남의 기록에 닿는 길이 없다.
 *
 * <p>기록 내용은 로그에 남기지 않는다.
 */
@Service
@RequiredArgsConstructor
public class DailyRecordService {

    /** 한 번에 조회할 수 있는 최대 기간 (캘린더 한 화면 범위). */
    public static final int MAX_RANGE_DAYS = 62;

    private final DailyRecordRepository dailyRecordRepository;
    private final AppTime appTime;

    @Transactional(readOnly = true)
    public DailyRecordListResponse list(Long userId, LocalDate from, LocalDate to) {
        validateRange(from, to);
        return new DailyRecordListResponse(
                dailyRecordRepository
                        .findByUserIdAndRecordDateGreaterThanEqualAndRecordDateLessThanOrderByRecordDate(
                                userId, from, to)
                        .stream()
                        .map(DailyRecordResponse::from)
                        .toList());
    }

    /**
     * 그 날짜의 기록을 쓰거나 덮어쓴다. 같은 날짜로 동시에 처음 쓰면 한쪽은 unique 제약에 걸려 {@code 409 CONFLICT}가 된다
     * (specs/errors.md).
     */
    @Transactional
    public DailyRecordResponse write(Long userId, LocalDate date, DailyRecordRequest request) {
        if (date.isAfter(appTime.today())) {
            throw new BusinessException(CommonErrorCode.INVALID_INPUT, "오늘이나 지난 날짜만 기록할 수 있습니다");
        }
        DailyRecord record = dailyRecordRepository
                .findByUserIdAndRecordDate(userId, date)
                .map(found -> {
                    found.rewrite(request.mood(), request.content());
                    return found;
                })
                .orElseGet(() ->
                        dailyRecordRepository.save(DailyRecord.write(userId, date, request.mood(), request.content())));
        dailyRecordRepository.flush();
        return DailyRecordResponse.from(record);
    }

    /** 기록이 없어도 성공한다. */
    @Transactional
    public void delete(Long userId, LocalDate date) {
        dailyRecordRepository.deleteByUserIdAndRecordDate(userId, date);
    }

    /** 탈퇴하는 회원의 기록을 모두 지운다. 탈퇴 처리와 같은 트랜잭션이어야 하므로 이미 열린 트랜잭션 안에서만 부를 수 있다 (MANDATORY). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteAllOf(Long userId) {
        dailyRecordRepository.deleteAllByUserId(userId);
    }

    private static void validateRange(LocalDate from, LocalDate to) {
        if (!to.isAfter(from)) {
            throw new BusinessException(CommonErrorCode.INVALID_INPUT, "조회 끝 날짜는 시작 날짜보다 늦어야 합니다");
        }
        if (ChronoUnit.DAYS.between(from, to) > MAX_RANGE_DAYS) {
            throw new BusinessException(CommonErrorCode.INVALID_INPUT, "한 번에 " + MAX_RANGE_DAYS + "일까지 조회할 수 있습니다");
        }
    }
}
