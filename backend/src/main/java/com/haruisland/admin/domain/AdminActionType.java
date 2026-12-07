package com.haruisland.admin.domain;

/** 관리자 조치 종류 (specs/admin.md "조치 이력"). 값을 더하려면 admin_actions의 CHECK 제약도 마이그레이션으로 바꾼다. */
public enum AdminActionType {
    SUSPEND,
    UNSUSPEND,
    WARN,
    REPORT_DISMISS,
    MESSAGE_BLIND,
    BANNED_WORD_ADD,
    BANNED_WORD_DELETE,
    NOTICE_CREATE,
    NOTICE_UPDATE,
    NOTICE_DELETE,
    INQUIRY_ANSWER,
    INQUIRY_STATUS_CHANGE,
    REFUND,
    CURRENCY_GRANT,
    CURRENCY_REVOKE,
    ROLE_CHANGE,
    FORCE_DISCONNECT
}
