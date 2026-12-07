package com.haruisland.record.repository;

import com.haruisland.record.domain.DailyRecord;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DailyRecordRepository extends JpaRepository<DailyRecord, Long> {

    Optional<DailyRecord> findByUserIdAndRecordDate(Long userId, LocalDate recordDate);

    /** {@code from} 이상 {@code to} 미만의 내 기록, 날짜 순. */
    List<DailyRecord> findByUserIdAndRecordDateGreaterThanEqualAndRecordDateLessThanOrderByRecordDate(
            Long userId, LocalDate from, LocalDate to);

    /** 지울 기록이 없어도 오류가 아니다 (지우기는 몇 번 해도 결과가 같다). */
    long deleteByUserIdAndRecordDate(Long userId, LocalDate recordDate);

    /**
     * 그 회원의 기록을 한 번의 DELETE로 지운다 (탈퇴).
     *
     * <p>{@code clearAutomatically}를 켜지 않는다. 탈퇴 트랜잭션 안에서 불리므로, 영속성 컨텍스트를 비우면 부르는 쪽이 들고 있던 엔티티(탈퇴하는
     * {@code User} 등)까지 떨어져 나가 그 뒤의 변경이 저장되지 않는다.
     */
    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM DailyRecord r WHERE r.userId = :userId")
    int deleteAllByUserId(@Param("userId") Long userId);
}
