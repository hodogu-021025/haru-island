package com.haruisland.record.repository;

import com.haruisland.record.domain.DailyRecord;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DailyRecordRepository extends JpaRepository<DailyRecord, Long> {

    Optional<DailyRecord> findByUserIdAndRecordDate(Long userId, LocalDate recordDate);

    /** {@code from} 이상 {@code to} 미만의 내 기록, 날짜 순. */
    List<DailyRecord> findByUserIdAndRecordDateGreaterThanEqualAndRecordDateLessThanOrderByRecordDate(
            Long userId, LocalDate from, LocalDate to);

    /** 지울 기록이 없어도 오류가 아니다 (지우기는 몇 번 해도 결과가 같다). */
    long deleteByUserIdAndRecordDate(Long userId, LocalDate recordDate);
}
