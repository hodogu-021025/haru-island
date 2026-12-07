package com.haruisland.calendar.repository;

import com.haruisland.calendar.domain.TripPlace;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TripPlaceRepository extends JpaRepository<TripPlace, Long> {

    /** 여행의 모든 장소, 날짜·순서대로. 추가한 사람 이름을 함께 보여 주므로 한 번에 읽는다. */
    @Query("""
            select p from TripPlace p join fetch p.addedBy
            where p.tripId = :tripId
            order by p.dayNumber, p.position
            """)
    List<TripPlace> findAllInTrip(@Param("tripId") Long tripId);

    List<TripPlace> findByTripIdAndDayNumberOrderByPosition(Long tripId, int dayNumber);

    Optional<TripPlace> findByIdAndTripId(Long id, Long tripId);

    long countByTripId(Long tripId);

    long countByTripIdAndDayNumber(Long tripId, int dayNumber);

    /** 기간을 줄일 때: 줄어든 날({@code dayNumber}가 새 일수보다 큰 날)에 장소가 남아 있는지. */
    boolean existsByTripIdAndDayNumberGreaterThan(Long tripId, int dayNumber);
}
