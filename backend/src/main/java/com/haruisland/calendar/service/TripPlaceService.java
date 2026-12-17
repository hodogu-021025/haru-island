package com.haruisland.calendar.service;

import com.haruisland.auth.domain.User;
import com.haruisland.calendar.domain.CalendarErrorCode;
import com.haruisland.calendar.domain.Trip;
import com.haruisland.calendar.domain.TripPlace;
import com.haruisland.calendar.dto.TripDayOrderRequest;
import com.haruisland.calendar.dto.TripPlaceRequest;
import com.haruisland.calendar.dto.TripPlaceResponse;
import com.haruisland.calendar.dto.TripPlaceUpdateRequest;
import com.haruisland.calendar.repository.TripPlaceRepository;
import com.haruisland.calendar.service.CalendarChangePublisher.CalendarChangedEvent;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.ratelimit.RateLimitProperties;
import com.haruisland.common.ratelimit.RateLimiter;
import com.haruisland.island.IslandFacade;
import jakarta.persistence.EntityManager;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 여행의 장소 편집 (specs/trip.md): 추가·옮기기·메모·삭제·순서 바꾸기. 함께 짜는 계획이라 섬원 모두가 한다.
 *
 * <p>모든 편집은 먼저 여행 행을 잠근다 ({@link TripService#lock}). 그래서 여러 사람이 동시에 고쳐도 그 날의 순서 번호가 0부터 빈틈없이
 * 이어지고, 여행당 100곳을 넘지 않는다.
 */
@Service
@RequiredArgsConstructor
public class TripPlaceService {

    private final TripService tripService;
    private final TripPlaceRepository tripPlaceRepository;
    private final IslandFacade islandFacade;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher events;
    private final RateLimiter rateLimiter;
    private final RateLimitProperties rateLimits;

    /** 그 날의 맨 뒤에 담는다. */
    @Transactional
    public TripPlaceResponse add(Long islandId, Long tripId, Long userId, TripPlaceRequest request) {
        islandFacade.requireMember(islandId, userId);
        Trip trip = tripService.lock(tripId, islandId);
        int day = request.dayNumber();
        requireDayInTrip(trip, day);
        if (tripPlaceRepository.countByTripId(tripId) >= Trip.MAX_PLACES) {
            throw new BusinessException(CalendarErrorCode.TRIP_PLACE_LIMIT_EXCEEDED);
        }
        // 실제로 담을 수 있을 때만 센다: 100곳이 차서 409를 받는 동안에는 횟수가 깎이지 않는다.
        rateLimiter.checkUser("trip-place-add", userId, rateLimits.tripPlaceAdd());
        int position = (int) tripPlaceRepository.countByTripIdAndDayNumber(tripId, day);
        User addedBy = entityManager.getReference(User.class, userId);
        TripPlace place = TripPlace.add(
                tripId,
                day,
                position,
                request.kakaoPlaceId(),
                request.name(),
                request.address(),
                request.latitude(),
                request.longitude(),
                request.memo(),
                addedBy);
        tripPlaceRepository.saveAndFlush(place);
        events.publishEvent(CalendarChangedEvent.trip(islandId, tripId));
        return TripService.toPlaceResponse(place, Set.of(userId));
    }

    /** 메모를 고치거나 다른 날로 옮긴다 (옮긴 날의 맨 뒤). 보낸 값만 바꾼다. */
    @Transactional
    public TripPlaceResponse update(
            Long islandId, Long tripId, Long placeId, Long userId, TripPlaceUpdateRequest request) {
        islandFacade.requireMember(islandId, userId);
        Trip trip = tripService.lock(tripId, islandId);
        TripPlace place = findInTrip(tripId, placeId);
        if (request.dayNumber() != null && request.dayNumber() != place.getDayNumber()) {
            int toDay = request.dayNumber();
            requireDayInTrip(trip, toDay);
            int fromDay = place.getDayNumber();
            place.placeAt(toDay, (int) tripPlaceRepository.countByTripIdAndDayNumber(tripId, toDay));
            tripPlaceRepository.flush();
            closeGaps(tripId, fromDay);
        }
        if (request.memo() != null) {
            place.changeMemo(request.memo());
        }
        tripPlaceRepository.flush();
        events.publishEvent(CalendarChangedEvent.trip(islandId, tripId));
        return TripService.toPlaceResponse(place, islandFacade.memberIds(islandId));
    }

    /** 지우고, 그 날의 뒤 장소들을 한 칸씩 당긴다. */
    @Transactional
    public void delete(Long islandId, Long tripId, Long placeId, Long userId) {
        islandFacade.requireMember(islandId, userId);
        tripService.lock(tripId, islandId);
        TripPlace place = findInTrip(tripId, placeId);
        int day = place.getDayNumber();
        tripPlaceRepository.delete(place);
        tripPlaceRepository.flush();
        closeGaps(tripId, day);
        tripPlaceRepository.flush();
        events.publishEvent(CalendarChangedEvent.trip(islandId, tripId));
    }

    /**
     * 그 날의 순서를 바꾼다. 보낸 id 목록이 지금 그 날의 장소와 정확히 같아야 한다. 그사이 다른 섬원이 장소를 더하거나 옮기거나 지웠으면 {@code 409
     * CONFLICT}이고, 프론트는 다시 불러와 보여 준다.
     */
    @Transactional
    public void reorder(Long islandId, Long tripId, int dayNumber, Long userId, TripDayOrderRequest request) {
        islandFacade.requireMember(islandId, userId);
        Trip trip = tripService.lock(tripId, islandId);
        requireDayInTrip(trip, dayNumber);
        List<TripPlace> places = tripPlaceRepository.findByTripIdAndDayNumberOrderByPosition(tripId, dayNumber);
        List<Long> order = request.placeIds();
        Set<Long> current = new HashSet<>(places.stream().map(TripPlace::getId).toList());
        if (order.size() != places.size() || !current.equals(new HashSet<>(order))) {
            throw new BusinessException(CommonErrorCode.CONFLICT, "그사이 장소가 바뀌었습니다. 다시 불러와 주세요");
        }
        for (TripPlace place : places) {
            place.placeAt(dayNumber, order.indexOf(place.getId()));
        }
        tripPlaceRepository.flush();
        events.publishEvent(CalendarChangedEvent.trip(islandId, tripId));
    }

    private TripPlace findInTrip(Long tripId, Long placeId) {
        return tripPlaceRepository
                .findByIdAndTripId(placeId, tripId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
    }

    /** 그 날의 순서 번호를 0부터 빈틈없이 다시 매긴다. */
    private void closeGaps(Long tripId, int dayNumber) {
        List<TripPlace> places = tripPlaceRepository.findByTripIdAndDayNumberOrderByPosition(tripId, dayNumber);
        for (int i = 0; i < places.size(); i++) {
            if (places.get(i).getPosition() != i) {
                places.get(i).placeAt(dayNumber, i);
            }
        }
    }

    private static void requireDayInTrip(Trip trip, int dayNumber) {
        if (dayNumber < 1 || dayNumber > trip.dayCount()) {
            throw new BusinessException(
                    CommonErrorCode.INVALID_INPUT,
                    "이 여행은 " + trip.dayCount() + "일짜리라 1~" + trip.dayCount() + "째 날만 고를 수 있습니다");
        }
    }
}
