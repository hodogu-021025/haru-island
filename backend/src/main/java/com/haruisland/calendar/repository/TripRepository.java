package com.haruisland.calendar.repository;

import com.haruisland.calendar.domain.Trip;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TripRepository extends JpaRepository<Trip, Long> {

    /** 기간과 겹치는 섬의 여행 (끝은 포함하지 않음). 만든 사람 이름을 함께 보여 주므로 한 번에 읽는다. */
    @Query("""
            select t from Trip t join fetch t.author
            where t.islandId = :islandId and t.startDate < :to and t.endDate > :from
            order by t.startDate, t.id
            """)
    List<Trip> findOverlapping(
            @Param("islandId") Long islandId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    /** 그 섬의 여행. 다른 섬의 여행 번호로 요청하면 비어 있다. */
    Optional<Trip> findByIdAndIslandId(Long id, Long islandId);

    /**
     * 여행 행을 잠그고 읽는다. 장소를 더하거나 옮기거나 지우거나 순서를 바꿀 때, 그리고 기간을 바꿀 때 먼저 부른다.
     *
     * <p><b>이 잠금을 빼면 안 된다.</b> 두 사람이 같은 날에 동시에 장소를 더하면 같은 순서 번호를 받거나, 99곳일 때 둘 다 100곳 확인을 통과해
     * 101곳이 된다. 기간을 줄이는 사이 줄어든 날에 장소가 들어오는 것도 이 잠금이 막는다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Trip t where t.id = :id and t.islandId = :islandId")
    Optional<Trip> findForUpdate(@Param("id") Long id, @Param("islandId") Long islandId);
}
