package com.haruisland.calendar.dto;

/**
 * 섬 일정·여행이 바뀌었다는 알림 (specs/calendar.md "실시간 갱신", specs/trip.md "여러 사람이 동시에 고칠 때").
 *
 * <p>바뀐 내용은 담지 않고 <b>바뀌었다는 사실만</b> 보낸다. 받은 화면은 REST로 다시 불러오므로 권한 확인과 데이터 모양이 REST 한 곳에 모인다.
 * 추가·수정·삭제 모두 {@code UPDATED} 하나다.
 */
public final class CalendarChangeMessage {

    public static final String UPDATED = "UPDATED";

    private CalendarChangeMessage() {}

    /** {@code /topic/island/{islandId}/calendar}로 보낸다. 예: {@code { "type": "UPDATED", "scheduleId": 42 }} */
    public record ScheduleChanged(String type, Long scheduleId) {

        public static ScheduleChanged of(Long scheduleId) {
            return new ScheduleChanged(UPDATED, scheduleId);
        }
    }

    /** {@code /topic/island/{islandId}/trips}로 보낸다. 장소 편집도 그 여행이 바뀐 것으로 본다. 예: {@code { "type": "UPDATED", "tripId": 7 }} */
    public record TripChanged(String type, Long tripId) {

        public static TripChanged of(Long tripId) {
            return new TripChanged(UPDATED, tripId);
        }
    }
}
