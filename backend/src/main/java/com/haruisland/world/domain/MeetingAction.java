package com.haruisland.world.domain;

/** 섬 회의에 대해 화면이 보내는 요청 ({@code /app/island/{islandId}/meeting}, specs/world.md "회의 알림과 참석"). */
public enum MeetingAction {
    /** 회의 열기. 그 섬에 들어와 있는 누구나 (열린 회의가 없을 때) */
    START,
    /** 참석 */
    JOIN,
    /** 나가기. 연 사람이 나가면 회의가 끝난다 */
    LEAVE,
    /** 모으기를 마치고 회의 진행. 연 사람만 */
    PROCEED,
    /** 회의 끝내기. 연 사람만 */
    END
}
