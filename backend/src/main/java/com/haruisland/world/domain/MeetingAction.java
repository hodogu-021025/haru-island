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
    END,
    /** 발언권 요청. 진행 중인 회의에서 연설하지 않는 참석자만 (연 사람은 요청하지 않고 RETURN_FLOOR로 가져온다) */
    REQUEST_FLOOR,
    /** 내 발언권 요청 취소 */
    CANCEL_FLOOR,
    /** 요청한 사람(userId)에게 발언권 넘기기. 지금 연설하는 사람만 */
    ACCEPT_FLOOR,
    /** 요청한 사람(userId)의 요청 거절. 지금 연설하는 사람만 */
    DECLINE_FLOOR,
    /** 발언권을 연 사람에게 돌리기. 연설하는 사람이 마치거나, 연 사람이 가져온다 */
    RETURN_FLOOR
}
