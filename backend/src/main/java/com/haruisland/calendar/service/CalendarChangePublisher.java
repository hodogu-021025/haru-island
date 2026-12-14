package com.haruisland.calendar.service;

import com.haruisland.calendar.dto.CalendarChangeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 일정·여행이 바뀌면 그 섬 채널로 알린다 (specs/calendar.md "실시간 갱신", specs/trip.md).
 *
 * <p><b>커밋된 뒤에만</b> 보낸다 (CONVENTIONS "커밋 뒤에 실행할 일"). 롤백됐는데 다른 사람 화면만 다시 불러오는 일을 막는다.
 *
 * <p>보내기에 실패해도 변경은 이미 저장됐으므로 로그만 남긴다. 다른 섬원은 캘린더를 다시 열거나 다시 연결될 때 최신 내용을 받는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class CalendarChangePublisher {

    private final SimpMessagingTemplate messagingTemplate;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void publish(CalendarChangedEvent event) {
        try {
            messagingTemplate.convertAndSend(event.destination(), event.message());
        } catch (MessagingException e) {
            log.warn("일정·여행 변경 알림 실패: destination={}", event.destination(), e);
        }
    }

    /** 섬 일정이나 여행이 바뀌었다. 커밋된 뒤 {@link CalendarChangePublisher}가 보낸다. */
    record CalendarChangedEvent(String destination, Object message) {

        static CalendarChangedEvent schedule(Long islandId, Long scheduleId) {
            return new CalendarChangedEvent(
                    "/topic/island/" + islandId + "/calendar", CalendarChangeMessage.ScheduleChanged.of(scheduleId));
        }

        static CalendarChangedEvent trip(Long islandId, Long tripId) {
            return new CalendarChangedEvent(
                    "/topic/island/" + islandId + "/trips", CalendarChangeMessage.TripChanged.of(tripId));
        }
    }
}
