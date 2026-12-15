package com.haruisland.calendar.service;

import com.haruisland.auth.domain.User;
import com.haruisland.calendar.ScheduleSummary;
import com.haruisland.calendar.domain.CalendarErrorCode;
import com.haruisland.calendar.domain.Schedule;
import com.haruisland.calendar.dto.ScheduleListResponse;
import com.haruisland.calendar.dto.ScheduleRequest;
import com.haruisland.calendar.dto.ScheduleResponse;
import com.haruisland.calendar.repository.ScheduleRepository;
import com.haruisland.calendar.service.CalendarChangePublisher.CalendarChangedEvent;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.ratelimit.RateLimitProperties;
import com.haruisland.common.ratelimit.RateLimiter;
import com.haruisland.common.time.AppTime;
import com.haruisland.island.IslandFacade;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 섬의 공유 일정 (specs/calendar.md).
 *
 * <p>권한: 조회·추가는 섬원 모두, 수정은 작성자만, 삭제는 작성자 + 섬장. 작성자가 섬을 나갔거나 탈퇴했으면 섬장만 지울 수 있다 (요청한 사람은
 * 지금 섬원이어야 하므로, 나간 작성자는 고치거나 지울 수 없다).
 */
@Service
@RequiredArgsConstructor
public class ScheduleService {

    /** 한 번에 조회할 수 있는 최대 기간 (캘린더 한 화면 범위). */
    public static final int MAX_RANGE_DAYS = 62;

    /** 섬을 나간 작성자를 보여 줄 때 쓰는 이름. 탈퇴했으면 {@link User#displayName()}이 "탈퇴한 사용자"를 준다. */
    public static final String LEFT_MEMBER_NAME = "나간 섬원";

    private final ScheduleRepository scheduleRepository;
    private final IslandFacade islandFacade;
    private final AppTime appTime;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher events;
    private final RateLimiter rateLimiter;
    private final RateLimitProperties rateLimits;

    @Transactional(readOnly = true)
    public ScheduleListResponse list(Long islandId, Long userId, LocalDate from, LocalDate to) {
        islandFacade.requireMember(islandId, userId);
        List<Schedule> schedules = findInRange(islandId, from, to);
        Set<Long> memberIds = islandFacade.memberIds(islandId);
        boolean owner = islandFacade.isOwner(islandId, userId);
        return new ScheduleListResponse(schedules.stream()
                .map(schedule -> toResponse(schedule, userId, owner, memberIds))
                .toList());
    }

    /** 다른 기능(AI 섬지기)용 조회. 멤버 확인은 부르는 쪽이 이미 했다고 본다. */
    @Transactional(readOnly = true)
    public List<ScheduleSummary> summaries(Long islandId, LocalDate from, LocalDate to) {
        return findInRange(islandId, from, to).stream()
                .map(schedule -> new ScheduleSummary(
                        schedule.getId(),
                        schedule.getTitle(),
                        schedule.isAllDay(),
                        schedule.getStartAt(),
                        schedule.getEndAt(),
                        schedule.getStartDate(),
                        schedule.getEndDate()))
                .toList();
    }

    @Transactional
    public ScheduleResponse create(Long islandId, Long userId, ScheduleRequest request) {
        islandFacade.requireMember(islandId, userId);
        validatePeriod(request);
        // 실제로 만들 수 있을 때만 센다: 섬원이 아니거나 입력이 틀린 요청까지 세면, 고쳐서 다시 보낸 정상 요청이 429를 받는다.
        rateLimiter.checkUser("schedule-create", userId, rateLimits.scheduleCreate());
        // 작성자는 로그인한 사람이다. 회원 조회는 로그인 기능의 일이라, 여기서는 id로 참조만 만든다 (users 외래 키가 존재를 보장).
        User author = entityManager.getReference(User.class, userId);
        Schedule schedule = Boolean.TRUE.equals(request.allDay())
                ? Schedule.allDay(islandId, author, request.title(), request.startDate(), request.endDate())
                : Schedule.timed(islandId, author, request.title(), request.startAt(), request.endAt());
        scheduleRepository.saveAndFlush(schedule);
        events.publishEvent(CalendarChangedEvent.schedule(islandId, schedule.getId()));
        return toAuthorResponse(schedule, userId);
    }

    @Transactional
    public ScheduleResponse update(Long islandId, Long scheduleId, Long userId, ScheduleRequest request) {
        islandFacade.requireMember(islandId, userId);
        Schedule schedule = findInIsland(islandId, scheduleId);
        if (!schedule.isWrittenBy(userId)) {
            throw new BusinessException(CalendarErrorCode.SCHEDULE_FORBIDDEN);
        }
        validatePeriod(request);
        if (Boolean.TRUE.equals(request.allDay())) {
            schedule.changeToAllDay(request.title(), request.startDate(), request.endDate());
        } else {
            schedule.changeToTimed(request.title(), request.startAt(), request.endAt());
        }
        scheduleRepository.flush();
        events.publishEvent(CalendarChangedEvent.schedule(islandId, scheduleId));
        return toAuthorResponse(schedule, userId);
    }

    @Transactional
    public void delete(Long islandId, Long scheduleId, Long userId) {
        islandFacade.requireMember(islandId, userId);
        Schedule schedule = findInIsland(islandId, scheduleId);
        if (!schedule.isWrittenBy(userId) && !islandFacade.isOwner(islandId, userId)) {
            throw new BusinessException(CalendarErrorCode.SCHEDULE_FORBIDDEN);
        }
        scheduleRepository.delete(schedule);
        scheduleRepository.flush();
        events.publishEvent(CalendarChangedEvent.schedule(islandId, scheduleId));
    }

    private List<Schedule> findInRange(Long islandId, LocalDate from, LocalDate to) {
        validateRange(from, to);
        return scheduleRepository
                .findOverlapping(islandId, appTime.startOfDay(from), appTime.startOfDay(to), from, to)
                .stream()
                .sorted(Comparator.comparing(this::startOf).thenComparing(Schedule::getId))
                .toList();
    }

    /** 정렬용 시작 시각. 종일 일정은 그 날 한국 시간 0시로 본다. */
    private Instant startOf(Schedule schedule) {
        return schedule.isAllDay() ? appTime.startOfDay(schedule.getStartDate()) : schedule.getStartAt();
    }

    private Schedule findInIsland(Long islandId, Long scheduleId) {
        return scheduleRepository
                .findByIdAndIslandId(scheduleId, islandId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
    }

    private static void validateRange(LocalDate from, LocalDate to) {
        if (!to.isAfter(from)) {
            throw new BusinessException(CommonErrorCode.INVALID_INPUT, "조회 끝 날짜는 시작 날짜보다 늦어야 합니다");
        }
        if (ChronoUnit.DAYS.between(from, to) > MAX_RANGE_DAYS) {
            throw new BusinessException(CommonErrorCode.INVALID_INPUT, "한 번에 " + MAX_RANGE_DAYS + "일까지 조회할 수 있습니다");
        }
    }

    /** 종일 여부에 맞는 쌍만 있고, 끝이 시작보다 늦은지. DB 제약도 같은 것을 막지만, 400으로 알려 주려고 먼저 확인한다. */
    private static void validatePeriod(ScheduleRequest request) {
        boolean valid = Boolean.TRUE.equals(request.allDay())
                ? request.startDate() != null
                        && request.endDate() != null
                        && request.startAt() == null
                        && request.endAt() == null
                        && request.endDate().isAfter(request.startDate())
                : request.startAt() != null
                        && request.endAt() != null
                        && request.startDate() == null
                        && request.endDate() == null
                        && request.endAt().isAfter(request.startAt());
        if (!valid) {
            throw new BusinessException(
                    CommonErrorCode.INVALID_INPUT, "종일 일정은 시작·끝 날짜를, 시간 일정은 시작·끝 시각을 넣고 끝은 시작보다 늦어야 합니다");
        }
    }

    /** 방금 만들거나 고친 사람(작성자이자 섬원)에게 주는 응답. 작성자는 언제나 고치고 지울 수 있어서 섬장인지 조회하지 않는다. */
    private static ScheduleResponse toAuthorResponse(Schedule schedule, Long authorId) {
        return toResponse(schedule, authorId, false, Set.of(authorId));
    }

    private static ScheduleResponse toResponse(Schedule schedule, Long userId, boolean owner, Set<Long> memberIds) {
        User author = schedule.getAuthor();
        boolean writtenByMe = schedule.isWrittenBy(userId);
        return new ScheduleResponse(
                schedule.getId(),
                schedule.getTitle(),
                schedule.isAllDay(),
                schedule.getStartAt(),
                schedule.getEndAt(),
                schedule.getStartDate(),
                schedule.getEndDate(),
                author.getId(),
                MemberNames.of(author, memberIds),
                writtenByMe,
                writtenByMe || owner);
    }
}
