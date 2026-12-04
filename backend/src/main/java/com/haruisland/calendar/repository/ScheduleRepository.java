package com.haruisland.calendar.repository;

import com.haruisland.calendar.domain.Schedule;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ScheduleRepository extends JpaRepository<Schedule, Long> {

    /**
     * 기간과 겹치는 섬 일정. 끝은 포함하지 않으므로 "시작 &lt; 기간 끝, 끝 &gt; 기간 시작"이면 겹친다.
     *
     * <p>시간 일정은 시각({@code fromAt}~{@code toAt}, 한국 날짜의 0시), 종일 일정은 날짜({@code fromDate}~{@code toDate})로
     * 비교한다. 작성자 이름을 함께 보여 주므로 작성자를 한 번에 읽는다.
     */
    @Query("""
            select s from Schedule s join fetch s.author
            where s.islandId = :islandId
              and ((s.allDay = false and s.startAt < :toAt and s.endAt > :fromAt)
                or (s.allDay = true and s.startDate < :toDate and s.endDate > :fromDate))
            """)
    List<Schedule> findOverlapping(
            @Param("islandId") Long islandId,
            @Param("fromAt") Instant fromAt,
            @Param("toAt") Instant toAt,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate);

    /** 그 섬의 일정. 다른 섬의 일정 번호로 요청하면 비어 있다. */
    Optional<Schedule> findByIdAndIslandId(Long id, Long islandId);
}
