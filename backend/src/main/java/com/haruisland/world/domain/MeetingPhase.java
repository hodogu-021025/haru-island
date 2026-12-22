package com.haruisland.world.domain;

/** 섬 회의의 단계 (specs/world.md "회의 알림과 참석"). */
public enum MeetingPhase {
    /** 사람을 모으는 중. 참석한 사람 화면에 대기 화면이 뜬다 */
    GATHERING,
    /** 진행 중. 참석한 사람 화면이 회의 구도가 된다 */
    RUNNING
}
