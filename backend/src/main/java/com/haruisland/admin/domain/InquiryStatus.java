package com.haruisland.admin.domain;

/** 문의 처리 상태. */
public enum InquiryStatus {
    /** 답변을 기다림 */
    OPEN,
    /** 관리자가 답변함 */
    ANSWERED,
    /** 처리 끝. 답변 없이 닫을 수도 있다 (스팸 등) */
    CLOSED
}
