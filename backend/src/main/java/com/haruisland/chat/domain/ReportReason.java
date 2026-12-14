package com.haruisland.chat.domain;

/** 신고 사유. 사유 관리 기능(3순위)이 생기기 전까지는 고정 목록이다. 바꾸면 reports의 CHECK 제약도 함께 고친다. */
public enum ReportReason {
    /** 욕설·비방 */
    ABUSE,
    /** 도배·광고 */
    SPAM,
    /** 음란물 */
    SEXUAL,
    /** 사칭 */
    IMPERSONATION,
    /** 기타 */
    ETC
}
