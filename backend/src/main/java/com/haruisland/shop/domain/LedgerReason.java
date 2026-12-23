package com.haruisland.shop.domain;

/** 재화 내역의 사유. */
public enum LedgerReason {
    /** 토스 결제로 충전 (+) */
    CHARGE,
    /** 아이템 구매 (-) */
    PURCHASE,
    /** 캐릭터·펫 뽑기 (-) */
    DRAW,
    /** 환불로 충전한 재화 회수 (-) */
    REFUND,
    /** 토스 취소가 실패해 회수한 재화를 되돌림 (+) */
    REFUND_ROLLBACK,
    /** 관리자 지급 (+) */
    ADMIN_GRANT,
    /** 관리자 회수 (-) */
    ADMIN_REVOKE
}
