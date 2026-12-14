package com.haruisland.chat.domain;

/** 신고 대상 종류 (specs/admin.md "신고 대상은 저장되는 것만"). 바꾸면 reports의 CHECK 제약도 함께 고친다. */
public enum ReportTargetType {
    /** 사용자 (닉네임·프로필) */
    USER,
    /** 전체 채팅 메시지 */
    CHAT_MESSAGE
}
