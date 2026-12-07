package com.haruisland.ai.repository;

import com.haruisland.ai.domain.AiCall;
import com.haruisland.ai.domain.AiCallResult;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AiCallRepository extends JpaRepository<AiCall, Long> {

    /**
     * 기간 안의 호출 수를 날짜(주어진 시간대)·종류·결과별로 센다. 행을 하나씩 읽지 않고 DB에서 묶는다.
     *
     * <p>날짜는 DB 시간대(UTC)가 아니라 한국 날짜로 나눠야 해서 {@code AT TIME ZONE}을 쓰는 네이티브 쿼리다.
     */
    @Query(value = """
                    SELECT CAST(created_at AT TIME ZONE :zone AS date) AS day, kind, result, count(*) AS calls
                    FROM ai_calls
                    WHERE created_at >= :from AND created_at < :to
                    GROUP BY 1, 2, 3
                    """, nativeQuery = true)
    List<DailyCount> countDaily(@Param("from") Instant from, @Param("to") Instant to, @Param("zone") String zone);

    /** 실패한 호출을 최근 것부터. */
    @Query("select c from AiCall c where c.result <> :success order by c.id desc")
    List<AiCall> findFailures(@Param("success") AiCallResult success, Limit limit);

    /** {@code before}보다 오래된 실패를 최근 것부터 (다음 쪽). */
    @Query("select c from AiCall c where c.result <> :success and c.id < :before order by c.id desc")
    List<AiCall> findFailuresBefore(@Param("success") AiCallResult success, @Param("before") Long before, Limit limit);

    /** {@code cutoff}보다 먼저 남긴 호출 기록을 한 번에 지운다 (행을 읽지 않음). 지운 행 수를 돌려준다. */
    @Modifying
    @Query("delete from AiCall c where c.createdAt < :cutoff")
    int deleteCreatedBefore(@Param("cutoff") Instant cutoff);

    interface DailyCount {
        LocalDate getDay();

        String getKind();

        String getResult();

        long getCalls();
    }
}
