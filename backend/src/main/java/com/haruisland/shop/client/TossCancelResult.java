package com.haruisland.shop.client;

/** 토스 결제 취소와 취소 확인 조회의 결과. 취소됨, 취소되지 않음, 결과를 모름 셋 중 하나다. */
public sealed interface TossCancelResult {

    /** 결제가 취소됨 (토스 상태 CANCELED, 또는 이미 취소된 결제라는 응답). */
    record Canceled() implements TossCancelResult {}

    /** 토스가 취소하지 않음. {@code message}는 관리자에게 보여 줄 수 있는 토스 문구. */
    record Rejected(String code, String message) implements TossCancelResult {}

    /** 시간 초과·토스 서버 오류 등으로 결과를 모름. 같은 멱등키로 다시 요청하면 이어서 처리된다. */
    record Unknown(String reason) implements TossCancelResult {}
}
