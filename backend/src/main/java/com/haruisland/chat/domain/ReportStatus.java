package com.haruisland.chat.domain;

/** 신고 처리 상태 (specs/admin.md "신고"). 바꾸면 reports의 CHECK 제약도 함께 고친다. */
public enum ReportStatus {
    /** 아직 처리하지 않음 */
    OPEN,
    /** 기각 */
    DISMISSED,
    /** 경고를 줌 */
    WARNED,
    /** 정지시킴 */
    SUSPENDED
}
