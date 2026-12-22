package com.haruisland.world.dto;

/**
 * {@code /topic/island/{islandId}/meeting}으로 보내는 그 섬 회의의 현재 상태. 입장 스냅샷에도 같은 모양으로 들어간다.
 *
 * <p>바뀐 부분만이 아니라 늘 상태 전체를 보낸다. 화면은 받은 것 중 {@code seq}가 가장 큰 것만 쓰면 되고, 스냅샷과 알림 중 어느 것이
 * 먼저 와도 결과가 같다.
 *
 * <p>예: {@code { "seq": 12, "meeting": { "hostId": 3, "presenterId": 3, "phase": "RUNNING", "attendees": [3, 7],
 * "floorRequests": [7] } }}, 회의가 없으면 {@code { "seq": 13, "meeting": null }}
 *
 * @param seq 서버가 회의 상태를 바꿀 때마다 1씩 커지는 번호 (모든 섬이 함께 씀). 서버를 다시 켜면 0부터라, 화면은 섬에 들어갈 때마다
 *     기억한 번호를 버린다
 * @param meeting 지금 열려 있는 회의. 없으면 null
 */
public record MeetingEvent(long seq, MeetingState meeting) {}
