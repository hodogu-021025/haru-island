package com.haruisland.world.domain;

/** 섬 presence 채널({@code /topic/island/{islandId}/presence})로 알리는 일. */
public enum PresenceType {
    /** 섬 입장 확정 */
    JOIN,
    /** 퇴장 확정 (5초 퇴장 대기가 끝남, 다른 섬으로 감, 서버가 연결을 끊음) */
    LEAVE,
    /** 섬에 있는 사람이 아바타 캐릭터나 펫을 바꿈 */
    LOOK,
    /** 섬장이 섬 테마를 바꿈 */
    THEME
}
