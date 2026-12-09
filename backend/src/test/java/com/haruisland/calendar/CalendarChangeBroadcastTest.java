package com.haruisland.calendar;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.haruisland.calendar.domain.CalendarErrorCode;
import com.haruisland.calendar.dto.CalendarChangeMessage;
import com.haruisland.calendar.dto.ScheduleRequest;
import com.haruisland.calendar.dto.TripDayOrderRequest;
import com.haruisland.calendar.dto.TripPlaceRequest;
import com.haruisland.calendar.dto.TripPlaceUpdateRequest;
import com.haruisland.calendar.dto.TripRequest;
import com.haruisland.calendar.service.ScheduleService;
import com.haruisland.calendar.service.TripPlaceService;
import com.haruisland.calendar.service.TripService;
import com.haruisland.common.error.BusinessException;
import com.haruisland.support.IntegrationTest;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 일정·여행이 바뀌면 커밋된 뒤 그 섬 채널로 "바뀌었다"만 알린다 (specs/calendar.md "실시간 갱신", specs/trip.md).
 *
 * <p>커밋된 뒤에만 보내는지 봐야 하므로 이 테스트는 트랜잭션으로 감싸지 않는다. 넣은 행은 {@code @AfterEach}에서 지운다
 * (CONVENTIONS.md 백엔드 테스트). 회원 번호는 이 클래스 전용 대역(91xx)이다.
 */
@IntegrationTest
class CalendarChangeBroadcastTest {

    private static final long ID_FROM = 9101;
    private static final long ID_TO = 9199;

    static final long OWNER = 9101;
    static final long MEMBER = 9102;

    private static final LocalDate DEC_5 = LocalDate.of(2026, 12, 5);

    @Autowired
    ScheduleService scheduleService;

    @Autowired
    TripService tripService;

    @Autowired
    TripPlaceService tripPlaceService;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    TransactionTemplate transactionTemplate;

    @MockitoSpyBean
    SimpMessagingTemplate messagingTemplate;

    Long islandId;

    @BeforeEach
    void createIsland() {
        insertUser(OWNER, "알림섬장");
        insertUser(MEMBER, "알림섬원");
        islandId = jdbcTemplate.queryForObject(
                "INSERT INTO islands (owner_id, name, created_at, updated_at)"
                        + " VALUES (?, '알림 섬', now(), now()) RETURNING id",
                Long.class,
                OWNER);
        insertMember(OWNER, "OWNER");
        insertMember(MEMBER, "MEMBER");
    }

    @AfterEach
    void cleanUp() {
        String islands = "SELECT id FROM islands WHERE owner_id BETWEEN ? AND ?";
        jdbcTemplate.update("DELETE FROM schedules WHERE island_id IN (" + islands + ")", ID_FROM, ID_TO);
        jdbcTemplate.update("DELETE FROM trips WHERE island_id IN (" + islands + ")", ID_FROM, ID_TO);
        jdbcTemplate.update("DELETE FROM island_members WHERE user_id BETWEEN ? AND ?", ID_FROM, ID_TO);
        jdbcTemplate.update("DELETE FROM islands WHERE owner_id BETWEEN ? AND ?", ID_FROM, ID_TO);
        jdbcTemplate.update("DELETE FROM users WHERE id BETWEEN ? AND ?", ID_FROM, ID_TO);
    }

    @Test
    @DisplayName("일정을 만들고·고치고·지우면 그때마다 /calendar로 그 일정 번호만 알린다")
    void schedule() {
        String topic = "/topic/island/" + islandId + "/calendar";
        Long id = scheduleService.create(islandId, MEMBER, allDay("회의", DEC_5)).id();
        scheduleService.update(islandId, id, MEMBER, allDay("회의 (장소 바뀜)", DEC_5));
        scheduleService.delete(islandId, id, MEMBER);

        verify(messagingTemplate, times(3)).convertAndSend(topic, CalendarChangeMessage.ScheduleChanged.of(id));
    }

    @Test
    @DisplayName("여행과 장소를 바꾸면 그때마다 /trips로 그 여행 번호만 알린다")
    void trip() {
        String topic = "/topic/island/" + islandId + "/trips";
        Long tripId = tripService
                .create(islandId, MEMBER, new TripRequest("제주", DEC_5, DEC_5.plusDays(2)))
                .id();
        tripService.update(islandId, tripId, MEMBER, new TripRequest("제주 여행", DEC_5, DEC_5.plusDays(2)));
        Long first = tripPlaceService.add(islandId, tripId, MEMBER, place("1")).id();
        Long second = tripPlaceService.add(islandId, tripId, MEMBER, place("2")).id();
        tripPlaceService.reorder(islandId, tripId, 1, MEMBER, new TripDayOrderRequest(List.of(second, first)));
        tripPlaceService.update(islandId, tripId, first, MEMBER, new TripPlaceUpdateRequest(2, "점심"));
        tripPlaceService.delete(islandId, tripId, second, MEMBER);
        tripService.delete(islandId, tripId, MEMBER);

        verify(messagingTemplate, times(8)).convertAndSend(topic, CalendarChangeMessage.TripChanged.of(tripId));
    }

    @Test
    @DisplayName("되돌려지면 알리지 않는다")
    void noBroadcastOnRollback() {
        transactionTemplate.executeWithoutResult(status -> {
            scheduleService.create(islandId, MEMBER, allDay("사라질 일정", DEC_5));
            tripService.create(islandId, MEMBER, new TripRequest("사라질 여행", DEC_5, DEC_5.plusDays(1)));
            status.setRollbackOnly();
        });

        verify(messagingTemplate, never()).convertAndSend(any(String.class), any(Object.class));
    }

    @Test
    @DisplayName("거부된 변경은 알리지 않는다")
    void noBroadcastOnFailure() {
        Long tripId = tripService
                .create(islandId, OWNER, new TripRequest("섬장 여행", DEC_5, DEC_5.plusDays(1)))
                .id();
        clearInvocations(messagingTemplate);

        // 만든 사람도 섬장도 아니면 여행을 지울 수 없다.
        assertThatThrownBy(() -> tripService.delete(islandId, tripId, MEMBER))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(CalendarErrorCode.TRIP_FORBIDDEN);

        verify(messagingTemplate, never()).convertAndSend(any(String.class), any(Object.class));
    }

    private static ScheduleRequest allDay(String title, LocalDate date) {
        return new ScheduleRequest(title, true, null, null, date, date.plusDays(1));
    }

    private static TripPlaceRequest place(String kakaoPlaceId) {
        return new TripPlaceRequest(1, kakaoPlaceId, "장소" + kakaoPlaceId, null, 33.5, 126.5, null);
    }

    private void insertUser(long id, String nickname) {
        jdbcTemplate.update(
                "INSERT INTO users (id, nickname, role, status, created_at, updated_at) OVERRIDING SYSTEM VALUE"
                        + " VALUES (?, ?, 'USER', 'ACTIVE', now(), now())",
                id,
                nickname);
    }

    private void insertMember(long userId, String role) {
        jdbcTemplate.update(
                "INSERT INTO island_members (island_id, user_id, role, created_at, updated_at)"
                        + " VALUES (?, ?, ?, now(), now())",
                islandId,
                userId,
                role);
    }
}
