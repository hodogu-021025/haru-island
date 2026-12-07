package com.haruisland.admin.domain;

/** 문의 유형. 유형 관리 기능(3순위)이 생기기 전까지는 고정 목록이다. 바꾸면 마이그레이션의 CHECK 제약도 함께 고친다. */
public enum InquiryCategory {
    /** 계정 */
    ACCOUNT,
    /** 결제·재화 */
    PAYMENT,
    /** 오류 신고 */
    BUG,
    /** 제안 */
    SUGGESTION,
    /** 기타 */
    ETC
}
