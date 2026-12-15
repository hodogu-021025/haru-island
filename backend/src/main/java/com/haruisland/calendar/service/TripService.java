package com.haruisland.calendar.service;

import com.haruisland.auth.domain.User;
import com.haruisland.calendar.domain.CalendarErrorCode;
import com.haruisland.calendar.domain.Trip;
import com.haruisland.calendar.domain.TripPlace;
import com.haruisland.calendar.dto.TripDetailResponse;
import com.haruisland.calendar.dto.TripListResponse;
import com.haruisland.calendar.dto.TripPlaceResponse;
import com.haruisland.calendar.dto.TripRequest;
import com.haruisland.calendar.dto.TripResponse;
import com.haruisland.calendar.repository.TripPlaceRepository;
import com.haruisland.calendar.repository.TripRepository;
import com.haruisland.calendar.service.CalendarChangePublisher.CalendarChangedEvent;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.ratelimit.RateLimitProperties;
import com.haruisland.common.ratelimit.RateLimiter;
import com.haruisland.island.IslandFacade;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 섬의 여행 계획 (specs/trip.md): 여행 목록·만들기·보기·고치기·지우기.
 *
 * <p>권한: 보기·만들기는 섬원 모두, 제목·기간 수정과 삭제는 만든 사람 + 섬장. 요청한 사람은 지금 섬원이어야 하므로 섬을 나간 사람은 자기가
 * 만든 여행도 고칠 수 없고, 그때는 섬장만 고치거나 지운다. 장소 편집은 {@link TripPlaceService}.
 */
@Service
@RequiredArgsConstructor
public class TripService {

    /** 한 번에 조회할 수 있는 최대 기간 (캘린더 한 화면 범위, 일정과 같음). */
    public static final int MAX_RANGE_DAYS = ScheduleService.MAX_RANGE_DAYS;

    private final TripRepository tripRepository;
    private final TripPlaceRepository tripPlaceRepository;
    private final IslandFacade islandFacade;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher events;
    private final RateLimiter rateLimiter;
    private final RateLimitProperties rateLimits;

    /** 기간과 겹치는 여행 (캘린더 띠). 장소는 담지 않는다. */
    @Transactional(readOnly = true)
    public TripListResponse list(Long islandId, Long userId, LocalDate from, LocalDate to) {
        islandFacade.requireMember(islandId, userId);
        validateRange(from, to);
        boolean owner = islandFacade.isOwner(islandId, userId);
        Set<Long> memberIds = islandFacade.memberIds(islandId);
        return new TripListResponse(tripRepository.findOverlapping(islandId, from, to).stream()
                .map(trip -> toResponse(trip, userId, owner, memberIds))
                .toList());
    }

    @Transactional
    public TripResponse create(Long islandId, Long userId, TripRequest request) {
        islandFacade.requireMember(islandId, userId);
        validatePeriod(request.startDate(), request.endDate());
        // 실제로 만들 수 있을 때만 센다 (일정 만들기와 같음).
        rateLimiter.checkUser("trip-create", userId, rateLimits.tripCreate());
        // 만든 사람은 로그인한 사람이다. 회원 조회는 로그인 기능의 일이라 id로 참조만 만든다 (users 외래 키가 존재를 보장).
        User author = entityManager.getReference(User.class, userId);
        Trip trip = Trip.plan(islandId, author, request.title(), request.startDate(), request.endDate());
        tripRepository.saveAndFlush(trip);
        events.publishEvent(CalendarChangedEvent.trip(islandId, trip.getId()));
        return toResponse(trip, userId, false, Set.of(userId));
    }

    /** 여행과 날짜별 장소. 장소가 없는 날도 빈 목록으로 넣는다. */
    @Transactional(readOnly = true)
    public TripDetailResponse get(Long islandId, Long tripId, Long userId) {
        islandFacade.requireMember(islandId, userId);
        Trip trip = tripRepository
                .findByIdAndIslandId(tripId, islandId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
        boolean owner = islandFacade.isOwner(islandId, userId);
        Set<Long> memberIds = islandFacade.memberIds(islandId);
        Map<Integer, List<TripPlaceResponse>> placesByDay = tripPlaceRepository.findAllInTrip(tripId).stream()
                .map(place -> toPlaceResponse(place, memberIds))
                .collect(Collectors.groupingBy(TripPlaceResponse::dayNumber));
        List<TripDetailResponse.Day> days = new ArrayList<>();
        for (int day = 1; day <= trip.dayCount(); day++) {
            days.add(new TripDetailResponse.Day(
                    day, trip.getStartDate().plusDays(day - 1L), placesByDay.getOrDefault(day, List.of())));
        }
        return new TripDetailResponse(toResponse(trip, userId, owner, memberIds), days);
    }

    /** 제목·기간을 고친다. 줄어든 날에 장소가 남아 있으면 {@code 409 TRIP_DAY_NOT_EMPTY}로 거부해, 장소가 말없이 사라지지 않게 한다. */
    @Transactional
    public TripResponse update(Long islandId, Long tripId, Long userId, TripRequest request) {
        islandFacade.requireMember(islandId, userId);
        // 기간을 줄이는 사이에 줄어든 날로 장소가 들어오지 않게, 장소 편집과 같은 잠금을 잡는다.
        Trip trip = lock(tripId, islandId);
        boolean owner = islandFacade.isOwner(islandId, userId);
        requireManageable(trip, userId, owner);
        validatePeriod(request.startDate(), request.endDate());
        int newDayCount = Trip.daysBetween(request.startDate(), request.endDate());
        if (newDayCount < trip.dayCount()
                && tripPlaceRepository.existsByTripIdAndDayNumberGreaterThan(tripId, newDayCount)) {
            throw new BusinessException(CalendarErrorCode.TRIP_DAY_NOT_EMPTY);
        }
        trip.change(request.title(), request.startDate(), request.endDate());
        tripRepository.flush();
        events.publishEvent(CalendarChangedEvent.trip(islandId, tripId));
        return toResponse(trip, userId, owner, islandFacade.memberIds(islandId));
    }

    /** 여행을 지운다. 장소는 DB가 함께 지운다. */
    @Transactional
    public void delete(Long islandId, Long tripId, Long userId) {
        islandFacade.requireMember(islandId, userId);
        Trip trip = lock(tripId, islandId);
        requireManageable(trip, userId, islandFacade.isOwner(islandId, userId));
        tripRepository.delete(trip);
        tripRepository.flush();
        events.publishEvent(CalendarChangedEvent.trip(islandId, tripId));
    }

    /** 여행을 잠그고 읽는다 ({@link TripRepository#findForUpdate}). 다른 섬의 여행 번호면 {@code 404}. */
    Trip lock(Long tripId, Long islandId) {
        return tripRepository
                .findForUpdate(tripId, islandId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
    }

    private static void requireManageable(Trip trip, Long userId, boolean owner) {
        if (!trip.isMadeBy(userId) && !owner) {
            throw new BusinessException(CalendarErrorCode.TRIP_FORBIDDEN);
        }
    }

    private static void validatePeriod(LocalDate startDate, LocalDate endDate) {
        // 날 수는 long으로 비교한다. int로 줄이면 아주 먼 끝 날짜가 음수가 되어 검사를 통과한다.
        if (!endDate.isAfter(startDate) || ChronoUnit.DAYS.between(startDate, endDate) > Trip.MAX_DAYS) {
            throw new BusinessException(
                    CommonErrorCode.INVALID_INPUT, "여행 끝 날짜는 시작 날짜보다 늦어야 하고, 기간은 " + Trip.MAX_DAYS + "일까지입니다");
        }
    }

    private static void validateRange(LocalDate from, LocalDate to) {
        if (!to.isAfter(from)) {
            throw new BusinessException(CommonErrorCode.INVALID_INPUT, "조회 끝 날짜는 시작 날짜보다 늦어야 합니다");
        }
        if (ChronoUnit.DAYS.between(from, to) > MAX_RANGE_DAYS) {
            throw new BusinessException(CommonErrorCode.INVALID_INPUT, "한 번에 " + MAX_RANGE_DAYS + "일까지 조회할 수 있습니다");
        }
    }

    private static TripResponse toResponse(Trip trip, Long userId, boolean owner, Set<Long> memberIds) {
        User author = trip.getAuthor();
        boolean manageable = trip.isMadeBy(userId) || owner;
        return new TripResponse(
                trip.getId(),
                trip.getTitle(),
                trip.getStartDate(),
                trip.getEndDate(),
                trip.dayCount(),
                author.getId(),
                MemberNames.of(author, memberIds),
                manageable,
                manageable);
    }

    static TripPlaceResponse toPlaceResponse(TripPlace place, Set<Long> memberIds) {
        User addedBy = place.getAddedBy();
        return new TripPlaceResponse(
                place.getId(),
                place.getDayNumber(),
                place.getPosition(),
                place.getKakaoPlaceId(),
                place.getName(),
                place.getAddress(),
                place.getLatitude(),
                place.getLongitude(),
                place.getMemo(),
                addedBy.getId(),
                MemberNames.of(addedBy, memberIds));
    }
}
