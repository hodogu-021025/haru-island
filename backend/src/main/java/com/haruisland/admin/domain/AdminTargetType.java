package com.haruisland.admin.domain;

/** 조치 대상 종류. {@code targetId}는 이 종류의 테이블 id다. 값을 더하려면 admin_actions의 CHECK 제약도 바꾼다. */
public enum AdminTargetType {
    USER,
    REPORT,
    CHAT_MESSAGE,
    BANNED_WORD,
    NOTICE,
    INQUIRY,
    PAYMENT
}
